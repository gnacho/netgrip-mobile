package dev.gnacho.netgrip.domain.settings

import dev.gnacho.netgrip.data.dto.LedDto
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.TimeSetRequest

/** Por que no se puede mandar el formulario de hora tal cual esta. */
enum class TimeFormError {
    /** Ni la zona ni el servidor NTP cambian: el router rechaza el cuerpo vacio. */
    NOTHING_TO_CHANGE,

    /** El servidor NTP lleva espacios o caracteres que no son de un host. */
    INVALID_NTP_SERVER,

    /** La zona elegida no esta en el catalogo que dio el router. */
    UNKNOWN_ZONE,
}

/** Resultado de validar el formulario de hora antes de tocar la red. */
sealed interface TimeFormResult {
    data class Ready(val request: TimeSetRequest) : TimeFormResult

    data class Invalid(val reason: TimeFormError) : TimeFormResult
}

/**
 * Reglas de las preferencias que la app escribe. Son puras a proposito: el
 * ViewModel decide cuando llamar y la UI pone el texto, aqui solo esta el
 * criterio.
 */
object PreferenceRules {

    private val ntpServerPattern = Regex("^[A-Za-z0-9._:\\[\\]-]+$")

    /**
     * Normaliza un servidor NTP escrito a mano. Devuelve null cuando no es un
     * host aceptable; el campo vacio no es un error, significa "no lo toques".
     */
    fun normalizeNtpServer(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!ntpServerPattern.matches(trimmed)) return null
        return trimmed
    }

    /**
     * Construye el cuerpo de POST /api/time con lo que de verdad cambia
     * respecto a [current]. Un formulario sin cambios no sale a la red.
     */
    fun timeForm(current: TimeDto?, zone: String, ntpServer: String): TimeFormResult {
        val zoneTrimmed = zone.trim()
        val knownZones = current?.zones.orEmpty()
        if (zoneTrimmed.isNotEmpty() && knownZones.isNotEmpty() && knownZones.none { it.id == zoneTrimmed }) {
            return TimeFormResult.Invalid(TimeFormError.UNKNOWN_ZONE)
        }
        val zoneChanged = zoneTrimmed.isNotEmpty() && zoneTrimmed != current?.zone
        val typedNtp = ntpServer.trim()
        val normalizedNtp = if (typedNtp.isEmpty()) null else normalizeNtpServer(typedNtp)
        if (typedNtp.isNotEmpty() && normalizedNtp == null) {
            return TimeFormResult.Invalid(TimeFormError.INVALID_NTP_SERVER)
        }
        val ntpChanged = normalizedNtp != null && normalizedNtp != current?.ntpServer
        if (!zoneChanged && !ntpChanged) {
            return TimeFormResult.Invalid(TimeFormError.NOTHING_TO_CHANGE)
        }
        return TimeFormResult.Ready(
            TimeSetRequest(
                zone = if (zoneChanged) zoneTrimmed else null,
                ntpServer = if (ntpChanged) normalizedNtp else null,
            ),
        )
    }

    /**
     * Si las luces estan apagadas, segun el brillo que leyo el router. Un LED
     * con brillo -1 no se pudo leer y no cuenta; sin ninguno legible no se
     * afirma nada y devuelve null.
     */
    fun ledsAllOff(leds: List<LedDto>): Boolean? {
        val readable = leds.filter { it.brightness >= 0 }
        if (readable.isEmpty()) return null
        return readable.all { it.brightness == 0 }
    }
}
