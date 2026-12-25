package dev.gnacho.netgrip.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificateFingerprintStore
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.DefaultEndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.network.SelfSignedCertificatesUnsupportedException
import dev.gnacho.netgrip.core.network.platformEngine
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.dto.ExternalCandidateDto
import dev.gnacho.netgrip.discovery.RouterIdentityProbe
import dev.gnacho.netgrip.domain.sites.IdentityAnswer
import dev.gnacho.netgrip.domain.sites.IdentityRules
import dev.gnacho.netgrip.domain.errors.ServerErrorText
import dev.gnacho.netgrip.domain.fleet.FleetPairRules
import dev.gnacho.netgrip.domain.fleet.FleetSyncRules
import dev.gnacho.netgrip.domain.format.nowEpochSeconds
import dev.gnacho.netgrip.domain.sites.LocalNetworkRules
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.PairLinks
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
            when (val result = sessionManager.restoreWithResult(client, device.id)) {
                is ApiResult.Ok -> {
                    api = client
                    baseUrl = url
                    uiState = UiState.Ready
                    pendingLoginUrl = null
                    refreshAccess()
                    markSeen(device)
                    refreshDeviceInfo(client, device)
                    // Un nodo anadido en el panel mientras la app estaba
                    // cerrada entra aqui, con su token.
                    networkOfDevice(device.id)?.let { importFleetInto(client, it, announce = false, retryFailed = true) }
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
        // Sin cookie, 401 o ninguna direccion alcanzable: al login del router,
        // con la ultima direccion probada (la externa si la local no responde).
        api = null
        baseUrl = null
        pendingLoginUrl = attempted
        uiState = UiState.Idle
        reportBlocked(device, blocked, reached)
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
                pendingLoginUrl = sites.device(prompt.deviceId)?.url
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
    fun pair(rawLink: String) {
        if (uiState == UiState.Loading) return
        val target = PairLinks.parse(rawLink)
        if (target == null) {
            uiState = UiState.Error(INVALID_PAIR_LINK)
            return
        }
        linkPairing = false
        if (uiState is UiState.Error) uiState = UiState.Idle
        promptFromIntent = false
        pairPrompt = target
    }

    /** El [pairPrompt] vino de otra app: sus errores van a su propio dialogo. */
    private var promptFromIntent = false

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
                is EndpointProbeResult.CertificateConfirmationRequired -> {
                    pendingPair = PendingPair(target)
                    uiState = UiState.CertificateConfirmation(probe.host, probe.fingerprint)
                }
                is EndpointProbeResult.CertificateChanged -> {
                    pendingPair = PendingPair(target)
                    uiState = probe.changeConfirmation()
                }
                is EndpointProbeResult.Unsupported -> uiState = UiState.Error(probe.message)
                EndpointProbeResult.Unreachable -> uiState = UiState.RouterUnreachable
                EndpointProbeResult.InvalidUrl -> uiState = UiState.Error(tr("El enlace no trae una URL válida"))
            }
        }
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
                upsertDevice(device)
                refreshDeviceInfo(client, device, explicit = true)
                hydrateExternal(client, device.id)
                networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true) }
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
                networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true) }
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
                    networkOfDevice(device.id)?.let { importFleetInto(client, it, retryFailed = true) }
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
            val result = sessionManager.restoreWithResult(client, device.id)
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

    fun deleteNetwork(networkId: String) {
        val remaining = sites.networks.filterNot { it.id == networkId }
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

    /** Guarda el permiso del token con el que se acaba de entrar. */
    private suspend fun markTokenRole(deviceId: String, role: String?) {
        val clean = role?.takeIf { it.isNotBlank() } ?: return
        val owner = sites.networks.firstOrNull { net -> net.devices.any { it.id == deviceId } } ?: return
        val device = owner.devices.firstOrNull { it.id == deviceId } ?: return
        if (device.tokenRole == clean) return
        sites = sites.withDevice(owner.id, device.copy(tokenRole = clean))
        persist()
    }

    /** Rellena la dirección externa cuando el enlace no la traía (router antiguo). */
    private suspend fun hydrateExternal(client: NetGripApi, deviceId: String) {
        val device = sites.device(deviceId) ?: return
        if (device.externalUrl.isNotBlank()) return
        val external = client.externalAccess()
        if (external !is ApiResult.Ok) return
        val url = SiteRules.normalizeUrl(external.value.url)
        if (url.isBlank()) return
        setDeviceExternalUrl(deviceId, url)
    }

    /**
     * Añade a la red indicada los routers que el panel conoce en su flota y
     * que aún no están en ninguna red. Devuelve cuántos añadió, o -1 si la
     * lectura falló. Nunca guarda credenciales de la flota.
     */
    private suspend fun importFleetInto(
        client: NetGripApi,
        networkId: String,
        announce: Boolean = true,
        retryFailed: Boolean = false,
    ): Int {
        ensureSites()
        // Conectarse a mano o pulsar "importar" es una orden del usuario, y
        // puede venir justo despues de arreglar lo que fallaba: ahi se
        // reintenta todo sin esperar al backoff.
        if (retryFailed) {
            pairFailedAt = emptyMap()
            pairFailureKind = emptyMap()
        }
        val network = sites.network(networkId) ?: return 0
        val nodes = when (val result = client.fleet()) {
            is ApiResult.Ok -> result.value.nodes
            ApiResult.Unauthorized -> {
                onSessionExpired()
                return -1
            }
            else -> return -1
        }
        // Solo se piden tokens para nodos que aun no tienen uno guardado. Un
        // nodo recien anadido a la flota entra aqui la siguiente vez. Y de
        // esos, no se vuelve a pedir el que fallo hace poco: lo que falla aqui
        // (una contrasena que el gateway no guarda, un router apagado) no se
        // arregla en el minuto siguiente.
        val now = nowEpochSeconds()
        val missing = nodes.filterNot { nodeHasToken(it.address) }
        val askIds = FleetPairRules.idsToPair(missing.map { it.id }, pairFailedAt, now)
        val links = if (askIds.isEmpty()) {
            emptyMap()
        } else {
            when (val result = client.fleetPair(askIds, sessionManager.fleetTokenName())) {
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
                    result.value.nodes.associateBy { it.id }
                }
                // 403 si el movil entro como solo lectura, 404 si el panel es
                // viejo: se importan las direcciones y cada router pedira su
                // contrasena al abrirlo. Falla la peticion entera, asi que se
                // apuntan todos para no repetirla en el siguiente tic.
                else -> {
                    val kind = FleetPairRules.requestFailure(
                        status = (result as? ApiResult.HttpError)?.code,
                        reachable = result !is ApiResult.Unreachable,
                    )
                    pairFailedAt = pairFailedAt + askIds.associateWith { now }
                    pairFailureKind = pairFailureKind + askIds.associateWith { FleetPairRules.Issue(kind) }
                    emptyMap()
                }
            }
        }
        var added = 0
        var state = sites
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
        // vez de quedarse mudo apuntando a una direccion muerta.
        FleetSyncRules.reconcile(
            devices = (state.network(network.id)?.devices ?: emptyList()).map {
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
            val external = SiteRules.normalizeUrl(target?.externalUrl.orEmpty())
            val name = node.name.ifBlank { target?.name.orEmpty() }
            // El mismo router puede estar guardado en http y llegar ahora en
            // https: se conserva su id y su sesion en vez de duplicarlo.
            val existing = state.network(network.id)?.devices
                ?.firstOrNull { it.fleetNodeId.isNotBlank() && it.fleetNodeId == node.id }
                ?: state.deviceAtHost(network.id, host)
            if (existing != null) {
                // El token de la flota solo rellena un hueco: nunca sustituye
                // en silencio una sesion de propietario que ya habia (un token
                // owner o la cookie de entrar con contrasena). Un token viewer
                // viejo si se renueva, para poder editar.
                val fillToken = target != null && canTakeFleetToken(existing)
                // El nombre del panel es una etiqueta de gestion: si el
                // router ya se presento con su hostname, no se pisa. Solo se
                // rellena lo que falte. La direccion externa solo la pone la
                // flota en routers que dio de alta ella: es otro sitio al que
                // se manda la sesion, y en uno anadido a mano lo elige el
                // usuario.
                val updated = existing.copy(
                    name = existing.name.ifBlank { name },
                    externalUrl = if (existing.fromFleet) existing.externalUrl.ifBlank { external } else existing.externalUrl,
                    tokenRole = if (fillToken) "owner" else existing.tokenRole,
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
                    tokenRole = if (target != null) "owner" else "",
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
        // Solo se reemplaza lo que esta lectura puede saber: los nodos que ya
        // no estan en la flota no dejan un aviso colgado de antes.
        pairIssues = issues
        if (added > 0 && announce) {
            siteMessage = if (links.isEmpty() && missing.isNotEmpty()) {
                tr("Añadidos {0} routers. Para que no pidan contraseña, empareja el gateway como propietario.", added)
            } else {
                tr("Añadidos {0} routers de la flota", added)
            }
        }
        return added
    }

    /**
     * True si el dispositivo de ese host ya tiene un token de propietario.
     * Un token viewer (el que emitian las primeras versiones de la flota) no
     * vale: se renueva en la siguiente sincronizacion para poder editar.
     */
    private suspend fun nodeHasToken(address: String): Boolean {
        val host = SiteRules.hostOf(SiteRules.urlFromFleetAddress(address))
        if (host.isBlank()) return false
        val device = sites.networks.asSequence()
            .flatMap { it.devices.asSequence() }
            .firstOrNull { SiteRules.hostOf(it.url) == host }
            ?: return false
        return !canTakeFleetToken(device)
    }

    /**
     * True si un token de la flota puede ocupar la sesion de [device]: no
     * tiene ninguna, o la que tiene es un token que no es de propietario. Una
     * cookie de entrar con contrasena cuenta como sesion de propietario.
     */
    private suspend fun canTakeFleetToken(device: SavedDevice): Boolean {
        val token = sessionManager.deviceToken(device.id)
        if (!token.isNullOrBlank()) return device.tokenRole != "owner"
        return sessionManager.cookie(device.id).isNullOrBlank()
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
            device?.let { revokeTokens(client, it.id) }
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
     * Cierre por sesion caducada: un GET devolvio 401. No se llama al router
     * (ya no hay sesion) y se borra la cookie guardada para no reintentar con
     * un token muerto en el siguiente arranque.
     */
    fun onSessionExpired() {
        if (api == null) return
        val device = currentDevice
        pendingLogin = null
        viewModelScope.launch {
            sessionManager.forgetSession(device?.id ?: SessionManager.DEFAULT_PROFILE)
            api = null
            baseUrl = null
            uiState = UiState.Idle
            pendingLoginUrl = device?.url
        }
    }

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
        val result = if (client != null) {
            sessionManager.revokeDeviceTokens(client, deviceId)
        } else if (sessionManager.hasMintedTokens(deviceId)) {
            SessionManager.Revoke.FAILED
        } else {
            SessionManager.Revoke.NONE
        }
        if (result == SessionManager.Revoke.CANCELLED || result == SessionManager.Revoke.FAILED) {
            siteMessage = tr("Los tokens de este móvil siguen en el router. Puedes revocarlos en el panel web, en la tarjeta Móviles emparejados.")
        }
    }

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
        val updated = base.copy(
            name = hostname ?: base.name,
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
    private suspend fun upsertDevice(device: SavedDevice, networkOverride: String? = null) {
        var state = sites
        val owning = state.networks.firstOrNull { network -> network.devices.any { it.id == device.id } }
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
    tr("NetGrip necesita el permiso de red local para hablar con el router. ") +
        tr("Pulsa Reintentar y acéptalo. Si ya lo denegaste, actívalo en Ajustes del sistema > Apps > NetGrip > Permisos.")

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
