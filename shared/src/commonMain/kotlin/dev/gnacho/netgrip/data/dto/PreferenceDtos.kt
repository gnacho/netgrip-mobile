package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/time: zona horaria, servidor NTP y hora que ve el router. [zones]
 * es el catalogo que trae el propio equipo, asi que la app no lleva una lista
 * propia que se quede vieja.
 */
@Serializable
data class TimeDto(
    val applicable: Boolean = false,
    val zone: String = "",
    @SerialName("posix_tz") val posixTz: String = "",
    @SerialName("ntp_server") val ntpServer: String = "",
    @SerialName("ntp_enabled") val ntpEnabled: Boolean = false,
    @SerialName("ntp_synced") val ntpSynced: Boolean = false,
    @SerialName("local_time") val localTime: String = "",
    val utc: String = "",
    val zones: List<TimeZoneDto> = emptyList(),
)

/** Una entrada del catalogo de zonas: [id] es lo que guarda UCI. */
@Serializable
data class TimeZoneDto(
    val id: String = "",
    val label: String = "",
)

/**
 * POST /api/time. Los dos campos son opcionales por separado y el router
 * rechaza el cuerpo vacio, asi que la app nunca manda uno sin cambios.
 */
@Serializable
data class TimeSetRequest(
    val zone: String? = null,
    @SerialName("ntp_server") val ntpServer: String? = null,
)

/** GET /api/ipv6: estado de IPv6 en LAN y WAN. */
@Serializable
data class Ipv6Dto(
    /** enabled, disabled o partial. */
    val state: String = "",
    @SerialName("lan_ipv6") val lanIpv6: String = "",
    @SerialName("wan_ipv6") val wanIpv6: String = "",
    @SerialName("odhcpd_enabled") val odhcpdEnabled: Boolean = false,
    @SerialName("odhcpd_running") val odhcpdRunning: Boolean = false,
    @SerialName("ra_mode") val raMode: String = "",
    @SerialName("dhcpv6_mode") val dhcpv6Mode: String = "",
    @SerialName("dnsmasq_running") val dnsmasqRunning: Boolean = false,
    @SerialName("has_wan") val hasWan: Boolean = false,
)

/** Cuerpo de las escrituras que solo encienden o apagan algo. */
@Serializable
data class EnabledRequest(val enabled: Boolean)

/**
 * GET /api/leds/edit: el inventario de LEDs mas lo que necesita el editor.
 * La app solo usa [leds]; triggers y devices son del editor del panel.
 */
@Serializable
data class LedEditDto(
    val applicable: Boolean = false,
    val leds: List<LedDto> = emptyList(),
)

/**
 * POST /api/leds/edit con solo [off]: apaga o restaura todas las luces. Los
 * patches por LED (trigger, dev, mode, retardos) se quedan en el panel.
 */
@Serializable
data class LedsOffRequest(val off: Boolean)
