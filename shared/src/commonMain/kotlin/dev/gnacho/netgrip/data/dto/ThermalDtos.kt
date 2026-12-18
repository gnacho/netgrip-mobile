package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/thermal: lo que exponen /sys/class/thermal y /sys/class/hwmon del
 * router. Es un volcado generico, no una lista fija de sensores: un router sin
 * sondas devuelve las tres listas vacias.
 */
@Serializable
data class ThermalProbeDto(
    val zones: List<ThermalZoneDto> = emptyList(),
    val chips: List<HwmonChipDto> = emptyList(),
    val cooling: List<CoolingDeviceDto> = emptyList(),
)

/** Una zona termica del kernel, con sus umbrales de menor a mayor. */
@Serializable
data class ThermalZoneDto(
    val name: String = "",
    @SerialName("temp_c") val tempC: Double = 0.0,
    val trips: List<ThermalTripDto> = emptyList(),
)

/** Un umbral de la zona ("passive", "critical"). */
@Serializable
data class ThermalTripDto(
    val type: String = "",
    @SerialName("temp_c") val tempC: Double = 0.0,
)

/** Un chip hwmon: sus temperaturas y, si lo gobierna, el ventilador. */
@Serializable
data class HwmonChipDto(
    val name: String = "",
    val path: String = "",
    val temps: List<HwmonTempDto> = emptyList(),
    val fan: HwmonFanDto? = null,
)

/** Una sonda del chip. La etiqueta es lo que distingue "SoC" de "Wi-Fi". */
@Serializable
data class HwmonTempDto(
    val label: String = "",
    @SerialName("temp_c") val tempC: Double = 0.0,
    @SerialName("crit_c") val critC: Double = 0.0,
    @SerialName("max_c") val maxC: Double = 0.0,
)

/**
 * El ventilador del chip. Las revoluciones y el ciclo de trabajo llegan como
 * nulos cuando el driver no los publica, que no es lo mismo que cero.
 */
@Serializable
data class HwmonFanDto(
    val rpm: Int? = null,
    val pwm: Int? = null,
    @SerialName("pwm_max") val pwmMax: Int = 0,
    val enable: Int? = null,
    /** Lo que significa pwm1_enable, ya resuelto por el router. */
    @SerialName("enable_doc") val enableDoc: String = "",
)

/** Un disipador del kernel y en que escalon esta ahora mismo. */
@Serializable
data class CoolingDeviceDto(
    val name: String = "",
    val state: Int = 0,
    @SerialName("max_state") val maxState: Int = 0,
)
