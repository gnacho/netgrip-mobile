package dev.gnacho.netgrip.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.dto.AccessDto
import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.data.dto.ChangeJournalDto
import dev.gnacho.netgrip.data.dto.ClientDto
import dev.gnacho.netgrip.data.dto.ClientMetaEntryDto
import dev.gnacho.netgrip.data.dto.ClientMetaDto
import dev.gnacho.netgrip.data.dto.ClientsDto
import dev.gnacho.netgrip.data.dto.EmailDto
import dev.gnacho.netgrip.data.dto.EmailSetRequest
import dev.gnacho.netgrip.data.dto.EthPortDto
import dev.gnacho.netgrip.data.dto.BufferbloatResultDto
import dev.gnacho.netgrip.data.dto.Ipv6Dto
import dev.gnacho.netgrip.data.dto.KernelCveDto
import dev.gnacho.netgrip.data.dto.ReleaseSupportDto
import dev.gnacho.netgrip.data.dto.SQMConfigRequest
import dev.gnacho.netgrip.data.dto.SQMProbeDto
import dev.gnacho.netgrip.data.dto.ConfigDiffDto
import dev.gnacho.netgrip.data.dto.ConfigSnapshotDto
import dev.gnacho.netgrip.data.dto.DdnsDto
import dev.gnacho.netgrip.data.dto.DpiAppDto
import dev.gnacho.netgrip.data.dto.DpiProbeDto
import dev.gnacho.netgrip.data.dto.DpiTimelineDto
import dev.gnacho.netgrip.data.dto.DiscoveredPeerDto
import dev.gnacho.netgrip.data.dto.DiskProbeDto
import dev.gnacho.netgrip.data.dto.FleetActionRowDto
import dev.gnacho.netgrip.data.dto.FleetWifiDriftDto
import dev.gnacho.netgrip.data.dto.FleetAdoptRequest
import dev.gnacho.netgrip.data.dto.FleetNodeDto
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.data.dto.NlbwUsageDto
import dev.gnacho.netgrip.data.dto.NlbwmonProbeDto
import dev.gnacho.netgrip.data.dto.ClientLimitEntryDto
import dev.gnacho.netgrip.data.dto.ClientLimitsProbeDto
import dev.gnacho.netgrip.data.dto.ClientLimitsWriteResponse
import dev.gnacho.netgrip.data.dto.InstallJobDto
import dev.gnacho.netgrip.data.dto.ParentalProbeDto
import dev.gnacho.netgrip.data.dto.ParentalRuleDto
import dev.gnacho.netgrip.data.dto.QuotaDto
import dev.gnacho.netgrip.data.dto.QuotaProbeDto
import dev.gnacho.netgrip.data.dto.StorageMountRequest
import dev.gnacho.netgrip.data.dto.StorageProbeDto
import dev.gnacho.netgrip.data.dto.GuestConfigRequest
import dev.gnacho.netgrip.data.dto.GuestProbeDto
import dev.gnacho.netgrip.data.dto.HistoryEntryDto
import dev.gnacho.netgrip.data.dto.IoTConfigRequest
import dev.gnacho.netgrip.data.dto.IoTProbeDto
import dev.gnacho.netgrip.data.dto.OpenVpnDto
import dev.gnacho.netgrip.data.dto.RemoteAccessDto
import dev.gnacho.netgrip.data.dto.RemoteAccessRequest
import dev.gnacho.netgrip.data.dto.MdnsDto
import dev.gnacho.netgrip.data.dto.ModeDto
import dev.gnacho.netgrip.data.dto.SelfUpdateDto
import dev.gnacho.netgrip.data.dto.LedDto
import dev.gnacho.netgrip.data.dto.LogEntryDto
import dev.gnacho.netgrip.data.dto.NtfyDto
import dev.gnacho.netgrip.data.dto.NtfySetRequest
import dev.gnacho.netgrip.data.dto.SelfTestDto
import dev.gnacho.netgrip.data.dto.SystemDto
import dev.gnacho.netgrip.data.dto.ThermalProbeDto
import dev.gnacho.netgrip.data.dto.TelegramDto
import dev.gnacho.netgrip.data.dto.TelegramSetRequest
import dev.gnacho.netgrip.data.dto.TailscaleDto
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.WireGuardDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleRequest
import dev.gnacho.netgrip.data.dto.UpdateCheckDto
import dev.gnacho.netgrip.data.dto.SelfUpdateStatusDto
import dev.gnacho.netgrip.data.dto.UpgradeProgressDto
import dev.gnacho.netgrip.data.dto.WanDto
import dev.gnacho.netgrip.data.dto.ConfirmWindowDto
import dev.gnacho.netgrip.data.dto.RadioEditRequest
import dev.gnacho.netgrip.data.dto.WifiEditRequest
import dev.gnacho.netgrip.data.dto.WifiScheduleDto
import dev.gnacho.netgrip.data.dto.WifiScheduleStateDto
import dev.gnacho.netgrip.data.dto.WifiUiDto
import dev.gnacho.netgrip.data.dto.WirelessRadioDto
import dev.gnacho.netgrip.domain.clients.ClientActionMessages
import dev.gnacho.netgrip.domain.clients.ClientBlockRules
import dev.gnacho.netgrip.domain.clients.ClientMetaRules
import dev.gnacho.netgrip.domain.clients.ClientReservationRules
import dev.gnacho.netgrip.domain.clients.ClientWriteCheck
import dev.gnacho.netgrip.domain.clients.MacAddress
import dev.gnacho.netgrip.domain.clients.ReservationAction
import dev.gnacho.netgrip.domain.errors.ServerErrorText
import dev.gnacho.netgrip.domain.fleet.FleetRules
import dev.gnacho.netgrip.domain.format.nowEpochSeconds
import dev.gnacho.netgrip.domain.settings.PreferenceRules
import dev.gnacho.netgrip.domain.settings.TimeFormError
import dev.gnacho.netgrip.domain.settings.TimeFormResult
import dev.gnacho.netgrip.domain.traffic.PolicyRules
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import dev.gnacho.netgrip.i18n.tr

/** Estado de la pestana Panel. */
data class PanelState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val board: BoardDto? = null,
    val system: SystemDto? = null,
    val wan: WanDto? = null,
    val mode: ModeDto? = null,
    val clients: List<ClientDto> = emptyList(),
    val ports: List<EthPortDto> = emptyList(),
    val history: List<HistoryEntryDto> = emptyList(),
)

/** Estado de la pestana Clientes. */
data class ClientsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val clients: List<ClientDto> = emptyList(),
    val bands: List<String> = emptyList(),
    val meta: Map<String, ClientMetaEntryDto> = emptyMap(),
    /** MAC de la accion de escritura en curso, si hay una. */
    val busyMac: String? = null,
    /** Resultado de la ultima accion, para el aviso. */
    val actionMessage: String? = null,
    /** Error de la ultima accion, para el aviso. */
    val actionError: String? = null,
)

/**
 * Ventana de auto-reversion que arma el router tras una escritura. El router
 * solo tiene una a la vez, asi que en la app tambien vive en un solo sitio y
 * [origin] dice que pestana debe releerse cuando se cierre.
 */
data class PendingConfirm(
    val id: String,
    val expires: Long,
    val secondsLeft: Int,
    val origin: ConfirmOrigin = ConfirmOrigin.WIFI,
)

/** De donde salio la ventana abierta. */
enum class ConfirmOrigin { WIFI, CHANGES, REMOTE }

/** Estado de la pestana WiFi. */
data class WifiTabState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val hasWifi: Boolean = false,
    val interfaces: List<WifiUiDto> = emptyList(),
    val radios: List<WirelessRadioDto> = emptyList(),
    /** Escritura en curso: bloquea los botones de guardar. */
    val busy: Boolean = false,
    /** Resultado de la ultima escritura, para el aviso. */
    val actionMessage: String? = null,
    val actionError: String? = null,
    /** Red de invitados e IoT: null mientras no se hayan leido. */
    val guest: GuestProbeDto? = null,
    val iot: IoTProbeDto? = null,
    /** Horario semanal de cada interfaz WiFi. */
    val schedules: List<WifiScheduleStateDto> = emptyList(),
)

/** Estado de la pestana Acceso remoto. */
data class RemoteState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val tailscale: TailscaleDto? = null,
    val wireguard: WireGuardDto? = null,
    val openvpn: OpenVpnDto? = null,
    val ddns: DdnsDto? = null,
    val exposure: RemoteAccessDto? = null,
    val busy: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null,
)

/** Estado de la pestana Copias de configuracion. */
data class SnapshotsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val snapshots: List<ConfigSnapshotDto> = emptyList(),
    val busy: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null,
    /** Cambios que aplicaria restaurar la copia [diffFor]. */
    val diffFor: String? = null,
    val diff: List<ConfigDiffDto>? = null,
    val diffBusy: Boolean = false,
)

/** Estado de la pestana SQM: lo que dice el router, no lo que calcula la app. */
data class SqmState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val probe: SQMProbeDto? = null,
    val history: List<BufferbloatResultDto> = emptyList(),
    val testing: Boolean = false,
    val applying: Boolean = false,
    val lastResult: BufferbloatResultDto? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
)

/** Estado de la pestana Puertos. */
data class PortsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val ports: List<EthPortDto> = emptyList(),
)

/**
 * Estado de la pestana Trafico.
 *
 * Todo lo que hay aqui lo conto el router: nlbwmon para los bytes por
 * dispositivo y protocolo, netifyd para las aplicaciones. La app no deriva
 * tasas de estos contadores.
 */
data class TrafficState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    /** nlbwmon: null mientras no se haya leido. */
    val nlbwmon: NlbwmonProbeDto? = null,
    val devices: List<NlbwUsageDto> = emptyList(),
    val apps: List<NlbwUsageDto> = emptyList(),
    /** netifyd: null mientras no se haya leido. */
    val dpi: DpiProbeDto? = null,
    val dpiApps: List<DpiAppDto> = emptyList(),
    val timeline: DpiTimelineDto? = null,
    /** Nombres de los clientes conocidos, por MAC, para resolver las filas. */
    val names: Map<String, String> = emptyMap(),
    /** Clientes del router, para las politicas por dispositivo. */
    val clients: List<ClientDto> = emptyList(),
)

/**
 * Estado de las politicas por dispositivo: cuota de datos, limite de
 * velocidad y horario de bloqueo. Las tres se escriben de una en una y se
 * releen del router despues de guardar.
 */
data class PoliciesState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val quotas: QuotaProbeDto? = null,
    val qos: ClientLimitsProbeDto? = null,
    val parental: ParentalProbeDto? = null,
    /** MAC del dispositivo cuya politica se esta guardando. */
    val busyMac: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
    /** Sesion de solo lectura: no se ofrece instalar el soporte de limites. */
    val readOnly: Boolean = false,
    /** Progreso de la instalacion de tc; null si no hay ninguna en marcha. */
    val install: InstallJobDto? = null,
)

/**
 * Estado de una actualizacion en lote, por dispositivo.
 *
 * `UPDATED` solo se marca cuando una comprobacion posterior ve la version
 * nueva: un 200 del panel al aceptar la orden no es una actualizacion hecha.
 */
enum class FleetTaskStatus {
    PENDING,
    RUNNING,
    UPDATED,
    UNCONFIRMED,
    FAILED,
    SKIPPED,
    CANCELLED,
}

data class FleetTask(
    val id: String,
    val name: String,
    val status: FleetTaskStatus = FleetTaskStatus.PENDING,
    val detail: String = "",
)

data class FleetBatchState(
    val running: Boolean = false,
    val cancelled: Boolean = false,
    val tasks: List<FleetTask> = emptyList(),
)

/**
 * Estado de la pestana Flota: los routers que el panel gestiona juntos, su
 * ultimo estado conocido, los peers que se anuncian en la LAN y el
 * descubrimiento. Nada de aqui sondea routers desde el telefono.
 */
data class FleetState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val nodes: List<FleetNodeDto> = emptyList(),
    /** Router cuya comprobacion esta en curso. */
    val checkingId: String? = null,
    val checkingAll: Boolean = false,
    /** Peers anunciados que aun no estan en la flota. */
    val discovered: List<DiscoveredPeerDto> = emptyList(),
    val discoveryEnabled: Boolean = false,
    /** Peer que se esta adoptando. */
    val adopting: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
    /** Lote de actualizaciones y su resultado por dispositivo. */
    val batch: FleetBatchState = FleetBatchState(),
    /** Reinicio de toda la flota en curso. */
    val rebooting: Boolean = false,
    /** Resultado por nodo del ultimo reinicio de flota. */
    val rebootRows: List<FleetActionRowDto> = emptyList(),
    /** Comparativa del WiFi de los nodos. Nula en un panel que no la sirve. */
    val wifiDrift: FleetWifiDriftDto? = null,
    /**
     * Si este router puede actualizar, reiniciar o adoptar en la flota. Solo
     * el gateway puede: en un miembro el panel responde 403 a esas acciones.
     */
    val canManage: Boolean = true,
    /** Id del gateway que gestiona la flota, vacio si no se sabe. */
    val managedBy: String = "",
    /** El maestro segun el panel (netgrip#1495), null si no tiene o no lo dice. */
    val manager: FleetRefDto? = null,
    /** Este router. Solo lo manda un panel que sabe elegir el maestro. */
    val self: FleetRefDto? = null,
    /** Este router fue el maestro y la flota paso a otro: solo lectura. */
    val supersededBy: FleetRefDto? = null,
) {
    /** El panel sabe elegir y traspasar el maestro. */
    val supportsManager: Boolean
        get() = self != null

    /** Id de flota del maestro, vacio si la flota no tiene o no se sabe. */
    val managerId: String
        get() = supersededBy?.id?.takeIf { it.isNotBlank() }
            ?: manager?.id?.takeIf { it.isNotBlank() }
            ?: managedBy.takeIf { it.isNotBlank() }
            ?: self?.id?.takeIf { canManage && supportsManager }.orEmpty()

    /** El maestro como referencia, con lo que se sepa de el. */
    val managerRef: FleetRefDto?
        get() {
            val id = managerId.ifBlank { return null }
            if (self?.id == id) return self
            supersededBy?.takeIf { it.id == id }?.let { return it }
            manager?.takeIf { it.id == id }?.let { return it }
            return nodes.firstOrNull { it.id == id }?.let { FleetRefDto(it.id, it.name, it.address) }
                ?: FleetRefDto(id = id)
        }

    /** True si el maestro responde: este router, o un nodo que responde. */
    val managerReachable: Boolean
        get() {
            val id = managerId.ifBlank { return false }
            return self?.id == id || nodes.any { it.id == id && it.reachable }
        }

    /**
     * Routers que pueden pasar a ser el maestro: los que responden, menos el
     * maestro actual, y este mismo si no lo es.
     */
    val managerCandidates: List<FleetRefDto>
        get() {
            val id = managerId
            val others = nodes.filter { it.reachable && it.id.isNotBlank() && it.id != id && it.id != self?.id }
                .map { FleetRefDto(it.id, it.name, it.address) }
            val own = self?.takeIf { it.id.isNotBlank() && it.id != id }
            return listOfNotNull(own) + others
        }

    /** Nombre del gateway si esta en la lista; si no, su id tal cual. */
    val managerLabel: String
        get() = nodes.firstOrNull { it.id == managedBy }?.name?.takeIf { it.isNotBlank() } ?: managedBy
}

/** Estado de la pestana Almacenamiento: discos del router. */
data class StorageState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val probe: StorageProbeDto? = null,
    /** Que ocupa el overlay del router. Nulo en un panel que no lo sirve. */
    val disk: DiskProbeDto? = null,
    /** Consumidor del overlay que se esta limpiando. */
    val cleaning: String? = null,
    val diskMessage: String? = null,
    val diskError: String? = null,
    /** Dispositivo o punto de montaje cuya escritura está en curso. */
    val busy: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
)

/** Estado de la pestana Diagnostico. */
data class DiagnosticsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val logs: List<LogEntryDto> = emptyList(),
    /** Tamano del buffer completo, antes de filtrar. */
    val logTotal: Int = 0,
    val filter: String = "",
    val ledsApplicable: Boolean = false,
    val leds: List<LedDto> = emptyList(),
    /** Apagado o restaurado de todas las luces en curso. */
    val ledsBusy: Boolean = false,
    val ledsMessage: String? = null,
    val ledsError: String? = null,
    /** Comprobacion del router y pruebas puntuales. */
    /** Sondas y ventilador del router. Nulo en un panel que no los sirve. */
    val thermal: ThermalProbeDto? = null,
    val selfTest: SelfTestDto? = null,
    val selfTestBusy: Boolean = false,
    val toolRunning: String? = null,
    val toolResult: List<String> = emptyList(),
    val toolError: String? = null,
)

/** Estado de la pestana Ajustes. */
data class SettingsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val board: BoardDto? = null,
    val mode: ModeDto? = null,
    val access: AccessDto? = null,
    val mdns: MdnsDto? = null,
    /** Hora y NTP del router, lo unico del reloj que la app escribe. */
    val time: TimeDto? = null,
    val ipv6: Ipv6Dto? = null,
    /** Una escritura de preferencias en curso (hora, mDNS o IPv6). */
    val preferenceBusy: Boolean = false,
    val selfUpdate: SelfUpdateDto? = null,
    /** Historial de cambios arriesgados del panel, con su deshacer. */
    val changes: ChangeJournalDto? = null,
    /** Avisos del panel: kernel con fallos conocidos y serie sin mantener. */
    val kernelCve: KernelCveDto? = null,
    val releaseSupport: ReleaseSupportDto? = null,
    /** Estado del firmware del router y progreso de la actualizacion. */
    val firmware: UpdateCheckDto? = null,
    val firmwareRunning: Boolean = false,
    val selfUpdateRunning: Boolean = false,
    /** Programacion de la autoactualizacion del panel. */
    val selfUpdateSchedule: SelfUpdateScheduleDto? = null,
    val scheduleSaving: Boolean = false,
    /** Avisos por Telegram, ntfy y email. */
    val telegram: TelegramDto? = null,
    val ntfy: NtfyDto? = null,
    val email: EmailDto? = null,
    val notifyBusy: Boolean = false,
    /** Acciones de sistema en curso (reinicio, contrasena). */
    val actionBusy: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null,
    /** El router acepto el reinicio y se esta esperando a que vuelva. */
    val rebooting: Boolean = false,
    /**
     * Por donde va una actualizacion de firmware o del panel, segun el
     * propio router. Nulo fuera de una actualizacion.
     */
    val updateProgress: String? = null,
)

/**
 * Estado de la app con sesion iniciada. Cada pestana carga sus lecturas la
 * primera vez que se abre y se refresca a peticion del usuario. Ninguna
 * llamada hace polling.
 *
 * Un 401 en cualquier lectura marca [sessionExpired] una sola vez y la shell
 * devuelve al login sin reintentar.
 */
class ShellViewModel(
    private val api: NetGripApi,
    /**
     * Reloj en segundos epoch. Solo se usa para la cuenta atras cuando el
     * router no manda cabecera Date; los tests lo fijan.
     */
    private val now: () -> Long = ::nowEpochSeconds,
    /** Reloj monotono de la cuenta atras; los tests lo sustituyen. */
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ViewModel() {

    private val _panel = MutableStateFlow(PanelState())
    val panel: StateFlow<PanelState> = _panel.asStateFlow()

    private val _clients = MutableStateFlow(ClientsState())
    val clients: StateFlow<ClientsState> = _clients.asStateFlow()

    private val _wifi = MutableStateFlow(WifiTabState())
    val wifi: StateFlow<WifiTabState> = _wifi.asStateFlow()

    /**
     * La ventana de reversion del router, una sola para toda la app: la abre
     * una escritura de WiFi o un deshacer del historial, y cualquier pantalla
     * que la muestre esta mirando la misma.
     */
    private val _confirm = MutableStateFlow<PendingConfirm?>(null)
    val confirmWindow: StateFlow<PendingConfirm?> = _confirm.asStateFlow()

    private val _remote = MutableStateFlow(RemoteState())
    val remote: StateFlow<RemoteState> = _remote.asStateFlow()

    private val _snapshots = MutableStateFlow(SnapshotsState())
    val snapshots: StateFlow<SnapshotsState> = _snapshots.asStateFlow()

    private val _ports = MutableStateFlow(PortsState())
    val ports: StateFlow<PortsState> = _ports.asStateFlow()

    private val _settings = MutableStateFlow(SettingsState())
    val settings: StateFlow<SettingsState> = _settings.asStateFlow()

    private val _diagnostics = MutableStateFlow(DiagnosticsState())
    val diagnostics: StateFlow<DiagnosticsState> = _diagnostics.asStateFlow()

    private val _traffic = MutableStateFlow(TrafficState())
    val traffic: StateFlow<TrafficState> = _traffic.asStateFlow()

    private val _policies = MutableStateFlow(PoliciesState())
    val policies: StateFlow<PoliciesState> = _policies.asStateFlow()

    private val _fleet = MutableStateFlow(FleetState())
    val fleet: StateFlow<FleetState> = _fleet.asStateFlow()

    private val _storage = MutableStateFlow(StorageState())
    val storage: StateFlow<StorageState> = _storage.asStateFlow()

    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    /**
     * El 401 ya se ha pasado a recomprobar: si la sesion sigue valiendo, el
     * siguiente 401 tiene que volver a avisar (#170).
     */
    fun sessionExpiredHandled() {
        _sessionExpired.value = false
    }

    /** La contrasena cambio: todas las sesiones murieron y toca reentrar. */
    private val _passwordChanged = MutableStateFlow(false)
    val passwordChanged: StateFlow<Boolean> = _passwordChanged.asStateFlow()

    private var panelJob: Job? = null
    private var clientsJob: Job? = null
    private var wifiJob: Job? = null
    private var portsJob: Job? = null
    private var remoteJob: Job? = null
    private var snapshotsJob: Job? = null
    private var sqmJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var trafficJob: Job? = null
    private var policiesJob: Job? = null
    private var fleetJob: Job? = null
    private var storageJob: Job? = null
    private var settingsJob: Job? = null
    private var confirmJob: Job? = null

    /** Plazo de la ventana abierta en el reloj monotono, fijado en [pendingAt]. */
    private var confirmDeadline: TimeMark? = null

    /**
     * Cierra el ViewModel cuando deja de servir (otro router, sesion cerrada)
     * sin esperar a que lo limpie el ViewModelStore: cancela las cargas y las
     * esperas pendientes (reinicio, actualizacion de la flota). Despues de
     * cerrarlo no arranca ninguna tarea nueva.
     */
    fun close() {
        viewModelScope.cancel()
    }

    /** Si ya se cerro con [close] o lo limpio su ViewModelStore. */
    val isClosed: Boolean
        get() = viewModelScope.coroutineContext[Job]?.isActive != true

    fun ensurePanel() {
        if (_panel.value.loaded || panelJob?.isActive == true) return
        loadPanel()
    }

    fun loadPanel() {
        if (panelJob?.isActive == true) return
        panelJob = viewModelScope.launch {
            _panel.update { it.copy(loading = true, error = null) }
            var next = PanelState(loading = false, loaded = true)
            var failure: String? = null
            fun <T> merge(result: ApiResult<T>, apply: (T) -> Unit) {
                when (result) {
                    is ApiResult.Ok -> apply(result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        if (failure == null) failure = describe(result)
                    }
                }
            }
            coroutineScope {
                val board = async { api.board() }
                val system = async { api.systemInfo() }
                val wan = async { api.wan() }
                val mode = async { api.mode() }
                val clients = async { api.clients() }
                val ports = async { api.ethPorts() }
                val history = async { api.history() }
                merge(board.await()) { next = next.copy(board = it) }
                merge(system.await()) { next = next.copy(system = it) }
                merge(wan.await()) { next = next.copy(wan = it) }
                merge(mode.await()) { next = next.copy(mode = it) }
                merge(clients.await()) { value ->
                    next = next.copy(clients = value.clients)
                }
                merge(ports.await()) { value ->
                    next = next.copy(ports = value.ports)
                }
                merge(history.await()) { value ->
                    next = next.copy(history = value.entries)
                }
            }
            _panel.value = next.copy(error = failure)
        }
    }

    fun ensureClients() {
        if (_clients.value.loaded || clientsJob?.isActive == true) return
        loadClients()
    }

    fun loadClients() {
        if (clientsJob?.isActive == true) return
        clientsJob = viewModelScope.launch {
            _clients.update { it.copy(loading = true, error = null) }
            val (clientsResult, metaResult) = readClientsAndMeta()
            var next = _clients.value.copy(loading = false, loaded = true, error = null)
            if (clientsResult is ApiResult.Ok) {
                next = next.copy(
                    clients = clientsResult.value.clients,
                    bands = clientsResult.value.bands,
                )
            } else {
                next = next.copy(error = failWith(clientsResult))
            }
            if (metaResult is ApiResult.Ok) {
                next = next.copy(meta = metaResult.value.meta)
            } else {
                if (metaResult == ApiResult.Unauthorized) _sessionExpired.value = true
                if (next.error == null) next = next.copy(error = describe(metaResult))
            }
            _clients.value = next
        }
    }

    /**
     * POST /api/clients/meta. Con nombre y tipo vacios borra el override, que
     * es la unica forma de volver al nombre que sirve el router.
     */
    fun updateClientMeta(mac: String, rawName: String, rawDeviceType: String) {
        val state = _clients.value
        if (state.busyMac != null) return
        val normalizedMac = MacAddress.normalize(mac)
        if (normalizedMac == null) {
            failLocally(tr("La MAC del cliente no es válida, no se envía la petición"))
            return
        }
        val name = ClientMetaRules.normalizeName(rawName)
        val deviceType = ClientMetaRules.normalizeDeviceType(rawDeviceType)
        if (name.isEmpty() && deviceType.isEmpty() && !ClientMetaRules.hasOverride(state.meta, normalizedMac)) {
            setFeedback(message = tr("Este cliente no tenía nombre ni tipo guardados"))
            return
        }
        viewModelScope.launch {
            setBusy(normalizedMac)
            when (val result = api.setClientMeta(normalizedMac, name, deviceType)) {
                is ApiResult.Ok -> {
                    val applied = ClientWriteCheck.metaApplied(result.value.meta, normalizedMac, name, deviceType)
                    _clients.update { it.copy(meta = result.value.meta) }
                    val readError = reloadAfterWrite()
                    when {
                        !applied -> setFeedback(
                            error = tr("El router aceptó la petición, pero el nombre o el tipo no aparecen guardados."),
                        )
                        readError != null -> setFeedback(
                            error = ClientActionMessages.readFailed(readError),
                        )
                        name.isEmpty() && deviceType.isEmpty() -> setFeedback(message = ClientActionMessages.metaCleared())
                        else -> setFeedback(message = ClientActionMessages.metaSaved())
                    }
                }
                else -> setFeedback(error = failWith(result))
            }
        }
    }

    /** Bloquea un cliente en todas las bandas ("") o en una concreta. */
    fun blockClient(client: ClientDto, band: String) = runBlockWrite(client, blocked = true, band = band)

    /** Desbloquea un cliente en todas las bandas ("") o en una concreta. */
    fun unblockClient(client: ClientDto, band: String) = runBlockWrite(client, blocked = false, band = band)

    /**
     * Fija la IP actual del cliente o quita su reserva. Nunca pide una IP
     * nueva: el servidor no valida que la IP elegida sea libre.
     */
    fun toggleReservation(client: ClientDto) {
        when (val action = ClientReservationRules.actionFor(client)) {
            is ReservationAction.SetCurrentIp -> runReserveWrite(client, action.ip, reserved = true)
            ReservationAction.Remove -> runReserveWrite(client, client.ip.orEmpty(), reserved = false)
            ReservationAction.Unavailable -> failLocally(
                if (client.self) {
                    tr("No se reserva la IP del propio dispositivo")
                } else {
                    tr("Este cliente no se puede reservar: no tiene IP o el router no la marca como reservable")
                },
            )
        }
    }

    /** POST /api/wol. No persiste nada: solo envía el paquete mágico. */
    fun wakeOnLan(client: ClientDto) {
        val state = _clients.value
        if (state.busyMac != null) return
        val normalizedMac = MacAddress.normalize(client.mac)
        if (normalizedMac == null) {
            failLocally(tr("La MAC del cliente no es válida, no se envía el paquete"))
            return
        }
        viewModelScope.launch {
            setBusy(normalizedMac)
            when (val result = api.wakeOnLan(normalizedMac)) {
                is ApiResult.Ok -> {
                    val status = result.value.status.trim()
                    if (status.isEmpty() || status == "sent") {
                        setFeedback(message = ClientActionMessages.wolSent())
                    } else {
                        setFeedback(error = tr("El router respondió \"{0}\" al despertar el cliente", status))
                    }
                }
                else -> setFeedback(error = failWith(result))
            }
        }
    }

    /** Limpia el aviso de la ultima accion despues de mostrarlo. */
    fun clearClientActionFeedback() {
        _clients.update { it.copy(actionMessage = null, actionError = null) }
    }

    fun ensureWifi() {
        if (_wifi.value.loaded || wifiJob?.isActive == true) return
        loadWifi()
    }

    fun loadWifi() {
        if (wifiJob?.isActive == true) return
        wifiJob = viewModelScope.launch {
            _wifi.update { it.copy(loading = true, error = null) }
            var next = _wifi.value.copy(loading = false, loaded = true)
            var failure: String? = null
            coroutineScope {
                val wifi = async { api.wifi() }
                val wireless = async { api.wireless() }
                val mode = async { api.mode() }
                // La ventana de reversion sobrevive a cerrar la app: se
                // reanuda al cargar la pestana en vez de perderse.
                val confirm = async { api.confirmStatus() }
                // Invitados puede no existir en un AP sin firewall: su fallo
                // no debe tumbar la pestana entera.
                val guest = async { api.guestWifi() }
                val iot = async { api.iotWifi() }
                val schedules = async { api.wifiSchedules() }
                val modeResult = mode.await()
                when (val result = wifi.await()) {
                    is ApiResult.Ok -> next = next.copy(interfaces = result.value.interfaces)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                when (val result = wireless.await()) {
                    is ApiResult.Ok -> next = next.copy(radios = result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                (guest.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(guest = result.value)
                }
                (iot.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(iot = result.value)
                }
                (schedules.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(schedules = result.value.schedules)
                }
                (confirm.await() as? ApiResult.Ok)?.let { status ->
                    val id = status.value.id
                    val expires = status.value.expires
                    if (status.value.pending && id.isNotBlank() && expires > 0) {
                        _confirm.value = pendingAt(id, expires, ConfirmOrigin.WIFI)
                        startConfirmTicker()
                    }
                }
                next = next.copy(hasWifi = hasWifi(modeResult, next.interfaces.isNotEmpty()))
            }
            _wifi.value = next.copy(error = failure)
        }
    }

    /**
     * POST /api/wifi. Nunca pinta el cambio de forma optimista: relee
     * /api/wifi y /api/wireless y solo entonces informa.
     */
    fun applyWifi(edit: WifiEditRequest) {
        if (_wifi.value.busy) return
        viewModelScope.launch {
            _wifi.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setWifi(edit)) {
                is ApiResult.Ok -> finishWifiWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    window = result.value.confirm,
                )
                else -> setWifiFeedback(error = failWith(result))
            }
        }
    }

    /** POST /api/wifi/radio: canal, ancho y potencia de una radio. */
    fun applyWifiRadio(edit: RadioEditRequest) {
        if (_wifi.value.busy) return
        viewModelScope.launch {
            _wifi.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setWifiRadio(edit)) {
                is ApiResult.Ok -> finishWifiWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    window = result.value.confirm,
                )
                else -> setWifiFeedback(error = failWith(result))
            }
        }
    }

    /** Conserva los cambios aplicados y cierra la ventana de reversion. */
    fun keepPendingChanges() {
        val pending = _confirm.value ?: return
        confirmJob?.cancel()
        _confirm.value = null
        viewModelScope.launch {
            when (val result = api.keepConfirm(pending.id)) {
                is ApiResult.Ok -> {
                    // El acceso remoto pinta lo que el router tiene de verdad:
                    // tras confirmar se relee en vez de dar el cambio por hecho.
                    val readError = if (pending.origin == ConfirmOrigin.REMOTE) {
                        reloadAfterConfirm(pending.origin)
                    } else {
                        null
                    }
                    confirmFeedback(
                        pending.origin,
                        message = if (readError == null) tr("Cambios confirmados") else null,
                        error = readError,
                    )
                }
                else -> confirmNotAnswered(pending, result)
            }
        }
    }

    /** Deshace los cambios aplicados sin esperar a que caduque la ventana. */
    fun revertPendingChanges() {
        val pending = _confirm.value ?: return
        confirmJob?.cancel()
        _confirm.value = null
        when (pending.origin) {
            ConfirmOrigin.WIFI -> _wifi.update { it.copy(busy = true) }
            ConfirmOrigin.CHANGES -> _settings.update { it.copy(actionBusy = true) }
            ConfirmOrigin.REMOTE -> _remote.update { it.copy(busy = true) }
        }
        viewModelScope.launch {
            when (val result = api.revertConfirm(pending.id)) {
                is ApiResult.Ok -> {
                    val readError = reloadAfterConfirm(pending.origin)
                    confirmFeedback(
                        pending.origin,
                        message = if (readError == null) tr("Cambios deshechos") else null,
                        error = readError,
                    )
                }
                else -> confirmNotAnswered(pending, result)
            }
        }
    }

    /** Relee lo que la ventana cerrada deja desactualizado. */
    private suspend fun reloadAfterConfirm(origin: ConfirmOrigin): String? = when (origin) {
        ConfirmOrigin.WIFI -> reloadWifi()
        ConfirmOrigin.CHANGES -> reloadChanges()
        ConfirmOrigin.REMOTE -> reloadRemoteExposure()
    }

    /**
     * La respuesta no llego o fue un error. Mientras el router siga
     * esperando se devuelve la tarjeta para poder reintentar: sin ella, el
     * cambio se desharia solo. Un 404 dice que ya no hay nada pendiente.
     */
    private fun confirmNotAnswered(pending: PendingConfirm, result: ApiResult<*>) {
        val gone = result is ApiResult.HttpError && result.code == 404
        if (!gone && _confirm.value == null) {
            _confirm.value = pending
            startConfirmTicker()
        }
        confirmFeedback(pending.origin, error = failWith(result))
    }

    private fun confirmFeedback(
        origin: ConfirmOrigin,
        message: String? = null,
        error: String? = null,
    ) {
        when (origin) {
            ConfirmOrigin.WIFI -> setWifiFeedback(message = message, error = error)
            ConfirmOrigin.CHANGES -> _settings.update {
                it.copy(actionBusy = false, actionMessage = message, actionError = error)
            }
            ConfirmOrigin.REMOTE -> setRemoteFeedback(message = message, error = error)
        }
    }

    /** POST /api/guestwifi. El router tarda hasta 75 s en responder. */
    fun applyGuest(cfg: GuestConfigRequest) {
        if (_wifi.value.busy) return
        viewModelScope.launch {
            _wifi.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setGuestWifi(cfg)) {
                is ApiResult.Ok -> finishNetworkWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    isGuest = true,
                )
                else -> setWifiFeedback(error = failWith(result))
            }
        }
    }

    /** POST /api/iotwifi, mismo healthcheck y misma relectura. */
    fun applyIoT(cfg: IoTConfigRequest) {
        if (_wifi.value.busy) return
        viewModelScope.launch {
            _wifi.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setIoTWifi(cfg)) {
                is ApiResult.Ok -> finishNetworkWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    isGuest = false,
                )
                else -> setWifiFeedback(error = failWith(result))
            }
        }
    }

    /** Relee solo la red que se acaba de tocar. */
    private suspend fun finishNetworkWrite(
        status: String,
        rolledBack: Boolean,
        error: String?,
        isGuest: Boolean,
    ) {
        var readError: String? = null
        if (isGuest) {
            when (val read = api.guestWifi()) {
                is ApiResult.Ok -> _wifi.update { it.copy(guest = read.value) }
                else -> readError = failWith(read)
            }
        } else {
            when (val read = api.iotWifi()) {
                is ApiResult.Ok -> _wifi.update { it.copy(iot = read.value) }
                else -> readError = failWith(read)
            }
        }
        val name = if (isGuest) tr("Red de invitados") else tr("Red IoT")
        when {
            rolledBack || status == "rolled_back" || status == "failed" ->
                setWifiFeedback(
                    error = error?.takeIf { it.isNotBlank() }
                        ?: tr("{0}: el router deshizo el cambio y dejó la configuración como estaba", name),
                )
            readError != null -> setWifiFeedback(error = tr("{0} aplicada, pero no se pudo releer: {1}", name, readError))
            else -> setWifiFeedback(message = tr("{0} aplicada y verificada", name))
        }
    }

    /** POST /api/wifischedule: guarda el horario de una interfaz. */
    fun applySchedule(schedule: WifiScheduleDto) {
        if (_wifi.value.busy) return
        viewModelScope.launch {
            _wifi.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setWifiSchedule(schedule)) {
                is ApiResult.Ok -> {
                    val response = result.value
                    val readError = when (val read = api.wifiSchedules()) {
                        is ApiResult.Ok -> {
                            _wifi.update { it.copy(schedules = read.value.schedules) }
                            null
                        }
                        else -> failWith(read)
                    }
                    when {
                        response.rolledBack || response.status == "rolled_back" || response.status == "failed" ->
                            setWifiFeedback(
                                error = response.error?.takeIf { it.isNotBlank() }
                                    ?: tr("El router deshizo el horario y dejó el anterior"),
                            )
                        readError != null -> setWifiFeedback(
                            error = tr("Horario guardado, pero no se pudo releer: {0}", readError),
                        )
                        else -> setWifiFeedback(message = tr("Horario guardado y verificado"))
                    }
                }
                else -> setWifiFeedback(error = failWith(result))
            }
        }
    }

    /** Limpia el aviso de la ultima escritura despues de mostrarlo. */
    fun clearWifiFeedback() {
        _wifi.update { it.copy(actionMessage = null, actionError = null) }
    }

    private suspend fun finishWifiWrite(
        status: String,
        rolledBack: Boolean,
        error: String?,
        window: ConfirmWindowDto?,
    ) {
        val serverError = error?.takeIf { it.isNotBlank() }
        if (rolledBack || status == "rolled_back" || status == "failed") {
            val readError = reloadWifi()
            setWifiFeedback(
                error = serverError ?: if (readError == null) {
                    tr("El router deshizo el cambio y dejó la configuración como estaba")
                } else {
                    readError
                },
            )
            return
        }
        val readError = reloadWifi()
        val id = window?.id.orEmpty()
        val expires = window?.expires ?: 0
        if (id.isNotBlank() && expires > 0) {
            _confirm.value = pendingAt(id, expires, ConfirmOrigin.WIFI)
            startConfirmTicker()
            setWifiFeedback(
                message = if (readError == null) {
                    tr("Cambio aplicado. Confírmalo antes de que el router lo deshaga.")
                } else {
                    null
                },
                error = readError?.let { tr("El cambio se aplicó, pero no se pudo releer: {0}", it) },
            )
            return
        }
        setWifiFeedback(
            message = if (readError == null) tr("Cambios aplicados y verificados") else null,
            error = readError,
        )
    }

    /** Relee el estado WiFi sin tocar la deteccion de radios ni el modo. */
    private suspend fun reloadWifi(): String? {
        val wifi = api.wifi()
        val wireless = api.wireless()
        var next = _wifi.value
        var readError: String? = null
        when (wifi) {
            is ApiResult.Ok -> next = next.copy(interfaces = wifi.value.interfaces, error = null)
            else -> {
                if (wifi == ApiResult.Unauthorized) _sessionExpired.value = true
                readError = describe(wifi)
            }
        }
        when (wireless) {
            is ApiResult.Ok -> next = next.copy(radios = wireless.value)
            else -> {
                if (wireless == ApiResult.Unauthorized) _sessionExpired.value = true
                if (readError == null) readError = describe(wireless)
            }
        }
        _wifi.value = next
        return readError
    }

    private fun setWifiFeedback(message: String? = null, error: String? = null) {
        _wifi.update { it.copy(busy = false, actionMessage = message, actionError = error) }
    }

    /**
     * [expires] va en el reloj del router. Se pasa a un plazo relativo con
     * la hora del router (cabecera Date) o, si no la manda, con la del movil,
     * y desde ahi se cuenta con el reloj monotono: un movil con la hora mal
     * no adelanta ni retrasa la tarjeta.
     */
    private fun pendingAt(id: String, expires: Long, origin: ConfirmOrigin): PendingConfirm {
        val serverNow = api.serverClock?.nowEpochSeconds() ?: now()
        val deadline = timeSource.markNow() + (expires - serverNow).coerceAtLeast(0).seconds
        confirmDeadline = deadline
        return PendingConfirm(
            id = id,
            expires = expires,
            secondsLeft = secondsLeft(deadline),
            origin = origin,
        )
    }

    /** Segundos que faltan, redondeando hacia arriba para no ensenar uno menos. */
    private fun secondsLeft(deadline: TimeMark): Int {
        val millis = (-deadline.elapsedNow()).inWholeMilliseconds
        return ((millis + 999) / 1_000).coerceAtLeast(0).toInt()
    }

    /**
     * Cuenta atras de la ventana. Al llegar a cero el router ya revirtio, asi
     * que se relee y se avisa: no se asume que el cambio sigue puesto.
     */
    private fun startConfirmTicker() {
        confirmJob?.cancel()
        confirmJob = viewModelScope.launch {
            while (true) {
                delay(1_000)
                val pending = _confirm.value ?: return@launch
                val left = confirmDeadline?.let { secondsLeft(it) } ?: 0
                if (left <= 0) {
                    _confirm.value = null
                    val readError = reloadAfterConfirm(pending.origin)
                    confirmFeedback(
                        pending.origin,
                        error = readError ?: tr("El router deshizo el cambio al no confirmarse a tiempo"),
                    )
                    return@launch
                }
                _confirm.value = pending.copy(secondsLeft = left)
            }
        }
    }

    /** GET /api/diagnostics/selftest. */
    fun loadSelfTest() {
        if (_diagnostics.value.selfTestBusy) return
        viewModelScope.launch {
            _diagnostics.update { it.copy(selfTestBusy = true) }
            when (val result = api.selfTest()) {
                is ApiResult.Ok -> _diagnostics.update {
                    it.copy(selfTestBusy = false, selfTest = result.value)
                }
                else -> _diagnostics.update {
                    it.copy(selfTestBusy = false, toolError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/diagnostics. El resultado se guarda como texto: la app no
     * interpreta ni resume lo que midió el router.
     */
    fun runDiagnostic(
        test: String,
        host: String = "",
        count: Int = 0,
        query: String = "",
        resolver: String = "",
        port: Int = 0,
    ) {
        if (_diagnostics.value.toolRunning != null) return
        viewModelScope.launch {
            _diagnostics.update {
                it.copy(toolRunning = test, toolResult = emptyList(), toolError = null)
            }
            when (val result = api.runDiagnostics(test, host, count, query, resolver, port)) {
                is ApiResult.Ok -> _diagnostics.update {
                    it.copy(toolRunning = null, toolResult = result.value.lines())
                }
                else -> _diagnostics.update {
                    it.copy(toolRunning = null, toolError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/leds/edit con `off`: apaga todas las luces del router o las
     * restaura. El panel devuelve el inventario releido, asi que la app no
     * supone el estado nuevo.
     */
    fun setLedsOff(off: Boolean) {
        if (_diagnostics.value.ledsBusy) return
        viewModelScope.launch {
            _diagnostics.update { it.copy(ledsBusy = true, ledsMessage = null, ledsError = null) }
            when (val result = api.setLedsOff(off)) {
                is ApiResult.Ok -> {
                    val response = result.value
                    val reverted = response.rolledBack ||
                        response.status == "rolled_back" ||
                        response.status == "failed"
                    _diagnostics.update { current ->
                        val leds = response.state?.leds ?: current.leds
                        current.copy(
                            ledsBusy = false,
                            leds = leds,
                            ledsApplicable = response.state?.applicable ?: current.ledsApplicable,
                            ledsMessage = if (reverted) {
                                null
                            } else if (off) {
                                tr("Luces apagadas")
                            } else {
                                tr("Luces restauradas")
                            },
                            ledsError = if (reverted) {
                                response.error?.takeIf { it.isNotBlank() } ?: tr("El router deshizo el cambio")
                            } else {
                                null
                            },
                        )
                    }
                }
                else -> _diagnostics.update { it.copy(ledsBusy = false, ledsError = failWith(result)) }
            }
        }
    }

    fun clearLedsFeedback() {
        _diagnostics.update { it.copy(ledsMessage = null, ledsError = null) }
    }

    fun clearToolResult() {
        _diagnostics.update { it.copy(toolResult = emptyList(), toolError = null) }
    }

    fun ensureDiagnostics() {
        if (_diagnostics.value.loaded || diagnosticsJob?.isActive == true) return
        loadDiagnostics()
    }

    /** Recarga los logs con [filter] (texto, no regex) y el inventario de LEDs. */
    fun loadDiagnostics(filter: String = _diagnostics.value.filter) {
        if (diagnosticsJob?.isActive == true) return
        diagnosticsJob = viewModelScope.launch {
            _diagnostics.update { it.copy(loading = true, error = null, filter = filter) }
            var next = _diagnostics.value.copy(loading = false, loaded = true)
            var failure: String? = null
            coroutineScope {
                val logs = async { api.logs(filter = filter) }
                val leds = async { api.leds() }
                val thermal = async { api.thermal() }
                when (val result = logs.await()) {
                    is ApiResult.Ok -> next = next.copy(logs = result.value.entries, logTotal = result.value.total)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                when (val result = leds.await()) {
                    is ApiResult.Ok -> next = next.copy(
                        ledsApplicable = result.value.applicable,
                        leds = result.value.leds,
                    )
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                // Las sondas son de paneles recientes y no existen en todos
                // los equipos: su ausencia no es un fallo de la pestana.
                (thermal.await() as? ApiResult.Ok)?.let { next = next.copy(thermal = it.value) }
            }
            _diagnostics.value = next.copy(error = failure)
        }
    }

    fun ensureTraffic() {
        if (_traffic.value.loaded || trafficJob?.isActive == true) return
        loadTraffic()
    }

    /**
     * Lecturas de contabilidad (nlbwmon) y de aplicaciones (netifyd). Cada una
     * es independiente: si una falta, el resto de la pantalla sigue. Nada de
     * esta pantalla escribe en el equipo.
     */
    fun loadTraffic() {
        if (trafficJob?.isActive == true) return
        trafficJob = viewModelScope.launch {
            _traffic.update { it.copy(loading = true, error = null) }
            var next = _traffic.value.copy(loading = false, loaded = true)
            var failure: String? = null
            fun fail(result: ApiResult<*>) {
                if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                failure = failure ?: describe(result)
            }
            coroutineScope {
                val nlbwmon = async { api.nlbwmon() }
                val top = async { api.nlbwmonTop() }
                val dpi = async { api.dpi() }
                val dpiApps = async { api.dpiApps() }
                val timeline = async { api.dpiTimeline() }
                val clients = async { api.clients() }
                val meta = async { api.clientMeta() }

                when (val result = nlbwmon.await()) {
                    is ApiResult.Ok -> next = next.copy(nlbwmon = result.value)
                    else -> fail(result)
                }
                when (val result = top.await()) {
                    is ApiResult.Ok -> next = next.copy(
                        devices = result.value.devices,
                        apps = result.value.apps,
                    )
                    else -> fail(result)
                }
                when (val result = dpi.await()) {
                    is ApiResult.Ok -> next = next.copy(dpi = result.value)
                    else -> fail(result)
                }
                when (val result = dpiApps.await()) {
                    is ApiResult.Ok -> next = next.copy(dpiApps = result.value.apps)
                    else -> fail(result)
                }
                when (val result = timeline.await()) {
                    is ApiResult.Ok -> next = next.copy(timeline = result.value)
                    else -> fail(result)
                }
                // Los nombres solo adornan las filas: si fallan no se avisa,
                // salvo que la sesion se haya caido.
                val clientsResult = clients.await()
                val metaResult = meta.await()
                if (clientsResult == ApiResult.Unauthorized || metaResult == ApiResult.Unauthorized) {
                    _sessionExpired.value = true
                }
                if (clientsResult is ApiResult.Ok) {
                    next = next.copy(clients = clientsResult.value.clients)
                }
                if (clientsResult is ApiResult.Ok && metaResult is ApiResult.Ok) {
                    val names = mutableMapOf<String, String>()
                    clientsResult.value.clients.forEach { client ->
                        val key = client.mac.lowercase()
                        if (key.isNotBlank()) names[key] = ClientMetaRules.effectiveName(metaResult.value.meta, client)
                    }
                    next = next.copy(names = names)
                }
            }
            _traffic.value = next.copy(error = failure)
        }
    }

    fun ensurePolicies() {
        if (_policies.value.loaded || policiesJob?.isActive == true) return
        loadPolicies()
    }

    /** GET /api/quotas, /api/client-limits y /api/parental, cada uno por su cuenta. */
    fun loadPolicies() {
        if (policiesJob?.isActive == true) return
        policiesJob = viewModelScope.launch {
            _policies.update { it.copy(loading = true, error = null) }
            var next = _policies.value.copy(loading = false, loaded = true, readOnly = api.readOnly)
            var failure: String? = null
            coroutineScope {
                val quotas = async { api.quotas() }
                val qos = async { api.clientLimits() }
                val parental = async { api.parental() }
                when (val result = quotas.await()) {
                    is ApiResult.Ok -> next = next.copy(quotas = result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                when (val result = qos.await()) {
                    is ApiResult.Ok -> next = next.copy(qos = result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
                when (val result = parental.await()) {
                    is ApiResult.Ok -> next = next.copy(parental = result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        failure = failure ?: describe(result)
                    }
                }
            }
            _policies.value = next.copy(error = failure)
        }
    }

    /**
     * POST /api/quotas. El router guarda el tope y la app relee las tres
     * politicas; no pinta el cambio por su cuenta.
     */
    fun saveQuota(device: ClientDto, quota: QuotaDto) {
        val mac = device.mac.lowercase()
        runPolicyWrite(mac, tr("Cuota guardada")) {
            api.setQuota(quota.copy(mac = mac, ip = quota.ip.ifBlank { device.ip.orEmpty() }))
        }
    }

    fun removeQuota(mac: String) = runPolicyWrite(mac, tr("Cuota quitada")) { api.deleteQuota(mac) }

    /**
     * POST /api/client-limits. El router sustituye la lista entera, asi que
     * se parte de la que tiene ahora (no de la pintada, que puede ser vieja)
     * y solo se cambia la fila de este dispositivo. Mbit/s; cero en una
     * direccion la deja sin tope.
     */
    fun saveQos(device: ClientDto, download: Int, upload: Int) {
        val mac = device.mac.lowercase()
        val ip = device.ip.orEmpty()
        runPolicyWrite(mac, tr("Velocidad guardada")) {
            writeClientLimits { current ->
                PolicyRules.withoutClientLimit(current, mac, ip) + ClientLimitEntryDto(
                    mac = mac,
                    ip = ip,
                    down = download,
                    up = upload,
                    name = device.name,
                )
            }
        }
    }

    /** Quitar un limite es mandar la lista sin ese dispositivo. */
    fun removeQos(device: ClientDto) {
        val mac = device.mac.lowercase()
        runPolicyWrite(mac, tr("Velocidad liberada")) {
            writeClientLimits { current -> PolicyRules.withoutClientLimit(current, mac, device.ip.orEmpty()) }
        }
    }

    /**
     * Relee la lista del router, la transforma con [edit] y la escribe. Un
     * `rolled_back` aqui quiere decir que algun comando de tc fallo: el
     * limite quedo guardado pero no aplicado entero, y se cuenta como fallo.
     */
    private suspend fun writeClientLimits(
        edit: (List<ClientLimitEntryDto>) -> List<ClientLimitEntryDto>,
    ): ApiResult<*> {
        val current = when (val read = api.clientLimits()) {
            is ApiResult.Ok -> read.value.limits.map {
                ClientLimitEntryDto(mac = it.mac, ip = it.ip, down = it.down, up = it.up, name = it.name)
            }
            else -> return read
        }
        return when (val result = api.setClientLimits(edit(current))) {
            is ApiResult.Ok -> partialClientLimits(result.value) ?: result
            else -> result
        }
    }

    private fun partialClientLimits(response: ClientLimitsWriteResponse): ApiResult<Nothing>? =
        if (response.rolledBack || response.status == "rolled_back" || response.status == "failed") {
            ApiResult.HttpError(
                500,
                response.error?.takeIf { it.isNotBlank() }
                    ?: tr("El router guardó los límites pero no pudo aplicarlos todos"),
            )
        } else {
            null
        }

    /**
     * POST /api/client-limits/install y sondeo de GET /api/wizard/job hasta
     * que el router acaba. Solo el propietario puede instalar; en una sesion
     * de solo lectura no se intenta.
     */
    fun installClientLimits() {
        val current = _policies.value
        if (api.readOnly || current.install != null || current.busyMac != null) return
        viewModelScope.launch {
            _policies.update {
                it.copy(install = InstallJobDto(phase = "updating"), actionMessage = null, actionError = null)
            }
            var job = when (val started = api.installClientLimits()) {
                is ApiResult.Ok -> started.value.job
                else -> {
                    _policies.update { it.copy(install = null, actionError = failWith(started)) }
                    return@launch
                }
            }
            var polls = 0
            while (job.phase != "done" && job.phase != "error" && polls < INSTALL_MAX_POLLS) {
                _policies.update { it.copy(install = job) }
                delay(INSTALL_POLL_MILLIS)
                polls++
                when (val status = api.installJob()) {
                    is ApiResult.Ok -> job = status.value.job
                    else -> {
                        _policies.update { it.copy(install = null, actionError = failWith(status)) }
                        return@launch
                    }
                }
            }
            when (job.phase) {
                "done" -> {
                    _policies.update { it.copy(install = null) }
                    finishPolicyWrite(tr("Soporte de límites instalado"))
                }
                "error" -> _policies.update {
                    it.copy(
                        install = null,
                        actionError = tr("No se pudo instalar el soporte de límites: {0}", job.error.ifBlank { job.phase }),
                    )
                }
                else -> _policies.update {
                    it.copy(
                        install = null,
                        actionError = tr("La instalación sigue en marcha en el router. Vuelve a mirar en un rato."),
                    )
                }
            }
        }
    }

    fun saveParental(rule: ParentalRuleDto) =
        runPolicyWrite(rule.mac.lowercase(), tr("Horario guardado")) { api.setParentalRule(rule) }

    fun removeParental(mac: String) =
        runPolicyWrite(mac, tr("Horario quitado")) { api.deleteParentalRule(mac) }

    fun clearPolicyFeedback() {
        _policies.update { it.copy(actionMessage = null, actionError = null) }
    }

    private fun runPolicyWrite(mac: String, message: String, write: suspend () -> ApiResult<*>) {
        if (_policies.value.busyMac != null) return
        viewModelScope.launch {
            _policies.update { it.copy(busyMac = mac, actionMessage = null, actionError = null) }
            val result = write()
            if (result !is ApiResult.Ok) {
                _policies.update { it.copy(busyMac = null, actionError = failWith(result)) }
                return@launch
            }
            finishPolicyWrite(message)
        }
    }

    /** Relectura de las tres politicas despues de escribir. */
    private suspend fun finishPolicyWrite(message: String) {
        var next = _policies.value.copy(
            busyMac = null,
            actionMessage = message,
            actionError = null,
            readOnly = api.readOnly,
        )
        var readError: String? = null
        coroutineScope {
            val quotas = async { api.quotas() }
            val qos = async { api.clientLimits() }
            val parental = async { api.parental() }
            when (val result = quotas.await()) {
                is ApiResult.Ok -> next = next.copy(quotas = result.value)
                else -> readError = readError ?: describe(result)
            }
            when (val result = qos.await()) {
                is ApiResult.Ok -> next = next.copy(qos = result.value)
                else -> readError = readError ?: describe(result)
            }
            when (val result = parental.await()) {
                is ApiResult.Ok -> next = next.copy(parental = result.value)
                else -> readError = readError ?: describe(result)
            }
        }
        if (readError != null) {
            next = next.copy(
                actionMessage = null,
                actionError = tr("Se guardó, pero no se pudo releer: {0}", readError),
            )
        }
        _policies.value = next
    }

    fun ensureFleet() {
        if (_fleet.value.loaded || fleetJob?.isActive == true) return
        loadFleet()
    }

    /** GET /api/fleet, los peers anunciados y el interruptor de descubrimiento. */
    fun loadFleet() {
        if (fleetJob?.isActive == true) return
        fleetJob = viewModelScope.launch {
            _fleet.update { it.copy(loading = true, error = null) }
            var next = _fleet.value.copy(loading = false, loaded = true)
            var failure: String? = null
            fun fail(result: ApiResult<*>) {
                if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                failure = failure ?: describe(result)
            }
            coroutineScope {
                val fleet = async { api.fleet() }
                val peers = async { api.fleetDiscovered() }
                val discovery = async { api.fleetDiscoveryConfig() }
                val drift = async { api.fleetWifiDrift() }
                when (val result = fleet.await()) {
                    is ApiResult.Ok -> next = next.copy(
                        nodes = sortedFleet(result.value.nodes),
                        canManage = result.value.canManage,
                        managedBy = result.value.managedBy.trim(),
                        manager = result.value.manager?.takeIf { it.id.isNotBlank() },
                        self = result.value.self?.takeIf { it.id.isNotBlank() },
                        supersededBy = result.value.supersededBy?.takeIf { it.id.isNotBlank() },
                    )
                    else -> fail(result)
                }
                when (val result = peers.await()) {
                    is ApiResult.Ok -> next = next.copy(discovered = result.value.peers)
                    else -> fail(result)
                }
                when (val result = discovery.await()) {
                    is ApiResult.Ok -> next = next.copy(discoveryEnabled = result.value.enabled)
                    else -> fail(result)
                }
                // La comparativa de WiFi es de paneles recientes: en uno viejo
                // da 404 y la pestana sigue entera.
                (drift.await() as? ApiResult.Ok)?.let { next = next.copy(wifiDrift = it.value) }
            }
            _fleet.value = next.copy(error = failure)
            // El estado de la flota vive en memoria del panel: tras un reinicio
            // llega vacío. Se comprueba una vez en vez de dejar todo en "sin
            // datos", igual que hace la página del panel (#760).
            val loaded = _fleet.value
            if (loaded.nodes.isNotEmpty() && loaded.nodes.all { !it.reachable && it.error.isNullOrBlank() }) {
                checkAllFleet()
            }
        }
    }

    /** POST /api/fleet/check: version y alcance frescos de un router. */
    fun checkFleetNode(id: String) {
        val state = _fleet.value
        if (state.checkingId != null || state.checkingAll) return
        viewModelScope.launch {
            _fleet.update { it.copy(checkingId = id, actionMessage = null, actionError = null) }
            when (val result = api.fleetCheck(id)) {
                is ApiResult.Ok -> _fleet.update {
                    it.copy(
                        checkingId = null,
                        nodes = replaceFleetNode(it.nodes, result.value),
                        actionMessage = checkSummary(result.value),
                    )
                }
                else -> _fleet.update { it.copy(checkingId = null, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/fleet/check-all: el panel los comprueba todos en paralelo. */
    /**
     * POST /api/fleet/reboot: reinicia todos los nodos, uno a uno. La respuesta
     * trae una fila por nodo; no se resume en un "ok".
     */
    fun rebootFleet() {
        if (!_fleet.value.canManage || _fleet.value.rebooting || _fleet.value.batch.running) return
        viewModelScope.launch {
            _fleet.update { it.copy(rebooting = true, rebootRows = emptyList(), actionMessage = null, actionError = null) }
            when (val result = api.rebootFleet()) {
                is ApiResult.Ok -> {
                    val rows = result.value.results
                    val applied = rows.count { it.state == "applied" }
                    val unconfirmed = rows.count { it.state == "unconfirmed" }
                    _fleet.update {
                        it.copy(
                            rebooting = false,
                            rebootRows = rows,
                            actionMessage = tr("Reinicio enviado: {0} confirmados, {1} sin confirmar", applied, unconfirmed),
                        )
                    }
                }
                else -> _fleet.update { it.copy(rebooting = false, actionError = failWith(result)) }
            }
        }
    }

    fun checkAllFleet() {
        val state = _fleet.value
        if (state.checkingAll || state.checkingId != null) return
        viewModelScope.launch {
            _fleet.update { it.copy(checkingAll = true, actionMessage = null, actionError = null) }
            when (val result = api.fleetCheckAll()) {
                is ApiResult.Ok -> {
                    val nodes = sortedFleet(result.value.nodes)
                    val summary = FleetRules.summary(nodes)
                    _fleet.update {
                        it.copy(
                            checkingAll = false,
                            nodes = nodes,
                            actionMessage = when {
                                nodes.isEmpty() -> tr("La flota está vacía")
                                summary.updates > 0 -> tr("{0} con actualización disponible", summary.updates)
                                else -> tr("Todo al día · {0} de {1} responden", summary.reachable, summary.total)
                            },
                        )
                    }
                }
                else -> _fleet.update { it.copy(checkingAll = false, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/fleet/discovery-config. */
    fun setFleetDiscovery(enabled: Boolean) {
        viewModelScope.launch {
            _fleet.update { it.copy(actionMessage = null, actionError = null) }
            when (val result = api.setFleetDiscoveryConfig(enabled)) {
                is ApiResult.Ok -> _fleet.update {
                    it.copy(
                        discoveryEnabled = result.value.enabled,
                        actionMessage = if (result.value.enabled) {
                            tr("Descubrimiento encendido")
                        } else {
                            tr("Descubrimiento apagado")
                        },
                    )
                }
                else -> _fleet.update { it.copy(actionError = failWith(result)) }
            }
        }
    }

    /**
     * POST /api/fleet/adopt. El panel verifica las credenciales contra el peer
     * antes de guardarlo; si no entran, el error es suyo y se muestra tal cual.
     */
    fun adoptFleetPeer(
        peer: DiscoveredPeerDto,
        name: String,
        password: String,
        onAdopted: (FleetAdoptRequest) -> Unit = {},
    ) {
        if (!_fleet.value.canManage || _fleet.value.adopting != null) return
        val cleanName = name.trim()
        val address = FleetRules.hostPort(peer.address, peer.port)
        viewModelScope.launch {
            _fleet.update { it.copy(adopting = peer.id, actionMessage = null, actionError = null) }
            val request = FleetAdoptRequest(peer.id, cleanName, address, password)
            when (val result = api.fleetAdopt(request)) {
                is ApiResult.Ok -> {
                    _fleet.update {
                        it.copy(
                            adopting = null,
                            actionMessage = tr("{0} añadido a la flota", cleanName),
                        )
                    }
                    onAdopted(request)
                    loadFleet()
                }
                else -> _fleet.update { it.copy(adopting = null, actionError = failWith(result)) }
            }
        }
    }

    fun clearFleetFeedback() {
        _fleet.update { it.copy(actionMessage = null, actionError = null) }
    }

    /**
     * Actualiza en lote los routers con version nueva, uno despues de otro.
     *
     * Antes comprueba la flota: omitir o actualizar con el estado viejo seria
     * adivinar. Cada router se da por actualizado solo cuando una comprobacion
     * posterior ve la version nueva; un 200 al aceptar la orden no cuenta.
     * Se puede detener entre comprobaciones, sin dejar el lote a medias.
     */
    fun startFleetUpdate() {
        val state = _fleet.value
        if (!state.canManage || state.batch.running || state.checkingAll || state.checkingId != null) return
        viewModelScope.launch {
            _fleet.update {
                it.copy(
                    actionMessage = null,
                    actionError = null,
                    checkingAll = true,
                    batch = FleetBatchState(running = true),
                )
            }
            val fresh = api.fleetCheckAll()
            if (fresh !is ApiResult.Ok) {
                _fleet.update {
                    it.copy(
                        checkingAll = false,
                        batch = FleetBatchState(),
                        actionError = failWith(fresh),
                    )
                }
                return@launch
            }
            val nodes = sortedFleet(fresh.value.nodes)
            val tasks = nodes.map { node ->
                val reason = FleetRules.skipReason(node)
                FleetTask(
                    id = node.id,
                    name = node.name.ifBlank { node.address.ifBlank { node.id } },
                    status = if (reason != null) FleetTaskStatus.SKIPPED else FleetTaskStatus.PENDING,
                    detail = reason.orEmpty(),
                )
            }
            _fleet.update {
                it.copy(
                    nodes = nodes,
                    checkingAll = false,
                    batch = FleetBatchState(running = true, tasks = tasks),
                )
            }
            val candidates = tasks.filter { it.status == FleetTaskStatus.PENDING }
            if (candidates.isEmpty()) {
                finishFleetBatch(tr("No hay nada que actualizar"))
                return@launch
            }
            for (task in candidates) {
                if (_fleet.value.batch.cancelled) break
                val before = _fleet.value.nodes.firstOrNull { it.id == task.id } ?: continue
                updateFleetTask(task.id) { it.copy(status = FleetTaskStatus.RUNNING, detail = tr("enviando la orden")) }
                val result = api.fleetUpdate(task.id)
                if (result !is ApiResult.Ok) {
                    updateFleetTask(task.id) {
                        it.copy(status = FleetTaskStatus.FAILED, detail = failWith(result))
                    }
                    continue
                }
                updateFleetTask(task.id) { it.copy(detail = tr("esperando a que vuelva")) }
                when (val outcome = awaitFleetVersion(before)) {
                    is FleetUpdateOutcome.Updated -> updateFleetTask(task.id) {
                        it.copy(status = FleetTaskStatus.UPDATED, detail = outcome.detail)
                    }
                    is FleetUpdateOutcome.Unconfirmed -> updateFleetTask(task.id) {
                        it.copy(status = FleetTaskStatus.UNCONFIRMED, detail = outcome.detail)
                    }
                }
            }
            markFleetTasksCancelled()
            finishFleetBatch(fleetBatchSummary())
        }
    }

    /** Detiene el lote en la siguiente comprobacion. Lo ya lanzado no se revierte. */
    fun cancelFleetUpdate() {
        _fleet.update { it.copy(batch = it.batch.copy(cancelled = true)) }
    }

    fun clearFleetBatch() {
        if (_fleet.value.batch.running) return
        _fleet.update { it.copy(batch = FleetBatchState()) }
    }

    private fun updateFleetTask(id: String, change: (FleetTask) -> FleetTask) {
        _fleet.update { state ->
            state.copy(
                batch = state.batch.copy(
                    tasks = state.batch.tasks.map { if (it.id == id) change(it) else it },
                ),
            )
        }
    }

    private fun markFleetTasksCancelled() {
        _fleet.update { state ->
            state.copy(
                batch = state.batch.copy(
                    tasks = state.batch.tasks.map {
                        if (it.status == FleetTaskStatus.PENDING) {
                            it.copy(
                                status = FleetTaskStatus.CANCELLED,
                                detail = tr("no ejecutado: lote detenido"),
                            )
                        } else {
                            it
                        }
                    },
                ),
            )
        }
    }

    private fun finishFleetBatch(message: String) {
        _fleet.update {
            it.copy(
                batch = it.batch.copy(running = false),
                actionMessage = message,
            )
        }
    }

    private fun fleetBatchSummary(): String {
        val tasks = _fleet.value.batch.tasks
        val updated = tasks.count { it.status == FleetTaskStatus.UPDATED }
        val unconfirmed = tasks.count { it.status == FleetTaskStatus.UNCONFIRMED }
        val failed = tasks.count { it.status == FleetTaskStatus.FAILED }
        val skipped = tasks.count { it.status == FleetTaskStatus.SKIPPED }
        val cancelled = tasks.count { it.status == FleetTaskStatus.CANCELLED }
        return buildList {
            if (updated > 0) add(tr("{0} actualizados", updated))
            if (unconfirmed > 0) add(tr("{0} sin confirmar", unconfirmed))
            if (failed > 0) add(tr("{0} con error", failed))
            if (skipped > 0) add(tr("{0} omitidos", skipped))
            if (cancelled > 0) add(tr("{0} no ejecutados", cancelled))
        }.joinToString(", ").ifBlank { tr("Sin cambios") }
    }

    /**
     * Espera a que el peer vuelva con una version distinta de [before]. El
     * panel del router se reinicia al actualizarse, asi que los fallos de
     * comprobacion intermedios son normales y se siguen esperando.
     */
    private suspend fun awaitFleetVersion(before: FleetNodeDto): FleetUpdateOutcome {
        repeat(UPDATE_POLLS) {
            delay(UPDATE_POLL_MS)
            if (_fleet.value.batch.cancelled) {
                return FleetUpdateOutcome.Unconfirmed(tr("detenido antes de confirmar"))
            }
            when (val result = api.fleetCheck(before.id)) {
                is ApiResult.Ok -> {
                    val node = result.value
                    _fleet.update { state -> state.copy(nodes = replaceFleetNode(state.nodes, node)) }
                    val changed = node.currentVersion.isNotBlank() && node.currentVersion != before.currentVersion
                    if (node.reachable && changed) {
                        return FleetUpdateOutcome.Updated(tr("ahora en la {0}", node.currentVersion))
                    }
                }
                ApiResult.Unauthorized -> _sessionExpired.value = true
                else -> Unit
            }
        }
        val minutes = UPDATE_POLLS * UPDATE_POLL_MS / 60_000
        val last = _fleet.value.nodes.firstOrNull { it.id == before.id }
        val detail = when {
            last == null -> tr("sin datos tras {0} min", minutes)
            !last.reachable -> tr("sigue sin responder tras {0} min", minutes)
            last.currentVersion.isNotBlank() -> tr("sigue en la {0} tras {1} min", last.currentVersion, minutes)
            else -> tr("sin confirmar tras {0} min", minutes)
        }
        return FleetUpdateOutcome.Unconfirmed(detail)
    }

    private fun sortedFleet(nodes: List<FleetNodeDto>): List<FleetNodeDto> =
        nodes.sortedBy { it.name.lowercase().ifBlank { it.address.lowercase() } }

    private fun replaceFleetNode(nodes: List<FleetNodeDto>, updated: FleetNodeDto): List<FleetNodeDto> =
        nodes.map { if (it.id == updated.id) updated else it }

    private fun checkSummary(node: FleetNodeDto): String {
        val name = node.name.ifBlank { node.id }
        return when {
            !node.reachable -> tr("{0} no responde", name)
            node.updateAvailable -> tr("{0} puede pasar a {1}", name, node.latestVersion)
            node.currentVersion.isNotBlank() -> tr("{0} está en la {1}", name, node.currentVersion)
            else -> tr("{0} responde", name)
        }
    }

    fun ensureStorage() {
        if (_storage.value.loaded || storageJob?.isActive == true) return
        loadStorage()
    }

    /** GET /api/storage: los discos que ve el router, solo lectura. */
    fun loadStorage() {
        if (storageJob?.isActive == true) return
        storageJob = viewModelScope.launch {
            _storage.update { it.copy(loading = true, error = null) }
            // El reparto del overlay es de paneles recientes: en uno viejo da
            // 404 y la pestana se pinta igual, sin esa tarjeta.
            coroutineScope {
                val disk = async { api.disk() }
                when (val result = api.storage()) {
                    is ApiResult.Ok -> _storage.update {
                        it.copy(loading = false, loaded = true, probe = result.value, error = null)
                    }
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        _storage.update {
                            it.copy(loading = false, loaded = true, error = describe(result))
                        }
                    }
                }
                (disk.await() as? ApiResult.Ok)?.let { result ->
                    _storage.update { it.copy(disk = result.value) }
                }
            }
        }
    }

    /**
     * POST /api/disk/clean. El router devuelve el reparto ya releido, asi que
     * se pinta lo que quedo y no lo que la app esperaba. La limpieza no toca
     * la red: no hay ventana de confirmacion que atender.
     */
    fun cleanDisk(id: String) {
        if (id.isBlank() || _storage.value.cleaning != null) return
        viewModelScope.launch {
            _storage.update { it.copy(cleaning = id, diskMessage = null, diskError = null) }
            when (val result = api.cleanDisk(id)) {
                is ApiResult.Ok -> _storage.update {
                    it.copy(
                        cleaning = null,
                        disk = result.value,
                        diskMessage = tr("Espacio liberado"),
                    )
                }
                else -> {
                    if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                    _storage.update { it.copy(cleaning = null, diskError = describe(result)) }
                }
            }
        }
    }

    /**
     * POST /api/storage/mount. El router deja la entrada de fstab y devuelve
     * el probe ya releido: se pinta ese, no el que esperaba la app.
     */
    fun mountStorage(device: String, target: String, readOnly: Boolean) {
        if (_storage.value.busy != null) return
        viewModelScope.launch {
            _storage.update {
                it.copy(busy = device, actionMessage = null, actionError = null)
            }
            when (val result = api.mountStorage(StorageMountRequest(device, target, readOnly))) {
                is ApiResult.Ok -> _storage.update {
                    it.copy(
                        busy = null,
                        probe = result.value,
                        actionMessage = tr("{0} montado en {1}", device.substringAfterLast('/'), target),
                    )
                }
                else -> _storage.update { it.copy(busy = null, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/storage/unmount. Solo para montajes creados por el panel. */
    fun unmountStorage(target: String) {
        if (_storage.value.busy != null) return
        viewModelScope.launch {
            _storage.update { it.copy(busy = target, actionMessage = null, actionError = null) }
            when (val result = api.unmountStorage(target)) {
                is ApiResult.Ok -> _storage.update {
                    it.copy(
                        busy = null,
                        probe = result.value,
                        actionMessage = tr("Desmontado {0}", target),
                    )
                }
                else -> _storage.update { it.copy(busy = null, actionError = failWith(result)) }
            }
        }
    }

    fun clearStorageFeedback() {
        _storage.update { it.copy(actionMessage = null, actionError = null) }
    }

    fun ensureSnapshots() {
        if (_snapshots.value.loaded || snapshotsJob?.isActive == true) return
        loadSnapshots()
    }

    fun loadSnapshots() {
        if (snapshotsJob?.isActive == true) return
        snapshotsJob = viewModelScope.launch {
            _snapshots.update { it.copy(loading = true, error = null) }
            when (val result = api.snapshots()) {
                is ApiResult.Ok -> _snapshots.update {
                    it.copy(loading = false, loaded = true, snapshots = result.value.snapshots, error = null)
                }
                else -> _snapshots.update {
                    it.copy(loading = false, loaded = true, error = failWith(result))
                }
            }
        }
    }

    /** POST /api/config/snapshot. */
    fun createSnapshot() {
        if (_snapshots.value.busy) return
        viewModelScope.launch {
            _snapshots.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.createSnapshot()) {
                is ApiResult.Ok -> {
                    val read = api.snapshots()
                    _snapshots.update { current ->
                        current.copy(
                            busy = false,
                            snapshots = (read as? ApiResult.Ok)?.value?.snapshots ?: current.snapshots,
                            actionMessage = tr("Copia {0} guardada", result.value.id),
                        )
                    }
                }
                else -> _snapshots.update { it.copy(busy = false, actionError = failWith(result)) }
            }
        }
    }

    /**
     * Diff contra lo que hay ahora. No se guarda una copia temporal para
     * comparar: el router conserva dos y la nueva echaria a la mas antigua.
     * Un panel que no sabe comparar con lo actual contesta 400.
     */
    fun showSnapshotDiff(id: String) {
        if (_snapshots.value.diffBusy) return
        viewModelScope.launch {
            _snapshots.update { it.copy(diffBusy = true, diffFor = id, diff = null, actionError = null) }
            when (val diff = api.diffSnapshotWithCurrent(id)) {
                is ApiResult.Ok -> _snapshots.update { it.copy(diffBusy = false, diff = diff.value.diffs) }
                else -> {
                    val error = if (diff is ApiResult.HttpError && diff.code == 400) {
                        tr("Este router necesita una versión más nueva de NetGrip para comparar la copia.")
                    } else {
                        failWith(diff)
                    }
                    _snapshots.update { it.copy(diffBusy = false, actionError = error) }
                }
            }
        }
    }

    fun closeSnapshotDiff() {
        _snapshots.update { it.copy(diffFor = null, diff = null) }
    }

    /** POST /api/config/rollback: restaura la copia y recarga la red. */
    fun rollbackSnapshot(id: String) {
        if (_snapshots.value.busy) return
        viewModelScope.launch {
            _snapshots.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.rollbackSnapshot(id)) {
                is ApiResult.Ok -> {
                    _snapshots.update {
                        it.copy(
                            busy = false,
                            diffFor = null,
                            diff = null,
                            actionMessage = tr("Configuración restaurada desde {0}", id),
                        )
                    }
                    loadSnapshots()
                }
                else -> _snapshots.update { it.copy(busy = false, actionError = failWith(result)) }
            }
        }
    }

    /** DELETE /api/config/snapshot?id. */
    fun deleteSnapshot(id: String) {
        if (_snapshots.value.busy) return
        viewModelScope.launch {
            _snapshots.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.deleteSnapshot(id)) {
                is ApiResult.Ok -> {
                    val read = api.snapshots()
                    _snapshots.update { current ->
                        current.copy(
                            busy = false,
                            snapshots = (read as? ApiResult.Ok)?.value?.snapshots ?: current.snapshots,
                            actionMessage = tr("Copia {0} borrada", id),
                        )
                    }
                }
                else -> _snapshots.update { it.copy(busy = false, actionError = failWith(result)) }
            }
        }
    }

    fun clearSnapshotFeedback() {
        _snapshots.update { it.copy(actionMessage = null, actionError = null) }
    }

    fun ensureRemote() {
        if (_remote.value.loaded || remoteJob?.isActive == true) return
        loadRemote()
    }

    fun loadRemote() {
        if (remoteJob?.isActive == true) return
        remoteJob = viewModelScope.launch {
            _remote.update { it.copy(loading = true, error = null) }
            var next = _remote.value.copy(loading = false, loaded = true, error = null)
            var failure: String? = null
            fun <T> merge(result: ApiResult<T>, apply: (T) -> Unit) {
                when (result) {
                    is ApiResult.Ok -> apply(result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        if (failure == null) failure = describe(result)
                    }
                }
            }
            coroutineScope {
                val ts = async { api.tailscale() }
                val wg = async { api.wireGuard() }
                val ovpn = async { api.openVpn() }
                val ddns = async { api.ddns() }
                val exposure = async { api.remoteAccess() }
                // Cada transporte puede faltar en este router: un 502 aislado
                // no debe tumbar la pantalla entera.
                (ts.await() as? ApiResult.Ok)?.let { next = next.copy(tailscale = it.value) }
                (wg.await() as? ApiResult.Ok)?.let { next = next.copy(wireguard = it.value) }
                (ovpn.await() as? ApiResult.Ok)?.let { next = next.copy(openvpn = it.value) }
                (ddns.await() as? ApiResult.Ok)?.let { next = next.copy(ddns = it.value) }
                merge(exposure.await()) { next = next.copy(exposure = it) }
            }
            _remote.value = next.copy(error = failure)
        }
    }

    /** POST /api/tailscale: arranca o para el nodo Tailscale del router. */
    fun setTailscale(enabled: Boolean) {
        if (_remote.value.busy) return
        viewModelScope.launch {
            _remote.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setTailscale(enabled)) {
                is ApiResult.Ok -> finishRemoteWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    reload = { (api.tailscale() as? ApiResult.Ok)?.value?.let { _remote.update { r -> r.copy(tailscale = it) } } },
                    okMessage = if (enabled) tr("Tailscale conectado") else tr("Tailscale detenido"),
                )
                else -> setRemoteFeedback(error = failWith(result))
            }
        }
    }

    /**
     * POST /api/remoteaccess: abre o cierra un permiso de entrada desde la
     * WAN. El router lo aplica por su ventana de confirmacion (el cambio de
     * cortafuegos puede cortar el camino por el que entra el movil), asi que
     * con `confirm` en la respuesta se abre la ventana y no se da el permiso
     * por hecho hasta que el usuario lo mantiene.
     */
    fun setRemoteAccess(req: RemoteAccessRequest) {
        if (_remote.value.busy) return
        if (_confirm.value != null) {
            setRemoteFeedback(error = tr("Hay un cambio sin confirmar: resuélvelo antes de hacer otro."))
            return
        }
        viewModelScope.launch {
            _remote.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.setRemoteAccess(req)) {
                is ApiResult.Ok -> {
                    val response = result.value
                    val failed = response.rolledBack || response.status == "rolled_back" || response.status == "failed"
                    val id = response.confirm?.id.orEmpty()
                    val expires = response.confirm?.expires ?: 0
                    if (failed || id.isBlank() || expires <= 0) {
                        finishRemoteWrite(
                            status = response.status,
                            rolledBack = response.rolledBack,
                            error = response.error,
                            reload = { reloadRemoteExposure() },
                            okMessage = tr("Permiso actualizado y verificado"),
                        )
                        return@launch
                    }
                    val readError = reloadRemoteExposure()
                    _confirm.value = pendingAt(id, expires, ConfirmOrigin.REMOTE)
                    startConfirmTicker()
                    setRemoteFeedback(
                        message = if (readError == null) {
                            tr("Permiso aplicado. Confírmalo antes de que el router lo deshaga.")
                        } else {
                            null
                        },
                        error = readError?.let { tr("El cambio se aplicó, pero no se pudo releer: {0}", it) },
                    )
                }
                else -> setRemoteFeedback(error = failWith(result))
            }
        }
    }

    /** Relee solo los permisos de entrada desde la WAN. */
    private suspend fun reloadRemoteExposure(): String? = when (val result = api.remoteAccess()) {
        is ApiResult.Ok -> {
            _remote.update { it.copy(exposure = result.value) }
            null
        }
        else -> {
            if (result == ApiResult.Unauthorized) _sessionExpired.value = true
            describe(result)
        }
    }

    /** POST /api/ddns/force: pide al router que actualice los nombres. */
    fun forceDdns() {
        if (_remote.value.busy) return
        viewModelScope.launch {
            _remote.update { it.copy(busy = true, actionMessage = null, actionError = null) }
            when (val result = api.forceDdns()) {
                is ApiResult.Ok -> finishRemoteWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    reload = { (api.ddns() as? ApiResult.Ok)?.value?.let { _remote.update { r -> r.copy(ddns = it) } } },
                    okMessage = tr("Actualización de DDNS pedida al router"),
                )
                else -> setRemoteFeedback(error = failWith(result))
            }
        }
    }

    fun clearRemoteFeedback() {
        _remote.update { it.copy(actionMessage = null, actionError = null) }
    }

    private suspend fun finishRemoteWrite(
        status: String,
        rolledBack: Boolean,
        error: String?,
        reload: suspend () -> Unit,
        okMessage: String,
    ) {
        reload()
        when {
            rolledBack || status == "rolled_back" || status == "failed" -> setRemoteFeedback(
                error = error?.takeIf { it.isNotBlank() } ?: tr("El router deshizo el cambio"),
            )
            error != null && error.isNotBlank() -> setRemoteFeedback(error = error)
            else -> setRemoteFeedback(message = okMessage)
        }
    }

    private fun setRemoteFeedback(message: String? = null, error: String? = null) {
        _remote.update { it.copy(busy = false, actionMessage = message, actionError = error) }
    }

    fun ensurePorts() {
        if (_ports.value.loaded || portsJob?.isActive == true) return
        loadPorts()
    }

    fun loadPorts() {
        if (portsJob?.isActive == true) return
        portsJob = viewModelScope.launch {
            _ports.update { it.copy(loading = true, error = null) }
            _ports.value = when (val result = api.ethPorts()) {
                is ApiResult.Ok -> PortsState(loaded = true, ports = result.value.ports)
                else -> PortsState(loaded = true, error = failWith(result))
            }
        }
    }

    fun ensureSettings() {
        if (_settings.value.loaded || settingsJob?.isActive == true) return
        loadSettings()
    }

    fun loadSettings() {
        if (settingsJob?.isActive == true) return
        settingsJob = viewModelScope.launch {
            _settings.update { it.copy(loading = true, error = null) }
            // Conserva los avisos de la ultima accion: recargar no debe
            // borrar el resultado que el usuario acaba de provocar.
            var next = _settings.value.copy(loading = false, loaded = true, error = null)
            var failure: String? = null
            fun <T> merge(result: ApiResult<T>, apply: (T) -> Unit) {
                when (result) {
                    is ApiResult.Ok -> apply(result.value)
                    else -> {
                        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
                        if (failure == null) failure = describe(result)
                    }
                }
            }
            coroutineScope {
                val board = async { api.board() }
                val mode = async { api.mode() }
                val access = async { api.access() }
                val mdns = async { api.mdns() }
                val time = async { api.time() }
                val ipv6 = async { api.ipv6() }
                val kernelCve = async { api.kernelCve() }
                val releaseSupport = async { api.releaseSupport() }
                val changes = async { api.changes() }
                val update = async { api.selfUpdate() }
                val firmware = async { api.updateCheck() }
                val schedule = async { api.selfUpdateSchedule() }
                val telegram = async { api.telegram() }
                val ntfy = async { api.ntfy() }
                val email = async { api.email() }
                merge(board.await()) { next = next.copy(board = it) }
                merge(mode.await()) { next = next.copy(mode = it) }
                merge(access.await()) { next = next.copy(access = it) }
                merge(mdns.await()) { next = next.copy(mdns = it) }
                // Hora e IPv6 no existen en todos los equipos: si el router no
                // los sirve, la pestana sigue entera y la tarjeta lo dice.
                (time.await() as? ApiResult.Ok)?.let { next = next.copy(time = it.value) }
                (ipv6.await() as? ApiResult.Ok)?.let { next = next.copy(ipv6 = it.value) }
                // Los dos avisos son de paneles recientes: en uno viejo dan
                // 404 y la pestana no debe enterarse.
                (kernelCve.await() as? ApiResult.Ok)?.let { next = next.copy(kernelCve = it.value) }
                (releaseSupport.await() as? ApiResult.Ok)?.let {
                    next = next.copy(releaseSupport = it.value)
                }
                (changes.await() as? ApiResult.Ok)?.let { next = next.copy(changes = it.value) }
                merge(update.await()) { next = next.copy(selfUpdate = it) }
                // Un router sin owut responde 502 en este check: no es un
                // fallo de la pestana, la tarjeta lo explica.
                (firmware.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(firmware = result.value)
                }
                (schedule.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(selfUpdateSchedule = result.value)
                }
                (telegram.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(telegram = result.value)
                }
                (ntfy.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(ntfy = result.value)
                }
                (email.await() as? ApiResult.Ok)?.let { result ->
                    next = next.copy(email = result.value)
                }
            }
            _settings.value = next.copy(error = failure)
        }
    }

    /**
     * POST /api/reboot y espera a que el router vuelva. No pinta nada al
     * aceptarse: la app solo confirma cuando /api/me responde otra vez.
     */
    fun rebootRouter() {
        if (_settings.value.actionBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(actionBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.reboot()) {
                is ApiResult.Ok -> {
                    _settings.update { it.copy(rebooting = true) }
                    when (waitForRouter()) {
                        BootOutcome.Back -> {
                            _settings.update {
                                it.copy(
                                    rebooting = false,
                                    actionBusy = false,
                                    actionMessage = tr("El router ha vuelto a responder"),
                                )
                            }
                            loadSettings()
                        }
                        BootOutcome.SessionLost -> {
                            _settings.update { it.copy(rebooting = false, actionBusy = false) }
                            _sessionExpired.value = true
                        }
                        BootOutcome.Timeout -> {
                            _settings.update {
                                it.copy(
                                    rebooting = false,
                                    actionBusy = false,
                                    actionError = tr("El router no responde todavía. Puede tardar algo más: comprueba la red o vuelve a entrar cuando esté listo."),
                                )
                            }
                        }
                    }
                }
                else -> _settings.update {
                    it.copy(actionBusy = false, actionError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/password. El router invalida todas las sesiones, asi que un
     * 204 cierra la sesion de la app y devuelve al login con un aviso.
     */
    fun changePassword(current: String, next: String) {
        if (_settings.value.actionBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(actionBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.changePassword(current, next)) {
                is ApiResult.Ok -> {
                    _settings.update { it.copy(actionBusy = false) }
                    _passwordChanged.value = true
                }
                else -> _settings.update {
                    it.copy(actionBusy = false, actionError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/update. Antes de llamar, la UI ya comprobo que hay version
     * nueva y que owut dice que se puede. Tras aceptar, owut compila la imagen
     * en el ASU, la descarga, la instala y reinicia: solo cuenta como hecho
     * cuando el router se ha caido y ha vuelto (#98).
     */
    fun installFirmware() {
        if (_settings.value.actionBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(actionBusy = true, firmwareRunning = true, actionMessage = null, actionError = null) }
            when (val result = api.startFirmwareUpdate()) {
                is ApiResult.Ok -> {
                    _settings.update {
                        it.copy(rebooting = true, updateProgress = tr("owut está preparando la actualización."))
                    }
                    val outcome = watchFirmwareUpgrade()
                    _settings.update {
                        it.copy(rebooting = false, firmwareRunning = false, actionBusy = false, updateProgress = null)
                    }
                    when (outcome) {
                        is UpdateOutcome.Back -> {
                            _settings.update { it.copy(actionMessage = tr("El router ha vuelto tras el firmware")) }
                            loadSettings()
                        }
                        UpdateOutcome.SessionLost -> _sessionExpired.value = true
                        is UpdateOutcome.Failed -> _settings.update { it.copy(actionError = outcome.message) }
                        is UpdateOutcome.Timeout -> _settings.update {
                            it.copy(
                                actionError = if (outcome.sawDown) {
                                    tr("El router sigue sin responder. Un sysupgrade puede tardar varios minutos: vuelve a entrar cuando esté listo.")
                                } else {
                                    tr(
                                        "La actualización del firmware no ha terminado tras {0} min y el router no se ha reiniciado. Revisa su estado en el panel web.",
                                        FIRMWARE_ATTEMPTS * FIRMWARE_INTERVAL_MS / 60_000,
                                    )
                                },
                            )
                        }
                    }
                }
                else -> _settings.update {
                    it.copy(actionBusy = false, firmwareRunning = false, actionError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/selfupdate: descarga y reinicia el panel, sin tocar el router.
     * El panel sigue respondiendo mientras descarga, asi que solo cuenta como
     * hecho cuando /api/version da otra version, o cuando el proceso se ha
     * reiniciado y el panel no puede decir su version (#98).
     */
    fun updateNetGrip() {
        if (_settings.value.actionBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(actionBusy = true, selfUpdateRunning = true, actionMessage = null, actionError = null) }
            val before = (api.version() as? ApiResult.Ok)?.value?.version?.trim()?.takeIf { it.isNotBlank() }
            when (val result = api.startSelfUpdate()) {
                is ApiResult.Ok -> {
                    _settings.update {
                        it.copy(rebooting = true, updateProgress = tr("Descargando la nueva versión del panel."))
                    }
                    val outcome = watchSelfUpdate(before)
                    _settings.update {
                        it.copy(rebooting = false, selfUpdateRunning = false, actionBusy = false, updateProgress = null)
                    }
                    when (outcome) {
                        is UpdateOutcome.Back -> {
                            _settings.update {
                                it.copy(
                                    actionMessage = outcome.version?.let { version ->
                                        tr("El panel se ha actualizado a la {0}", version)
                                    } ?: tr("El panel se ha actualizado y ha vuelto"),
                                )
                            }
                            loadSettings()
                        }
                        UpdateOutcome.SessionLost -> _sessionExpired.value = true
                        is UpdateOutcome.Failed -> _settings.update { it.copy(actionError = outcome.message) }
                        is UpdateOutcome.Timeout -> _settings.update {
                            it.copy(
                                actionError = if (outcome.sawDown) {
                                    tr("El panel no ha vuelto todavía. Comprueba la conexión con el router.")
                                } else {
                                    tr(
                                        "La actualización del panel no ha terminado tras {0} min. Revisa su estado en el panel web.",
                                        SELF_UPDATE_ATTEMPTS * SELF_UPDATE_INTERVAL_MS / 60_000,
                                    )
                                },
                            )
                        }
                    }
                }
                else -> _settings.update {
                    it.copy(actionBusy = false, selfUpdateRunning = false, actionError = failWith(result))
                }
            }
        }
    }

    /**
     * Sigue un sysupgrade hasta el final, como el panel web (upgradeWatch.ts).
     * Mientras owut trabaja el router responde a todo, asi que una respuesta
     * de /api/me no dice nada: se da por hecho cuando el router deja de
     * responder dos sondeos seguidos (un corte suelto no cuenta) y vuelve.
     * /api/update/status da la fase de owut y su error; un panel sin ese
     * endpoint solo cuenta el reinicio.
     */
    private suspend fun watchFirmwareUpgrade(): UpdateOutcome {
        var sawDown = false
        var failures = 0
        var exitedAt = -1
        for (poll in 0 until FIRMWARE_ATTEMPTS) {
            delay(FIRMWARE_INTERVAL_MS)
            when (api.me()) {
                is ApiResult.Ok -> failures = 0
                ApiResult.Unauthorized -> return UpdateOutcome.SessionLost
                else -> {
                    failures += 1
                    if (failures >= 2 && !sawDown) {
                        sawDown = true
                        publishUpdateProgress(tr("El router se está reiniciando con el firmware nuevo."))
                    }
                    continue
                }
            }
            if (sawDown) return UpdateOutcome.Back(null)
            val status = when (val result = api.firmwareUpgradeStatus()) {
                is ApiResult.Ok -> result.value
                ApiResult.Unauthorized -> return UpdateOutcome.SessionLost
                else -> null
            } ?: continue
            when {
                status.upgradeStarted -> {
                    exitedAt = -1
                    publishUpdateProgress(firmwarePhaseText(status.progress))
                }
                status.upgradeError.isNotBlank() -> return UpdateOutcome.Failed(status.upgradeError)
                else -> {
                    // owut acabo bien: el reinicio esta al caer. Se le da un
                    // margen; si no llega, se comprueba si la version cambio.
                    if (exitedAt < 0) exitedAt = poll
                    publishUpdateProgress(tr("Instalando la imagen y reiniciando."))
                    if (poll - exitedAt >= FIRMWARE_REBOOT_GRACE_POLLS) {
                        val check = api.updateCheck()
                        return if (check is ApiResult.Ok && !check.value.available) {
                            UpdateOutcome.Back(null)
                        } else {
                            UpdateOutcome.Failed(
                                tr("La actualización no llegó a reiniciar el router. Revisa el registro de owut en /tmp/netgrip.upgrade.log."),
                            )
                        }
                    }
                }
            }
        }
        return UpdateOutcome.Timeout(sawDown)
    }

    /**
     * Sigue la actualizacion del panel. Hecho cuando /api/version da una
     * version distinta de [before], o cuando el proceso se ha reiniciado (se
     * cayo, o paso de "restarting" a "idle") sin que se sepa su version. Si
     * vuelve con la misma version, la actualizacion no se aplico.
     */
    private suspend fun watchSelfUpdate(before: String?): UpdateOutcome {
        var sawDown = false
        var sawRestarting = false
        repeat(SELF_UPDATE_ATTEMPTS) {
            delay(SELF_UPDATE_INTERVAL_MS)
            val status = when (val result = api.selfUpdateStatus()) {
                is ApiResult.Ok -> result.value
                ApiResult.Unauthorized -> return UpdateOutcome.SessionLost
                else -> {
                    if (!sawDown) {
                        sawDown = true
                        publishUpdateProgress(tr("Reiniciando el panel."))
                    }
                    return@repeat
                }
            }
            if (status.phase == "error") {
                return UpdateOutcome.Failed(status.message.ifBlank { tr("No se pudo aplicar la actualización del panel.") })
            }
            // Un 404 es un panel sin /api/version: entonces solo cuenta el reinicio.
            val running = when (val result = api.version()) {
                is ApiResult.Ok -> result.value.version.trim().takeIf { it.isNotBlank() }
                ApiResult.Unauthorized -> return UpdateOutcome.SessionLost
                is ApiResult.HttpError -> if (result.code == 404) null else return@repeat
                else -> return@repeat
            }
            if (before != null && running != null && running != before) return UpdateOutcome.Back(running)
            when (status.phase) {
                "restarting" -> sawRestarting = true
                "idle" -> if (sawRestarting) sawDown = true
            }
            selfUpdatePhaseText(status)?.let { publishUpdateProgress(it) }
            val inFlight = status.phase == "downloading" || status.phase == "installing" || status.phase == "restarting"
            if (sawDown && !inFlight) {
                if (before == null || running == null) return UpdateOutcome.Back(running)
                return UpdateOutcome.Failed(
                    tr("El panel ha vuelto pero sigue en la versión {0}: la actualización no se aplicó.", running),
                )
            }
        }
        return UpdateOutcome.Timeout(sawDown)
    }

    private fun publishUpdateProgress(text: String) {
        _settings.update { it.copy(updateProgress = text) }
    }

    /** Fase de owut con el texto del panel web (update.phase*). */
    private fun firmwarePhaseText(progress: UpgradeProgressDto?): String = when (progress?.phase) {
        "queued" -> when {
            progress.queueAhead < 0 -> tr("Esperando en la cola de compilación del servidor de OpenWrt.")
            progress.queueAhead == 1 -> tr("Esperando en la cola de compilación: hay 1 imagen por delante.")
            else -> tr("Esperando en la cola de compilación: hay {0} imágenes por delante.", progress.queueAhead)
        }
        "building" -> if (progress.builderStatus.isBlank()) {
            tr("Compilando la imagen en el servidor de OpenWrt.")
        } else {
            tr("Compilando la imagen en el servidor de OpenWrt ({0}).", progress.builderStatus)
        }
        "built" -> tr("Imagen compilada. Descargándola.")
        "downloaded" -> tr("Imagen descargada. A punto de instalarla.")
        "installing" -> tr("Instalando la imagen y reiniciando.")
        "build-failed" -> tr("El servidor de OpenWrt no pudo compilar la imagen.")
        else -> tr("owut está preparando la actualización.")
    }

    private fun selfUpdatePhaseText(status: SelfUpdateStatusDto): String? = when (status.phase) {
        "downloading" -> if (status.progress > 0) {
            tr("Descargando la nueva versión del panel ({0} %).", status.progress)
        } else {
            tr("Descargando la nueva versión del panel.")
        }
        "installing" -> tr("Instalando la nueva versión del panel.")
        "restarting" -> tr("Reiniciando el panel.")
        else -> null
    }

    /**
     * PUT /api/selfupdate/schedule. Se manda solo lo que cambia y se
     * confirma con la relectura de la programacion.
     */
    fun saveSelfUpdateSchedule(
        enabled: Boolean? = null,
        intervalHours: Int? = null,
        windowStart: Int? = null,
        windowEnd: Int? = null,
    ) {
        if (_settings.value.scheduleSaving) return
        viewModelScope.launch {
            _settings.update { it.copy(scheduleSaving = true, actionMessage = null, actionError = null) }
            when (val result = api.setSelfUpdateSchedule(
                SelfUpdateScheduleRequest(enabled, intervalHours, windowStart, windowEnd),
            )) {
                is ApiResult.Ok -> {
                    var next = _settings.value.copy(selfUpdateSchedule = result.value)
                    when (val read = api.selfUpdateSchedule()) {
                        is ApiResult.Ok -> next = next.copy(selfUpdateSchedule = read.value)
                        else -> next = next.copy(actionError = tr("Programación guardada, pero no se pudo releer"))
                    }
                    _settings.update {
                        next.copy(
                            scheduleSaving = false,
                            actionMessage = if (next.actionError == null) tr("Programación guardada") else null,
                        )
                    }
                }
                else -> _settings.update {
                    it.copy(scheduleSaving = false, actionError = failWith(result))
                }
            }
        }
    }

    /**
     * POST /api/telegram. Un token vacio conserva el guardado, asi que el
     * campo se puede dejar en blanco al cambiar solo el chat.
     */
    fun saveTelegram(botToken: String, chatId: String, enabled: Boolean) {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.setTelegram(TelegramSetRequest(botToken, chatId, enabled))) {
                is ApiResult.Ok -> {
                    val name = result.value.botName
                    val chat = result.value.chatName
                    val read = api.telegram()
                    _settings.update { current ->
                        current.copy(
                            notifyBusy = false,
                            telegram = (read as? ApiResult.Ok)?.value ?: current.telegram,
                            actionMessage = buildString {
                                append(tr("Telegram guardado"))
                                if (name.isNotBlank()) append(": $name")
                                if (chat.isNotBlank()) append(" " + tr("en {0}", chat))
                            },
                        )
                    }
                }
                else -> _settings.update {
                    it.copy(notifyBusy = false, actionError = failWith(result))
                }
            }
        }
    }

    /** POST /api/telegram/test: el resultado es del router, no de la app. */
    fun testTelegram() {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.testTelegram()) {
                is ApiResult.Ok -> _settings.update {
                    it.copy(
                        notifyBusy = false,
                        actionMessage = if (result.value.ok) tr("Mensaje de prueba enviado") else tr("El router no confirmó el envío"),
                    )
                }
                else -> _settings.update { it.copy(notifyBusy = false, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/ntfy. */
    /** POST /api/email: guarda sin devolver la contrasena. */
    /**
     * POST /api/time. La validacion vive en [PreferenceRules]: un formulario
     * sin cambios o con un NTP que no es un host no sale a la red.
     */
    fun saveTime(zone: String, ntpServer: String) {
        if (_settings.value.preferenceBusy) return
        when (val form = PreferenceRules.timeForm(_settings.value.time, zone, ntpServer)) {
            is TimeFormResult.Invalid -> _settings.update {
                it.copy(
                    actionMessage = null,
                    actionError = when (form.reason) {
                        TimeFormError.NOTHING_TO_CHANGE -> tr("No hay nada que cambiar")
                        TimeFormError.INVALID_NTP_SERVER -> tr("El servidor NTP no parece un nombre de equipo válido")
                        TimeFormError.UNKNOWN_ZONE -> tr("Esa zona horaria no está en la lista del router")
                    },
                )
            }
            is TimeFormResult.Ready -> viewModelScope.launch {
                _settings.update { it.copy(preferenceBusy = true, actionMessage = null, actionError = null) }
                when (val result = api.setTime(form.request)) {
                    is ApiResult.Ok -> finishPreferenceWrite(
                        status = result.value.status,
                        rolledBack = result.value.rolledBack,
                        error = result.value.error,
                        okMessage = tr("Hora del router guardada"),
                    ) { state -> result.value.state?.let { state.copy(time = it) } ?: state }
                    else -> setPreferenceFeedback(error = failWith(result))
                }
            }
        }
    }

    /** POST /api/mdns: umdns encendido o apagado. */
    fun setMdnsEnabled(enabled: Boolean) {
        if (_settings.value.preferenceBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(preferenceBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.setMdns(enabled)) {
                is ApiResult.Ok -> finishPreferenceWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    okMessage = if (enabled) tr("mDNS activado") else tr("mDNS desactivado"),
                ) { state -> result.value.state?.let { state.copy(mdns = it) } ?: state }
                else -> setPreferenceFeedback(error = failWith(result))
            }
        }
    }

    /**
     * POST /api/ipv6. El router revierte solo si la red se cae, asi que aqui
     * se cuenta el veredicto en vez de dar el cambio por bueno.
     */
    fun setIpv6Enabled(enabled: Boolean) {
        if (_settings.value.preferenceBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(preferenceBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.setIpv6(enabled)) {
                is ApiResult.Ok -> finishPreferenceWrite(
                    status = result.value.status,
                    rolledBack = result.value.rolledBack,
                    error = result.value.error,
                    okMessage = if (enabled) tr("IPv6 activado") else tr("IPv6 desactivado"),
                ) { state -> result.value.state?.let { state.copy(ipv6 = it) } ?: state }
                else -> setPreferenceFeedback(error = failWith(result))
            }
        }
    }

    /**
     * Cierra una escritura de preferencias: guarda el estado que devolvio el
     * router y cuenta si lo aplico o lo deshizo.
     */
    private fun finishPreferenceWrite(
        status: String,
        rolledBack: Boolean,
        error: String?,
        okMessage: String,
        applyState: (SettingsState) -> SettingsState,
    ) {
        val reverted = rolledBack || status == "rolled_back" || status == "failed"
        _settings.update { current ->
            val next = applyState(current)
            next.copy(
                preferenceBusy = false,
                actionMessage = if (reverted) null else okMessage,
                actionError = if (reverted) {
                    error?.takeIf { it.isNotBlank() } ?: tr("El router deshizo el cambio")
                } else {
                    null
                },
            )
        }
    }

    private fun setPreferenceFeedback(message: String? = null, error: String? = null) {
        _settings.update { it.copy(preferenceBusy = false, actionMessage = message, actionError = error) }
    }

    /**
     * POST /api/changes/undo: pone de vuelta lo que un cambio piso. El router
     * lo aplica por la ventana de confirmacion, asi que la app abre esa
     * ventana en vez de dar el deshacer por cerrado.
     */
    fun undoChange(id: String) {
        if (_settings.value.actionBusy) return
        if (_confirm.value != null) {
            _settings.update {
                it.copy(actionError = tr("Hay un cambio sin confirmar: resuélvelo antes de deshacer otro."))
            }
            return
        }
        viewModelScope.launch {
            _settings.update { it.copy(actionBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.undoChange(id)) {
                is ApiResult.Ok -> {
                    val readError = reloadChanges()
                    val window = result.value.confirm
                    val windowId = window?.id.orEmpty()
                    val expires = window?.expires ?: 0
                    if (windowId.isNotBlank() && expires > 0) {
                        _confirm.value = pendingAt(windowId, expires, ConfirmOrigin.CHANGES)
                        startConfirmTicker()
                        _settings.update {
                            it.copy(
                                actionBusy = false,
                                actionMessage = if (readError == null) {
                                    tr("Cambio deshecho. Confírmalo antes de que el router lo revierta.")
                                } else {
                                    null
                                },
                                actionError = readError,
                            )
                        }
                        return@launch
                    }
                    _settings.update {
                        it.copy(
                            actionBusy = false,
                            actionMessage = if (readError == null) tr("Cambio deshecho") else null,
                            actionError = readError,
                        )
                    }
                }
                else -> _settings.update {
                    it.copy(actionBusy = false, actionError = failWith(result))
                }
            }
        }
    }

    /** Relee el historial sin tocar el resto de la pestana. */
    private suspend fun reloadChanges(): String? = when (val result = api.changes()) {
        is ApiResult.Ok -> {
            _settings.update { it.copy(changes = result.value) }
            null
        }

        else -> {
            if (result == ApiResult.Unauthorized) _sessionExpired.value = true
            describe(result)
        }
    }

    fun saveEmail(request: EmailSetRequest) {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.setEmail(request)) {
                is ApiResult.Ok -> _settings.update {
                    it.copy(notifyBusy = false, email = result.value, actionMessage = tr("Email guardado"))
                }
                else -> _settings.update { it.copy(notifyBusy = false, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/email/test con la configuracion ya guardada. */
    fun testEmail() {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.testEmail()) {
                is ApiResult.Ok -> _settings.update {
                    it.copy(
                        notifyBusy = false,
                        actionMessage = if (result.value.ok) tr("Correo de prueba enviado") else tr("El router no confirmó el envío"),
                    )
                }
                else -> _settings.update { it.copy(notifyBusy = false, actionError = failWith(result)) }
            }
        }
    }

    fun saveNtfy(server: String, topic: String, token: String, enabled: Boolean) {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.setNtfy(NtfySetRequest(server, topic, token, enabled))) {
                is ApiResult.Ok -> {
                    val read = api.ntfy()
                    _settings.update { current ->
                        current.copy(
                            notifyBusy = false,
                            ntfy = (read as? ApiResult.Ok)?.value ?: current.ntfy,
                            actionMessage = tr("ntfy guardado"),
                        )
                    }
                }
                else -> _settings.update { it.copy(notifyBusy = false, actionError = failWith(result)) }
            }
        }
    }

    /** POST /api/ntfy/test. */
    fun testNtfy() {
        if (_settings.value.notifyBusy) return
        viewModelScope.launch {
            _settings.update { it.copy(notifyBusy = true, actionMessage = null, actionError = null) }
            when (val result = api.testNtfy()) {
                is ApiResult.Ok -> _settings.update {
                    it.copy(
                        notifyBusy = false,
                        actionMessage = if (result.value.ok) tr("Mensaje de prueba enviado a ntfy") else tr("El router no confirmó el envío"),
                    )
                }
                else -> _settings.update { it.copy(notifyBusy = false, actionError = failWith(result)) }
            }
        }
    }

    fun clearSettingsFeedback() {
        _settings.update { it.copy(actionMessage = null, actionError = null) }
    }

    /**
     * Sondeo de vuelta tras un reinicio: cada 3 s durante 3 minutos. Un 204
     * es que el router esta de vuelta, un 401 que perdio la sesion.
     */
    private suspend fun waitForRouter(
        attempts: Int = REBOOT_ATTEMPTS,
        intervalMs: Long = REBOOT_INTERVAL_MS,
    ): BootOutcome {
        repeat(attempts) {
            delay(intervalMs)
            when (api.me()) {
                is ApiResult.Ok -> return BootOutcome.Back
                ApiResult.Unauthorized -> return BootOutcome.SessionLost
                else -> Unit
            }
        }
        return BootOutcome.Timeout
    }

    /** Refresca la pestana indicada. */
    fun refresh(tab: ShellTab) {
        when (tab) {
            ShellTab.PANEL -> loadPanel()
            ShellTab.CLIENTS -> loadClients()
            ShellTab.WIFI -> loadWifi()
            ShellTab.REMOTE -> loadRemote()
            ShellTab.SNAPSHOTS -> loadSnapshots()
            ShellTab.STORAGE -> loadStorage()
            ShellTab.PORTS -> loadPorts()
            ShellTab.TRAFFIC -> {
                loadTraffic()
                if (_policies.value.loaded) loadPolicies()
            }
            ShellTab.SQM -> loadSqm()
            ShellTab.FLEET -> loadFleet()
            ShellTab.DIAGNOSTICS -> loadDiagnostics()
            ShellTab.SETTINGS -> loadSettings()
        }
    }

    private suspend fun readClientsAndMeta(): Pair<ApiResult<ClientsDto>, ApiResult<ClientMetaDto>> =
        coroutineScope {
            val clients = async { api.clients() }
            val meta = async { api.clientMeta() }
            clients.await() to meta.await()
        }

    /**
     * Relectura tras una escritura. Nunca pinta el cambio de forma optimista:
     * el estado local solo cambia con lo que devuelve el router. Devuelve el
     * error de lectura, si lo hubo, para no fingir que se verificó.
     */
    private suspend fun reloadAfterWrite(): String? {
        val (clientsResult, metaResult) = readClientsAndMeta()
        val readError = when {
            clientsResult !is ApiResult.Ok -> failWith(clientsResult)
            metaResult !is ApiResult.Ok -> {
                if (metaResult == ApiResult.Unauthorized) _sessionExpired.value = true
                describe(metaResult)
            }
            else -> null
        }
        _clients.update { current ->
            var next = current
            if (clientsResult is ApiResult.Ok) {
                next = next.copy(
                    clients = clientsResult.value.clients,
                    bands = clientsResult.value.bands,
                    error = null,
                )
            }
            if (metaResult is ApiResult.Ok) next = next.copy(meta = metaResult.value.meta)
            next
        }
        return readError
    }

    private fun runBlockWrite(client: ClientDto, blocked: Boolean, band: String) {
        if (_clients.value.busyMac != null) return
        if (blocked && !ClientBlockRules.canBlock(client)) {
            failLocally(
                if (client.self) {
                    tr("No se puede bloquear el propio dispositivo con el que administras el router")
                } else {
                    tr("El router no permite bloquear este cliente")
                },
            )
            return
        }
        if (!blocked && !ClientBlockRules.canUnblock(client)) {
            failLocally(tr("Este cliente no consta como bloqueado"))
            return
        }
        val normalizedMac = MacAddress.normalize(client.mac)
        if (normalizedMac == null) {
            failLocally(tr("La MAC del cliente no es válida, no se envía la petición"))
            return
        }
        val cable = ClientBlockRules.isCable(client)
        val requestedBand = if (cable) "" else band.trim().lowercase()
        if (requestedBand.isNotEmpty() &&
            requestedBand !in ClientBlockRules.availableBands(_clients.value.bands)
        ) {
            failLocally(tr("La banda {0} no está disponible en este router", ClientBlockRules.bandLabel(requestedBand)))
            return
        }
        viewModelScope.launch {
            setBusy(normalizedMac)
            val result = api.blockClient(
                mac = normalizedMac,
                type = ClientBlockRules.requestType(client),
                band = requestedBand,
                blocked = blocked,
            )
            when {
                result !is ApiResult.Ok -> setFeedback(error = failWith(result))
                result.value.rolledBack -> {
                    reloadAfterWrite()
                    setFeedback(error = ClientActionMessages.rolledBack())
                }
                else -> applyOutcome(verifyBlock(normalizedMac, blocked, requestedBand))
            }
        }
    }

    private fun runReserveWrite(client: ClientDto, ip: String, reserved: Boolean) {
        if (_clients.value.busyMac != null) return
        val normalizedMac = MacAddress.normalize(client.mac)
        if (normalizedMac == null) {
            failLocally(tr("La MAC del cliente no es válida, no se envía la petición"))
            return
        }
        if (reserved && ip.isBlank()) {
            failLocally(tr("El cliente no tiene una IP actual que fijar"))
            return
        }
        viewModelScope.launch {
            setBusy(normalizedMac)
            when (val result = api.reserveClient(normalizedMac, ip, reserved)) {
                is ApiResult.Ok -> {
                    if (result.value.rolledBack) {
                        reloadAfterWrite()
                        setFeedback(error = ClientActionMessages.rolledBack())
                    } else {
                        applyOutcome(verifyReservation(normalizedMac, reserved, ip))
                    }
                }
                else -> setFeedback(error = failWith(result))
            }
        }
    }

    /**
     * El router cachea /api/clients unos 2 s. Si la primera relectura no
     * refleja el cambio se espera y se reintenta una sola vez.
     */
    private suspend fun verifyBlock(mac: String, blocked: Boolean, band: String): ActionOutcome {
        var readError = reloadAfterWrite()
        var applied = if (readError == null) {
            ClientWriteCheck.blockApplied(_clients.value.clients, mac, blocked, band)
        } else {
            null
        }
        if (readError == null && applied == false) {
            delay(WRITE_RETRY_DELAY_MS)
            readError = reloadAfterWrite()
            applied = if (readError == null) {
                ClientWriteCheck.blockApplied(_clients.value.clients, mac, blocked, band)
            } else {
                null
            }
        }
        return when {
            readError != null -> ActionOutcome(ClientActionMessages.readFailed(readError), isError = true)
            applied == true -> ActionOutcome(
                if (blocked) ClientActionMessages.blocked(band) else ClientActionMessages.unblocked(band),
                isError = false,
            )
            applied == false -> ActionOutcome(ClientActionMessages.stateUnchanged(), isError = true)
            else -> ActionOutcome(ClientActionMessages.clientAbsent(), isError = false)
        }
    }

    private suspend fun verifyReservation(mac: String, reserved: Boolean, ip: String): ActionOutcome {
        var readError = reloadAfterWrite()
        var applied = if (readError == null) {
            ClientWriteCheck.reservationApplied(_clients.value.clients, mac, reserved)
        } else {
            null
        }
        if (readError == null && applied == false) {
            delay(WRITE_RETRY_DELAY_MS)
            readError = reloadAfterWrite()
            applied = if (readError == null) {
                ClientWriteCheck.reservationApplied(_clients.value.clients, mac, reserved)
            } else {
                null
            }
        }
        return when {
            readError != null -> ActionOutcome(ClientActionMessages.readFailed(readError), isError = true)
            applied == true -> ActionOutcome(
                if (reserved) ClientActionMessages.reserved(ip) else ClientActionMessages.reservationRemoved(),
                isError = false,
            )
            applied == false -> ActionOutcome(ClientActionMessages.reservationUnchanged(), isError = true)
            else -> ActionOutcome(ClientActionMessages.clientAbsent(), isError = false)
        }
    }

    private fun applyOutcome(outcome: ActionOutcome) {
        setFeedback(
            message = outcome.message.takeUnless { outcome.isError },
            error = outcome.message.takeIf { outcome.isError },
        )
    }

    private fun setBusy(mac: String) {
        _clients.update { it.copy(busyMac = mac, actionMessage = null, actionError = null) }
    }

    private fun setFeedback(message: String? = null, error: String? = null) {
        _clients.update { it.copy(busyMac = null, actionMessage = message, actionError = error) }
    }

    private fun failLocally(message: String) {
        _clients.update { it.copy(busyMac = null, actionMessage = null, actionError = message) }
    }

    private fun failWith(result: ApiResult<*>): String {
        if (result == ApiResult.Unauthorized) _sessionExpired.value = true
        return describe(result)
    }

    private fun hasWifi(modeResult: ApiResult<ModeDto>, fallback: Boolean): Boolean =
        when (modeResult) {
            is ApiResult.Ok -> modeResult.value.hasWifi
            else -> fallback
        }

    private fun describe(result: ApiResult<*>): String = when (result) {
        is ApiResult.Ok -> ""
        ApiResult.Unauthorized -> tr("La sesión ha caducado")
        is ApiResult.RateLimited -> result.retryAfterSeconds
            ?.let { tr("El router limita las peticiones. Reintenta en {0} s", it) }
            ?: tr("El router limita las peticiones")
        is ApiResult.HttpError -> ServerErrorText.describe(result)
        ApiResult.Unreachable -> tr("No se puede alcanzar el router")
        is ApiResult.CertificateChanged ->
            tr("El certificado de {0} ha cambiado. Vuelve a abrir el router para revisar la nueva huella.", result.host)
        is ApiResult.CertificateUnsupported -> result.message
        is ApiResult.Unknown -> result.message ?: tr("Error desconocido")
        ApiResult.Cancelled -> tr("Cambio cancelado: no se ha tocado el router")
    }

    private data class ActionOutcome(val message: String, val isError: Boolean)

    private enum class BootOutcome { Back, SessionLost, Timeout }

    /** Final de una actualizacion de firmware o del panel. */
    private sealed interface UpdateOutcome {
        /** Ha vuelto actualizado; [version] si el panel la dice. */
        data class Back(val version: String?) : UpdateOutcome
        data object SessionLost : UpdateOutcome
        data class Failed(val message: String) : UpdateOutcome
        /** Se agoto el tiempo; [sawDown] dice si llego a caerse. */
        data class Timeout(val sawDown: Boolean) : UpdateOutcome
    }

    /** Resultado de esperar la version nueva de un router tras actualizarlo. */
    private sealed interface FleetUpdateOutcome {
        data class Updated(val detail: String) : FleetUpdateOutcome
        data class Unconfirmed(val detail: String) : FleetUpdateOutcome
    }

    // ── SQM y lag bajo carga (#58) ─────────────────────────────────────────

    private val _sqm = MutableStateFlow(SqmState())
    val sqm: StateFlow<SqmState> = _sqm.asStateFlow()

    fun ensureSqm() {
        if (_sqm.value.loaded || sqmJob?.isActive == true) return
        loadSqm()
    }

    /**
     * Lee el estado de SQM y las ultimas mediciones. Las cifras son las del
     * router: la app no calcula tasas ni reinterpreta la nota.
     */
    fun loadSqm() {
        if (sqmJob?.isActive == true) return
        sqmJob = viewModelScope.launch {
            _sqm.update { it.copy(loading = true, error = null) }
            when (val probe = api.sqm()) {
                is ApiResult.Ok -> {
                    val history = (api.bufferbloatHistory() as? ApiResult.Ok)?.value?.entries.orEmpty()
                    _sqm.update {
                        it.copy(
                            loading = false,
                            loaded = true,
                            probe = probe.value,
                            history = history,
                            error = null,
                        )
                    }
                }
                else -> _sqm.update {
                    it.copy(loading = false, loaded = true, error = failWith(probe))
                }
            }
        }
    }

    /** POST /api/sqm/test: tarda decenas de segundos y lo mide el router. */
    fun runBufferbloatTest() {
        if (_sqm.value.testing) return
        viewModelScope.launch {
            _sqm.update { it.copy(testing = true, actionMessage = null, actionError = null) }
            when (val result = api.runBufferbloatTest()) {
                is ApiResult.Ok -> {
                    _sqm.update {
                        it.copy(
                            testing = false,
                            lastResult = result.value,
                            history = listOf(result.value) + it.history,
                            actionMessage = tr("Medición terminada: {0}", result.value.grade),
                        )
                    }
                }
                else -> _sqm.update { it.copy(testing = false, actionError = failWith(result)) }
            }
        }
    }

    /**
     * POST /api/sqm con confirmacion previa en la UI. Si el router devuelve
     * error trae `rolled_back` y el motivo: se muestra tal cual y se relee el
     * estado, porque puede haber vuelto al anterior.
     */
    fun applySqm(enabled: Boolean, download: String, upload: String, profile: String) {
        if (_sqm.value.applying) return
        viewModelScope.launch {
            _sqm.update { it.copy(applying = true, actionMessage = null, actionError = null) }
            val request = SQMConfigRequest(
                enabled = enabled,
                download = download.trim(),
                upload = upload.trim(),
                profile = profile.trim(),
            )
            when (val result = api.setSqm(request)) {
                is ApiResult.Ok -> {
                    val response = result.value
                    val rolledBack = response.rolledBack
                    _sqm.update {
                        it.copy(
                            applying = false,
                            probe = response.state ?: it.probe,
                            actionMessage = if (rolledBack) null else tr("SQM aplicado"),
                            actionError = response.error ?: if (rolledBack) tr("El router deshizo el cambio") else null,
                        )
                    }
                    if (rolledBack) loadSqm()
                }
                else -> {
                    _sqm.update { it.copy(applying = false, actionError = failWith(result)) }
                    loadSqm()
                }
            }
        }
    }

    fun clearSqmFeedback() {
        _sqm.update { it.copy(actionMessage = null, actionError = null) }
    }

    private companion object {
        /** /api/clients se cachea 2 s en el servidor: reintento unico. */
        const val WRITE_RETRY_DELAY_MS = 2_100L

        /** 60 sondeos cada 3 s: tres minutos para que el router vuelva. */
        const val REBOOT_ATTEMPTS = 60
        const val REBOOT_INTERVAL_MS = 3_000L

        /**
         * Un sysupgrade con owut puede pasar mucho rato en la cola del ASU:
         * 30 minutos de margen, sondeando cada 5 s.
         */
        const val FIRMWARE_ATTEMPTS = 360
        const val FIRMWARE_INTERVAL_MS = 5_000L

        /** Tras acabar owut, un minuto de margen para que llegue el reinicio. */
        const val FIRMWARE_REBOOT_GRACE_POLLS = 12

        /** Descarga con reintentos y reinicio del panel: 10 minutos cada 2 s. */
        const val SELF_UPDATE_ATTEMPTS = 300
        const val SELF_UPDATE_INTERVAL_MS = 2_000L

        /** Tras actualizar un peer, se le comprueba cada 10 s hasta 5 min. */
        const val UPDATE_POLL_MS = 10_000L
        const val UPDATE_POLLS = 30

        /** Instalar tc y los modulos de colas: cada 2 s hasta 5 minutos. */
        const val INSTALL_POLL_MILLIS = 2_000L
        const val INSTALL_MAX_POLLS = 150
    }
}
