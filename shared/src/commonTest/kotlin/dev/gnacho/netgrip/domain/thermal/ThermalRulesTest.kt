package dev.gnacho.netgrip.domain.thermal

import dev.gnacho.netgrip.data.dto.CoolingDeviceDto
import dev.gnacho.netgrip.data.dto.HwmonChipDto
import dev.gnacho.netgrip.data.dto.HwmonFanDto
import dev.gnacho.netgrip.data.dto.HwmonTempDto
import dev.gnacho.netgrip.data.dto.ThermalProbeDto
import dev.gnacho.netgrip.data.dto.ThermalTripDto
import dev.gnacho.netgrip.data.dto.ThermalZoneDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Que se puede decir de las sondas del router y que no. */
class ThermalRulesTest {

    @Test
    fun unRouterSinSondasNoDibujaNada() {
        assertFalse(ThermalRules.hasData(null))
        assertFalse(ThermalRules.hasData(ThermalProbeDto()))
        assertTrue(ThermalRules.readings(null).isEmpty())
        assertNull(ThermalRules.hottest(ThermalProbeDto()))
    }

    @Test
    fun zonasYChipsSeMezclanDeMasCalienteAMasFria() {
        val probe = ThermalProbeDto(
            zones = listOf(ThermalZoneDto(name = "cpu-thermal", tempC = 55.0)),
            chips = listOf(
                HwmonChipDto(
                    name = "mt7915",
                    temps = listOf(
                        HwmonTempDto(label = "Wi-Fi 5 GHz", tempC = 68.0),
                        HwmonTempDto(label = "", tempC = 41.0),
                    ),
                ),
            ),
        )
        val readings = ThermalRules.readings(probe)
        assertEquals(listOf("Wi-Fi 5 GHz", "cpu-thermal", "mt7915"), readings.map { it.name })
        assertEquals(68.0, ThermalRules.hottest(probe)?.tempC)
    }

    @Test
    fun unaZonaSinNombreNoSePinta() {
        val probe = ThermalProbeDto(zones = listOf(ThermalZoneDto(name = "  ", tempC = 90.0)))
        assertTrue(ThermalRules.readings(probe).isEmpty())
    }

    @Test
    fun elUmbralCriticoEsElMasBajoDeLosDeclarados() {
        val probe = ThermalProbeDto(
            zones = listOf(
                ThermalZoneDto(
                    name = "cpu-thermal",
                    tempC = 70.0,
                    trips = listOf(
                        ThermalTripDto(type = "passive", tempC = 60.0),
                        ThermalTripDto(type = "critical", tempC = 110.0),
                        ThermalTripDto(type = "critical", tempC = 95.0),
                    ),
                ),
            ),
        )
        assertEquals(95.0, ThermalRules.readings(probe).single().critC)
    }

    @Test
    fun sinUmbralNoSeOpinaSobreLaTemperatura() {
        val caliente = ThermalRules.Reading(name = "soc", tempC = 97.0, critC = 0.0)
        assertFalse(ThermalRules.isHot(caliente))
        assertTrue(ThermalRules.isHot(caliente.copy(critC = 95.0)))
        assertFalse(ThermalRules.isHot(caliente.copy(tempC = 94.0, critC = 95.0)))
    }

    @Test
    fun elChipPrefiereElCriticoYCaeAlMaximo() {
        val probe = ThermalProbeDto(
            chips = listOf(
                HwmonChipDto(
                    name = "soc",
                    temps = listOf(
                        HwmonTempDto(label = "a", tempC = 50.0, critC = 100.0, maxC = 85.0),
                        HwmonTempDto(label = "b", tempC = 49.0, critC = 0.0, maxC = 85.0),
                    ),
                ),
            ),
        )
        val porNombre = ThermalRules.readings(probe).associateBy { it.name }
        assertEquals(100.0, porNombre.getValue("a").critC)
        assertEquals(85.0, porNombre.getValue("b").critC)
    }

    @Test
    fun elVentiladorSaleDelPrimerChipQueLoGobierna() {
        val fan = HwmonFanDto(rpm = 2400, pwm = 128, pwmMax = 255)
        val probe = ThermalProbeDto(
            chips = listOf(HwmonChipDto(name = "sin ventilador"), HwmonChipDto(name = "con", fan = fan)),
        )
        assertEquals(fan, ThermalRules.fan(probe))
        assertNull(ThermalRules.fan(ThermalProbeDto(chips = listOf(HwmonChipDto(name = "x")))))
    }

    @Test
    fun soloHayVentiladorAunqueNoHayaSondas() {
        val probe = ThermalProbeDto(chips = listOf(HwmonChipDto(name = "c", fan = HwmonFanDto(rpm = 900))))
        assertTrue(ThermalRules.hasData(probe))
    }

    @Test
    fun elPorcentajeDeGiroNecesitaUnMaximo() {
        assertNull(ThermalRules.fanPercent(null))
        assertNull(ThermalRules.fanPercent(HwmonFanDto(pwm = 128, pwmMax = 0)))
        assertNull(ThermalRules.fanPercent(HwmonFanDto(pwm = null, pwmMax = 255)))
        assertEquals(50, ThermalRules.fanPercent(HwmonFanDto(pwm = 128, pwmMax = 255)))
        assertEquals(100, ThermalRules.fanPercent(HwmonFanDto(pwm = 255, pwmMax = 255)))
        assertEquals(100, ThermalRules.fanPercent(HwmonFanDto(pwm = 400, pwmMax = 255)))
    }

    @Test
    fun soloSeListanLosDisipadoresPisados() {
        val probe = ThermalProbeDto(
            cooling = listOf(
                CoolingDeviceDto(name = "cpufreq", state = 0, maxState = 4),
                CoolingDeviceDto(name = "fan", state = 2, maxState = 4),
                CoolingDeviceDto(name = "roto", state = 3, maxState = 0),
            ),
        )
        assertEquals(listOf("fan"), ThermalRules.activeCooling(probe).map { it.name })
        assertTrue(ThermalRules.activeCooling(null).isEmpty())
    }
}
