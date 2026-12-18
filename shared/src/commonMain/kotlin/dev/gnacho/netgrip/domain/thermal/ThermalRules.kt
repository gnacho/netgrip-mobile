package dev.gnacho.netgrip.domain.thermal

import dev.gnacho.netgrip.data.dto.HwmonFanDto
import dev.gnacho.netgrip.data.dto.ThermalProbeDto

/**
 * Que ensenar de /api/thermal. El router devuelve lo que haya en sysfs, que
 * en un router sin sondas es nada y en uno con ventilador son tres listas: la
 * app no inventa sensores ni los normaliza a un nombre bonito, solo decide
 * que cabe en una tarjeta y que esta caliente de verdad.
 */
object ThermalRules {

    /** Una lectura lista para pintar, venga de una zona o de un chip hwmon. */
    data class Reading(
        val name: String,
        val tempC: Double,
        /** Umbral a partir del cual el fabricante la da por critica. 0 = sin umbral. */
        val critC: Double = 0.0,
    )

    /**
     * Las temperaturas del router, de la mas caliente a la mas fria. Las zonas
     * del kernel van con su umbral critico cuando lo declaran, y los chips con
     * la etiqueta del driver, que es lo que distingue el SoC de la radio.
     */
    fun readings(probe: ThermalProbeDto?): List<Reading> {
        if (probe == null) return emptyList()
        val zones = probe.zones
            .filter { it.name.isNotBlank() }
            .map { zone ->
                Reading(
                    name = zone.name,
                    tempC = zone.tempC,
                    critC = zone.trips.filter { it.type == "critical" }.minOfOrNull { it.tempC } ?: 0.0,
                )
            }
        val chips = probe.chips.flatMap { chip ->
            chip.temps.map { temp ->
                Reading(
                    name = temp.label.ifBlank { chip.name },
                    tempC = temp.tempC,
                    critC = if (temp.critC > 0.0) temp.critC else temp.maxC,
                )
            }
        }
        return (zones + chips).sortedByDescending { it.tempC }
    }

    /** La lectura que manda: si el router se queja, se quejara por esta. */
    fun hottest(probe: ThermalProbeDto?): Reading? = readings(probe).firstOrNull()

    /**
     * La lectura paso el umbral que declara su propio sensor. Sin umbral no se
     * opina: una temperatura alta en un sitio es normal en otro.
     */
    fun isHot(reading: Reading): Boolean = reading.critC > 0.0 && reading.tempC >= reading.critC

    /**
     * El ventilador, si lo hay. Un router puede tener varios chips hwmon y solo
     * uno gobernar el ventilador.
     */
    fun fan(probe: ThermalProbeDto?): HwmonFanDto? =
        probe?.chips?.firstNotNullOfOrNull { it.fan }

    /**
     * El ciclo de trabajo en tanto por ciento. Nulo cuando el driver no publica
     * el valor o no dice su maximo: el cero crudo seria mentira.
     */
    fun fanPercent(fan: HwmonFanDto?): Int? {
        val pwm = fan?.pwm ?: return null
        if (fan.pwmMax <= 0) return null
        return (pwm * 100 / fan.pwmMax).coerceIn(0, 100)
    }

    /**
     * Los disipadores que el kernel tiene pisados ahora mismo. En reposo todos
     * estan a cero y la lista no aporta nada.
     */
    fun activeCooling(probe: ThermalProbeDto?) =
        probe?.cooling.orEmpty().filter { it.state > 0 && it.maxState > 0 }

    /**
     * Hay algo que ensenar. Un router sin sondas ni ventilador no dibuja la
     * tarjeta, igual que un panel viejo que ni responde al endpoint.
     */
    fun hasData(probe: ThermalProbeDto?): Boolean =
        readings(probe).isNotEmpty() || fan(probe) != null
}
