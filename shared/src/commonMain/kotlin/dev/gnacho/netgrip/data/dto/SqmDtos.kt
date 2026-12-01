package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/sqm: el estado real de SQM en el router. [installed] dice si el
 * paquete esta; sin el no hay nada que activar. Las tasas son texto tal como
 * las guarda el router (kbit/s), no numeros reinterpretados por la app.
 */
@Serializable
data class SQMProbeDto(
    val installed: Boolean = false,
    @SerialName("web_ui_app") val webUiApp: Boolean = false,
    @SerialName("has_wan") val hasWan: Boolean = false,
    val active: Boolean = false,
    val running: Boolean = false,
    @SerialName("interface") val iface: String = "",
    val download: String = "",
    val upload: String = "",
    val profile: String = "",
    val qdisc: String = "",
    val script: String = "",
)

/** POST /api/sqm: lo que la app manda al aplicar. */
@Serializable
data class SQMConfigRequest(
    val enabled: Boolean,
    val download: String,
    val upload: String,
    val profile: String = "",
)

/**
 * Respuesta de POST /api/sqm. El router manda `status`, `rolled_back`, el
 * estado nuevo y, si algo fallo, `error` con su motivo.
 */
@Serializable
data class SQMWriteResponse(
    val status: String = "",
    @SerialName("rolled_back") val rolledBack: Boolean = false,
    val error: String? = null,
    val state: SQMProbeDto? = null,
)

/** POST /api/sqm/test: una medicion del router. */
@Serializable
data class BufferbloatResultDto(
    @SerialName("baseline_ms") val baselineMs: Double = 0.0,
    @SerialName("loaded_ms") val loadedMs: Double = 0.0,
    @SerialName("delta_ms") val deltaMs: Double = 0.0,
    val grade: String = "",
    val timestamp: String = "",
    @SerialName("samples_loaded") val samplesLoaded: List<Double> = emptyList(),
)

/** GET /api/sqm/history. */
@Serializable
data class BufferbloatHistoryDto(
    val entries: List<BufferbloatResultDto> = emptyList(),
)
