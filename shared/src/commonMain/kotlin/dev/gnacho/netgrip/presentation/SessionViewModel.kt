package dev.gnacho.netgrip.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificateFingerprintStore
import dev.gnacho.netgrip.core.network.fingerprintsMatch
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.DefaultEndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.network.SelfSignedCertificatesUnsupportedException
import dev.gnacho.netgrip.core.network.platformEngine
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.api.RelayRoute
import dev.gnacho.netgrip.data.api.WriteGrant
import dev.gnacho.netgrip.data.dto.ExternalCandidateDto
import dev.gnacho.netgrip.data.dto.FleetAddRequest
import dev.gnacho.netgrip.data.dto.FleetAdoptRequest
import dev.gnacho.netgrip.data.dto.FleetHandoverRequest
import dev.gnacho.netgrip.data.dto.FleetMemberTakeoverRequest
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.discovery.RouterIdentityProbe
import dev.gnacho.netgrip.domain.sites.DeviceNameRules
import dev.gnacho.netgrip.domain.sites.IdentityAnswer
import dev.gnacho.netgrip.domain.sites.IdentityRules
import dev.gnacho.netgrip.domain.errors.ServerErrorText
import dev.gnacho.netgrip.domain.fleet.FleetManagerRules
import dev.gnacho.netgrip.domain.fleet.FleetPairRules
import dev.gnacho.netgrip.domain.fleet.FleetSyncRules
import dev.gnacho.netgrip.domain.format.nowEpochSeconds
import dev.gnacho.netgrip.domain.sites.LocalNetworkRules
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.ExternalRules
import dev.gnacho.netgrip.domain.sites.PairLinks
import dev.gnacho.netgrip.domain.sites.RelayRules
import dev.gnacho.netgrip.domain.sites.PairTarget
import dev.gnacho.netgrip.domain.sites.SavedSites
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.ProtectionChange
import dev.gnacho.netgrip.session.SessionManager
import dev.gnacho.netgrip.session.SiteStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dev.gnacho.netgrip.i18n.tr

fun interface NetGripApiFactory {
    fun create(baseUrl: String, certificatePin: CertificatePin?): NetGripApi
}

/** Resultado de conectar con un dispositivo desde el dialogo de acceso. */
sealed interface ConnectResult {
    data object Ok : ConnectResult
    /**
     * Huella a confirmar antes de seguir. Con [previousFingerprint] el host ya
     * tenia otra guardada y el router presenta un certificado distinto: la
     * pantalla ensena las dos y, si se acepta, la nueva sustituye a la vieja.
     */
    data class Certificate(
        val host: String,
        val fingerprint: String,
        val previousFingerprint: String? = null,
    ) : ConnectResult
    data class Failure(val message: String) : ConnectResult

    /**
     * No se ha podido comprobar que el equipo de esa direccion HTTP es el
     * router guardado: el aviso de [SessionViewModel.httpTrustPrompt] pide
     * permiso al usuario y, si lo da, conecta solo.
     */
    data object Unverified : ConnectResult

    /** Falta el permiso de red local; el aviso lo pinta [SessionDialogs]. */
    data object LocalNetworkDenied : ConnectResult

    /**
     * No contesta ninguna direccion del router, pero su sesion sigue
     * guardada: no se pide la contrasena. [message] queda tambien en
     * [SessionViewModel.siteMessage]; volver a abrirlo reintenta.
     */
    data class Offline(val message: String) : ConnectResult
}

/**
 * Cambio del maestro de la flota en dos confirmaciones: [Step.TARGET] en el
 * router nuevo (claim) y [Step.SOURCE] en el maestro actual (handover), o en
 * el mismo router si la flota no tiene maestro (claim/confirm).
 */
data class ManagerChange(
    val target: FleetRefDto,
    val from: FleetRefDto?,
    val step: Step = Step.TARGET,
    val code: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val mode: Mode = if (from == null) Mode.CLAIM else Mode.HANDOVER,
) {
    enum class Step { TARGET, SOURCE }

    /**
     * HANDOVER: el maestro actual entrega la flota. CLAIM: flota sin maestro.
     * TAKEOVER: el maestro no responde y el nuevo toma la gestion con el
     * nombre del viejo escrito; los miembros lo siguen al dar su contrasena.
     */
    enum class Mode { HANDOVER, CLAIM, TAKEOVER }
}

/** Toma de un miembro tras un takeover. [savedToken]: la app tiene su owner. */
data class MemberTakeover(
    val member: FleetRefDto,
    val manager: FleetRefDto,
    val savedToken: Boolean,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Confirmacion de "Pasar a miembro" en un maestro sustituido. */
data class LeaveFleet(val busy: Boolean = false, val error: String? = null)

/** Maestro de la flota en el que la app aun no tiene sesion. */
data class ManagerOffer(val deviceId: String, val name: String, val url: String)

/** Resultado de cambiar el nombre visible del router. */
sealed interface RenameResult {
    data object Ok : RenameResult

    /** El usuario cancelo el bloqueo del movil: no se ha enviado nada. */
    data object Cancelled : RenameResult

    /** El router no tiene esta funcion (404): necesita un NetGrip mas nuevo. */
    data object Unsupported : RenameResult

    data class Failed(val message: String) : RenameResult
}

/** Aviso para mandar la sesion por HTTP a un router que no se ha podido identificar. */
data class HttpTrustPrompt(val deviceId: String, val host: String, val name: String)

/**
 * Estado de la sesion y de la lista de redes y dispositivos. La app puede
 * guardar redes ilimitadas, cada una con sus routers, y cambiar entre ellos sin
 * perder las cookies: cada dispositivo tiene su propia sesion cifrada.
 */
class SessionViewModel(
    storage: SecureStorage,
    /**
     * Tokens de propietario por router, protegidos o no por el bloqueo del
     * movil. La app pasa la boveda de la plataforma; por defecto no hay.
     */
    private val ownerAccess: OwnerAccess = OwnerAccess(storage),
    private val sessionManager: SessionManager = SessionManager(storage, ownerAccess),
    private val endpointProbe: EndpointProbe = DefaultEndpointProbe(storage),
    private val fingerprints: CertificateFingerprintStore = CertificateFingerprintStore(storage),
    private val siteStore: SiteStore = SiteStore(storage),
    private val apiFactory: NetGripApiFactory = NetGripApiFactory { baseUrl, certificatePin ->
        NetGripApi(platformEngine(certificatePin), baseUrl)
    },
    /**
     * Sonda de identidad antes de mandar la sesion por HTTP. Por defecto no
     * comprueba nada (pruebas, plataformas sin UDP); la app pasa la de la
     * plataforma.
     */
    private val identityProbe: RouterIdentityProbe = RouterIdentityProbe.Unsupported,
    /**
     * Comprueba el permiso de red local y lo pide si falta. Devuelve si se
     * puede conectar. Fuera de Android 17 (y en tests e iOS) es siempre true.
     */
    private val ensureLocalNetwork: suspend () -> Boolean = { true },
) : ViewModel() {

    init {
        // Tras desbloquear, el owner del maestro se puede usar sin otro aviso:
        // es el momento de conseguir los owner de la flota que faltan.
        ownerAccess.onUnlocked = { viewModelScope.launch { upgradeFleetOwners() } }
        ownerAccess.upgrader = { deviceId -> upgradeFleetOwners(only = setOf(deviceId), force = true) }
    }

    /**
     * La puerta del permiso la aporta la pantalla y cambia si la Activity se
     * recrea; este ViewModel sobrevive a la recreacion y no debe quedarse con
     * la antigua.
     */
    private var localNetworkGate: suspend () -> Boolean = ensureLocalNetwork

    /** Respuesta al permiso dentro de la accion en curso: se pide una vez. */
    private var localNetworkAnswer: Boolean? = null

    /** Que repetir cuando el usuario pulsa Reintentar tras denegar el permiso. */
    private var localNetworkRetry: (() -> Unit)? = null

    /** Enlaza la peticion del permiso de la plataforma; null vuelve a la de serie. */
    fun bindLocalNetworkGate(gate: (suspend () -> Boolean)?) {
        localNetworkGate = gate ?: ensureLocalNetwork
    }

    /** Cada accion del usuario (o el arranque) puede pedir el permiso una vez. */
    private fun beginLocalNetworkAction() {
        localNetworkAnswer = null
    }

    /** False si [url] es de la red local y el permiso no se ha concedido. */
    private suspend fun localNetworkAllowed(url: String): Boolean {
        if (!LocalNetworkRules.needsPermission(url)) return true
        localNetworkAnswer?.let { return it }
        val granted = localNetworkGate()
        localNetworkAnswer = granted
        return granted
    }

    private fun denyLocalNetwork(retry: (() -> Unit)?) {
        localNetworkRetry = retry
        uiState = UiState.LocalNetworkDenied
    }

    /** Reintentar desde el aviso: vuelve a pedir el permiso y repite la accion. */
    fun retryLocalNetwork() {
        if (uiState != UiState.LocalNetworkDenied) return
        val retry = localNetworkRetry
        localNetworkRetry = null
        uiState = if (loggedIn) UiState.Ready else UiState.Idle
        beginLocalNetworkAction()
        if (retry != null) {
            retry()
        } else {
            viewModelScope.launch { localNetworkGate() }
        }
    }

    /** Cierra el aviso del permiso sin reintentar. */
    fun dismissLocalNetwork() {
        if (uiState != UiState.LocalNetworkDenied) return
        localNetworkRetry = null
        linkPairing = false
        uiState = if (loggedIn) UiState.Ready else UiState.Idle
    }

    var uiState: UiState by mutableStateOf(UiState.Idle)
        private set

    var api: NetGripApi? by mutableStateOf(null)
        private set

    /** URL base de la sesion activa, para mostrarla en Ajustes. */
    var baseUrl: String? by mutableStateOf(null)
        private set

    /** Redes y dispositivos guardados. */
    var sites: SavedSites by mutableStateOf(SavedSites())
        private set

    /** True cuando la lista guardada ya se ha leido (o no habia nada). */
    var sitesLoaded by mutableStateOf(false)
        private set

    /** Aviso para las hojas de red y dispositivo. */
    var siteMessage: String? by mutableStateOf(null)
        private set

    /**
     * Por que un dispositivo de la flota va a pedir contrasena, indexado por
     * id de dispositivo. El gateway lo cuenta nodo a nodo en el emparejamiento
     * y antes se tiraba: el usuario solo veia que ese router, y solo ese, le
     * pedia la contrasena.
     */
    var pairIssues: Map<String, FleetPairRules.Issue> by mutableStateOf(emptyMap())
        private set

    /**
     * Cuando fallo el emparejamiento de cada nodo de la flota, en segundos.
     * Sin esto la app repite el mismo POST /api/fleet/pair cada minuto, y cada
     * intento le cuesta al gateway un login de 10 s contra un router que no va
     * a contestar.
     */
    private var pairFailedAt: Map<String, Long> = emptyMap()

    /** El motivo del ultimo fallo de cada nodo, indexado por id de flota. */
    private var pairFailureKind: Map<String, FleetPairRules.Issue> = emptyMap()

    /**
     * URL que la pantalla de acceso debe rellenar cuando no hay sesion. Se usa
     * al arrancar con un dispositivo guardado sin cookie valida.
     */
    var pendingLoginUrl: String? by mutableStateOf(null)
        private set

    private var pendingLogin: PendingLogin? = null

    /** Enlace de emparejamiento esperando confirmacion de certificado. */
    private var pendingPair: PendingPair? = null

    /** Dispositivo cuya sesion no se pudo restaurar porque cambio su certificado. */
    private var pendingRestore: SavedDevice? = null

    /** Evita dos importaciones de flota a la vez (resumen y temporizador). */
    private var syncingFleet = false

    /** Hay sesion con el router: cookie de propietario o token de dispositivo. */
    val loggedIn: Boolean get() = api?.let { it.sessionCookie != null || it.bearerToken != null } == true

    val currentNetwork: SavedNetwork? get() = sites.currentNetwork

    val currentDevice: SavedDevice? get() = sites.currentDevice

    /** Todas las redes guardadas, para elegir dónde colocar un router adoptado. */
    val networks: List<SavedNetwork> get() = sites.networks

    val currentNetworkId: String? get() = sites.currentNetworkId

    /**
     * Al arrancar: carga las redes guardadas (migrando la sesion unica de
     * versiones anteriores) y restaura la del dispositivo actual.
     */
    fun autoRestore() {
        if (uiState == UiState.Loading || loggedIn) return
        viewModelScope.launch {
            sites = siteStore.load(sessionManager.lastUrl())
            sitesLoaded = true
            val device = sites.currentDevice
            if (device == null) {
                uiState = UiState.Idle
                return@launch
            }
            sessionManager.moveCookie(SessionManager.DEFAULT_PROFILE, device.id)
            beginLocalNetworkAction()
            restore(device)
        }
    }

    private suspend fun restore(device: SavedDevice) {
        uiState = UiState.Loading
        // Local primero. Si no responde se prueba la direccion externa con el
        // mismo token: el router lo valida igual venga por donde venga. Una
        // externa en HTTP publico ni se prueba (ver SiteRules.candidateUrls).
        var attempted = device.url
        var blocked: Gate.Blocked? = null
        var reached = false
        var deniedLocal = false
        for (url in SiteRules.candidateUrls(device)) {
            // Sin permiso la direccion local ni se intenta (tampoco la sonda
            // UDP de identidad, que es trafico de la LAN); la externa si.
            if (!localNetworkAllowed(url)) {
                deniedLocal = true
                continue
            }
            attempted = url
            when (val gate = identityGate(device, url, allowUnverified = false, knownReachable = false)) {
                Gate.Go -> Unit
                Gate.Unreachable -> continue
                is Gate.Blocked -> {
                    // Se sigue con la siguiente: una externa en HTTPS no
                    // necesita esta comprobacion.
                    if (blocked == null || gate is Gate.Blocked.Mismatch) blocked = gate
                    continue
                }
            }
            val client = try {
                apiFactory.create(url, pinFor(url))
            } catch (error: SelfSignedCertificatesUnsupportedException) {
                uiState = UiState.Error(error.message ?: tr("Certificado no soportado"))
                return
            }
            when (val result = sessionManager.restoreWithResult(client, device.id, askUnlock = true)) {
                is ApiResult.Ok -> {
                    api = client
                    baseUrl = url
                    uiState = UiState.Ready
                    pendingLoginUrl = null
                    refreshAccess()
                    markSeen(device)
                    refreshDeviceInfo(client, device)
                    // Al abrir la app en casa es cuando el tunel puede heredar
                    // la huella de la LAN, antes de que haga falta (#142).
                    hydrateExternal(client, device.id)
                    // Un nodo anadido en el panel mientras la app estaba
                    // cerrada entra aqui, con su token.
                    networkOfDevice(device.id)?.let { importFleetInto(client, it, announce = false, retryFailed = true, sourceId = device.id) }
                    return
                }
                is ApiResult.CertificateChanged -> {
                    // No se manda nada: se ensenan las dos huellas y, si el
                    // usuario confia en la nueva, se vuelve a restaurar.
                    api = null
                    baseUrl = null
                    pendingLoginUrl = device.url
                    pendingRestore = device
                    uiState = result.changeConfirmation()
                    return
                }
                is ApiResult.CertificateUnsupported -> {
                    uiState = UiState.Error(result.message)
                    return
                }
                ApiResult.Unreachable -> continue
                else -> {
                    // Ha contestado un router (401, sin sesion...): toca entrar
                    // con contrasena y no hay nada mas que explicar.
                    blocked = null
                    reached = true
                    break
                }
            }
        }
        // Ni la local ni la externa: queda el puente del maestro de la flota
        // (#144). Despues de las dos, para que con una VPN se entre directo.
        if (!reached && restoreViaRelay(device)) return
        // Una identidad distinta es un aviso de seguridad y manda sobre el
        // del permiso.
        if (deniedLocal && !reached && blocked !is Gate.Blocked.Mismatch) {
            api = null
            baseUrl = null
            pendingLoginUrl = device.url
            denyLocalNetwork {
                val again = sites.device(device.id) ?: device
                viewModelScope.launch { restore(again) }
            }
            return
        }
        // Ninguna direccion contesta pero la sesion sigue guardada (fuera de
        // casa, router reiniciando): sin conexion, no al login. Tocar el
        // router en la lista lo vuelve a intentar (#170).
        if (!reached && blocked == null && hasStoredSession(device.id)) {
            api = null
            baseUrl = null
            pendingLoginUrl = null
            uiState = UiState.Idle
            siteMessage = offlineMessage()
            reportBlocked(device, null, reached = false)
            return
        }
        // Sin cookie, 401 o ninguna direccion alcanzable: al login del router,
        // con la ultima direccion probada (la externa si la local no responde).
        api = null
        baseUrl = null
        pendingLoginUrl = attempted
        uiState = UiState.Idle
        reportBlocked(device, blocked, reached)
    }

    /** True si hay token o cookie guardados para ese dispositivo. */
    private suspend fun hasStoredSession(deviceId: String): Boolean =
        sessionManager.deviceToken(deviceId) != null || sessionManager.cookie(deviceId) != null

    private fun offlineMessage() =
        tr("Router inalcanzable. Comprueba que el móvil está en la red del router o en su tailnet.")

    /**
     * Entra en un router a traves del maestro de su flota (#144). Solo con
     * tokens, el del nodo y el del maestro: por el puente no viajan cookies
     * ni contrasenas. El TLS es el del maestro (su huella, heredada por el
     * tunel en #142) y el maestro comprueba la del nodo si la app la tiene.
     * True si ha quedado conectado.
     */
    private suspend fun restoreViaRelay(device: SavedDevice): Boolean {
        val network = sites.networks.firstOrNull { net -> net.devices.any { it.id == device.id } } ?: return false
        val url = RelayRules.relayUrl(network, device) ?: return false
        val managerToken = sessionManager.deviceToken(network.fleetManagerId) ?: return false
        if (sessionManager.deviceToken(device.id) == null) return false
        val client = try {
            apiFactory.create(url, pinFor(url))
        } catch (_: SelfSignedCertificatesUnsupportedException) {
            return false
        }
        client.useRelay(RelayRoute(managerToken, fingerprints.readForUrl(device.url)?.sha256))
        if (sessionManager.restoreWithResult(client, device.id) !is ApiResult.Ok) {
            if (client.relayProblem == "node_outdated") {
                val manager = network.devices.firstOrNull { it.id == network.fleetManagerId }
                trustNotice = tr(
                    "Actualiza «{0}» para entrar desde fuera a través de «{1}».",
                    device.label,
                    manager?.label.orEmpty(),
                )
            }
            return false
        }
        api = client
        baseUrl = url
        uiState = UiState.Ready
        pendingLoginUrl = null
        refreshAccess()
        markSeen(device)
        refreshDeviceInfo(client, device)
        return true
    }

    /** Resultado de comprobar si se puede mandar la sesion a una direccion. */
    private sealed interface Gate {
        data object Go : Gate
        data object Unreachable : Gate
        sealed interface Blocked : Gate {
            val host: String
            data class Mismatch(override val host: String, val expected: String, val observed: String) : Blocked
            data class Unverified(override val host: String) : Blocked
        }
    }

    /**
     * Antes de mandar el token o la cookie por HTTP en claro, comprueba que
     * el equipo que contesta en esa direccion es el router guardado (#95).
     * Con HTTPS no hace falta: la huella del certificado ya lo fija.
     *
     * [knownReachable] = ya se sabe que alguien contesta en [url] (la sonda
     * HTTP sin credenciales de [switchToDevice]). Si no se sabe y la sonda de
     * identidad no contesta, se mira sin credenciales si hay alguien: fuera
     * de casa la local no responde y eso no merece un aviso.
     */
    private suspend fun identityGate(
        device: SavedDevice,
        url: String,
        allowUnverified: Boolean,
        knownReachable: Boolean,
    ): Gate {
        if (!IdentityRules.needsCheck(url)) return Gate.Go
        val host = SiteRules.hostOf(url)
        val answer = identityProbe.identify(host)
        val expected = IdentityRules.expectedName(device)
        return when (val verdict = IdentityRules.verdict(url, expected, answer)) {
            IdentityRules.Verdict.NotNeeded,
            IdentityRules.Verdict.Match,
            IdentityRules.Verdict.Unsupported,
            -> Gate.Go
            is IdentityRules.Verdict.Mismatch -> Gate.Blocked.Mismatch(host, verdict.expected, verdict.observed)
            IdentityRules.Verdict.Unverifiable -> when {
                allowUnverified || device.allowUnverifiedHttp -> Gate.Go
                !knownReachable && answer is IdentityAnswer.NoAnswer &&
                    endpointProbe.probe(url) is EndpointProbeResult.Unreachable -> Gate.Unreachable
                else -> Gate.Blocked.Unverified(host)
            }
        }
    }

    /**
     * Cuenta por que no se ha mandado la sesion. Una identidad distinta y una
     * externa en HTTP publico se explican; un equipo sin identificar pide
     * permiso para mandarla igualmente.
     */
    private fun reportBlocked(device: SavedDevice, blocked: Gate.Blocked?, reached: Boolean) {
        when (blocked) {
            is Gate.Blocked.Mismatch -> trustNotice = mismatchMessage(blocked)
            is Gate.Blocked.Unverified ->
                httpTrustPrompt = HttpTrustPrompt(device.id, blocked.host, device.label)
            null -> if (!reached) {
                SiteRules.cleartextExternalUrl(device)?.let { trustNotice = cleartextExternalMessage(it) }
            }
        }
    }

    private fun mismatchMessage(blocked: Gate.Blocked.Mismatch): String =
        tr(
            "El equipo que contesta en {0} no es tu router «{1}»: se presenta como «{2}». No se ha enviado la sesión guardada. Si has cambiado el nombre del router, entra otra vez con la contraseña.",
            blocked.host,
            blocked.expected,
            blocked.observed,
        )

    /**
     * Aviso de seguridad de un solo uso: por que no se ha mandado la sesion
     * guardada. Se ensena con cualquier pantalla delante.
     */
    var trustNotice: String? by mutableStateOf(null)
        private set

    fun dismissTrustNotice() {
        trustNotice = null
    }

    /** Router sin identificar al que se pide permiso para mandar la sesion por HTTP. */
    var httpTrustPrompt: HttpTrustPrompt? by mutableStateOf(null)
        private set

    /**
     * El usuario acepta mandar la sesion a ese router aunque no se haya podido
     * identificar. Con [always] no se vuelve a preguntar por el; una identidad
     * distinta sigue bloqueando.
     */
    fun acceptHttpTrust(always: Boolean) {
        val prompt = httpTrustPrompt ?: return
        httpTrustPrompt = null
        viewModelScope.launch {
            if (always) {
                val owner = sites.networks.firstOrNull { net -> net.devices.any { it.id == prompt.deviceId } }
                val device = owner?.devices?.firstOrNull { it.id == prompt.deviceId }
                if (owner != null && device != null) {
                    sites = sites.withDevice(owner.id, device.copy(allowUnverifiedHttp = true))
                    persist()
                }
            }
            val result = switchToDevice(prompt.deviceId, allowUnverified = true)
            // Sin permiso de red local su aviso propio ya esta en pantalla.
            if (result !is ConnectResult.Ok && result !is ConnectResult.LocalNetworkDenied) {
                api = null
                baseUrl = null
                pendingLoginUrl = if (result is ConnectResult.Offline) null else sites.device(prompt.deviceId)?.url
                uiState = if (result is ConnectResult.Failure) UiState.Error(result.message) else UiState.Idle
            }
        }
    }

    /** No se manda nada: queda la pantalla de acceso para entrar con contrasena. */
    fun declineHttpTrust() {
        httpTrustPrompt = null
    }

    fun login(baseUrl: String, username: String, password: String) {
        if (uiState == UiState.Loading) return
        val cleanUrl = baseUrl.trim().trimEnd('/')
        pendingLogin = null
        pendingPair = null
        linkPairing = false
        loginNotice = null
        uiState = UiState.Loading
        viewModelScope.launch {
            beginLocalNetworkAction()
            if (!localNetworkAllowed(cleanUrl)) {
                denyLocalNetwork { login(baseUrl, username, password) }
                return@launch
            }
            when (val result = endpointProbe.probe(cleanUrl)) {
                is EndpointProbeResult.Resolved -> performLogin(
                    request = PendingLogin(result.baseUrl, username, password),
                    certificatePin = result.certificatePin,
                )
                is EndpointProbeResult.CertificateConfirmationRequired -> {
                    pendingLogin = PendingLogin(result.baseUrl, username, password)
                    uiState = UiState.CertificateConfirmation(result.host, result.fingerprint)
                }
                is EndpointProbeResult.CertificateChanged -> {
                    pendingLogin = PendingLogin(result.baseUrl ?: cleanUrl, username, password)
                    uiState = result.changeConfirmation()
                }
                is EndpointProbeResult.Unsupported -> uiState = UiState.Error(result.message)
                EndpointProbeResult.Unreachable -> uiState = UiState.RouterUnreachable
                EndpointProbeResult.InvalidUrl -> uiState = UiState.Error(tr("URL del router no válida"))
            }
        }
    }

    /** True cuando el router asigno un rol de solo lectura a esta sesion. */
    val readOnly: Boolean get() = api?.readOnly == true

    /** Rol que el router resolvio: "owner", "viewer" o null sin sesion. */
    val authRole: String? get() = api?.role

    /**
     * Enlace `netgrip://pair?...` escaneado o pegado en la hoja de
     * emparejamiento. El enlace trae una URL y un token con su rol; no hay
     * contrasena que pedir ni que guardar. Como el que llega de otra app, no
     * empareja solo: un QR pegado en la pared o un enlace copiado de un chat
     * son igual de ajenos, asi que antes se ensena la direccion (y el aviso
     * de HTTP publico) en [pairPrompt]. Un enlace mal formado se cuenta en la
     * propia hoja.
     */
    fun pair(rawLink: String, intoNewNetwork: Boolean = false) {
        if (uiState == UiState.Loading) return
        val target = PairLinks.parse(rawLink)
        if (target == null) {
            uiState = UiState.Error(INVALID_PAIR_LINK)
            return
        }
        pairIntoNewNetwork = intoNewNetwork
        linkPairing = false
        if (uiState is UiState.Error) uiState = UiState.Idle
        promptFromIntent = false
        pairPrompt = target
    }

    /** El [pairPrompt] vino de otra app: sus errores van a su propio dialogo. */
    private var promptFromIntent = false

    /**
     * El enlace se abrio desde "Nueva red": el router va a una red nueva con
     * el nombre del enlace, no a la actual. La red solo se crea si el
     * emparejamiento sale bien, para no dejar redes vacias por un enlace
     * caducado o un router inalcanzable (#137).
     */
    private var pairIntoNewNetwork = false

    /** Emparejamientos completados: la hoja que los lanzo se cierra al subir. */
    var pairCount by mutableStateOf(0)
        private set

    /**
     * Enlace `netgrip://pair` recibido por intent y pendiente de que el
     * usuario lo acepte. Cualquier web o app puede abrir ese esquema, asi que
     * un enlace externo nunca empareja solo: si lo hiciera, una pagina podria
     * colar un "router" suyo en la red actual (y sus nodos de flota), cambiar
     * la sesion a el y esperar a que el usuario escriba ahi una contrasena.
     */
    var pairPrompt: PairTarget? by mutableStateOf(null)
        private set

    /**
     * True mientras dura un emparejamiento que empezo con un enlace externo.
     * Sus errores se muestran en un dialogo propio, porque pueden llegar con
     * cualquier pantalla delante, no solo con la de acceso.
     */
    var linkPairing by mutableStateOf(false)
        private set

    /** Un enlace llegado por intent: se enseña para confirmar, no se usa todavía. */
    fun offerPairLink(rawLink: String) {
        val target = PairLinks.parse(rawLink)
        if (target == null) {
            if (uiState != UiState.Loading) {
                linkPairing = true
                uiState = UiState.Error(INVALID_PAIR_LINK)
            }
            return
        }
        promptFromIntent = true
        pairIntoNewNetwork = false
        pairPrompt = target
    }

    /** El usuario acepta el enlace que se le enseñó en [pairPrompt]. */
    fun acceptPairPrompt() {
        if (uiState == UiState.Loading) return
        val target = pairPrompt ?: return
        pairPrompt = null
        linkPairing = promptFromIntent
        startPair(target)
    }

    fun declinePairPrompt() {
        pairPrompt = null
    }

    /** Cierra el aviso de error de un emparejamiento por enlace. */
    fun dismissLinkPairing() {
        linkPairing = false
        if (uiState != UiState.Loading && uiState !is UiState.CertificateConfirmation) {
            uiState = if (loggedIn) UiState.Ready else UiState.Idle
        }
    }

    private fun startPair(target: PairTarget) {
        pendingLogin = null
        pendingPair = null
        loginNotice = null
        uiState = UiState.Loading
        viewModelScope.launch {
            ensureSites()
            beginLocalNetworkAction()
            if (!localNetworkAllowed(target.url)) {
                denyLocalNetwork { startPair(target) }
                return@launch
            }
            when (val probe = endpointProbe.probe(target.url)) {
                is EndpointProbeResult.Resolved -> performPair(target, probe.certificatePin)
                is EndpointProbeResult.CertificateConfirmationRequired -> when {
                    target.fingerprint.isEmpty() -> {
                        pendingPair = PendingPair(target)
                        uiState = UiState.CertificateConfirmation(probe.host, probe.fingerprint)
                    }
                    fingerprintsMatch(target.fingerprint, probe.fingerprint) -> pairWithLinkFingerprint(target, probe.host)
                    else -> uiState = UiState.Error(CERTIFICATE_NOT_IN_LINK)
                }
                // Un enlace no sustituye solo una huella ya guardada: aunque
                // la suya coincida, el cambio lo acepta el usuario.
                is EndpointProbeResult.CertificateChanged ->
                    if (target.fingerprint.isNotEmpty() && !fingerprintsMatch(target.fingerprint, probe.actualFingerprint)) {
                        uiState = UiState.Error(CERTIFICATE_NOT_IN_LINK)
                    } else {
                        pendingPair = PendingPair(target)
                        uiState = probe.changeConfirmation()
                    }
                is EndpointProbeResult.Unsupported -> uiState = UiState.Error(probe.message)
                EndpointProbeResult.Unreachable -> uiState = UiState.RouterUnreachable
                EndpointProbeResult.InvalidUrl -> uiState = UiState.Error(tr("El enlace no trae una URL válida"))
            }
        }
    }

    /** El router presenta el certificado que anuncia el enlace: no hay nada que preguntar. */
    private suspend fun pairWithLinkFingerprint(target: PairTarget, host: String) {
        val pin = try {
            fingerprints.save(host, target.fingerprint)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            uiState = UiState.Error(tr("No se pudo guardar la huella del certificado."))
            return
        }
        performPair(target, pin)
    }

    private suspend fun performPair(target: PairTarget, certificatePin: CertificatePin?) {
        pendingPair = null
        val client = try {
            apiFactory.create(target.url, certificatePin)
        } catch (error: SelfSignedCertificatesUnsupportedException) {
            uiState = UiState.Error(error.message ?: tr("Certificado no soportado"))
            return
        }
        client.useToken(target.token)
        uiState = when (val result = client.whoami()) {
            is ApiResult.Ok -> {
                client.role = result.value.role
                linkPairing = false
                api = client
                baseUrl = target.url
                val device = SavedDevice(
                    id = SiteRules.deviceId(target.url),
                    url = SiteRules.normalizeUrl(target.url),
                    name = target.name,
                    externalUrl = SiteRules.normalizeUrl(target.externalUrl),
                    lastSeenAt = nowEpochSeconds(),
                    tokenRole = result.value.role,
                )
                sessionManager.onPairOk(client, target.url, target.token, device.id)
                // Un token owner de enlace pasa al almacen protegido y las
                // lecturas van con un viewer nuevo.
                sessionManager.settleTokens(client, device.id)
                refreshAccess()
                pendingLoginUrl = null
                forceLogin = false
                val newNetworkName = if (pairIntoNewNetwork) target.name else null
                pairIntoNewNetwork = false
                upsertDevice(device, newNetworkName = newNetworkName)
                refreshDeviceInfo(client, device, explicit = true)
                hydrateExternal(client, device.id)
                networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true, sourceId = device.id) }
                pairCount += 1
                UiState.Ready
            }
            ApiResult.Unauthorized -> UiState.Error(tr("El router no acepta ese token: puede haber sido revocado"))
            is ApiResult.RateLimited -> UiState.RateLimited(result.retryAfterSeconds)
            ApiResult.Unreachable -> UiState.RouterUnreachable
            is ApiResult.HttpError -> UiState.Error(ServerErrorText.describe(result, tr("Error HTTP {0}", result.code)))
            is ApiResult.CertificateChanged -> {
                pendingPair = PendingPair(target)
                result.changeConfirmation()
            }
            is ApiResult.CertificateUnsupported -> UiState.Error(result.message)
            is ApiResult.Unknown -> UiState.Error(result.message ?: tr("Error desconocido"))
            ApiResult.Cancelled -> UiState.Idle
        }
    }

    fun confirmCertificate() {
        val confirmation = uiState as? UiState.CertificateConfirmation ?: return
        pendingRestore?.let { device ->
            pendingRestore = null
            uiState = UiState.Loading
            viewModelScope.launch {
                try {
                    fingerprints.save(confirmation.host, confirmation.fingerprint)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    uiState = UiState.Error(tr("No se pudo guardar la huella del certificado."))
                    return@launch
                }
                restore(sites.device(device.id) ?: device)
            }
            return
        }
        pendingPair?.let { pair ->
            uiState = UiState.Loading
            viewModelScope.launch {
                val pin = try {
                    fingerprints.save(confirmation.host, confirmation.fingerprint)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    uiState = UiState.Error(tr("No se pudo guardar la huella del certificado."))
                    return@launch
                }
                performPair(pair.target, pin)
            }
            return
        }
        val request = pendingLogin ?: return
        pendingLogin = null
        uiState = UiState.Loading
        viewModelScope.launch {
            val pin = try {
                fingerprints.save(confirmation.host, confirmation.fingerprint)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                uiState = UiState.Error(tr("No se pudo guardar la huella del certificado. No se han enviado credenciales."))
                return@launch
            }
            performLogin(request, pin)
        }
    }

    fun cancelCertificateConfirmation() {
        if (uiState is UiState.CertificateConfirmation) {
            pendingLogin = null
            pendingPair = null
            pendingRestore = null
            linkPairing = false
            uiState = UiState.Idle
        }
    }

    private suspend fun performLogin(request: PendingLogin, certificatePin: CertificatePin?) {
        pendingLogin = null
        val client = try {
            apiFactory.create(request.baseUrl, certificatePin)
        } catch (error: SelfSignedCertificatesUnsupportedException) {
            uiState = UiState.Error(error.message ?: tr("Certificado no soportado"))
            return
        }
        uiState = when (val result = client.login(request.username, request.password)) {
            is ApiResult.Ok -> {
                client.role = SessionManager.ROLE_OWNER
                api = client
                baseUrl = request.baseUrl
                sessionManager.onLoginOk(client, request.baseUrl, SiteRules.deviceId(request.baseUrl))
                pendingLoginUrl = null
                forceLogin = false
                val device = SavedDevice(
                    id = SiteRules.deviceId(request.baseUrl),
                    url = SiteRules.normalizeUrl(request.baseUrl),
                    lastSeenAt = nowEpochSeconds(),
                )
                upsertDevice(device)
                refreshDeviceInfo(client, device, explicit = true)
                hydrateExternal(client, device.id)
                networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true, sourceId = device.id) }
                mintTokens(client, device.id)
                UiState.Ready
            }
            ApiResult.Unauthorized -> UiState.Error(tr("Usuario o contraseña incorrectos"))
            is ApiResult.RateLimited -> UiState.RateLimited(result.retryAfterSeconds)
            ApiResult.Unreachable -> UiState.RouterUnreachable
            is ApiResult.HttpError -> UiState.Error(ServerErrorText.describe(result, tr("Error HTTP {0}", result.code)))
            is ApiResult.CertificateChanged -> {
                pendingLogin = request
                result.changeConfirmation()
            }
            is ApiResult.CertificateUnsupported -> UiState.Error(result.message)
            is ApiResult.Unknown -> UiState.Error(result.message ?: tr("Error desconocido"))
            ApiResult.Cancelled -> UiState.Idle
        }
    }

    /**
     * Conecta con un dispositivo desde la hoja de dispositivos, sin salir de la
     * app. Si el certificado necesita confirmacion devuelve [ConnectResult.Certificate]
     * para que el dialogo la pida y vuelva a llamar con la huella.
     */
    suspend fun connectDevice(
        url: String,
        username: String,
        password: String,
        trustHost: String? = null,
        trustFingerprint: String? = null,
        networkId: String? = null,
    ): ConnectResult {
        ensureSites()
        val cleanUrl = SiteRules.normalizeUrl(url)
        if (cleanUrl.isBlank()) return ConnectResult.Failure(tr("Escribe la dirección del router"))
        // Desde un dialogo con su propio error: el aviso va en linea y
        // Reintentar es volver a pulsar Conectar.
        beginLocalNetworkAction()
        if (!localNetworkAllowed(cleanUrl)) return ConnectResult.Failure(localNetworkDeniedMessage)
        if (trustHost != null && trustFingerprint != null) {
            runCatching { fingerprints.save(trustHost, trustFingerprint) }
                .onFailure { return ConnectResult.Failure(tr("No se pudo guardar la huella del certificado")) }
        }
        val resolved = when (val probe = endpointProbe.probe(cleanUrl)) {
            is EndpointProbeResult.Resolved -> probe
            is EndpointProbeResult.CertificateConfirmationRequired ->
                return ConnectResult.Certificate(probe.host, probe.fingerprint)
            is EndpointProbeResult.CertificateChanged ->
                return ConnectResult.Certificate(probe.host, probe.actualFingerprint, probe.expectedFingerprint)
            is EndpointProbeResult.Unsupported -> return ConnectResult.Failure(probe.message)
            EndpointProbeResult.Unreachable -> return ConnectResult.Failure(tr("No se puede alcanzar el router"))
            EndpointProbeResult.InvalidUrl -> return ConnectResult.Failure(tr("URL del router no válida"))
        }
        val client = try {
            apiFactory.create(resolved.baseUrl, resolved.certificatePin)
        } catch (error: SelfSignedCertificatesUnsupportedException) {
            return ConnectResult.Failure(error.message ?: tr("Certificado no soportado"))
        }
        return when (val result = client.login(username.ifBlank { "root" }, password)) {
            is ApiResult.Ok -> {
                client.role = SessionManager.ROLE_OWNER
                val device = SavedDevice(
                    id = SiteRules.deviceId(resolved.baseUrl),
                    url = SiteRules.normalizeUrl(resolved.baseUrl),
                    lastSeenAt = nowEpochSeconds(),
                )
                // El principal de la red se apunta antes de guardar: leer la
                // flota del router nuevo no puede decidir quien lo es.
                val target = sites.networks.firstOrNull { net -> net.devices.any { it.id == device.id } }
                    ?: networkId?.let { sites.network(it) }
                    ?: sites.currentNetwork
                val managerId = target?.fleetManagerId.orEmpty()
                sessionManager.onLoginOk(client, resolved.baseUrl, device.id)
                api = client
                baseUrl = device.url
                pendingLoginUrl = null
                uiState = UiState.Ready
                // Quien llama suele ser el dialogo de la lista de routers, que
                // sale de pantalla en cuanto hay sesion y cancela su corrutina.
                // Lo que queda del login no puede cortarse a medias: sin los
                // tokens el router se queda con la cookie de 12 horas y vuelve
                // a pedir la contrasena.
                withContext(NonCancellable) {
                    upsertDevice(device, networkOverride = networkId)
                    refreshDeviceInfo(client, device, explicit = true)
                    hydrateExternal(client, device.id)
                    val joined = target?.let { joinManagerFleet(client, device.id, it.id, managerId, password) }
                        ?: FleetJoin.NotNeeded
                    when (joined) {
                        FleetJoin.NotNeeded ->
                            networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true, sourceId = device.id) }
                        FleetJoin.Joined -> Unit
                        is FleetJoin.Failed -> fleetJoinNotice = joined.message
                    }
                    mintTokens(client, device.id)
                }
                ConnectResult.Ok
            }
            ApiResult.Unauthorized -> ConnectResult.Failure(tr("Usuario o contraseña incorrectos"))
            is ApiResult.RateLimited -> ConnectResult.Failure(
                result.retryAfterSeconds?.let { tr("El router limita los intentos. Prueba en {0} s", it) }
                    ?: tr("El router limita los intentos"),
            )
            ApiResult.Unreachable -> ConnectResult.Failure(tr("No se puede alcanzar el router"))
            is ApiResult.HttpError -> ConnectResult.Failure(ServerErrorText.describe(result, tr("Error HTTP {0}", result.code)))
            is ApiResult.CertificateChanged ->
                ConnectResult.Certificate(result.host, result.actualFingerprint, result.expectedFingerprint)
            is ApiResult.CertificateUnsupported -> ConnectResult.Failure(result.message)
            is ApiResult.Unknown -> ConnectResult.Failure(result.message ?: tr("Error desconocido"))
            ApiResult.Cancelled -> ConnectResult.Failure(tr("Cancelado"))
        }
    }

    /**
     * Cambia al dispositivo indicado con su sesion guardada (token de
     * emparejamiento o cookie). Devuelve false si no hay sesion, para que la
     * UI pida credenciales.
     */
    suspend fun trySwitchDevice(deviceId: String): Boolean =
        switchToDevice(deviceId) is ConnectResult.Ok

    /**
     * Abre un dispositivo guardado. Con un certificado desconocido devuelve
     * [ConnectResult.Certificate] sin conectar nada: la pantalla pide la
     * huella y vuelve a llamar con [trustHost] y [trustFingerprint]. Tras
     * confirmarla, el token de flota entra sin pedir contrasena.
     */
    suspend fun switchToDevice(
        deviceId: String,
        trustHost: String? = null,
        trustFingerprint: String? = null,
        allowUnverified: Boolean = false,
    ): ConnectResult {
        ensureSites()
        val device = sites.device(deviceId) ?: return ConnectResult.Failure(tr("Ese dispositivo ya no está en la lista"))
        if (trustHost != null && trustFingerprint != null) {
            runCatching { fingerprints.save(trustHost, trustFingerprint) }
                .onFailure { return ConnectResult.Failure(tr("No se pudo guardar la huella del certificado")) }
        }
        var failure = tr("No se puede alcanzar el router")
        var blocked: Gate.Blocked? = null
        var reached = false
        // Algun router ha contestado a la sesion guardada (no solo a la sonda).
        var answered = false
        var deniedLocal = false
        beginLocalNetworkAction()
        for (url in SiteRules.candidateUrls(device)) {
            if (!localNetworkAllowed(url)) {
                deniedLocal = true
                continue
            }
            val resolved = when (val probe = endpointProbe.probe(url)) {
                is EndpointProbeResult.Resolved -> probe
                is EndpointProbeResult.CertificateConfirmationRequired ->
                    return ConnectResult.Certificate(probe.host, probe.fingerprint)
                is EndpointProbeResult.CertificateChanged ->
                    return ConnectResult.Certificate(probe.host, probe.actualFingerprint, probe.expectedFingerprint)
                is EndpointProbeResult.Unsupported -> return ConnectResult.Failure(probe.message)
                EndpointProbeResult.Unreachable -> continue
                EndpointProbeResult.InvalidUrl -> continue
            }
            when (val gate = identityGate(device, resolved.baseUrl, allowUnverified, knownReachable = true)) {
                Gate.Go -> Unit
                Gate.Unreachable -> continue
                is Gate.Blocked -> {
                    if (blocked == null || gate is Gate.Blocked.Mismatch) blocked = gate
                    continue
                }
            }
            reached = true
            val client = try {
                apiFactory.create(resolved.baseUrl, resolved.certificatePin)
            } catch (error: SelfSignedCertificatesUnsupportedException) {
                return ConnectResult.Failure(error.message ?: tr("Certificado no soportado"))
            }
            var result = sessionManager.restoreWithResult(client, device.id, askUnlock = true)
            // Sin sesion propia, un miembro de la flota la pide al maestro:
            // solo el principal se identifica con contrasena. El login queda
            // para cuando el maestro tampoco puede emitirla.
            if ((result == null || result == ApiResult.Unauthorized) && recoverFromManager(device)) {
                result = sessionManager.restoreWithResult(client, device.id)
            }
            if (result != ApiResult.Unreachable) answered = true
            when (result) {
                is ApiResult.Ok -> {
                    api = client
                    baseUrl = url
                    uiState = UiState.Ready
                    pendingLoginUrl = null
                    val owner = sites.networks.firstOrNull { network -> network.devices.any { it.id == device.id } }
                    sites = sites.copy(
                        currentNetworkId = owner?.id ?: sites.currentNetworkId,
                        currentDeviceId = device.id,
                    )
                    persist()
                    refreshAccess()
                    markSeen(device)
                    refreshDeviceInfo(client, device)
                    hydrateExternal(client, device.id)
                    markTokenRole(device.id, client.role)
                    return ConnectResult.Ok
                }
                null -> failure = tr("Ese router no tiene una sesión guardada")
                ApiResult.Unreachable -> continue
                ApiResult.Unauthorized -> failure = tr("La sesión guardada ya no vale")
                is ApiResult.RateLimited -> failure = tr("El router limita los intentos")
                is ApiResult.HttpError -> failure = ServerErrorText.describe(result, tr("Error HTTP {0}", result.code))
                is ApiResult.CertificateChanged ->
                    return ConnectResult.Certificate(result.host, result.actualFingerprint, result.expectedFingerprint)
                is ApiResult.CertificateUnsupported -> failure = result.message
                is ApiResult.Unknown -> failure = result.message ?: tr("Error desconocido")
                ApiResult.Cancelled -> failure = tr("Cancelado")
            }
        }
        if (deniedLocal && !reached && blocked !is Gate.Blocked.Mismatch) {
            denyLocalNetwork {
                viewModelScope.launch { switchToDevice(deviceId, allowUnverified = allowUnverified) }
            }
            return ConnectResult.LocalNetworkDenied
        }
        // Nadie ha contestado y la sesion sigue guardada: sin conexion, no a
        // pedir la contrasena (#170).
        if (!answered && blocked == null && SiteRules.cleartextExternalUrl(device) == null && hasStoredSession(device.id)) {
            val message = offlineMessage()
            siteMessage = message
            return ConnectResult.Offline(message)
        }
        if (reached) return ConnectResult.Failure(failure)
        reportBlocked(device, blocked, reached = false)
        return when (blocked) {
            is Gate.Blocked.Unverified -> ConnectResult.Unverified
            is Gate.Blocked.Mismatch -> ConnectResult.Failure(mismatchMessage(blocked))
            null -> ConnectResult.Failure(
                SiteRules.cleartextExternalUrl(device)?.let(::cleartextExternalMessage) ?: failure,
            )
        }
    }

    fun selectNetwork(networkId: String) {
        val network = sites.network(networkId) ?: return
        sites = sites.copy(
            currentNetworkId = network.id,
            currentDeviceId = network.devices.firstOrNull()?.id,
        )
        persist()
        val device = network.devices.firstOrNull()
        if (device == null) {
            clearSession()
            pendingLoginUrl = null
            return
        }
        viewModelScope.launch {
            when (switchToDevice(device.id)) {
                ConnectResult.Ok -> Unit
                ConnectResult.LocalNetworkDenied -> {
                    api = null
                    baseUrl = null
                    pendingLoginUrl = device.url
                }
                is ConnectResult.Offline -> clearSession()
                else -> {
                    clearSession()
                    pendingLoginUrl = device.url
                }
            }
        }
    }

    fun addNetwork(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) {
            siteMessage = tr("Escribe un nombre para la red")
            return
        }
        val network = SavedNetwork(
            id = SiteRules.networkId(clean, sites.networks),
            name = clean,
        )
        sites = sites.copy(networks = sites.networks + network, currentNetworkId = network.id)
        persist()
    }

    fun renameNetwork(networkId: String, name: String) {
        val network = sites.network(networkId) ?: return
        updateNetwork(networkId, name, network.note)
    }

    /** Nombre y nota de acceso de una red (FRP, Tailscale, LAN...). */
    fun updateNetwork(networkId: String, name: String, note: String) {
        val clean = name.trim()
        if (clean.isBlank()) {
            siteMessage = tr("Escribe un nombre para la red")
            return
        }
        val network = sites.network(networkId) ?: return
        sites = sites.withNetwork(network.copy(name = clean, note = note.trim().take(80)))
        persist()
    }

    /** Red que se esta olvidando (revocando sus permisos), null si ninguna. */
    var forgettingNetworkId: String? by mutableStateOf(null)
        private set

    /** Resultado de olvidar una red: [failed] routers siguen con el permiso. */
    data class ForgetNotice(val text: String, val failed: Int)

    /** Resultado de olvidar una red, para la lista de redes. */
    var forgetNotice: ForgetNotice? by mutableStateOf(null)
        private set

    fun clearForgetNotice() {
        forgetNotice = null
    }

    /**
     * Olvida una red entera en este movil, con todos sus routers a la vez: una
     * flota no se desmonta router a router. En cada router se revocan los
     * permisos de este movil (el bloqueo se pide una sola vez) y despues se
     * borran la red y sus credenciales locales. Un router que no contesta o un
     * bloqueo cancelado no impiden olvidar: se cuenta en el aviso. La flota de
     * los routers no cambia.
     */
    fun forgetNetwork(networkId: String) {
        if (forgettingNetworkId != null) return
        val network = sites.network(networkId) ?: return
        forgettingNetworkId = networkId
        forgetNotice = null
        viewModelScope.launch {
            try {
                val failed = revokeNetworkAccess(network)
                // Bajo el cerrojo de la subida a owner: una en curso no puede
                // guardar un token de esta red despues de borrarla.
                upgradeMutex.withLock {
                    network.devices.forEach { device ->
                        sessionManager.forgetSession(device.id)
                        ownerAccess.clearAwaitingOwner(device.id)
                    }
                    dropNetwork(networkId)
                }
                pairIssues = pairIssues - network.devices.map { it.id }.toSet()
                forgetNotice = ForgetNotice(failed = failed, text = when (failed) {
                    0 -> tr("{0} olvidada en este móvil.", network.name)
                    1 -> tr("{0} olvidada. 1 router no respondió: el permiso de este móvil sigue en él. Puedes revocarlo en el panel web, en Móviles emparejados.", network.name)
                    else -> tr("{0} olvidada. {1} routers no respondieron: el permiso de este móvil sigue en ellos. Puedes revocarlo en el panel web, en Móviles emparejados.", network.name, failed)
                })
            } finally {
                forgettingNetworkId = null
            }
        }
    }

    /**
     * Revoca en cada router de [network] los tokens de este movil y devuelve
     * cuantos se quedaron sin revocar. El maestro va el ultimo: los miembros
     * que solo leen consiguen a traves de el el permiso para borrar los suyos.
     * Si el usuario cancela el bloqueo, no se vuelve a pedir para el resto.
     */
    private suspend fun revokeNetworkAccess(network: SavedNetwork): Int {
        var failed = 0
        var cancelled = false
        for (device in network.devices.sortedBy { it.id == network.fleetManagerId }) {
            if (!hasLocalAccess(device)) continue
            if (cancelled) {
                failed++
                continue
            }
            val client = openSavedClient(device, interactive = true)
            if (client == null) {
                failed++
                continue
            }
            // El permiso de cambios se resuelve antes de listar: en un miembro
            // que solo lee, conseguirlo emite su token owner, que tambien hay
            // que revocar.
            when (client.writeCredentials?.ownerToken(interactive = true)) {
                WriteGrant.Cancelled -> {
                    cancelled = true
                    failed++
                    continue
                }
                is WriteGrant.Refused -> {
                    failed++
                    continue
                }
                else -> Unit
            }
            when (sessionManager.revokeAllDeviceTokens(client, device.id)) {
                SessionManager.Revoke.DONE, SessionManager.Revoke.NONE -> Unit
                SessionManager.Revoke.CANCELLED -> {
                    cancelled = true
                    failed++
                }
                SessionManager.Revoke.FAILED -> failed++
            }
        }
        return failed
    }

    /** True si este movil guarda alguna sesion de [device]. */
    private suspend fun hasLocalAccess(device: SavedDevice): Boolean =
        !sessionManager.deviceToken(device.id).isNullOrBlank() ||
            !sessionManager.cookie(device.id).isNullOrBlank() ||
            ownerAccess.has(device.id) ||
            sessionManager.hasMintedTokens(device.id)

    /**
     * Quita la red de la lista. Si era la actual se pasa a la primera que
     * quede; si no, el usuario sigue donde estaba.
     */
    private fun dropNetwork(networkId: String) {
        val wasCurrent = sites.currentNetworkId == networkId
        val remaining = sites.networks.filterNot { it.id == networkId }
        if (!wasCurrent) {
            sites = sites.copy(networks = remaining)
            persist()
            return
        }
        val next = remaining.firstOrNull()
        sites = sites.copy(
            networks = remaining,
            currentNetworkId = next?.id,
            currentDeviceId = next?.devices?.firstOrNull()?.id,
        )
        persist()
        if (sites.currentNetworkId == null) {
            clearSession()
            pendingLoginUrl = null
            return
        }
        val device = sites.currentDevice
        viewModelScope.launch {
            if (device == null) {
                clearSession()
                pendingLoginUrl = null
            } else if (!trySwitchDevice(device.id)) {
                clearSession()
                pendingLoginUrl = device.url
            }
        }
    }

    fun removeDevice(deviceId: String) {
        val network = sites.networks.firstOrNull { it.devices.any { d -> d.id == deviceId } } ?: return
        val wasCurrent = sites.currentDeviceId == deviceId
        val client = api.takeIf { wasCurrent }
        sites = sites.withoutDevice(network.id, deviceId)
        persist()
        // Olvidar incluye las credenciales: la cookie o el token cifrados no
        // se quedan huérfanos en el almacenamiento. Los tokens que emitio la
        // app se revocan antes en el router si se puede.
        viewModelScope.launch {
            revokeTokens(client, deviceId)
            sessionManager.forgetSession(deviceId)
        }
        if (!wasCurrent) return
        val next = sites.currentNetwork?.devices?.firstOrNull()
        if (next == null) {
            clearSession()
            pendingLoginUrl = null
            return
        }
        viewModelScope.launch {
            if (!trySwitchDevice(next.id)) {
                clearSession()
                pendingLoginUrl = next.url
            }
        }
    }

    /**
     * Importa como dispositivos los routers que el panel conoce en su fleet.
     * Nunca guarda contrasenas del fleet: solo nombre y direccion.
     */
    fun importFleet() {
        val client = api ?: run {
            siteMessage = tr("Conéctate a un router para importar su flota")
            return
        }
        viewModelScope.launch {
            val network = currentNetwork
            if (network == null) {
                siteMessage = tr("Crea una red antes de importar")
                return@launch
            }
            val added = importFleetInto(client, network.id, announce = false, retryFailed = true)
            if (added < 0) {
                siteMessage = tr("No se pudo leer la flota del router")
                return@launch
            }
            siteMessage = if (added == 0) {
                tr("No hay routers nuevos en la flota")
            } else {
                tr("Añadidos {0} routers de la flota", added)
            }
        }
    }

    /**
     * Nombres por los que el router dice que se llega a él desde fuera:
     * primero el endpoint de WireGuard, luego sus dominios DDNS. Si el router
     * es antiguo y no tiene el endpoint, se cae a la lista de DDNS a secas.
     */
    suspend fun externalCandidates(): List<ExternalCandidateDto> {
        val client = api ?: return emptyList()
        val external = client.externalAccess()
        if (external is ApiResult.Ok && external.value.candidates.isNotEmpty()) {
            return external.value.candidates
        }
        val ddns = client.ddns()
        if (ddns !is ApiResult.Ok) return emptyList()
        return ddns.value.entries
            .filter { it.enabled && it.domain.isNotBlank() }
            .map { ExternalCandidateDto(host = it.domain, url = "", source = "ddns") }
    }

    /**
     * Guarda la dirección externa de un dispositivo ya emparejado. Vacia la
     * borra: el dispositivo vuelve a ser solo local.
     */
    fun setDeviceExternalUrl(deviceId: String, raw: String) {
        val owner = sites.networks.firstOrNull { net -> net.devices.any { it.id == deviceId } }
        val device = owner?.devices?.firstOrNull { it.id == deviceId } ?: return
        val clean = SiteRules.normalizeExternalUrl(raw)
        if (clean == device.externalUrl) return
        sites = sites.withDevice(owner.id, device.copy(externalUrl = clean))
        persist()
    }

    /**
     * Se puede cambiar el nombre visible de [deviceId]: es el router abierto y
     * la sesion no es de solo lectura. Solo se escribe en el router de la
     * sesion; para otro hay que abrirlo antes.
     */
    fun canRenameDevice(deviceId: String): Boolean =
        loggedIn && api != null && !readOnly && currentDevice?.id == deviceId

    /**
     * Cambia el nombre visible del router abierto (gnacho/netgrip#1496). El
     * nombre se guarda en el router, con las credenciales de propietario (y el
     * bloqueo del movil si esta protegido). Vacio vuelve al hostname. La app
     * solo guarda lo que confirma el router: si no lo soporta, nada cambia.
     */
    suspend fun renameDevice(deviceId: String, name: String): RenameResult {
        val client = api ?: return RenameResult.Failed(tr("No hay sesión abierta con el router."))
        if (currentDevice?.id != deviceId) return RenameResult.Failed(tr("Abre el dispositivo para cambiarle el nombre."))
        DeviceNameRules.error(name)?.let { return RenameResult.Failed(it) }
        return when (val result = client.setDisplayName(name.trim())) {
            is ApiResult.Ok -> {
                val base = sites.device(deviceId) ?: return RenameResult.Ok
                val shown = result.value.displayName.trim()
                upsertDevice(
                    base.copy(
                        name = shown.ifBlank { base.identity.ifBlank { base.name } },
                        displayNameCustom = result.value.displayNameCustom,
                    ),
                )
                RenameResult.Ok
            }
            ApiResult.Cancelled -> RenameResult.Cancelled
            is ApiResult.HttpError ->
                if (result.code == 404) {
                    RenameResult.Unsupported
                } else {
                    RenameResult.Failed(ServerErrorText.describe(result))
                }
            ApiResult.Unauthorized -> RenameResult.Failed(tr("La sesión ha caducado. Vuelve a entrar."))
            ApiResult.Unreachable -> RenameResult.Failed(tr("No se puede conectar con el router."))
            is ApiResult.RateLimited -> RenameResult.Failed(tr("Demasiados intentos. Espera un momento."))
            is ApiResult.Unknown -> RenameResult.Failed(result.message ?: tr("Error desconocido"))
            is ApiResult.CertificateUnsupported -> RenameResult.Failed(result.message)
            is ApiResult.CertificateChanged -> RenameResult.Failed(tr("El certificado del router ha cambiado."))
        }
    }

    /** Guarda el permiso del token con el que se acaba de entrar. */
    private suspend fun markTokenRole(deviceId: String, role: String?) {
        val clean = role?.takeIf { it.isNotBlank() } ?: return
        val owner = sites.networks.firstOrNull { net -> net.devices.any { it.id == deviceId } } ?: return
        val device = owner.devices.firstOrNull { it.id == deviceId } ?: return
        if (device.tokenRole == clean) return
        sites = sites.withDevice(owner.id, device.copy(tokenRole = clean))
        persist()
    }

    /**
     * Lee la dirección externa del router: la rellena si falta (router
     * antiguo o enlace sin ella), cambia al túnel FRP una que el propio
     * router ofrecía antes, y fija en el host del túnel la huella de la LAN
     * para que la primera conexión desde fuera no pida aceptar el
     * certificado (#142).
     */
    private suspend fun hydrateExternal(client: NetGripApi, deviceId: String) {
        val device = sites.device(deviceId) ?: return
        val external = client.externalAccess()
        if (external !is ApiResult.Ok) return
        val access = external.value
        val save = ExternalRules.externalToSave(device.externalUrl, access)
        if (save != null) setDeviceExternalUrl(deviceId, save)
        val current = save ?: device.externalUrl
        ExternalRules.tunnelPin(current, access, pinFor(device.url))?.let { pinIfAbsent(it) }
    }

    /**
     * Añade a la red indicada los routers que el panel conoce en su flota y
     * que aún no están en ninguna red. Devuelve cuántos añadió, o -1 si la
     * lectura falló. Nunca guarda credenciales de la flota.
     *
     * Los tokens se piden al maestro de la flota: primero viewer con la
     * credencial de lectura (no pide el bloqueo del movil) y el owner llega
     * despues, en el siguiente desbloqueo ([upgradeFleetOwners]). [sourceId]
     * es el dispositivo al que pertenece [client].
     */
    private suspend fun importFleetInto(
        client: NetGripApi,
        networkId: String,
        announce: Boolean = true,
        retryFailed: Boolean = false,
        sourceId: String? = sites.currentDeviceId,
    ): Int {
        ensureSites()
        // Conectarse a mano o pulsar "importar" es una orden del usuario, y
        // puede venir justo despues de arreglar lo que fallaba: ahi se
        // reintenta todo sin esperar al backoff.
        if (retryFailed) {
            pairFailedAt = emptyMap()
            pairFailureKind = emptyMap()
            upgradeFailedAt = emptyMap()
            viewerPairUnsupported = emptySet()
        }
        val network = sites.network(networkId) ?: return 0
        val fleet = when (val result = client.fleet()) {
            is ApiResult.Ok -> result.value
            // Un 401 de /api/fleet puede venir del cliente de otro router o de
            // un panel que aun no deja leer la flota: se salta esta
            // sincronizacion sin tocar la sesion actual (#170).
            else -> return -1
        }
        val nodes = fleet.nodes
        var state = sites
        // Quien es el maestro. Si es otro router y no esta en la red, se
        // anade por su direccion: es el unico que puede emitir tokens.
        val managerInfo = FleetManagerRules.managerOf(fleet)
        // Un router suelto en modo router se presenta como maestro de una
        // flota vacia. En una red que ya tiene otro principal no es su flota:
        // leerla quitaria el principal y marcaria a todos como retirados.
        if (managerInfo == FleetManagerRules.Manager.Self && nodes.isEmpty() &&
            network.fleetManagerId.isNotBlank() && network.fleetManagerId != sourceId &&
            network.devices.any { it.id == network.fleetManagerId }
        ) {
            return 0
        }
        var managerAdded: SavedDevice? = null
        // El propio router se reconoce por su id de flota: hace falta para
        // elegirlo como maestro y para no confundirlo con un nodo nuevo.
        val selfId = fleet.self?.id?.trim().orEmpty()
        sourceId?.let { state.device(it) }?.let { source ->
            if (selfId.isNotBlank() && source.fleetNodeId != selfId) {
                state = state.withDevice(network.id, source.copy(fleetNodeId = selfId))
            }
        }
        val managerId: String? = when (managerInfo) {
            FleetManagerRules.Manager.Self -> sourceId
            is FleetManagerRules.Manager.Other -> {
                val url = managerInfo.address.takeIf { it.isNotBlank() }?.let(SiteRules::urlFromFleetAddress).orEmpty()
                val known = state.network(network.id)?.devices?.firstOrNull {
                    managerInfo.id.isNotBlank() && it.fleetNodeId == managerInfo.id
                } ?: state.deviceAtHost(network.id, SiteRules.hostOf(url))
                when {
                    known != null -> {
                        if (known.fleetNodeId.isBlank() && managerInfo.id.isNotBlank()) {
                            state = state.withDevice(network.id, known.copy(fleetNodeId = managerInfo.id))
                        }
                        known.id
                    }
                    url.isNotBlank() -> {
                        val added = SavedDevice(
                            id = SiteRules.deviceId(url),
                            url = url,
                            name = managerInfo.name,
                            fleetNodeId = managerInfo.id,
                            fromFleet = true,
                        )
                        state = state.withDevice(network.id, added)
                        managerAdded = added
                        added.id
                    }
                    else -> null
                }
            }
            FleetManagerRules.Manager.None -> ""
            FleetManagerRules.Manager.Unknown -> null
        }
        if (managerId != null) {
            state.network(network.id)?.takeIf { it.fleetManagerId != managerId }?.let {
                state = state.withNetwork(it.copy(fleetManagerId = managerId))
            }
        }
        // Los tokens se piden al maestro. Si es este router, o el panel no
        // dice quien es (anterior al maestro), al router que ha contestado.
        // Se abre solo si hace falta: la sincronizacion corre cada minuto.
        var managerClient: NetGripApi? = null
        var managerOpened = false
        suspend fun pairClient(): NetGripApi? {
            // Sin maestro nadie guarda las contrasenas de la flota.
            if (managerInfo == FleetManagerRules.Manager.None) return null
            if (managerInfo !is FleetManagerRules.Manager.Other || managerId == sourceId) return client
            if (managerId == null) return null
            if (!managerOpened) {
                managerOpened = true
                managerClient = state.device(managerId)?.let { openSavedClient(it, interactive = false) }
            }
            return managerClient
        }
        val pairKey = managerId?.takeIf { it.isNotBlank() } ?: sourceId.orEmpty()
        // Solo se piden tokens para nodos sin ninguna sesion guardada. Un nodo
        // recien anadido a la flota entra aqui la siguiente vez. Y de esos, no
        // se vuelve a pedir el que fallo hace poco: lo que falla aqui (una
        // contrasena que el maestro no guarda, un router apagado) no se
        // arregla en el minuto siguiente.
        val now = nowEpochSeconds()
        val missing = nodes.filterNot { nodeHasSession(it.address) || (managerId != null && nodeIsDevice(it, managerId, state)) }
        val askIds = FleetPairRules.idsToPair(missing.map { it.id }, pairFailedAt, now)
        var pairedRole = SessionManager.VIEWER
        var ownerDeferred = false
        var links: Map<String, dev.gnacho.netgrip.data.dto.FleetPairNodeDto> = emptyMap()
        val pairer = if (askIds.isNotEmpty()) pairClient() else null
        if (pairer != null) {
            var result: ApiResult<dev.gnacho.netgrip.data.dto.FleetPairResponse>? = null
            if (pairKey !in viewerPairUnsupported) {
                val viewer = pairer.fleetPairViewer(askIds, sessionManager.fleetTokenName() + VIEWER_TOKEN_SUFFIX, replace = true)
                // 403 a un viewer: panel anterior al maestro elegible. No se
                // repite cada minuto; se sigue como antes con el owner.
                if (viewer is ApiResult.HttpError && (viewer.code == 403 || viewer.code == 404)) {
                    viewerPairUnsupported = viewerPairUnsupported + pairKey
                } else {
                    result = viewer
                }
            }
            if (result == null) {
                pairedRole = SessionManager.ROLE_OWNER
                result = pairer.fleetPair(askIds, sessionManager.fleetTokenName(), replace = true)
            }
            when (result) {
                is ApiResult.Ok -> {
                    pairFailedAt = FleetPairRules.updateFailures(pairFailedAt, result.value.nodes, now)
                    pairFailureKind = pairFailureKind.toMutableMap().apply {
                        result.value.nodes.forEach { node ->
                            when {
                                FleetPairRules.paired(node) -> remove(node.id)
                                FleetPairRules.failed(node) -> put(node.id, FleetPairRules.issueOf(node)!!)
                            }
                        }
                    }
                    links = result.value.nodes.associateBy { it.id }
                }
                // El token owner esta bloqueado y la sincronizacion no lo
                // pide: no es un fallo del router, los nodos entran con su
                // direccion y el owner llega en el siguiente desbloqueo.
                ApiResult.Cancelled -> ownerDeferred = true
                // 403 si el movil entro como solo lectura, 404 si el panel es
                // viejo: se importan las direcciones y cada router pedira su
                // contrasena al abrirlo. Falla la peticion entera, asi que se
                // apuntan todos para no repetirla en el siguiente tic.
                else -> {
                    val kind = FleetPairRules.requestFailure(
                        status = (result as? ApiResult.HttpError)?.code,
                        reachable = result !is ApiResult.Unreachable,
                        homeOnly = (result as? ApiResult.HttpError)?.let(ServerErrorText::isHomeOnly) == true,
                    )
                    pairFailedAt = pairFailedAt + askIds.associateWith { now }
                    pairFailureKind = pairFailureKind + askIds.associateWith { FleetPairRules.Issue(kind) }
                }
            }
        }
        var added = 0
        val issues = mutableMapOf<String, FleetPairRules.Issue>()
        // La direccion de cada nodo se resuelve una sola vez: la usan tanto la
        // reconciliacion con lo ya guardado como el alta de lo que falta. Va
        // por posicion y no por id porque un panel viejo lista la flota sin
        // id, y ahi indexar por id juntaria todos los nodos en uno solo.
        val targets = nodes.map { node ->
            node.id.takeIf { it.isNotBlank() }
                ?.let { links[it] }
                ?.link?.takeIf { it.isNotBlank() }
                ?.let(PairLinks::parse)
        }
        val urls = nodes.mapIndexed { index, node ->
            targets[index]?.url
                ?.let(SiteRules::normalizeUrl)
                ?.takeIf { it.isNotBlank() }
                ?: SiteRules.urlFromFleetAddress(node.address)
        }
        // Solo los nodos que se identifican entran en la reconciliacion: sin
        // id no hay forma de seguir a un router que cambia de direccion.
        val urlByNode = nodes.indices
            .filter { nodes[it].id.isNotBlank() }
            .associate { nodes[it].id to urls[it] }
        // Un nodo que cambia de direccion mueve el router que ya existe en vez
        // de entrar como uno nuevo, y uno que sale de la flota deja aviso en
        // vez de quedarse mudo apuntando a una direccion muerta. El maestro
        // no sale en su propia lista: no cuenta como nodo que se fue.
        val reconcileDevices = (state.network(network.id)?.devices ?: emptyList())
            .filterNot { it.id == managerId || it.id == sourceId }
        FleetSyncRules.reconcile(
            devices = reconcileDevices.map {
                FleetSyncRules.Device(
                    id = it.id,
                    host = SiteRules.hostOf(it.url),
                    fleetNodeId = it.fleetNodeId,
                    fromFleet = it.fromFleet,
                    https = isHttps(it.url),
                )
            },
            nodes = nodes.mapIndexed { index, node ->
                FleetSyncRules.Node(node.id, SiteRules.hostOf(urls[index]), https = isHttps(urls[index]))
            },
        ).forEach { action ->
            val device = state.device(action.deviceId) ?: return@forEach
            when (action) {
                is FleetSyncRules.Action.Adopt ->
                    state = state.withDevice(network.id, device.copy(fleetNodeId = action.nodeId))
                is FleetSyncRules.Action.Move -> {
                    // El id del dispositivo no se toca: es la llave de su token
                    // y de su cookie, y el router valida el token por el token,
                    // no por la direccion desde la que se usa.
                    val moved = urlByNode[action.nodeId].orEmpty()
                    if (moved.isNotBlank()) {
                        state = state.withDevice(network.id, device.copy(url = moved))
                    }
                }
                is FleetSyncRules.Action.Gone ->
                    issues[device.id] = FleetPairRules.Issue(FleetPairRules.Failure.NOT_IN_FLEET)
            }
        }
        nodes.forEachIndexed { index, node ->
            val failure = node.id.takeIf { it.isNotBlank() }?.let { pairFailureKind[it] }
            val target = targets[index]
            val url = urls[index]
            if (url.isBlank()) return@forEachIndexed
            val host = SiteRules.hostOf(url)
            FleetPairRules.linkPin(url, target)?.let { pinIfAbsent(it) }
            val external = SiteRules.normalizeUrl(target?.externalUrl.orEmpty())
            val name = node.name.ifBlank { target?.name.orEmpty() }
            // El mismo router puede estar guardado en http y llegar ahora en
            // https: se conserva su id y su sesion en vez de duplicarlo.
            val existing = state.network(network.id)?.devices
                ?.firstOrNull { it.fleetNodeId.isNotBlank() && it.fleetNodeId == node.id }
                ?: state.deviceAtHost(network.id, host)
            if (existing != null) {
                // El token de la flota solo rellena un hueco: nunca sustituye
                // en silencio una sesion que ya habia (un token owner o la
                // cookie de entrar con contrasena). Un token viewer viejo si
                // se renueva con un owner, para poder editar.
                val fillToken = target != null && canTakeFleetToken(existing, pairedRole)
                // El nombre del panel es una etiqueta de gestion: si el
                // router ya se presento con su hostname, no se pisa. Solo se
                // rellena lo que falte. La direccion externa solo la pone la
                // flota en routers que dio de alta ella: es otro sitio al que
                // se manda la sesion, y en uno anadido a mano lo elige el
                // usuario.
                val updated = existing.copy(
                    name = existing.name.ifBlank { name },
                    externalUrl = if (existing.fromFleet) existing.externalUrl.ifBlank { external } else existing.externalUrl,
                    tokenRole = if (fillToken) pairedRole else existing.tokenRole,
                    fleetNodeId = node.id.ifBlank { existing.fleetNodeId },
                )
                if (updated != existing) state = state.withDevice(network.id, updated)
                if (fillToken) sessionManager.saveDeviceToken(existing.id, target!!.token)
                if (target == null && failure != null) issues[existing.id] = failure
                return@forEachIndexed
            }
            val id = SiteRules.deviceId(url)
            if (target == null && failure != null) issues[id] = failure
            state = state.withDevice(
                network.id,
                SavedDevice(
                    id = id,
                    url = url,
                    name = name,
                    externalUrl = external,
                    tokenRole = if (target != null) pairedRole else "",
                    fleetNodeId = node.id,
                    fromFleet = true,
                ),
            )
            if (target != null) sessionManager.saveDeviceToken(id, target.token)
            added++
        }
        if (state != sites) {
            sites = state
            persist()
        }
        // Los nodos de la flota que no tienen token owner quedan apuntados: el
        // siguiente desbloqueo (o la primera escritura en ellos) lo consigue.
        // Solo si el maestro tiene sesion de propietario: con una de solo
        // lectura no hay owner que conseguir.
        val lacking = if (managerId.isNullOrBlank()) emptyList() else devicesLackingOwner(network.id, managerId)
        if (lacking.isNotEmpty() && pairClient()?.readOnly == false) {
            lacking.forEach { ownerAccess.markAwaitingOwner(it) }
        }
        // Solo se reemplaza lo que esta lectura puede saber: los nodos que ya
        // no estan en la flota no dejan un aviso colgado de antes.
        pairIssues = issues
        managerAdded?.let { offerManager(it) }
            ?: (managerInfo as? FleetManagerRules.Manager.Other)?.let { _ ->
                managerId?.let { id -> state.device(id)?.let { offerManager(it) } }
            }
        if (added > 0 && announce) {
            siteMessage = if (links.isEmpty() && missing.isNotEmpty() && !ownerDeferred) {
                tr("Añadidos {0} routers. Para que no pidan contraseña, empareja el maestro de la flota.", added)
            } else {
                tr("Añadidos {0} routers de la flota", added)
            }
        }
        // Sin aviso que dar (proteccion apagada, desbloqueo reciente o sesion
        // de propietario con cookie) el owner se pide ya.
        if (ownerAccess.awaitingOwner().isNotEmpty() && ownerAccess.usableWithoutPrompt()) {
            upgradeFleetOwners()
        }
        return added
    }

    /**
     * Routers de la flota de esta red sin token owner. El maestro no: no se
     * puede pedir un token para si mismo.
     */
    private suspend fun devicesLackingOwner(networkId: String, managerId: String): List<String> {
        val network = sites.network(networkId) ?: return emptyList()
        return network.devices.filter { device ->
            device.fleetNodeId.isNotBlank() && device.id != managerId &&
                !ownerAccess.has(device.id) && !ownerAccess.isAwaitingOwner(device.id) &&
                sessionManager.cookie(device.id).isNullOrBlank() &&
                !(device.tokenRole == SessionManager.ROLE_OWNER && !sessionManager.deviceToken(device.id).isNullOrBlank())
        }.map { it.id }
    }

    /** True si el nodo es el dispositivo [deviceId] (el maestro no se empareja a si mismo). */
    private fun nodeIsDevice(node: dev.gnacho.netgrip.data.dto.FleetNodeDto, deviceId: String, state: SavedSites): Boolean {
        val device = state.device(deviceId) ?: return false
        if (node.id.isNotBlank() && device.fleetNodeId == node.id) return true
        val host = SiteRules.hostOf(SiteRules.urlFromFleetAddress(node.address))
        return host.isNotBlank() && SiteRules.hostOf(device.url) == host
    }

    /**
     * True si el dispositivo de ese host ya tiene alguna sesion guardada: un
     * token (viewer u owner) o la cookie. El owner que falte no se pide aqui
     * sino en el siguiente desbloqueo, sin pedir nada en segundo plano.
     */
    private suspend fun nodeHasSession(address: String): Boolean {
        val host = SiteRules.hostOf(SiteRules.urlFromFleetAddress(address))
        if (host.isBlank()) return false
        val device = sites.networks.asSequence()
            .flatMap { it.devices.asSequence() }
            .firstOrNull { SiteRules.hostOf(it.url) == host }
            ?: return false
        return !canTakeFleetToken(device, SessionManager.VIEWER)
    }

    /**
     * True si un token de la flota con [role] puede ocupar la sesion de
     * [device]: no tiene ninguna, o (si llega un owner) la que tiene es un
     * token que no es de propietario. Una cookie de entrar con contrasena
     * cuenta como sesion de propietario.
     */
    private suspend fun canTakeFleetToken(device: SavedDevice, role: String): Boolean {
        val token = sessionManager.deviceToken(device.id)
        if (!token.isNullOrBlank()) {
            return role == SessionManager.ROLE_OWNER && device.tokenRole != SessionManager.ROLE_OWNER
        }
        return sessionManager.cookie(device.id).isNullOrBlank()
    }

    /**
     * Pide al maestro de cada red el token owner de los routers de su flota
     * que aun leen con viewer, y lo guarda en el almacen protegido. Se llama
     * justo tras desbloquear el movil (el owner del maestro ya se puede usar
     * sin otro aviso), cuando la proteccion esta apagada, y antes de una
     * escritura en un router pendiente ([force] salta el backoff).
     */
    private suspend fun upgradeFleetOwners(only: Set<String>? = null, force: Boolean = false) {
        upgradeMutex.withLock {
            ensureSites()
            val awaiting = ownerAccess.awaitingOwner().let { set -> if (only != null) set intersect only else set }
            if (awaiting.isEmpty()) return
            val now = nowEpochSeconds()
            for (network in sites.networks) {
                val manager = network.devices.firstOrNull { it.id == network.fleetManagerId } ?: continue
                val ask = network.devices.filter { device ->
                    device.id in awaiting && device.id != manager.id && device.fleetNodeId.isNotBlank() &&
                        (force || retryable(device, now))
                }
                if (ask.isEmpty()) continue
                val client = openSavedClient(manager, interactive = false) ?: continue
                val result = client.fleetPair(ask.map { it.fleetNodeId }.distinct(), sessionManager.fleetTokenName(), replace = true)
                val paired = when (result) {
                    is ApiResult.Ok -> result.value.nodes.associateBy { it.id }
                    // Sin desbloquear no es un fallo del maestro: se reintenta
                    // en el siguiente desbloqueo.
                    ApiResult.Cancelled -> continue
                    else -> {
                        upgradeFailedAt = upgradeFailedAt + ask.associate { it.id to now }
                        continue
                    }
                }
                for (device in ask) {
                    val token = paired[device.fleetNodeId]?.link?.takeIf { it.isNotBlank() }?.let(PairLinks::parse)?.token
                    if (token.isNullOrBlank()) {
                        upgradeFailedAt = upgradeFailedAt + (device.id to now)
                        continue
                    }
                    upgradeFailedAt = upgradeFailedAt - device.id
                    storeFleetOwner(network.id, device, token)
                }
            }
        }
        loadAccess()
    }

    /**
     * True si toca pedir el owner de [device]: ni su subida ni su
     * emparejamiento fallaron hace poco. Lo que el maestro no pudo emitir
     * hace un momento (una contrasena que no guarda) tampoco lo emite ahora.
     */
    private fun retryable(device: SavedDevice, now: Long): Boolean =
        FleetPairRules.idsToPair(listOf(device.id), upgradeFailedAt, now).isNotEmpty() &&
            FleetPairRules.idsToPair(listOf(device.fleetNodeId), pairFailedAt, now).isNotEmpty()

    /**
     * Fija una huella que la app ya sabe buena: la del enlace de un nodo de
     * la flota (#140) o la de la LAN en el host del túnel (#142), para que
     * ese router no pida aceptar su certificado a mano. Como al emparejar con
     * un enlace (#139), nunca sustituye una huella ya guardada: ese cambio lo
     * acepta siempre el usuario.
     */
    private suspend fun pinIfAbsent(pin: CertificatePin) {
        try {
            if (fingerprints.read(pin.host) == null) fingerprints.save(pin.host, pin.sha256)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Sin huella el router pide confirmar el certificado al abrirlo,
            // como antes: no es motivo para parar lo que se estaba haciendo.
        }
    }

    /** Guarda el token owner que trajo el maestro para [device]. */
    private suspend fun storeFleetOwner(networkId: String, device: SavedDevice, token: String) {
        val reads = sessionManager.deviceToken(device.id)
        if (reads.isNullOrBlank()) {
            // Sin token de lectura (panel sin viewers de flota): entra como
            // antes y al abrirlo se ordena en viewer + owner protegido.
            sessionManager.saveDeviceToken(device.id, token)
            ownerAccess.clearAwaitingOwner(device.id)
            sites.device(device.id)?.let { current ->
                sites = sites.withDevice(networkId, current.copy(tokenRole = SessionManager.ROLE_OWNER))
                persist()
            }
            return
        }
        ownerAccess.save(device.id, token)
        val client = api
        if (device.id == currentDevice?.id && client != null && client.writeCredentials == null) {
            client.bearerToken?.let { client.useTokens(it, ownerAccess.credentialsFor(device.id)) }
        }
    }

    /**
     * Abre otro router guardado con su sesion, sin cambiar el actual. Sin
     * [interactive] no pide el permiso de red local ni confirma nada: si hace
     * falta algo del usuario, devuelve null.
     */
    /**
     * Pide al maestro de su red un token para [device], un miembro de la
     * flota que se ha quedado sin sesion (token revocado, cierre de sesion).
     * Primero viewer, que no pide el bloqueo del movil; el owner llega en el
     * siguiente desbloqueo. Con un maestro anterior a los viewers de flota se
     * pide el owner como antes. True si guardo un token nuevo.
     */
    private suspend fun recoverFromManager(device: SavedDevice): Boolean {
        val nodeId = device.fleetNodeId.takeIf { it.isNotBlank() } ?: return false
        val network = sites.networks.firstOrNull { net -> net.devices.any { it.id == device.id } } ?: return false
        val manager = network.devices.firstOrNull { it.id == network.fleetManagerId } ?: return false
        if (manager.id == device.id) return false
        val client = openSavedClient(manager, interactive = false) ?: return false
        var role = SessionManager.VIEWER
        var result = client.fleetPairViewer(listOf(nodeId), sessionManager.fleetTokenName() + VIEWER_TOKEN_SUFFIX, replace = true)
        if (result is ApiResult.HttpError && (result.code == 403 || result.code == 404)) {
            role = SessionManager.ROLE_OWNER
            result = client.fleetPair(listOf(nodeId), sessionManager.fleetTokenName(), replace = true)
        }
        val token = (result as? ApiResult.Ok)?.value?.nodes
            ?.firstOrNull { it.id == nodeId }
            ?.link?.takeIf { it.isNotBlank() }
            ?.let(PairLinks::parse)?.token
            ?.takeIf { it.isNotBlank() }
            ?: return false
        sessionManager.saveDeviceToken(device.id, token)
        sites.device(device.id)?.let { current ->
            sites = sites.withDevice(network.id, current.copy(tokenRole = role))
            persist()
        }
        if (role == SessionManager.VIEWER) ownerAccess.markAwaitingOwner(device.id)
        return true
    }

    private suspend fun openSavedClient(device: SavedDevice, interactive: Boolean): NetGripApi? {
        if (device.id == sites.currentDeviceId) api?.let { return it }
        for (url in SiteRules.candidateUrls(device)) {
            if (interactive) {
                if (!localNetworkAllowed(url)) continue
            } else if (LocalNetworkRules.needsPermission(url) && localNetworkAnswer != true) {
                continue
            }
            val resolved = endpointProbe.probe(url) as? EndpointProbeResult.Resolved ?: continue
            if (identityGate(device, resolved.baseUrl, allowUnverified = false, knownReachable = true) != Gate.Go) continue
            val client = try {
                apiFactory.create(resolved.baseUrl, resolved.certificatePin)
            } catch (_: SelfSignedCertificatesUnsupportedException) {
                continue
            }
            when (sessionManager.restoreWithResult(client, device.id)) {
                is ApiResult.Ok -> return client
                ApiResult.Unreachable -> continue
                else -> return null
            }
        }
        return null
    }

    /**
     * El maestro de la flota es otro router y la app no tiene sesion en el:
     * se ofrece entrar, una vez por maestro mientras la app sigue abierta.
     */
    private suspend fun offerManager(device: SavedDevice) {
        if (device.id in offeredManagers) return
        if (!sessionManager.deviceToken(device.id).isNullOrBlank()) return
        if (!sessionManager.cookie(device.id).isNullOrBlank()) return
        offeredManagers = offeredManagers + device.id
        managerOffer = ManagerOffer(device.id, device.label, device.url)
    }

    /** Oferta de entrar en el maestro de la flota (se empareja un miembro primero). */
    var managerOffer: ManagerOffer? by mutableStateOf(null)
        private set

    fun dismissManagerOffer() {
        managerOffer = null
    }

    private var offeredManagers: Set<String> = emptySet()

    /** Maestros que contestaron 403 a un viewer: panel anterior a netgrip#1495. */
    private var viewerPairUnsupported: Set<String> = emptySet()

    /** Cuando fallo la subida a owner de cada dispositivo, en segundos. */
    private var upgradeFailedAt: Map<String, Long> = emptyMap()

    private val upgradeMutex = Mutex()

    /** Id del dispositivo maestro de la red actual, vacio si no se sabe. */
    val fleetManagerId: String get() = sites.currentNetwork?.fleetManagerId.orEmpty()

    /** Cambio de maestro en curso, null si no hay ninguno. */
    var managerChange: ManagerChange? by mutableStateOf(null)
        private set

    /** Resultado del ultimo cambio de maestro, para la pantalla Flota. */
    var managerNotice: String? by mutableStateOf(null)
        private set

    fun clearManagerNotice() {
        managerNotice = null
    }

    /**
     * Ids de flota de los routers de la red actual en los que la app puede
     * escribir, o conseguirlo a traves del maestro. Solo esos pueden entrar
     * en un cambio de maestro.
     */
    var ownerFleetNodes: Set<String> by mutableStateOf(emptySet())
        private set

    /**
     * Empieza a cambiar el maestro de la flota a [target]. [from] es el
     * maestro actual, null si la flota no tiene. No manda nada todavia: cada
     * paso espera su confirmacion.
     */
    fun beginManagerChange(
        target: FleetRefDto,
        from: FleetRefDto?,
        mode: ManagerChange.Mode = if (from == null) ManagerChange.Mode.CLAIM else ManagerChange.Mode.HANDOVER,
    ) {
        if (managerChange?.busy == true) return
        // Tomar la gestion solo tiene sentido contra un maestro concreto.
        if (mode == ManagerChange.Mode.TAKEOVER && from == null) return
        managerNotice = null
        managerChange = ManagerChange(target = target, from = from, mode = mode)
    }

    /** Cancelar en cualquiera de las dos confirmaciones: no se manda nada mas. */
    fun cancelManagerChange() {
        if (managerChange?.busy == true) return
        managerChange = null
    }

    /**
     * Primera confirmacion: el router nuevo pide ser el maestro y da un
     * codigo. Al tomar la gestion es la unica: [confirm] es el nombre del
     * maestro viejo escrito por el usuario, y tras el claim va el takeover.
     */
    fun confirmManagerTarget(confirm: String = "", onDone: () -> Unit = {}) {
        val change = managerChange ?: return
        if (change.busy || change.step != ManagerChange.Step.TARGET) return
        val takeover = change.mode == ManagerChange.Mode.TAKEOVER
        val from = change.from
        if (takeover && (from == null || !FleetManagerRules.confirmMatches(confirm, from))) {
            managerChange = change.copy(error = tr("Escribe el nombre de {0} para confirmar.", from?.let(FleetManagerRules::label).orEmpty()))
            return
        }
        managerChange = change.copy(busy = true, error = null)
        viewModelScope.launch {
            val target = FleetManagerRules.label(change.target)
            val client = fleetClientFor(change.target)
            if (client == null) {
                managerChange = change.copy(busy = false, error = unreachableFleetRouter(target))
                return@launch
            }
            val claim = client.fleetClaim(from?.address.orEmpty())
            if (claim !is ApiResult.Ok) {
                managerChange = change.copy(busy = false, error = FleetManagerRules.claimFailure(claim, target)?.message)
                return@launch
            }
            if (!takeover) {
                managerChange = change.copy(step = ManagerChange.Step.SOURCE, code = claim.value.code, busy = false)
                return@launch
            }
            val result = client.fleetTakeover(claim.value.code, confirm.trim())
            if (result is ApiResult.Ok) {
                managerChange = null
                val pending = result.value.needsPassword
                managerNotice = if (pending > 0) {
                    tr("{0} gestiona ahora la flota. {1} routers necesitan su contraseña para seguirlo.", target, pending)
                } else {
                    tr("{0} es ahora el maestro de la flota.", target)
                }
                adoptManager(change.target)
                onDone()
                return@launch
            }
            managerChange = change.copy(
                busy = false,
                error = FleetManagerRules.takeoverFailure(result, target, FleetManagerRules.label(from!!))?.message,
            )
        }
    }

    /**
     * Segunda confirmacion. Con maestro actual, este entrega la flota con el
     * codigo ([selfPassword] opcional: la contrasena del maestro viejo, para
     * que el nuevo pueda gestionarlo). Sin maestro, el mismo router confirma.
     */
    fun confirmManagerSource(selfPassword: String = "", onDone: () -> Unit = {}) {
        val change = managerChange ?: return
        if (change.busy || change.step != ManagerChange.Step.SOURCE) return
        managerChange = change.copy(busy = true, error = null)
        viewModelScope.launch {
            val targetLabel = FleetManagerRules.label(change.target)
            val from = change.from
            val failure: FleetManagerRules.Failure? = if (from == null) {
                val client = fleetClientFor(change.target)
                if (client == null) {
                    FleetManagerRules.Failure(unreachableFleetRouter(targetLabel), retry = true)
                } else {
                    val result = client.fleetClaimConfirm(change.code)
                    if (result is ApiResult.Ok) null else FleetManagerRules.confirmFailure(result, targetLabel) ?: CANCELLED
                }
            } else {
                val fromLabel = FleetManagerRules.label(from)
                val client = fleetClientFor(from)
                when {
                    change.target.address.isBlank() -> FleetManagerRules.Failure(
                        tr("No se conoce la dirección de {0}. Comprueba la flota y vuelve a empezar.", targetLabel),
                    )
                    client == null -> FleetManagerRules.Failure(unreachableFleetRouter(fromLabel), retry = true)
                    else -> {
                        val result = client.fleetHandover(
                            FleetHandoverRequest(
                                toAddress = change.target.address,
                                toId = change.target.id,
                                code = change.code,
                                selfPassword = selfPassword,
                            ),
                        )
                        if (result is ApiResult.Ok) null else FleetManagerRules.handoverFailure(result, fromLabel, targetLabel) ?: CANCELLED
                    }
                }
            }
            when {
                failure == null -> {
                    managerChange = null
                    managerNotice = tr("{0} es ahora el maestro de la flota.", targetLabel)
                    adoptManager(change.target)
                    onDone()
                }
                failure === CANCELLED -> managerChange = change.copy(busy = false)
                // El codigo sigue valiendo: se reintenta este paso.
                failure.retry -> managerChange = change.copy(busy = false, error = failure.message)
                // Hay que pedir otro codigo: se vuelve al primer paso.
                else -> managerChange = change.copy(
                    step = ManagerChange.Step.TARGET,
                    code = "",
                    busy = false,
                    error = failure.message,
                )
            }
        }
    }

    /** Toma de un miembro tras un takeover, en curso. */
    var memberTakeover: MemberTakeover? by mutableStateOf(null)
        private set

    /**
     * Empieza a tomar [member] desde el maestro actual. Si la app guarda un
     * token owner de ese router, se ofrece usarlo en vez de escribir la
     * contrasena.
     */
    fun beginMemberTakeover(member: FleetRefDto, manager: FleetRefDto) {
        if (memberTakeover?.busy == true) return
        managerNotice = null
        val device = deviceForFleetRef(member)
        memberTakeover = MemberTakeover(member, manager, savedToken = false)
        if (device != null) {
            viewModelScope.launch {
                val saved = hasSavedOwner(device)
                memberTakeover?.takeIf { it.member == member }?.let { memberTakeover = it.copy(savedToken = saved) }
            }
        }
    }

    fun cancelMemberTakeover() {
        if (memberTakeover?.busy == true) return
        memberTakeover = null
    }

    /**
     * Manda al maestro actual la contrasena root del miembro ([password]) o,
     * con null, el token owner que guarda la app (puede pedir el bloqueo).
     */
    fun confirmMemberTakeover(password: String?, onDone: () -> Unit = {}) {
        val state = memberTakeover ?: return
        if (state.busy) return
        memberTakeover = state.copy(busy = true, error = null)
        viewModelScope.launch {
            val memberLabel = FleetManagerRules.label(state.member)
            val managerLabel = FleetManagerRules.label(state.manager)
            val secret = if (password != null) {
                password
            } else {
                when (val saved = deviceForFleetRef(state.member)?.let { savedOwnerToken(it) }) {
                    null -> {
                        memberTakeover = state.copy(busy = false, savedToken = false, error = tr("La app ya no guarda un permiso de cambios de {0}. Escribe su contraseña.", memberLabel))
                        return@launch
                    }
                    "" -> {
                        // Bloqueo del movil cancelado: no se manda nada.
                        memberTakeover = state.copy(busy = false)
                        return@launch
                    }
                    else -> saved
                }
            }
            if (secret.isBlank()) {
                memberTakeover = state.copy(busy = false, error = tr("Escribe la contraseña de {0}.", memberLabel))
                return@launch
            }
            val managerDevice = deviceForFleetRef(state.manager)
            val client = if (managerDevice != null && managerDevice.id == currentDevice?.id) api else fleetClientFor(state.manager)
            if (client == null) {
                memberTakeover = state.copy(busy = false, error = unreachableFleetRouter(managerLabel))
                return@launch
            }
            val result = client.fleetTakeOverMember(
                FleetMemberTakeoverRequest(id = state.member.id, password = secret, address = state.member.address),
            )
            if (result is ApiResult.Ok) {
                memberTakeover = null
                managerNotice = tr("{0} sigue ahora a este maestro.", memberLabel)
                onDone()
                return@launch
            }
            memberTakeover = state.copy(
                busy = false,
                error = FleetManagerRules.memberTakeoverFailure(result, managerLabel, memberLabel)?.message,
            )
        }
    }

    /** True si la app guarda un token owner de [device] (protegido o no). */
    private suspend fun hasSavedOwner(device: SavedDevice): Boolean =
        ownerAccess.has(device.id) ||
            (device.tokenRole == SessionManager.ROLE_OWNER && !sessionManager.deviceToken(device.id).isNullOrBlank())

    /**
     * El token owner guardado de [device]: null si no hay, vacio si el
     * usuario cancela el bloqueo del movil.
     */
    private suspend fun savedOwnerToken(device: SavedDevice): String? {
        if (ownerAccess.has(device.id)) {
            return when (val grant = ownerAccess.ownerToken(device.id, interactive = true)) {
                is WriteGrant.Token -> grant.token
                WriteGrant.Cancelled -> ""
                else -> null
            }
        }
        if (device.tokenRole == SessionManager.ROLE_OWNER) return sessionManager.deviceToken(device.id)?.takeIf { it.isNotBlank() }
        return null
    }

    /** "Pasar a miembro" en curso o con su error. */
    var leaveFleet: LeaveFleet? by mutableStateOf(null)
        private set

    fun beginLeaveFleet() {
        if (leaveFleet?.busy == true) return
        managerNotice = null
        leaveFleet = LeaveFleet()
    }

    fun cancelLeaveFleet() {
        if (leaveFleet?.busy == true) return
        leaveFleet = null
    }

    /** Un maestro sustituido pasa a miembro del que lo sustituyo. */
    fun confirmLeaveFleet(onDone: () -> Unit = {}) {
        val state = leaveFleet ?: return
        if (state.busy) return
        val client = api ?: return
        leaveFleet = state.copy(busy = true, error = null)
        viewModelScope.launch {
            val label = currentDevice?.label.orEmpty()
            val result = client.fleetLeave()
            if (result is ApiResult.Ok) {
                leaveFleet = null
                managerNotice = tr("{0} es ahora un miembro de la flota.", label)
                currentNetwork?.let { importFleetInto(client, it.id, announce = false) }
                onDone()
                return@launch
            }
            val failure = FleetManagerRules.leaveFailure(result, label)
            leaveFleet = if (failure == null) state.copy(busy = false) else state.copy(busy = false, error = failure.message)
        }
    }

    /** Apunta el maestro nuevo en la red actual y vuelve a leer la flota. */
    private suspend fun adoptManager(target: FleetRefDto) {
        val network = currentNetwork ?: return
        deviceForFleetRef(target)?.let { device ->
            sites = sites.withNetwork(network.copy(fleetManagerId = device.id))
            persist()
        }
        api?.let { client -> importFleetInto(client, network.id, announce = false, sourceId = sites.currentDeviceId) }
    }

    private fun unreachableFleetRouter(label: String): String =
        tr("No se puede abrir {0} desde la app. Entra en él una vez y vuelve a probar.", label)

    /** El router guardado en la red actual que corresponde a [ref]. */
    private fun deviceForFleetRef(ref: FleetRefDto): SavedDevice? {
        val network = currentNetwork ?: return null
        if (ref.id.isNotBlank()) network.devices.firstOrNull { it.fleetNodeId == ref.id }?.let { return it }
        val host = SiteRules.hostOf(SiteRules.urlFromFleetAddress(ref.address))
        return sites.deviceAtHost(network.id, host)
    }

    /** Cliente del router [ref] con su sesion; una escritura puede pedir el bloqueo. */
    private suspend fun fleetClientFor(ref: FleetRefDto): NetGripApi? {
        val device = deviceForFleetRef(ref) ?: return null
        return openSavedClient(device, interactive = true)
    }

    /** True si la app escribe en [device] o puede conseguirlo a traves del maestro. */
    private suspend fun canWriteTo(device: SavedDevice): Boolean {
        if (device.id == currentDevice?.id) api?.let { return !it.readOnly }
        if (ownerAccess.has(device.id) || ownerAccess.isAwaitingOwner(device.id)) return true
        if (!sessionManager.cookie(device.id).isNullOrBlank()) return true
        return device.tokenRole == SessionManager.ROLE_OWNER && !sessionManager.deviceToken(device.id).isNullOrBlank()
    }

    private suspend fun loadOwnerFleetNodes() {
        val network = currentNetwork
        ownerFleetNodes = network?.devices
            ?.filter { it.fleetNodeId.isNotBlank() && canWriteTo(it) }
            ?.map { it.fleetNodeId }
            ?.toSet()
            ?: emptySet()
    }

    private fun isHttps(url: String): Boolean = url.trim().startsWith("https://", ignoreCase = true)

    /**
     * Refresca la flota del router conectado. Es lo que hace que un nodo
     * anadido en el panel aparezca solo en la app, con su token. Se llama al
     * volver a primer plano y cada minuto mientras hay sesion.
     */
    fun syncFleet() {
        val client = api ?: return
        if (!loggedIn || syncingFleet) return
        // La red que se esta olvidando no se vuelve a importar a medias.
        if (forgettingNetworkId != null && sites.currentNetworkId == forgettingNetworkId) return
        syncingFleet = true
        viewModelScope.launch {
            try {
                ensureSites()
                currentNetwork?.let { importFleetInto(client, it.id, announce = false) }
            } finally {
                syncingFleet = false
            }
        }
    }

    /** Red que contiene el dispositivo, si está en alguna. */
    private fun networkOfDevice(deviceId: String): String? =
        sites.networks.firstOrNull { net -> net.devices.any { it.id == deviceId } }?.id

    /**
     * Cambia la dirección de un dispositivo sin perder su sitio: conecta con
     * la nueva URL en la misma red y, si el id cambia (sale del nombre de la
     * URL), quita el registro viejo con sus credenciales.
     */
    suspend fun changeDeviceAddress(
        deviceId: String,
        url: String,
        username: String,
        password: String,
        trustHost: String? = null,
        trustFingerprint: String? = null,
    ): ConnectResult {
        ensureSites()
        val old = sites.device(deviceId) ?: return ConnectResult.Failure(tr("Ese dispositivo ya no está en la lista"))
        val networkId = sites.networks.firstOrNull { net -> net.devices.any { it.id == deviceId } }?.id
        val result = connectDevice(url, username, password, trustHost, trustFingerprint, networkId = networkId)
        if (result is ConnectResult.Ok) {
            val newId = SiteRules.deviceId(SiteRules.normalizeUrl(url))
            if (newId != old.id) removeDevice(old.id)
        }
        return result
    }

    /** Lo que paso al llevar a la flota un router anadido en el movil. */
    private sealed interface FleetJoin {
        /** No hacia falta: red sin principal, el propio principal o ya dentro. */
        data object NotNeeded : FleetJoin

        /** El principal lo tiene en su flota y la red ya esta sincronizada. */
        data object Joined : FleetJoin

        /** Se queda solo en el movil; [message] dice por que. */
        data class Failed(val message: String) : FleetJoin
    }

    /** Aviso de un router que se anadio en el movil pero no entro en la flota. */
    var fleetJoinNotice: String? by mutableStateOf(null)
        private set

    fun dismissFleetJoinNotice() {
        fleetJoinNotice = null
    }

    /**
     * Un router anadido en el movil a una red con principal entra tambien en
     * la flota de los routers: el principal lo adopta con la contrasena que
     * el usuario acaba de escribir ([password], que no se guarda en ningun
     * sitio) y despues se sincroniza la red para que quede con su id de flota.
     * La escritura en el principal es de propietario y respeta el bloqueo del
     * movil.
     */
    private suspend fun joinManagerFleet(
        client: NetGripApi,
        deviceId: String,
        networkId: String,
        managerId: String,
        password: String,
    ): FleetJoin {
        if (managerId.isBlank() || managerId == deviceId) return FleetJoin.NotNeeded
        val network = sites.network(networkId) ?: return FleetJoin.NotNeeded
        val manager = network.devices.firstOrNull { it.id == managerId } ?: return FleetJoin.NotNeeded
        val device = sites.device(deviceId) ?: return FleetJoin.NotNeeded
        val label = device.label
        val host = SiteRules.hostOf(device.url)
        val own = (client.fleet() as? ApiResult.Ok)?.value
        val selfId = own?.self?.id?.trim().orEmpty()
        // El mismo principal con otra direccion, o un miembro que ya lo sigue:
        // se lee su flota como siempre.
        if (selfId.isNotBlank() && selfId == manager.fleetNodeId) return FleetJoin.NotNeeded
        val follows = own?.let(FleetManagerRules::managerOf) as? FleetManagerRules.Manager.Other
        if (follows != null && (
                (follows.id.isNotBlank() && follows.id == manager.fleetNodeId) ||
                    SiteRules.hostOf(SiteRules.urlFromFleetAddress(follows.address)) == SiteRules.hostOf(manager.url)
                )
        ) {
            return FleetJoin.NotNeeded
        }
        val unreachable = FleetJoin.Failed(
            tr("No se pudo hablar con {0}, el principal de la flota. {1} queda añadido solo en este móvil.", manager.label, label),
        )
        val managerClient = openSavedClient(manager, interactive = true) ?: return unreachable
        val fleet = (managerClient.fleet() as? ApiResult.Ok)?.value ?: return unreachable
        val inFleet = fleet.nodes.any { node ->
            (selfId.isNotBlank() && node.id == selfId) ||
                SiteRules.hostOf(SiteRules.urlFromFleetAddress(node.address)) == host
        }
        if (!inFleet) {
            if (selfId.isBlank()) {
                return FleetJoin.Failed(
                    tr("{0} no dice su identificador de flota (panel antiguo). Queda añadido solo en este móvil.", label),
                )
            }
            val request = FleetAdoptRequest(
                id = selfId,
                name = device.name.ifBlank { own?.self?.name?.trim().orEmpty() }.ifBlank { host },
                address = fleetAddressOf(device.url),
                password = password,
            )
            var result: ApiResult<*> = managerClient.fleetAdopt(request)
            // El principal solo adopta lo que ve por baliza. Un router de otra
            // subred o por VPN se da de alta directo.
            if (result is ApiResult.HttpError && result.code == 400 && result.message.orEmpty().contains("not discovered")) {
                result = addFleetNodeDirectly(managerClient, request)
            }
            when (result) {
                is ApiResult.Ok -> Unit
                ApiResult.Cancelled -> return FleetJoin.Failed(
                    tr("Sin desbloquear el móvil no se puede añadir {0} a la flota. Queda añadido solo en este móvil.", label),
                )
                is ApiResult.HttpError -> return FleetJoin.Failed(
                    tr(
                        "{0} no ha aceptado a {1} en la flota: {2}. Queda añadido solo en este móvil.",
                        manager.label,
                        label,
                        ServerErrorText.describe(result, tr("Error HTTP {0}", result.code)),
                    ),
                )
                else -> return unreachable
            }
        }
        importFleetInto(managerClient, networkId, announce = false, retryFailed = true, sourceId = manager.id)
        return FleetJoin.Joined
    }

    /**
     * Alta directa en la flota del principal: POST /api/fleet guarda el nodo
     * sin comprobar nada, asi que la contrasena va despues a /api/fleet/address,
     * donde el principal entra en el router con ella. Si eso falla (clave mala,
     * router inalcanzable) el nodo se borra para no dejarlo roto en la flota.
     */
    private suspend fun addFleetNodeDirectly(managerClient: NetGripApi, request: FleetAdoptRequest): ApiResult<*> {
        val added = managerClient.fleetAdd(FleetAddRequest(request.id, request.name, request.address))
        if (added !is ApiResult.Ok) return added
        val authorized = managerClient.fleetTakeOverMember(
            FleetMemberTakeoverRequest(id = request.id, password = request.password, address = request.address),
        )
        if (authorized !is ApiResult.Ok) managerClient.fleetRemove(request.id)
        return authorized
    }

    /** Direccion de flota (host[:puerto]) de la URL de un router. */
    private fun fleetAddressOf(url: String): String =
        SiteRules.normalizeUrl(url)
            .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .substringBefore('/')

    /**
     * Añade a una red un router que el panel acaba de adoptar en su flota.
     *
     * No cambia el dispositivo actual: el usuario puede estar conectado a otro
     * router y una adopción no debe sacarlo de su sesión. Si el router ya está
     * en cualquier red, no se duplica.
     */
    fun addAdoptedDevice(url: String, name: String, networkId: String? = null) {
        viewModelScope.launch {
            ensureSites()
            val cleanUrl = SiteRules.urlFromFleetAddress(url)
            if (cleanUrl.isBlank()) return@launch
            val id = SiteRules.deviceId(cleanUrl)
            var state = sites
            if (state.device(id) != null) {
                siteMessage = tr("Ese router ya está en tus redes")
                return@launch
            }
            val device = SavedDevice(id = id, url = cleanUrl, name = name.trim())
            val target = networkId?.let { state.network(it) } ?: state.currentNetwork
            state = if (target == null) {
                val network = SavedNetwork(
                    id = SiteRules.networkId(SiteRules.DEFAULT_NETWORK_NAME, state.networks),
                    name = SiteRules.DEFAULT_NETWORK_NAME,
                    devices = listOf(device),
                )
                state.copy(
                    networks = state.networks + network,
                    currentNetworkId = state.currentNetworkId ?: network.id,
                )
            } else {
                state.withDevice(target.id, device)
            }
            sites = state
            persist()
        }
    }

    fun clearSiteMessage() {
        siteMessage = null
    }

    fun resetLoginState() {
        if (uiState != UiState.Loading) {
            pendingLogin = null
            uiState = UiState.Idle
        }
    }

    /** El aviso de contrasena se consume al entrar o al volver atras. */
    fun consumeLoginNotice() {
        loginNotice = null
    }

    /**
     * Cierra la sesion del dispositivo actual. La cookie se revoca y se borra,
     * pero el dispositivo sigue en la lista. Si otra red o dispositivo tiene
     * sesion, se cambia a el; si no, se pide login de nuevo.
     */
    fun logout() {
        val client = api ?: return
        val device = currentDevice
        pendingLogin = null
        viewModelScope.launch {
            val revoke = device?.let { revokeResult(client, it.id) } ?: SessionManager.Revoke.NONE
            // Cancelar el bloqueo del movil es echarse atras: no se cierra
            // nada y los tokens siguen guardados (#170).
            if (revoke == SessionManager.Revoke.CANCELLED) return@launch
            if (revoke == SessionManager.Revoke.FAILED) siteMessage = tokensLeftMessage()
            sessionManager.logout(client, device?.id ?: SessionManager.DEFAULT_PROFILE)
            api = null
            baseUrl = null
            uiState = UiState.Idle
            val alternative = sites.networks
                .asSequence()
                .flatMap { it.devices.asSequence() }
                .firstOrNull { it.id != device?.id }
            if (alternative != null && trySwitchDevice(alternative.id)) return@launch
            pendingLoginUrl = device?.url
        }
    }

    /**
     * Una lectura devolvio 401. Un 401 suelto no prueba que la sesion murio
     * (los tokens del panel no caducan): se recomprueba con el router y solo
     * si rechaza viewer y owner se olvidan y se pide contrasena. Sin
     * respuesta del router no se toca nada (#170).
     */
    fun onSessionExpired() {
        val client = api ?: return
        if (recheckingSession) return
        val device = currentDevice
        val profile = device?.id ?: SessionManager.DEFAULT_PROFILE
        recheckingSession = true
        viewModelScope.launch {
            try {
                when (sessionManager.recheck(client, profile, askUnlock = true)) {
                    SessionManager.Recheck.VALID -> refreshAccess()
                    SessionManager.Recheck.UNREACHABLE -> Unit
                    // REJECTED ya ha olvidado la sesion; UNVERIFIED conserva
                    // los tokens, pero con este viewer no se puede leer.
                    SessionManager.Recheck.REJECTED, SessionManager.Recheck.UNVERIFIED -> {
                        if (api !== client) return@launch
                        pendingLogin = null
                        api = null
                        baseUrl = null
                        uiState = UiState.Idle
                        pendingLoginUrl = device?.url
                    }
                }
            } finally {
                recheckingSession = false
            }
        }
    }

    /** Evita dos recomprobaciones a la vez si llegan varios 401 seguidos. */
    private var recheckingSession = false

    /**
     * La contrasena cambio en el router: todas las sesiones murieron. Se
     * olvida la cookie local y se pide login con un aviso, sin llamar al
     * router (la sesion ya no vale).
     */
    fun onPasswordChanged() {
        val device = currentDevice
        pendingLogin = null
        viewModelScope.launch {
            sessionManager.forgetSession(device?.id ?: SessionManager.DEFAULT_PROFILE)
            api = null
            baseUrl = null
            uiState = UiState.Idle
            pendingLoginUrl = device?.url
            forceLogin = true
            loginNotice = tr("Contraseña cambiada. Todas las sesiones se cerraron: entra con la nueva.")
        }
    }

    /** Aviso de un solo uso en la pantalla de acceso. */
    var loginNotice by mutableStateOf<String?>(null)
        private set

    /**
     * Hay que entrar de nuevo ahora mismo (por ejemplo tras cambiar la
     * contrasena): la app muestra el login en vez de la lista de dispositivos.
     */
    var forceLogin by mutableStateOf(false)
        private set

    fun clearLoginNotice() {
        loginNotice = null
    }

    /**
     * Tras entrar con contrasena: cambia la cookie (12 h) por tokens que no
     * caducan. Si el router no los emite, se sigue con la cookie.
     */
    private suspend fun mintTokens(client: NetGripApi, deviceId: String) {
        sessionManager.mintDeviceTokens(client, deviceId)
        refreshAccess()
    }

    /**
     * Revoca en el router los tokens de esta app para el dispositivo. Pide el
     * bloqueo del movil si los cambios estan protegidos; si se cancela o no
     * hay conexion, el dispositivo se olvida igual y se avisa.
     */
    private suspend fun revokeTokens(client: NetGripApi?, deviceId: String) {
        val result = revokeResult(client, deviceId)
        if (result == SessionManager.Revoke.CANCELLED || result == SessionManager.Revoke.FAILED) {
            siteMessage = tokensLeftMessage()
        }
    }

    private suspend fun revokeResult(client: NetGripApi?, deviceId: String): SessionManager.Revoke =
        if (client != null) {
            sessionManager.revokeDeviceTokens(client, deviceId)
        } else if (sessionManager.hasMintedTokens(deviceId)) {
            SessionManager.Revoke.FAILED
        } else {
            SessionManager.Revoke.NONE
        }

    private fun tokensLeftMessage() =
        tr("Los tokens de este móvil siguen en el router. Puedes revocarlos en el panel web, en la tarjeta Móviles emparejados.")

    /** Si las escrituras piden el bloqueo del movil (lo que eligio el usuario). */
    var protectionWanted by mutableStateOf(true)
        private set

    /** Si el movil tiene bloqueo de pantalla con el que proteger los cambios. */
    var lockAvailable by mutableStateOf(false)
        private set

    /** Como entra la app en el router actual: lectura y cambios. */
    var access by mutableStateOf(DeviceAccess.NONE)
        private set

    /** Aviso tras cambiar la proteccion (o por que no se pudo). */
    var protectionNotice: String? by mutableStateOf(null)
        private set

    fun clearProtectionNotice() {
        protectionNotice = null
    }

    /** Enlaza el dialogo de huella/PIN de la plataforma; null lo quita. */
    fun bindUnlocker(unlocker: DeviceUnlocker?) {
        ownerAccess.unlocker = unlocker
    }

    /** La app paso a segundo plano: el proximo cambio vuelve a pedir el bloqueo. */
    fun onAppBackground() {
        ownerAccess.onBackground()
    }

    /** Vuelve a leer el estado de la proteccion y del acceso actual. */
    fun refreshAccess() {
        viewModelScope.launch { loadAccess() }
    }

    private suspend fun loadAccess() {
        loadOwnerFleetNodes()
        protectionWanted = ownerAccess.protectionWanted()
        lockAvailable = ownerAccess.lockAvailable()
        val client = api
        val deviceId = currentDevice?.id
        access = when {
            client == null || deviceId == null -> DeviceAccess.NONE
            client.writeCredentials != null && ownerAccess.isProtected(deviceId) -> DeviceAccess.TOKENS_PROTECTED
            client.writeCredentials != null -> DeviceAccess.TOKENS
            client.readOnly -> DeviceAccess.VIEWER
            client.sessionCookie != null -> DeviceAccess.COOKIE
            else -> DeviceAccess.OWNER_TOKEN
        }
    }

    /**
     * Activa o apaga la proteccion de los cambios con el bloqueo del movil.
     * Las dos direcciones piden autenticarse; los tokens de todos los routers
     * guardados cambian de almacen.
     */
    fun setWriteProtection(enabled: Boolean) {
        viewModelScope.launch {
            val ids = sites.networks.flatMap { network -> network.devices.map { it.id } }
            protectionNotice = when (val change = ownerAccess.setProtection(enabled, ids)) {
                ProtectionChange.Done -> if (enabled) {
                    tr("Los cambios vuelven a pedir el bloqueo del móvil.")
                } else {
                    tr("Protección apagada: cualquiera con el móvil desbloqueado puede cambiar el router.")
                }
                ProtectionChange.Cancelled -> null
                ProtectionChange.NoLock -> tr("Pon un bloqueo de pantalla en el móvil para poder activarla.")
                is ProtectionChange.Failed -> change.message
            }
            loadAccess()
        }
    }

    /** Carga la lista guardada la primera vez que se necesita. */
    private suspend fun ensureSites() {
        if (sites.networks.isEmpty()) {
            sites = siteStore.load(sessionManager.lastUrl())
        }
        sitesLoaded = true
    }

    private fun clearSession() {
        access = DeviceAccess.NONE
        api = null
        baseUrl = null
        uiState = UiState.Idle
        pendingLoginUrl = null
    }

    private suspend fun pinFor(url: String): CertificatePin? =
        fingerprints.readForUrl(url).takeIf { url.startsWith("https://", ignoreCase = true) }

    private suspend fun markSeen(device: SavedDevice) {
        val network = sites.networks.firstOrNull { it.devices.any { d -> d.id == device.id } } ?: return
        sites = sites.withDevice(network.id, device.copy(lastSeenAt = nowEpochSeconds()))
        persist()
    }

    /**
     * Lee placa y modo con la sesion ya abierta. El hostname queda tambien
     * como identidad para la sonda de HTTP (#95), pero solo se sustituye una
     * identidad ya guardada cuando el usuario acaba de entrar a mano
     * ([explicit]): una sesion restaurada sin poder identificar al equipo no
     * debe poder reescribir con que se le compara.
     */
    private suspend fun refreshDeviceInfo(client: NetGripApi, device: SavedDevice, explicit: Boolean = false) {
        val board = (client.board() as? ApiResult.Ok)?.value
        val mode = (client.mode() as? ApiResult.Ok)?.value
        if (board == null && mode == null) return
        val base = sites.device(device.id) ?: device
        val hostname = board?.hostname?.trim()?.takeIf { it.isNotBlank() }
        // El nombre visible del router manda; sin el (router antiguo) queda el
        // hostname. La identidad sigue siendo el hostname: es lo que contesta
        // la sonda.
        val shown = DeviceNameRules.effectiveName(board)
        val updated = base.copy(
            name = shown ?: base.name,
            displayNameCustom = if (board != null) board.displayNameCustom == true else base.displayNameCustom,
            model = board?.model?.takeIf { it.isNotBlank() } ?: base.model,
            role = mode?.effectiveRole ?: base.role,
            lastSeenAt = nowEpochSeconds(),
            identity = if (hostname != null && (explicit || base.identity.isBlank())) hostname else base.identity,
        )
        upsertDevice(updated)
    }

    /**
     * Guarda el dispositivo en su red: la que ya lo contiene o, si es nuevo, la
     * actual. Si no hay ninguna red, crea "Mi red".
     */
    private suspend fun upsertDevice(
        device: SavedDevice,
        networkOverride: String? = null,
        newNetworkName: String? = null,
    ) {
        var state = sites
        val owning = state.networks.firstOrNull { network -> network.devices.any { it.id == device.id } }
        // Un router ya guardado se queda en su red aunque se pida una nueva.
        if (owning == null && newNetworkName != null) {
            val name = newNetworkName.trim().take(40).ifBlank { SiteRules.DEFAULT_NETWORK_NAME }
            val network = SavedNetwork(
                id = SiteRules.networkId(name, state.networks),
                name = name,
                devices = listOf(device),
            )
            sites = state.copy(
                networks = state.networks + network,
                currentNetworkId = network.id,
                currentDeviceId = device.id,
            )
            persist()
            return
        }
        val target = owning
            ?: networkOverride?.let { state.network(it) }
            ?: state.currentNetwork
        if (target == null) {
            val network = SavedNetwork(
                id = SiteRules.networkId(SiteRules.DEFAULT_NETWORK_NAME, state.networks),
                name = SiteRules.DEFAULT_NETWORK_NAME,
                devices = listOf(device),
            )
            state = state.copy(networks = state.networks + network, currentNetworkId = network.id)
        } else {
            state = state.withDevice(target.id, device).copy(currentNetworkId = target.id)
        }
        sites = state.copy(currentDeviceId = device.id)
        persist()
    }

    private fun persist() {
        val snapshot = sites
        viewModelScope.launch { siteStore.save(snapshot) }
    }

    private data class PendingLogin(
        val baseUrl: String,
        val username: String,
        val password: String,
    )

    private data class PendingPair(val target: PairTarget)

    private companion object {
        val localNetworkDeniedMessage: String
            get() = localNetworkPermissionMessage()

        /** Marca de un paso cancelado (el bloqueo del movil): sin aviso. */
        val CANCELLED = FleetManagerRules.Failure("")

        /** Sufijo del token viewer de la flota: no choca con el owner. */
        const val VIEWER_TOKEN_SUFFIX = "-ro"

        val CERTIFICATE_NOT_IN_LINK: String
            get() = tr("El router no presenta el certificado que indica el enlace, así que no se ha enviado el token. Genera un enlace nuevo en el panel. Si vuelve a pasar, puede haber otro equipo haciéndose pasar por el router.")
        val INVALID_PAIR_LINK: String
            get() = tr("Ese enlace no es de emparejamiento. Pega el que imprime el router con netgrip pair.")
    }
}

private fun cleartextExternalMessage(url: String): String =
    tr("No se alcanza la dirección local y la externa ({0}) usa HTTP sin cifrar. NetGrip no manda la sesión por Internet en claro: configura HTTPS en el router o usa Tailscale.", url)

private fun EndpointProbeResult.CertificateChanged.changeConfirmation(): UiState =
    UiState.CertificateConfirmation(host, actualFingerprint, previousFingerprint = expectedFingerprint)

private fun ApiResult.CertificateChanged.changeConfirmation(): UiState =
    UiState.CertificateConfirmation(host, actualFingerprint, previousFingerprint = expectedFingerprint)

/** Por que no se conecta cuando falta el permiso de red local. */
fun localNetworkPermissionMessage(): String =
    tr("NetGrip necesita el permiso de red local para hablar con el router. Pulsa Reintentar y acéptalo. Si ya lo denegaste, actívalo en Ajustes del sistema > Apps > NetGrip > Permisos.")

/** Con que credenciales trabaja la app contra el router actual. */
enum class DeviceAccess {
    NONE,
    /** Lee con un token viewer y cambia con un owner protegido por el bloqueo. */
    TOKENS_PROTECTED,
    /** Lee con un token viewer y cambia con un owner sin proteger. */
    TOKENS,
    /** Cookie de contrasena: caduca a las 12 horas. */
    COOKIE,
    /** Token owner de enlace todavia sin ordenar (sin red al conectar). */
    OWNER_TOKEN,
    /** Token de solo lectura. */
    VIEWER,
}
