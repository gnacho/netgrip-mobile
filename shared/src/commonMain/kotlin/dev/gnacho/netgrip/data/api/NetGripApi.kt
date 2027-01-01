package dev.gnacho.netgrip.data.api

import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificateChangedException
import dev.gnacho.netgrip.core.network.SelfSignedCertificatesUnsupportedException
import dev.gnacho.netgrip.core.network.UnknownCertificateException
import dev.gnacho.netgrip.core.network.certificateValidationException
import dev.gnacho.netgrip.data.dto.AccessDto
import dev.gnacho.netgrip.data.dto.TokenCreatedDto
import dev.gnacho.netgrip.data.dto.TokenListDto
import dev.gnacho.netgrip.data.dto.TokenRequest
import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.data.dto.DisplayNameDto
import dev.gnacho.netgrip.data.dto.DisplayNameRequest
import dev.gnacho.netgrip.data.dto.ChangeJournalDto
import dev.gnacho.netgrip.data.dto.ChangeUndoResponse
import dev.gnacho.netgrip.data.dto.ClientBlockRequest
import dev.gnacho.netgrip.data.dto.ClientMetaDto
import dev.gnacho.netgrip.data.dto.ClientMetaRequest
import dev.gnacho.netgrip.data.dto.ClientReserveRequest
import dev.gnacho.netgrip.data.dto.ClientWriteResponseDto
import dev.gnacho.netgrip.data.dto.ClientsDto
import dev.gnacho.netgrip.data.dto.EnabledRequest
import dev.gnacho.netgrip.data.dto.EthPortsDto
import dev.gnacho.netgrip.data.dto.DiskCleanRequest
import dev.gnacho.netgrip.data.dto.DiskProbeDto
import dev.gnacho.netgrip.data.dto.FleetActionRowsDto
import dev.gnacho.netgrip.data.dto.FleetWifiDriftDto
import dev.gnacho.netgrip.data.dto.ThermalProbeDto
import dev.gnacho.netgrip.data.dto.FleetDto
import dev.gnacho.netgrip.data.dto.FleetAdoptRequest
import dev.gnacho.netgrip.data.dto.FleetDiscoveryConfigDto
import dev.gnacho.netgrip.data.dto.FleetAddRequest
import dev.gnacho.netgrip.data.dto.FleetIdRequest
import dev.gnacho.netgrip.data.dto.FleetRebootRequest
import dev.gnacho.netgrip.data.dto.FleetNodeDto
import dev.gnacho.netgrip.data.dto.FleetPairRequest
import dev.gnacho.netgrip.data.dto.FleetPairResponse
import dev.gnacho.netgrip.data.dto.FleetClaimConfirmRequest
import dev.gnacho.netgrip.data.dto.FleetClaimDto
import dev.gnacho.netgrip.data.dto.FleetClaimRequest
import dev.gnacho.netgrip.data.dto.FleetHandoverDto
import dev.gnacho.netgrip.data.dto.FleetHandoverRequest
import dev.gnacho.netgrip.data.dto.FleetEmptyRequest
import dev.gnacho.netgrip.data.dto.FleetLeaveDto
import dev.gnacho.netgrip.data.dto.FleetMemberTakeoverRequest
import dev.gnacho.netgrip.data.dto.FleetTakeoverDto
import dev.gnacho.netgrip.data.dto.FleetTakeoverRequest
import dev.gnacho.netgrip.data.dto.FleetPeersDto
import dev.gnacho.netgrip.data.dto.FleetStatusResponse
import dev.gnacho.netgrip.data.dto.EmailDto
import dev.gnacho.netgrip.data.dto.EmailSetRequest
import dev.gnacho.netgrip.data.dto.EmailTestDto
import dev.gnacho.netgrip.data.dto.EmptyRequest
import dev.gnacho.netgrip.data.dto.GuestConfigRequest
import dev.gnacho.netgrip.data.dto.GuestProbeDto
import dev.gnacho.netgrip.data.dto.HistoryDto
import dev.gnacho.netgrip.data.dto.IoTConfigRequest
import dev.gnacho.netgrip.data.dto.IoTProbeDto
import dev.gnacho.netgrip.data.dto.Ipv6Dto
import dev.gnacho.netgrip.data.dto.KernelCveDto
import dev.gnacho.netgrip.data.dto.LedEditDto
import dev.gnacho.netgrip.data.dto.LedsOffRequest
import dev.gnacho.netgrip.data.dto.NetworkWriteResponse
import dev.gnacho.netgrip.data.dto.LedDto
import dev.gnacho.netgrip.data.dto.LedsDto
import dev.gnacho.netgrip.data.dto.LogEntryDto
import dev.gnacho.netgrip.data.dto.LoginRequest
import dev.gnacho.netgrip.data.dto.LogsDto
import dev.gnacho.netgrip.data.dto.MdnsDto
import dev.gnacho.netgrip.data.dto.NtfyDto
import dev.gnacho.netgrip.data.dto.NtfySetRequest
import dev.gnacho.netgrip.data.dto.OkResponse
import dev.gnacho.netgrip.data.dto.ReleaseSupportDto
import dev.gnacho.netgrip.data.dto.TelegramDto
import dev.gnacho.netgrip.data.dto.TelegramSetRequest
import dev.gnacho.netgrip.data.dto.TelegramSetResponse
import dev.gnacho.netgrip.data.dto.PasswordChangeRequest
import dev.gnacho.netgrip.data.dto.DdnsDto
import dev.gnacho.netgrip.data.dto.ExternalAccessDto
import dev.gnacho.netgrip.data.dto.ConfigSnapshotDto
import dev.gnacho.netgrip.data.dto.DdnsForceRequest
import dev.gnacho.netgrip.data.dto.DiffsDto
import dev.gnacho.netgrip.data.dto.RollbackRequest
import dev.gnacho.netgrip.data.dto.RollbackResponse
import dev.gnacho.netgrip.data.dto.SnapshotsDto
import dev.gnacho.netgrip.data.dto.DiagnosticsOutcome
import dev.gnacho.netgrip.data.dto.DiagnosticsRunRequest
import dev.gnacho.netgrip.data.dto.DpiAppsDto
import dev.gnacho.netgrip.data.dto.DpiProbeDto
import dev.gnacho.netgrip.data.dto.DpiTimelineDto
import dev.gnacho.netgrip.data.dto.NlbwmonProbeDto
import dev.gnacho.netgrip.data.dto.NlbwmonTopDto
import dev.gnacho.netgrip.data.dto.ClientLimitEntryDto
import dev.gnacho.netgrip.data.dto.ClientLimitsProbeDto
import dev.gnacho.netgrip.data.dto.ClientLimitsSetRequest
import dev.gnacho.netgrip.data.dto.ClientLimitsWriteResponse
import dev.gnacho.netgrip.data.dto.InstallJobResponse
import dev.gnacho.netgrip.data.dto.ParentalProbeDto
import dev.gnacho.netgrip.data.dto.ParentalRuleDto
import dev.gnacho.netgrip.data.dto.QuotaDto
import dev.gnacho.netgrip.data.dto.QuotaProbeDto
import dev.gnacho.netgrip.data.dto.StorageMountRequest
import dev.gnacho.netgrip.data.dto.StorageProbeDto
import dev.gnacho.netgrip.data.dto.StorageUnmountRequest
import dev.gnacho.netgrip.data.dto.SelfTestDto
import dev.gnacho.netgrip.data.dto.OpenVpnDto
import dev.gnacho.netgrip.data.dto.RebootResponseDto
import dev.gnacho.netgrip.data.dto.RemoteAccessDto
import dev.gnacho.netgrip.data.dto.RemoteAccessRequest
import dev.gnacho.netgrip.data.dto.RemoteWriteResponse
import dev.gnacho.netgrip.data.dto.TailscaleDto
import dev.gnacho.netgrip.data.dto.TailscaleSetRequest
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.TimeSetRequest
import dev.gnacho.netgrip.data.dto.WireGuardDto
import dev.gnacho.netgrip.data.dto.ModeDto
import dev.gnacho.netgrip.data.dto.SelfUpdateDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleRequest
import dev.gnacho.netgrip.data.dto.SelfUpdateStatusDto
import dev.gnacho.netgrip.data.dto.SystemDto
import dev.gnacho.netgrip.data.dto.UpdateCheckDto
import dev.gnacho.netgrip.data.dto.UpgradeStatusDto
import dev.gnacho.netgrip.data.dto.VersionDto
import dev.gnacho.netgrip.data.dto.UpdateStartDto
import dev.gnacho.netgrip.data.dto.WanDto
import dev.gnacho.netgrip.data.dto.ConfirmIdRequest
import dev.gnacho.netgrip.data.dto.ConfirmStatusDto
import dev.gnacho.netgrip.data.dto.RadioEditRequest
import dev.gnacho.netgrip.data.dto.RadioWriteResponse
import dev.gnacho.netgrip.data.dto.BufferbloatHistoryDto
import dev.gnacho.netgrip.data.dto.BufferbloatResultDto
import dev.gnacho.netgrip.data.dto.SQMConfigRequest
import dev.gnacho.netgrip.data.dto.SQMProbeDto
import dev.gnacho.netgrip.data.dto.SQMWriteResponse
import dev.gnacho.netgrip.data.dto.WhoAmIDto
import dev.gnacho.netgrip.data.dto.WifiDto
import dev.gnacho.netgrip.data.dto.WifiEditRequest
import dev.gnacho.netgrip.data.dto.WifiScheduleDto
import dev.gnacho.netgrip.data.dto.WifiScheduleWriteResponse
import dev.gnacho.netgrip.data.dto.WifiSchedulesDto
import dev.gnacho.netgrip.data.dto.WifiWriteResponse
import dev.gnacho.netgrip.data.dto.WirelessRadioDto
import dev.gnacho.netgrip.data.dto.WolRequest
import dev.gnacho.netgrip.data.dto.WolResponseDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.plugins.api.createClientPlugin
import dev.gnacho.netgrip.core.network.ServerClock
import kotlin.concurrent.Volatile
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import dev.gnacho.netgrip.i18n.tr

/**
 * Cliente de la API REST de NetGrip para la app movil.
 *
 * Verificado en internal/server/server.go:
 *  - POST /api/login devuelve 204 y la sesion via Set-Cookie; 401 con
 *    credenciales incorrectas; 429 con Retry-After bajo rate limit; 502 si
 *    rpcd no responde.
 *  - GET /api/me devuelve 204 con sesion valida y 401 en caso contrario.
 *  - POST /api/logout revoca la sesion.
 *  - El resto de lecturas exigen sesion y responden 502 cuando ubus falla.
 *
 * Las escrituras se limitan a /api/clients/meta, /api/clients/block,
 * /api/clients/reserve y /api/wol (verificadas en internal/server/server.go y
 * internal/modules). Un non-2xx puede traer {"error":"..."}, que se conserva
 * en [ApiResult.HttpError.message] para mostrarlo, junto con rolled_back y
 * state cuando la escritura lleva healthcheck (ver parseHttpError).
 *
 * Los DTO viven en data/dto y son tolerantes: claves de mas se ignoran y los
 * campos opcionales del router tienen valor por defecto.
 */
class NetGripApi(
    engine: HttpClientEngine,
    private val baseUrl: String,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Reloj del router segun la cabecera Date de la ultima respuesta que la
     * trajo. Null hasta la primera; quien lo use cae al reloj del movil.
     */
    @Volatile
    var serverClock: ServerClock? = null
        private set

    private val client = HttpClient(engine) {
        expectSuccess = false
        // La API no redirige nunca. El unico 301 del router es el del puerto
        // 80 hacia HTTPS, y seguirlo mandaria la cookie o el token a otra
        // URL sin pasar por la sonda ni por la huella del certificado. Un 3xx
        // queda como error HTTP.
        followRedirects = false
        install(ContentNegotiation) {
            json(json)
        }
        // Puente del maestro de la flota (#144, gnacho/netgrip#1557). La
        // credencial del nodo viaja en su propia cabecera y la puerta remota
        // del maestro recibe el token del maestro. Lo que no lleva la marca
        // del nodo lo ha contestado el maestro: no dice nada del token del
        // nodo y no puede pasar por un 401 suyo, que lo borraria.
        install(
            createClientPlugin("FleetRelay") {
                onRequest { request, _ ->
                    val route = relay ?: return@onRequest
                    val node = request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotEmpty() }
                    request.headers.remove(HttpHeaders.Cookie)
                    request.headers.remove(HttpHeaders.Authorization)
                    request.headers.remove(RELAY_NODE_TOKEN)
                    request.headers.remove(RELAY_NODE_PIN)
                    node?.let { request.headers.append(RELAY_NODE_TOKEN, it) }
                    request.headers.append(HttpHeaders.Authorization, "Bearer ${route.managerToken}")
                    route.nodePin?.let { request.headers.append(RELAY_NODE_PIN, it) }
                }
                onResponse { response ->
                    if (relay == null || response.headers[RELAY_MARK] == "1") return@onResponse
                    val problem = runCatching {
                        json.parseToJsonElement(response.bodyAsText()).jsonObject["problem"]?.jsonPrimitive?.content
                    }.getOrNull()
                    relayProblem = problem
                    throw RelayRefusedException(response.status.value, problem)
                }
            },
        )
        install(
            createClientPlugin("ServerDate") {
                onResponse { response ->
                    ServerClock.fromDateHeader(response.headers[HttpHeaders.Date])?.let { serverClock = it }
                }
            },
        )
        // Las escrituras de invitados e IoT esperan a un healthcheck de hasta
        // 75 s en el router; el resto no necesita tanto.
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 30_000
            requestTimeoutMillis = 20_000
        }
    }

    /**
     * Ruta por el maestro de la flota, o null si se habla con el router
     * directamente. Se fija antes de restaurar la sesion del nodo.
     */
    @Volatile
    var relay: RelayRoute? = null
        private set

    /**
     * El codigo `problem` de la ultima respuesta del maestro que no llego al
     * nodo (node_outdated, node_unreachable...), para explicarlo.
     */
    @Volatile
    var relayProblem: String? = null
        private set

    /** Habla con el nodo a traves del maestro: la base ya es la del puente. */
    fun useRelay(route: RelayRoute) {
        relay = route
        relayProblem = null
    }

    /** Cookie de sesion en formato "nombre=valor". Se persiste cifrada. */
    var sessionCookie: String? = null
        private set

    /**
     * Token por dispositivo (`Authorization: Bearer`). Sustituye a la cookie
     * cuando la sesion viene de un enlace de emparejamiento: el router lo
     * valida y le aplica su rol, incluido el de solo lectura.
     */
    var bearerToken: String? = null
        private set

    /**
     * Rol que el router asigno a esta sesion: "owner" o "viewer". Lo dice
     * `/api/whoami`; el cliente lo usa para mostrarlo y para no mandar
     * escrituras que el router va a rechazar de todas formas.
     */
    var role: String? = null

    /** True cuando el router dice que esta sesion es de solo lectura. */
    val readOnly: Boolean get() = role == "viewer"

    fun restoreSessionCookie(cookie: String) {
        sessionCookie = cookie
    }

    /**
     * Token de propietario para las escrituras cuando las lecturas van con un
     * token viewer. Null: las escrituras usan la misma sesion que las lecturas.
     */
    var writeCredentials: WriteCredentials? = null
        private set

    /** Autentica con un token de dispositivo en vez de con cookie. */
    fun useToken(token: String) {
        bearerToken = token
        sessionCookie = null
        writeCredentials = null
    }

    /**
     * Lecturas con [readToken] (viewer, sin pedir nada) y escrituras con el
     * token owner que da [writes]. El rol pasa a owner: la app puede escribir,
     * aunque cada escritura pase antes por [writes].
     */
    fun useTokens(readToken: String, writes: WriteCredentials) {
        bearerToken = readToken
        sessionCookie = null
        writeCredentials = writes
        role = ROLE_OWNER
    }

    /**
     * POST /api/tokens: emite un token de dispositivo. El texto del token
     * solo viene en esta respuesta; el router guarda su hash.
     */
    suspend fun createToken(name: String, role: String): ApiResult<TokenCreatedDto> =
        postJson("/api/tokens", TokenRequest(name = name, role = role)) { json.decodeFromJsonElement(it) }

    /** GET /api/tokens: nombres y roles de los tokens del router (sin su texto). */
    suspend fun tokens(): ApiResult<TokenListDto> =
        getData("/api/tokens") { json.decodeFromJsonElement(it) }

    /** DELETE /api/tokens/{name}: revoca un token de dispositivo. */
    suspend fun deleteToken(name: String): ApiResult<Unit> = safeCall {
        val auth = when (val resolved = writeAuth(interactive = true)) {
            is WriteAuth.Stop -> return@safeCall resolved.result
            is WriteAuth.Use -> resolved
        }
        val response = client.delete("$baseUrl/api/tokens/${name.encodeURLPathPart()}") { writeHeader(auth) }
        when (response.status) {
            HttpStatusCode.NoContent, HttpStatusCode.OK -> ApiResult.Ok(Unit)
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> httpError(response)
        }
    }

    /**
     * Cierra en el router la sesion de la cookie (POST /api/logout) y la
     * olvida, sin tocar los tokens. Se usa tras cambiar la cookie por tokens:
     * no se deja viva una sesion que nadie va a usar.
     */
    suspend fun dropCookieSession(cookie: String) {
        if (sessionCookie == cookie) sessionCookie = null
        safeCall {
            client.post("$baseUrl/api/logout") { header(HttpHeaders.Cookie, cookie) }
            ApiResult.Ok(Unit)
        }
    }

    /** Quien es este cliente segun el router: owner o viewer. */
    suspend fun whoami(): ApiResult<WhoAmIDto> =
        getData("/api/whoami") { json.decodeFromJsonElement(it) }

    private fun <T> readOnlyRefusal(): ApiResult<T>? =
        if (readOnly) {
            ApiResult.HttpError(403, tr("Esta sesión es de solo lectura: el router rechaza los cambios"))
        } else {
            null
        }

    suspend fun login(username: String, password: String): ApiResult<Unit> = safeCall {
        val response = client.post("$baseUrl/api/login") {
            contentType(ContentType.Application.Json)
            // NetGrip usa root si el usuario va vacio
            setBody(LoginRequest(username.ifBlank { "root" }, password))
        }
        when (response.status) {
            HttpStatusCode.NoContent -> {
                val cookie = extractSessionCookie(response)
                if (cookie == null) {
                    ApiResult.Unknown(tr("login correcto pero sin cookie de sesion"))
                } else {
                    sessionCookie = cookie
                    ApiResult.Ok(Unit)
                }
            }
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> ApiResult.HttpError(response.status.value)
        }
    }

    /** Probe de sesion: 204 si la cookie sigue siendo valida. */
    suspend fun me(): ApiResult<Unit> = safeCall {
        val response = client.get("$baseUrl/api/me") { sessionHeader() }
        when (response.status) {
            HttpStatusCode.NoContent -> ApiResult.Ok(Unit)
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            else -> ApiResult.HttpError(response.status.value)
        }
    }

    suspend fun board(): ApiResult<BoardDto> =
        getData("/api/board") { json.decodeFromJsonElement(it) }

    suspend fun systemInfo(): ApiResult<SystemDto> =
        getData("/api/system") { json.decodeFromJsonElement(it) }

    suspend fun wan(): ApiResult<WanDto> =
        getData("/api/wan") { json.decodeFromJsonElement(it) }

    suspend fun mode(): ApiResult<ModeDto> =
        getData("/api/mode") { json.decodeFromJsonElement(it) }

    suspend fun clients(): ApiResult<ClientsDto> =
        getData("/api/clients") { json.decodeFromJsonElement(it) }

    suspend fun ethPorts(): ApiResult<EthPortsDto> =
        getData("/api/ethports") { json.decodeFromJsonElement(it) }

    suspend fun wifi(): ApiResult<WifiDto> =
        getData("/api/wifi") { json.decodeFromJsonElement(it) }

    /** /api/wireless responde un array desnudo, sin envoltorio. */
    suspend fun wireless(): ApiResult<List<WirelessRadioDto>> =
        getData("/api/wireless") { json.decodeFromJsonElement(it) }

    suspend fun access(): ApiResult<AccessDto> =
        getData("/api/access") { json.decodeFromJsonElement(it) }

    suspend fun mdns(): ApiResult<MdnsDto> =
        getData("/api/mdns") { json.decodeFromJsonElement(it) }

    suspend fun selfUpdate(): ApiResult<SelfUpdateDto> =
        getData("/api/selfupdate") { json.decodeFromJsonElement(it) }

    /**
     * GET /api/logs. [lines] lo acota el servidor (200 por defecto, maximo
     * 1000) y [filter] es un texto, no una expresion regular: se aplica en Go.
     */
    suspend fun logs(lines: Int = 200, filter: String = ""): ApiResult<LogsDto> {
        val query = StringBuilder("/api/logs?lines=").append(lines)
        if (filter.isNotBlank()) query.append("&filter=").append(filter.encodeURLParameter())
        return getData(query.toString()) { json.decodeFromJsonElement(it) }
    }

    /** GET /api/leds: inventario de los LEDs configurados, solo lectura. */
    suspend fun leds(): ApiResult<LedsDto> =
        getData("/api/leds") { json.decodeFromJsonElement(it) }

    /** GET /api/leds/edit: el mismo inventario, con lo que el editor permite. */
    suspend fun ledsEdit(): ApiResult<LedEditDto> =
        getData("/api/leds/edit") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/leds/edit con solo `off`: apaga todas las luces o las
     * restaura. La app no manda patches por LED, eso se queda en el panel.
     */
    suspend fun setLedsOff(off: Boolean): ApiResult<NetworkWriteResponse<LedEditDto>> =
        postJson("/api/leds/edit", LedsOffRequest(off)) { json.decodeFromJsonElement(it) }

    /**
     * GET /api/kernel-cve: fallos conocidos del kernel en marcha, comparados
     * con la tabla del panel (sin salir a Internet).
     */
    suspend fun kernelCve(): ApiResult<KernelCveDto> =
        getData("/api/kernel-cve") { json.decodeFromJsonElement(it) }

    /** GET /api/release-support: si la serie de OpenWrt sigue mantenida. */
    suspend fun releaseSupport(): ApiResult<ReleaseSupportDto> =
        getData("/api/release-support") { json.decodeFromJsonElement(it) }

    /** GET /api/time: zona, NTP y la hora que ve el router. */
    suspend fun time(): ApiResult<TimeDto> =
        getData("/api/time") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/time. El panel aplica zona y servidor NTP como escrituras UCI
     * allowlistadas y recarga el reloj, asi que no arma ventana de confirmacion.
     */
    suspend fun setTime(request: TimeSetRequest): ApiResult<NetworkWriteResponse<TimeDto>> =
        postJson("/api/time", request) { json.decodeFromJsonElement(it) }

    /** POST /api/mdns: enciende o apaga umdns. */
    suspend fun setMdns(enabled: Boolean): ApiResult<NetworkWriteResponse<MdnsDto>> =
        postJson("/api/mdns", EnabledRequest(enabled)) { json.decodeFromJsonElement(it) }

    /** GET /api/ipv6: estado de IPv6 en este router. */
    suspend fun ipv6(): ApiResult<Ipv6Dto> =
        getData("/api/ipv6") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/ipv6. El router hace snapshot y healthcheck y revierte solo si
     * la red se cae, por eso se pide con timeout largo y la app se limita a
     * contar el veredicto que devuelve.
     */
    suspend fun setIpv6(enabled: Boolean): ApiResult<NetworkWriteResponse<Ipv6Dto>> =
        postJson("/api/ipv6", EnabledRequest(enabled), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/fleet: routers del fleet del panel, para importarlos como dispositivos. */
    suspend fun fleet(): ApiResult<FleetDto> =
        getData("/api/fleet") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/fleet/check: el panel entra en [id] y devuelve version y
     * alcanzabilidad frescas. El telefono no puede sondearlo por su cuenta.
     */
    suspend fun fleetCheck(id: String): ApiResult<FleetNodeDto> =
        postJson("/api/fleet/check", FleetIdRequest(id), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/fleet/reboot: reinicia todos los nodos, uno a uno. El router
     * de cada fila dice lo suyo; el que se corta al reiniciar queda como
     * "unconfirmed", no como fallo.
     */
    suspend fun rebootFleet(): ApiResult<FleetActionRowsDto> =
        postJson("/api/fleet/reboot", FleetRebootRequest(all = true, ids = emptyList()), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** POST /api/fleet/check-all: el panel comprueba todos en paralelo. */
    suspend fun fleetCheckAll(): ApiResult<FleetDto> =
        postJson("/api/fleet/check-all", EmptyRequest(), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/fleet/update: el panel manda al peer actualizar su panel. La
     * respuesta solo dice que la orden salio; que haya funcionado se comprueba
     * despues con /api/fleet/check.
     */
    suspend fun fleetUpdate(id: String): ApiResult<FleetStatusResponse> =
        postJson("/api/fleet/update", FleetIdRequest(id), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/fleet/pair: el maestro emite un token por nodo con la
     * contrasena de flota que ya guarda. Con [role] owner hace falta el token
     * de propietario; nunca salta el bloqueo del movil ([interactive] false
     * por defecto): la flota se sincroniza sola cada minuto.
     */
    suspend fun fleetPair(
        ids: List<String> = emptyList(),
        name: String = "netgrip-mobile",
        role: String = "owner",
        interactive: Boolean = false,
        replace: Boolean = false,
    ): ApiResult<FleetPairResponse> =
        postJson(
            "/api/fleet/pair",
            FleetPairRequest(ids = ids, name = name, role = role, replace = replace),
            longRunning = true,
            interactive = interactive,
        ) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/fleet/pair con role viewer y la credencial de LECTURA: el
     * maestro acepta un token viewer aqui (netgrip#1495) y devuelve tokens
     * viewer. No toca el token owner, asi que no pide nada. Un panel anterior
     * contesta 403 a un viewer.
     */
    suspend fun fleetPairViewer(ids: List<String>, name: String, replace: Boolean = false): ApiResult<FleetPairResponse> =
        postJson(
            "/api/fleet/pair",
            FleetPairRequest(ids = ids, name = name, role = "viewer", replace = replace),
            longRunning = true,
            readSession = true,
        ) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/fleet/takeover: con el maestro caido, este router toma la
     * gestion tras su claim. Los miembros siguen al viejo hasta que se
     * introduce su contrasena ([fleetTakeOverMember]).
     */
    suspend fun fleetTakeover(code: String, confirm: String): ApiResult<FleetTakeoverDto> =
        postJson("/api/fleet/takeover", FleetTakeoverRequest(code, confirm)) { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/address con password, en el maestro: toma un miembro. */
    suspend fun fleetTakeOverMember(request: FleetMemberTakeoverRequest): ApiResult<FleetStatusResponse> =
        postJson("/api/fleet/address", request, longRunning = true) { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/leave: un maestro sustituido pasa a miembro. */
    suspend fun fleetLeave(): ApiResult<FleetLeaveDto> =
        postJson("/api/fleet/leave", FleetEmptyRequest()) { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/claim: este router pide ser el maestro y da un codigo. */
    suspend fun fleetClaim(fromAddress: String = ""): ApiResult<FleetClaimDto> =
        postJson("/api/fleet/claim", FleetClaimRequest(fromAddress)) { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/claim/confirm: flota sin maestro, segundo paso en el mismo router. */
    suspend fun fleetClaimConfirm(code: String): ApiResult<FleetStatusResponse> =
        postJson("/api/fleet/claim/confirm", FleetClaimConfirmRequest(code)) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/fleet/handover, en el maestro actual: entrega la flota al
     * router que hizo el claim. El maestro habla con el otro router, por eso
     * va con el plazo largo.
     */
    suspend fun fleetHandover(request: FleetHandoverRequest): ApiResult<FleetHandoverDto> =
        postJson("/api/fleet/handover", request, longRunning = true) { json.decodeFromJsonElement(it) }

    /** GET /api/fleet/discovered: peers que se anuncian y no estan adoptados. */
    suspend fun fleetDiscovered(): ApiResult<FleetPeersDto> =
        getData("/api/fleet/discovered") { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/adopt: verifica credenciales en el peer y lo añade. */
    suspend fun fleetAdopt(request: FleetAdoptRequest): ApiResult<FleetStatusResponse> =
        postJson("/api/fleet/adopt", request, longRunning = true) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/fleet: alta directa de un nodo, sin descubrimiento y sin
     * comprobar nada. Hay que seguir con [fleetTakeOverMember] para darle la
     * contrasena (ese si entra en el router) o con [fleetRemove] si falla.
     */
    suspend fun fleetAdd(request: FleetAddRequest): ApiResult<FleetStatusResponse> =
        postJson("/api/fleet", request) { json.decodeFromJsonElement(it) }

    /** DELETE /api/fleet con {"id"}: saca un nodo de la flota del maestro. */
    suspend fun fleetRemove(id: String): ApiResult<FleetStatusResponse> =
        safeCall {
            readOnlyRefusal<FleetStatusResponse>()?.let { return@safeCall it }
            val auth = when (val resolved = writeAuth(interactive = true)) {
                is WriteAuth.Stop -> return@safeCall resolved.result
                is WriteAuth.Use -> resolved
            }
            val response = client.delete("$baseUrl/api/fleet") {
                contentType(ContentType.Application.Json)
                writeHeader(auth)
                setBody(FleetIdRequest(id))
            }
            when (response.status) {
                HttpStatusCode.OK -> ApiResult.Ok(json.decodeFromJsonElement(response.body<JsonElement>()))
                HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
                HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
                else -> httpError(response)
            }
        }

    /** GET /api/fleet/discovery-config. */
    suspend fun fleetDiscoveryConfig(): ApiResult<FleetDiscoveryConfigDto> =
        getData("/api/fleet/discovery-config") { json.decodeFromJsonElement(it) }

    /** POST /api/fleet/discovery-config. */
    suspend fun setFleetDiscoveryConfig(enabled: Boolean): ApiResult<FleetDiscoveryConfigDto> =
        postJson("/api/fleet/discovery-config", FleetDiscoveryConfigDto(enabled)) {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/storage: discos y servicios de almacenamiento del router. */
    suspend fun storage(): ApiResult<StorageProbeDto> =
        getData("/api/storage") { json.decodeFromJsonElement(it) }

    /** GET /api/disk: que ocupa el overlay, por consumidor. */
    suspend fun disk(): ApiResult<DiskProbeDto> =
        getData("/api/disk") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/disk/clean: limpia un consumidor y devuelve el probe ya
     * releido, asi que la app pinta lo que quedo, no lo que esperaba.
     */
    suspend fun cleanDisk(id: String): ApiResult<DiskProbeDto> =
        postJson("/api/disk/clean", DiskCleanRequest(id)) { json.decodeFromJsonElement(it) }

    /** GET /api/thermal: sondas, ventilador y disipadores del router. */
    suspend fun thermal(): ApiResult<ThermalProbeDto> =
        getData("/api/thermal") { json.decodeFromJsonElement(it) }

    /** GET /api/fleet/wifi-drift: si todos los nodos sirven el mismo WiFi. */
    suspend fun fleetWifiDrift(): ApiResult<FleetWifiDriftDto> =
        getData("/api/fleet/wifi-drift") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/storage/mount: monta [device] en [target] y deja la entrada de
     * fstab. Devuelve el probe ya releido, asi que no hace falta otra lectura.
     */
    suspend fun mountStorage(request: StorageMountRequest): ApiResult<StorageProbeDto> =
        postJson("/api/storage/mount", request, longRunning = true) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/storage/unmount: desmonta y quita la entrada de fstab. El
     * router solo lo acepta si el montaje lo creo el panel.
     */
    suspend fun unmountStorage(target: String): ApiResult<StorageProbeDto> =
        postJson("/api/storage/unmount", StorageUnmountRequest(target), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/clients/meta: nombres y tipos asignados a mano. */
    suspend fun clientMeta(): ApiResult<ClientMetaDto> =
        getData("/api/clients/meta") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/clients/meta. Reemplaza la ficha completa del cliente: con
     * nombre y tipo vacios se borra el override (el servidor elimina la MAC
     * del mapa). Devuelve el mapa actualizado.
     */
    suspend fun setClientMeta(mac: String, name: String, deviceType: String): ApiResult<ClientMetaDto> =
        postJson("/api/clients/meta", ClientMetaRequest(mac, name, deviceType)) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/clients/block. [type] es "wifi" o "cable" y [band] "" o una
     * banda del payload /api/clients. Solo se llama desde acciones
     * confirmadas y nunca con un cliente self o no blockable.
     */
    suspend fun blockClient(
        mac: String,
        type: String,
        band: String,
        blocked: Boolean,
    ): ApiResult<ClientWriteResponseDto> =
        postJson("/api/clients/block", ClientBlockRequest(mac, type, band, blocked)) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/clients/reserve. Solo para fijar la IP actual del cliente o
     * para quitar una reserva existente.
     */
    suspend fun reserveClient(mac: String, ip: String, reserved: Boolean): ApiResult<ClientWriteResponseDto> =
        postJson("/api/clients/reserve", ClientReserveRequest(mac, ip, reserved)) {
            json.decodeFromJsonElement(it)
        }

    /**
     * POST /api/system/display-name: el nombre visible del router, guardado en
     * el propio router. Vacio vuelve al hostname. Solo propietario; un router
     * sin esta funcion contesta 404.
     */
    suspend fun setDisplayName(name: String): ApiResult<DisplayNameDto> =
        postJson("/api/system/display-name", DisplayNameRequest(name)) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/reboot. Responde antes de reiniciar; a partir de ahi la sesion
     * puede morir y la app tiene que sondear /api/me hasta que vuelva.
     */
    suspend fun reboot(): ApiResult<RebootResponseDto> =
        postJson("/api/reboot", EmptyRequest()) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/password. Responde 204 y mata TODAS las sesiones del panel,
     * incluida la de esta app: despues hay que volver a entrar.
     */
    suspend fun changePassword(current: String, next: String): ApiResult<Unit> = safeCall {
        readOnlyRefusal<Unit>()?.let { return@safeCall it }
        val auth = when (val resolved = writeAuth(interactive = true)) {
            is WriteAuth.Stop -> return@safeCall resolved.result
            is WriteAuth.Use -> resolved
        }
        val response = client.post("$baseUrl/api/password") {
            contentType(ContentType.Application.Json)
            writeHeader(auth)
            setBody(PasswordChangeRequest(current, next))
        }
        when (response.status) {
            HttpStatusCode.NoContent, HttpStatusCode.OK -> ApiResult.Ok(Unit)
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> httpError(response)
        }
    }

    /** POST /api/wol: paquete magico, no persiste nada en el router. */
    suspend fun wakeOnLan(mac: String): ApiResult<WolResponseDto> =
        postJson("/api/wol", WolRequest(mac)) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/wifi. Solo se llama desde el editor de una red, con
     * confirmacion previa y con [WifiEditRequest.confirm] para que el router
     * arme su ventana de auto-reversion.
     */
    suspend fun setWifi(edit: WifiEditRequest): ApiResult<WifiWriteResponse> =
        postJson("/api/wifi", edit) { json.decodeFromJsonElement(it) }

    /** POST /api/wifi/radio: canal de una radio, con healthcheck y rollback. */
    suspend fun setWifiRadio(edit: RadioEditRequest): ApiResult<RadioWriteResponse> =
        postJson("/api/wifi/radio", edit) { json.decodeFromJsonElement(it) }

    /** GET /api/config/confirm: ventana de reversion pendiente, si la hay. */
    suspend fun confirmStatus(): ApiResult<ConfirmStatusDto> =
        getData("/api/config/confirm") { json.decodeFromJsonElement(it) }

    /** GET /api/guestwifi: red de invitados, solo lectura. */
    suspend fun guestWifi(): ApiResult<GuestProbeDto> =
        getData("/api/guestwifi") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/guestwifi. El router hace snapshot y healthcheck, que puede
     * tardar hasta 75 s: se pide con timeout largo en vez de cortar antes.
     */
    suspend fun setGuestWifi(cfg: GuestConfigRequest): ApiResult<NetworkWriteResponse<GuestProbeDto>> =
        postJson("/api/guestwifi", cfg, longRunning = true) { json.decodeFromJsonElement(it) }

    /** GET /api/iotwifi: SSID de dispositivos IoT. */
    suspend fun iotWifi(): ApiResult<IoTProbeDto> =
        getData("/api/iotwifi") { json.decodeFromJsonElement(it) }

    /** POST /api/iotwifi, con el mismo healthcheck que invitados. */
    suspend fun setIoTWifi(cfg: IoTConfigRequest): ApiResult<NetworkWriteResponse<IoTProbeDto>> =
        postJson("/api/iotwifi", cfg, longRunning = true) { json.decodeFromJsonElement(it) }

    /** GET /api/config/snapshots: copias guardadas en el router. */
    suspend fun snapshots(): ApiResult<SnapshotsDto> =
        getData("/api/config/snapshots") { json.decodeFromJsonElement(it) }

    /** POST /api/config/snapshot: guarda una copia de la configuracion UCI. */
    suspend fun createSnapshot(): ApiResult<ConfigSnapshotDto> =
        postJson("/api/config/snapshot", EmptyRequest()) { json.decodeFromJsonElement(it) }

    /** GET /api/config/diff: que cambia entre una copia y la configuracion actual. */
    suspend fun diffSnapshotWithCurrent(from: String): ApiResult<DiffsDto> =
        getData("/api/config/diff?from=${from.encodeURLParameter()}&to=current") {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/sqm: estado de SQM tal como lo ve el router. */
    suspend fun sqm(): ApiResult<SQMProbeDto> =
        getData("/api/sqm") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/sqm: aplica tasas y perfil. El router puede devolver 500 con
     * `rolled_back` y su motivo; la app lo ensena tal cual.
     */
    suspend fun setSqm(config: SQMConfigRequest): ApiResult<SQMWriteResponse> =
        postJson("/api/sqm", config) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/sqm/test: mide el lag bajo carga. Tarda decenas de segundos,
     * asi que usa el timeout largo de las escrituras costosas.
     */
    suspend fun runBufferbloatTest(): ApiResult<BufferbloatResultDto> =
        postJson("/api/sqm/test", EmptyRequest(), longRunning = true) { json.decodeFromJsonElement(it) }

    /** GET /api/sqm/history: las ultimas mediciones que guarda el router. */
    suspend fun bufferbloatHistory(): ApiResult<BufferbloatHistoryDto> =
        getData("/api/sqm/history") { json.decodeFromJsonElement(it) }

    /** POST /api/config/rollback: restaura una copia y recarga la red. */
    suspend fun rollbackSnapshot(id: String): ApiResult<RollbackResponse> =
        postJson("/api/config/rollback", RollbackRequest(id), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** DELETE /api/config/snapshot? Solo se llama con confirmacion. */
    suspend fun deleteSnapshot(id: String): ApiResult<Unit> = safeCall {
        readOnlyRefusal<Unit>()?.let { return@safeCall it }
        val auth = when (val resolved = writeAuth(interactive = true)) {
            is WriteAuth.Stop -> return@safeCall resolved.result
            is WriteAuth.Use -> resolved
        }
        val response = client.delete("$baseUrl/api/config/snapshot?id=${id.encodeURLParameter()}") {
            writeHeader(auth)
        }
        when (response.status) {
            HttpStatusCode.NoContent, HttpStatusCode.OK -> ApiResult.Ok(Unit)
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> httpError(response)
        }
    }

    /** GET /api/diagnostics/selftest: comprobacion de gateway, WAN, DNS y NTP. */
    suspend fun selfTest(): ApiResult<SelfTestDto> =
        getData("/api/diagnostics/selftest") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/diagnostics. Cada prueba tarda lo suyo (ping hasta 15 s,
     * traceroute hasta 30 s): se pide con timeout largo.
     */
    suspend fun runDiagnostics(
        test: String,
        host: String = "",
        count: Int = 0,
        query: String = "",
        resolver: String = "",
        port: Int = 0,
    ): ApiResult<DiagnosticsOutcome> = postJson(
        "/api/diagnostics",
        DiagnosticsRunRequest(test, host, count, query, resolver, port),
        longRunning = true,
    ) { element ->
        when (test) {
            "ping" -> DiagnosticsOutcome.Ping(json.decodeFromJsonElement(element))
            "traceroute" -> DiagnosticsOutcome.Trace(json.decodeFromJsonElement(element))
            "dns" -> DiagnosticsOutcome.Dns(json.decodeFromJsonElement(element))
            else -> DiagnosticsOutcome.Tcp(json.decodeFromJsonElement(element))
        }
    }

    /** GET /api/telegram: configuracion con el token enmascarado. */
    suspend fun telegram(): ApiResult<TelegramDto> =
        getData("/api/telegram") { json.decodeFromJsonElement(it) }

    /** POST /api/telegram: el router valida el bot contra Telegram. */
    suspend fun setTelegram(req: TelegramSetRequest): ApiResult<TelegramSetResponse> =
        postJson("/api/telegram", req, longRunning = true) { json.decodeFromJsonElement(it) }

    /** POST /api/telegram/test: envia un mensaje de prueba. */
    suspend fun testTelegram(): ApiResult<OkResponse> =
        postJson("/api/telegram/test", EmptyRequest(), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/ntfy. */
    /** GET /api/email: configuracion SMTP, con la contrasena enmascarada. */
    suspend fun email(): ApiResult<EmailDto> =
        getData("/api/email") { json.decodeFromJsonElement(it) }

    /** POST /api/email: guarda. Un password vacio conserva el guardado. */
    suspend fun setEmail(request: EmailSetRequest): ApiResult<EmailDto> =
        postJson("/api/email", request) { json.decodeFromJsonElement(it) }

    /** POST /api/email/test: manda un correo con la configuracion guardada. */
    suspend fun testEmail(): ApiResult<EmailTestDto> =
        postJson("/api/email/test", EmptyRequest()) { json.decodeFromJsonElement(it) }

    suspend fun ntfy(): ApiResult<NtfyDto> =
        getData("/api/ntfy") { json.decodeFromJsonElement(it) }

    /** POST /api/ntfy. */
    suspend fun setNtfy(req: NtfySetRequest): ApiResult<OkResponse> =
        postJson("/api/ntfy", req) { json.decodeFromJsonElement(it) }

    /** POST /api/ntfy/test: publica un mensaje de prueba en el topic. */
    suspend fun testNtfy(): ApiResult<OkResponse> =
        postJson("/api/ntfy/test", EmptyRequest(), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /** GET /api/tailscale: estado del nodo Tailscale del router. */
    suspend fun tailscale(): ApiResult<TailscaleDto> =
        getData("/api/tailscale") { json.decodeFromJsonElement(it) }

    /** POST /api/tailscale: arranca o para el nodo Tailscale. */
    suspend fun setTailscale(enabled: Boolean): ApiResult<RemoteWriteResponse<TailscaleDto>> =
        postJson("/api/tailscale", TailscaleSetRequest(enabled)) { json.decodeFromJsonElement(it) }

    /** GET /api/wireguard: servidor WireGuard y sus peers, solo lectura. */
    suspend fun wireGuard(): ApiResult<WireGuardDto> =
        getData("/api/wireguard") { json.decodeFromJsonElement(it) }

    /** GET /api/openvpn: servidor OpenVPN, solo lectura. */
    suspend fun openVpn(): ApiResult<OpenVpnDto> =
        getData("/api/openvpn") { json.decodeFromJsonElement(it) }

    /** GET /api/ddns: entradas de nombre dinamico. */
    suspend fun ddns(): ApiResult<DdnsDto> =
        getData("/api/ddns") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/ddns/force. Con [section] vacia actualiza todas las entradas,
     * que es lo que ofrece la pantalla. Tarda: el router llama al proveedor.
     */
    suspend fun forceDdns(section: String = ""): ApiResult<RemoteWriteResponse<DdnsDto>> =
        postJson("/api/ddns/force", DdnsForceRequest(section), longRunning = true) {
            json.decodeFromJsonElement(it)
        }

    /**
     * GET /api/external-access: direccion del panel desde fuera de la LAN y
     * los nombres que la pueden servir (WireGuard primero, luego DDNS).
     */
    suspend fun externalAccess(): ApiResult<ExternalAccessDto> =
        getData("/api/external-access") { json.decodeFromJsonElement(it) }

    /** GET /api/remoteaccess: que puertos de la WAN aceptan conexiones. */
    suspend fun remoteAccess(): ApiResult<RemoteAccessDto> =
        getData("/api/remoteaccess") { json.decodeFromJsonElement(it) }

    /** POST /api/remoteaccess: abre o cierra un permiso de la WAN. */
    suspend fun setRemoteAccess(req: RemoteAccessRequest): ApiResult<RemoteWriteResponse<RemoteAccessDto>> =
        postJson("/api/remoteaccess", req) { json.decodeFromJsonElement(it) }

    /** GET /api/update: estado del firmware segun `owut check`. */
    suspend fun updateCheck(): ApiResult<UpdateCheckDto> =
        getData("/api/update") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/update. El router descarga el firmware, lo instala y se
     * reinicia: la respuesta solo dice que empezo.
     */
    suspend fun startFirmwareUpdate(): ApiResult<UpdateStartDto> =
        postJson("/api/update", EmptyRequest(confirm = true)) { json.decodeFromJsonElement(it) }

    /** GET /api/update/status: si owut sigue trabajando y por donde va. */
    suspend fun firmwareUpgradeStatus(): ApiResult<UpgradeStatusDto> =
        getData("/api/update/status") { json.decodeFromJsonElement(it) }

    /** GET /api/version: version del panel que responde ahora mismo. */
    suspend fun version(): ApiResult<VersionDto> =
        getData("/api/version") { json.decodeFromJsonElement(it) }

    /** GET /api/selfupdate/status: fase y progreso del panel. */
    suspend fun selfUpdateStatus(): ApiResult<SelfUpdateStatusDto> =
        getData("/api/selfupdate/status") { json.decodeFromJsonElement(it) }

    /** POST /api/selfupdate: descarga y reinicia el panel. */
    suspend fun startSelfUpdate(): ApiResult<SelfUpdateStatusDto> =
        postJson("/api/selfupdate", EmptyRequest(confirm = true)) { json.decodeFromJsonElement(it) }

    /** GET /api/selfupdate/schedule: programacion del panel. */
    suspend fun selfUpdateSchedule(): ApiResult<SelfUpdateScheduleDto> =
        getData("/api/selfupdate/schedule") { json.decodeFromJsonElement(it) }

    /** PUT /api/selfupdate/schedule: solo los campos que cambian. */
    suspend fun setSelfUpdateSchedule(req: SelfUpdateScheduleRequest): ApiResult<SelfUpdateScheduleDto> =
        putJson("/api/selfupdate/schedule", req) { json.decodeFromJsonElement(it) }

    /** GET /api/wifischedule: horario de cada interfaz WiFi. */
    suspend fun wifiSchedules(): ApiResult<WifiSchedulesDto> =
        getData("/api/wifischedule") { json.decodeFromJsonElement(it) }

    /** POST /api/wifischedule: guarda el horario de una interfaz. */
    suspend fun setWifiSchedule(schedule: WifiScheduleDto): ApiResult<WifiScheduleWriteResponse> =
        postJson("/api/wifischedule", schedule) { json.decodeFromJsonElement(it) }

    /** POST /api/config/confirm: conserva los cambios aplicados. */
    suspend fun keepConfirm(id: String): ApiResult<ConfirmStatusDto> =
        postJson("/api/config/confirm", ConfirmIdRequest(id)) { json.decodeFromJsonElement(it) }

    /** POST /api/config/confirm/rollback: deshace los cambios aplicados. */
    suspend fun revertConfirm(id: String): ApiResult<ConfirmStatusDto> =
        postJson("/api/config/confirm/rollback", ConfirmIdRequest(id)) { json.decodeFromJsonElement(it) }

    /** GET /api/changes: historial de cambios arriesgados, el ultimo primero. */
    suspend fun changes(): ApiResult<ChangeJournalDto> =
        getData("/api/changes") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/changes/undo: devuelve la config que una entrada piso. El
     * router lo aplica por la ventana de confirmacion, asi que deshacer es
     * tan recuperable como lo fue guardar.
     */
    suspend fun undoChange(id: String): ApiResult<ChangeUndoResponse> =
        postJson("/api/changes/undo", ConfirmIdRequest(id)) { json.decodeFromJsonElement(it) }
    /** Historico de 24 h del puente LAN. Contadores acumulados, no tasas. */
    suspend fun history(): ApiResult<HistoryDto> =
        getData("/api/history") { json.decodeFromJsonElement(it) }

    /** GET /api/nlbwmon: estado del contable por flujo del router. */
    suspend fun nlbwmon(): ApiResult<NlbwmonProbeDto> =
        getData("/api/nlbwmon") { json.decodeFromJsonElement(it) }

    /**
     * GET /api/nlbwmon/top: dispositivos y protocolos que mas movieron.
     * Listas vacias cuando nlbwmon no esta instalado.
     */
    suspend fun nlbwmonTop(): ApiResult<NlbwmonTopDto> =
        getData("/api/nlbwmon/top") { json.decodeFromJsonElement(it) }

    /** GET /api/dpi: protocolos vistos por nDPI, solo lectura. */
    suspend fun dpi(): ApiResult<DpiProbeDto> =
        getData("/api/dpi") { json.decodeFromJsonElement(it) }

    /** GET /api/dpi/apps: aplicaciones identificadas por netifyd. */
    suspend fun dpiApps(): ApiResult<DpiAppsDto> =
        getData("/api/dpi/apps") { json.decodeFromJsonElement(it) }

    /** GET /api/dpi/timeline: cubos de 5 minutos de las ultimas 24 h. */
    suspend fun dpiTimeline(): ApiResult<DpiTimelineDto> =
        getData("/api/dpi/timeline") { json.decodeFromJsonElement(it) }

    /** GET /api/quotas: topes de datos por dispositivo y su consumo. */
    suspend fun quotas(): ApiResult<QuotaProbeDto> =
        getData("/api/quotas") { json.decodeFromJsonElement(it) }

    /** POST /api/quotas: crea o reemplaza el tope de un dispositivo. */
    suspend fun setQuota(quota: QuotaDto): ApiResult<QuotaProbeDto> =
        postJson("/api/quotas", quota) { json.decodeFromJsonElement(it) }

    /** DELETE /api/quotas: quita el tope de [mac]. */
    suspend fun deleteQuota(mac: String): ApiResult<QuotaProbeDto> =
        deleteData("/api/quotas?mac=${mac.encodeURLParameter()}") { json.decodeFromJsonElement(it) }

    /** GET /api/client-limits: limite de bajada y subida por dispositivo. */
    suspend fun clientLimits(): ApiResult<ClientLimitsProbeDto> =
        getData("/api/client-limits") { json.decodeFromJsonElement(it) }

    /**
     * POST /api/client-limits: sustituye el conjunto entero de limites, en
     * Mbit/s. Un 500 trae el motivo, por ejemplo que falta tc.
     */
    suspend fun setClientLimits(limits: List<ClientLimitEntryDto>): ApiResult<ClientLimitsWriteResponse> =
        postJson("/api/client-limits", ClientLimitsSetRequest(limits)) { json.decodeFromJsonElement(it) }

    /**
     * POST /api/client-limits/install: arranca la instalacion de tc y de los
     * modulos de colas. Solo para el propietario; el progreso se lee de
     * [installJob].
     */
    suspend fun installClientLimits(): ApiResult<InstallJobResponse> =
        postJson("/api/client-limits/install", EmptyRequest()) { json.decodeFromJsonElement(it) }

    /** GET /api/wizard/job: progreso del trabajo de instalacion de paquetes. */
    suspend fun installJob(): ApiResult<InstallJobResponse> =
        getData("/api/wizard/job") { json.decodeFromJsonElement(it) }

    /** GET /api/parental: horarios de bloqueo por dispositivo. */
    suspend fun parental(): ApiResult<ParentalProbeDto> =
        getData("/api/parental") { json.decodeFromJsonElement(it) }

    /** POST /api/parental: guarda un horario y aplica el bloqueo al momento. */
    suspend fun setParentalRule(rule: ParentalRuleDto): ApiResult<ParentalProbeDto> =
        postJson("/api/parental", rule) { json.decodeFromJsonElement(it) }

    /** DELETE /api/parental: quita el horario y su bloqueo. */
    suspend fun deleteParentalRule(mac: String): ApiResult<ParentalProbeDto> =
        deleteData("/api/parental?mac=${mac.encodeURLParameter()}") { json.decodeFromJsonElement(it) }


    suspend fun logout(): ApiResult<Unit> = safeCall {
        try {
            client.post("$baseUrl/api/logout") { sessionHeader() }
        } finally {
            sessionCookie = null
            bearerToken = null
            writeCredentials = null
            role = null
        }
        ApiResult.Ok(Unit)
    }

    private suspend fun <T> getData(path: String, decode: (JsonElement) -> T): ApiResult<T> =
        safeCall {
            val response = client.get("$baseUrl$path") { sessionHeader() }
            when (response.status) {
                HttpStatusCode.OK -> ApiResult.Ok(decode(response.body<JsonElement>()))
                HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
                HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
                else -> ApiResult.HttpError(response.status.value)
            }
        }

    /**
     * DELETE con respuesta JSON: el panel devuelve el probe completo despues
     * de borrar, asi que la app no tiene que adivinar el estado nuevo.
     */
    private suspend fun <T> deleteData(path: String, decode: (JsonElement) -> T): ApiResult<T> =
        safeCall {
            readOnlyRefusal<T>()?.let { return@safeCall it }
            val auth = when (val resolved = writeAuth(interactive = true)) {
                is WriteAuth.Stop -> return@safeCall resolved.result
                is WriteAuth.Use -> resolved
            }
            val response = client.delete("$baseUrl$path") { writeHeader(auth) }
            when (response.status) {
                HttpStatusCode.OK -> ApiResult.Ok(decode(response.body<JsonElement>()))
                HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
                HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
                else -> httpError(response)
            }
        }

    private fun HttpRequestBuilder.sessionHeader() {
        sessionCookie?.let { header(HttpHeaders.Cookie, it) }
        bearerToken?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    /** Con que va una escritura: un token owner concreto o la sesion de lectura. */
    private sealed interface WriteAuth {
        data class Use(val ownerToken: String?) : WriteAuth
        data class Stop(val result: ApiResult<Nothing>) : WriteAuth
    }

    /**
     * Resuelve la credencial de una escritura. Sin [writeCredentials] (cookie,
     * token owner de enlace sin proteger) va con la sesion de siempre.
     */
    private suspend fun writeAuth(interactive: Boolean): WriteAuth {
        val provider = writeCredentials ?: return WriteAuth.Use(null)
        return when (val grant = provider.ownerToken(interactive)) {
            is WriteGrant.Token -> WriteAuth.Use(grant.token)
            WriteGrant.Missing -> WriteAuth.Use(null)
            WriteGrant.Cancelled -> WriteAuth.Stop(ApiResult.Cancelled)
            is WriteGrant.Refused -> WriteAuth.Stop(ApiResult.Unknown(grant.message))
        }
    }

    private fun HttpRequestBuilder.writeHeader(auth: WriteAuth.Use) {
        val owner = auth.ownerToken
        if (owner == null) {
            sessionHeader()
        } else {
            header(HttpHeaders.Authorization, "Bearer $owner")
        }
    }

    /**
     * POST con cuerpo JSON y envelope de error. En un non-2xx se intenta
     * leer {"error":"..."} para poder mostrarlo tal cual.
     */
    private suspend inline fun <reified B, reified T> postJson(
        path: String,
        body: B,
        longRunning: Boolean = false,
        interactive: Boolean = true,
        readSession: Boolean = false,
        crossinline decode: (JsonElement) -> T,
    ): ApiResult<T> = safeCall {
        // readSession: la unica escritura que el router acepta con la
        // credencial de lectura (emparejar viewers de la flota).
        val auth = if (readSession) {
            WriteAuth.Use(null)
        } else {
            readOnlyRefusal<T>()?.let { return@safeCall it }
            when (val resolved = writeAuth(interactive)) {
                is WriteAuth.Stop -> return@safeCall resolved.result
                is WriteAuth.Use -> resolved
            }
        }
        val response = client.post("$baseUrl$path") {
            contentType(ContentType.Application.Json)
            writeHeader(auth)
            if (longRunning) {
                timeout {
                    requestTimeoutMillis = LONG_WRITE_TIMEOUT_MILLIS
                    socketTimeoutMillis = LONG_WRITE_TIMEOUT_MILLIS
                }
            }
            setBody(body)
        }
        when (response.status) {
            HttpStatusCode.OK -> ApiResult.Ok(decode(response.body<JsonElement>()))
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> httpError(response)
        }
    }

    /** PUT con cuerpo JSON y el mismo envelope de error que [postJson]. */
    private suspend inline fun <reified B, reified T> putJson(
        path: String,
        body: B,
        crossinline decode: (JsonElement) -> T,
    ): ApiResult<T> = safeCall {
        readOnlyRefusal<T>()?.let { return@safeCall it }
        val auth = when (val resolved = writeAuth(interactive = true)) {
            is WriteAuth.Stop -> return@safeCall resolved.result
            is WriteAuth.Use -> resolved
        }
        val response = client.put("$baseUrl$path") {
            contentType(ContentType.Application.Json)
            writeHeader(auth)
            setBody(body)
        }
        when (response.status) {
            HttpStatusCode.OK -> ApiResult.Ok(decode(response.body<JsonElement>()))
            HttpStatusCode.Unauthorized -> ApiResult.Unauthorized
            HttpStatusCode.TooManyRequests -> ApiResult.RateLimited(retryAfter(response))
            else -> httpError(response)
        }
    }

    /**
     * Error de una escritura con lo que traiga el cuerpo: el texto de
     * {"error":"..."} y, en las escrituras con healthcheck, `rolled_back` y
     * `state`. Se lee como texto porque algunos handlers (Telegram, ntfy)
     * usan http.Error de Go, que manda el JSON como text/plain.
     */
    private suspend fun httpError(response: HttpResponse): ApiResult.HttpError {
        val text = try {
            response.bodyAsText()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
        return parseHttpError(response.status.value, text)
    }

    private fun extractSessionCookie(response: HttpResponse): String? {
        val setCookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        for (name in SESSION_COOKIE_NAMES) {
            val prefix = "$name="
            setCookies.firstOrNull { it.startsWith(prefix) }
                ?.substringBefore(';')
                ?.let { return it }
        }
        return null
    }

    private fun retryAfter(response: HttpResponse): Long? =
        response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()

    private suspend fun <T> safeCall(block: suspend () -> ApiResult<T>): ApiResult<T> =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (t: Throwable) {
            when (val certificateError = t.certificateValidationException()) {
                is CertificateChangedException -> ApiResult.CertificateChanged(
                    host = certificateError.host,
                    expectedFingerprint = certificateError.expectedFingerprint,
                    actualFingerprint = certificateError.actualFingerprint,
                )
                is SelfSignedCertificatesUnsupportedException ->
                    ApiResult.CertificateUnsupported(certificateError.message ?: tr("Certificado no soportado"))
                is UnknownCertificateException ->
                    ApiResult.Unknown(certificateError.message)
                null -> if (t is IOException) ApiResult.Unreachable else ApiResult.Unknown(t.message)
            }
        }

    companion object {
        private const val ROLE_OWNER = "owner"

        const val RELAY_NODE_TOKEN = "X-NetGrip-Node-Token"
        const val RELAY_NODE_PIN = "X-NetGrip-Node-Pin"
        const val RELAY_MARK = "X-NetGrip-Relay"

        /** El healthcheck de invitados e IoT sondea 75 veces, una por segundo. */
        const val LONG_WRITE_TIMEOUT_MILLIS = 100_000L

        // NetGrip emite nombres distintos segun sirva HTTP o HTTPS, y acepta la legacy
        private val SESSION_COOKIE_NAMES = listOf(
            "__Secure-netgrip_session",
            "netgrip_http_session",
            "netgrip_session",
        )
    }
}

/**
 * Credenciales del puente: el token que guarda la app del maestro y la huella
 * del certificado del nodo, si la tiene, para que el maestro compruebe que
 * habla con ese router y no con otro de la LAN.
 */
data class RelayRoute(val managerToken: String, val nodePin: String?)

/**
 * El maestro contesto sin llegar al nodo. Es un IOException a proposito: para
 * quien llama el nodo no se ha alcanzado, igual que sin red.
 */
class RelayRefusedException(val status: Int, val problem: String?) :
    IOException("fleet relay refused: HTTP $status ${problem.orEmpty()}")
