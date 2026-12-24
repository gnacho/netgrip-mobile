package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/quotas: topes de datos por dispositivo.
 *
 * `quotas` es la intencion del usuario y `usage` el consumo que cuenta el
 * router. [applicable] es false cuando el equipo no es el gateway.
 */
@Serializable
data class QuotaProbeDto(
    val applicable: Boolean = false,
    val quotas: Map<String, QuotaDto> = emptyMap(),
    val usage: Map<String, QuotaUsageDto> = emptyMap(),
    val ts: Long = 0,
)

/**
 * Una cuota tal como la guarda el router. Los seis campos son obligatorios en
 * la escritura: el servidor rechaza un `period` o un `action` vacíos, así que
 * no llevan valor por defecto (kotlinx omitiría los que coinciden con él).
 */
@Serializable
data class QuotaDto(
    val mac: String,
    val ip: String,
    /** daily | monthly */
    val period: String,
    /** Bytes. */
    val limit: Long,
    /** notify | throttle */
    val action: String,
    @SerialName("throttle_kbps") val throttleKbps: Int,
)

@Serializable
data class QuotaUsageDto(
    val used: Long = 0,
    val limit: Long = 0,
    val remaining: Long = 0,
    val period: String = "",
    val throttled: Boolean = false,
    val exceeded: Boolean = false,
)

/**
 * GET /api/client-limits: limite de velocidad por dispositivo, en Mbit/s.
 *
 * El router lo aplica con tc, asi que [tcInstalled] a false quiere decir que
 * hay limites guardados pero ninguno se cumple hasta instalar el soporte.
 * [offloadBypasses] avisa de que el flow offload puede saltarse los limites.
 * [applicable] es false cuando el equipo no es el gateway.
 */
@Serializable
data class ClientLimitsProbeDto(
    val applicable: Boolean = false,
    @SerialName("tc_installed") val tcInstalled: Boolean = false,
    @SerialName("offload_bypasses") val offloadBypasses: Boolean = false,
    val bridge: String = "",
    val limits: List<ClientLimitDto> = emptyList(),
)

/** Un dispositivo limitado. Cero en una direccion es que esa no tiene tope. */
@Serializable
data class ClientLimitDto(
    val mac: String = "",
    val name: String = "",
    val ip: String = "",
    val down: Int = 0,
    val up: Int = 0,
    /** True solo si tc esta instalado y el limite se esta aplicando. */
    val active: Boolean = false,
)

/**
 * POST /api/client-limits. El router sustituye el conjunto entero por esta
 * lista: quitar un limite es mandar la lista sin ese dispositivo.
 */
@Serializable
data class ClientLimitsSetRequest(val limits: List<ClientLimitEntryDto>)

/** Fila de escritura. Cada fila necesita al menos una direccion por encima de cero. */
@Serializable
data class ClientLimitEntryDto(
    val mac: String = "",
    val ip: String,
    val down: Int,
    val up: Int,
    val name: String = "",
)

/**
 * Respuesta de POST /api/client-limits: estado releido y si algun comando de
 * tc fallo ([rolledBack]), en cuyo caso el limite quedo guardado a medias.
 */
@Serializable
data class ClientLimitsWriteResponse(
    val status: String = "",
    @SerialName("rolled_back") val rolledBack: Boolean = false,
    val error: String? = null,
    val state: ClientLimitsProbeDto? = null,
)

/** Respuesta de POST /api/client-limits/install y de GET /api/wizard/job. */
@Serializable
data class InstallJobResponse(val job: InstallJobDto = InstallJobDto())

/** Progreso del trabajo de instalacion de paquetes del router. */
@Serializable
data class InstallJobDto(
    /** idle | updating | installing | done | error */
    val phase: String = "idle",
    val total: Int = 0,
    val done: Int = 0,
    val current: String = "",
    val error: String = "",
)

/**
 * GET /api/parental: horarios de bloqueo. No trae `applicable`: el panel los
 * sirve en cualquier equipo.
 */
@Serializable
data class ParentalProbeDto(
    val rules: Map<String, ParentalRuleDto> = emptyMap(),
    val ts: Long = 0,
)

/**
 * Un horario de bloqueo. Como en la cuota, todos los campos van en cada
 * escritura: el servidor valida días y horas aunque el horario esté apagado.
 */
@Serializable
data class ParentalRuleDto(
    val mac: String,
    val enabled: Boolean,
    /** 0 es domingo, como time.Weekday de Go. */
    val days: List<Int>,
    /** "HH:MM" en hora local del router. */
    val start: String,
    val end: String,
    /** Bloqueo inmediato, por encima del horario. */
    val paused: Boolean,
)
