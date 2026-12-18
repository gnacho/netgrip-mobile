package dev.gnacho.netgrip.domain.settings

import dev.gnacho.netgrip.data.dto.LedDto
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.TimeZoneDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Reglas de las preferencias: que sale a la red y que se queda en el movil. */
class PreferenceRulesTest {

    private val current = TimeDto(
        applicable = true,
        zone = "Europe/Madrid",
        ntpServer = "0.openwrt.pool.ntp.org",
        zones = listOf(
            TimeZoneDto("Europe/Madrid", "Europe/Madrid"),
            TimeZoneDto("Europe/Lisbon", "Europe/Lisbon"),
        ),
    )

    @Test
    fun unFormularioSinCambiosNoSaleALaRed() {
        val result = PreferenceRules.timeForm(current, "Europe/Madrid", "0.openwrt.pool.ntp.org")

        val invalid = assertIs<TimeFormResult.Invalid>(result)
        assertEquals(TimeFormError.NOTHING_TO_CHANGE, invalid.reason)
    }

    @Test
    fun soloViajaLaZonaCuandoElNtpNoCambia() {
        val result = PreferenceRules.timeForm(current, "Europe/Lisbon", "0.openwrt.pool.ntp.org")

        val ready = assertIs<TimeFormResult.Ready>(result)
        assertEquals("Europe/Lisbon", ready.request.zone)
        assertNull(ready.request.ntpServer)
    }

    @Test
    fun soloViajaElNtpCuandoLaZonaNoCambia() {
        val result = PreferenceRules.timeForm(current, "Europe/Madrid", " ntp.example.org ")

        val ready = assertIs<TimeFormResult.Ready>(result)
        assertNull(ready.request.zone)
        assertEquals("ntp.example.org", ready.request.ntpServer)
    }

    @Test
    fun unaZonaQueElRouterNoConoceSeRechazaAntesDeLlamar() {
        val result = PreferenceRules.timeForm(current, "Marte/Olympus", "")

        val invalid = assertIs<TimeFormResult.Invalid>(result)
        assertEquals(TimeFormError.UNKNOWN_ZONE, invalid.reason)
    }

    @Test
    fun unNtpConEspaciosOComillasNoEsUnHost() {
        val result = PreferenceRules.timeForm(current, "Europe/Madrid", "ntp uno")

        val invalid = assertIs<TimeFormResult.Invalid>(result)
        assertEquals(TimeFormError.INVALID_NTP_SERVER, invalid.reason)
        assertNull(PreferenceRules.normalizeNtpServer("ntp uno"))
        assertNull(PreferenceRules.normalizeNtpServer("   "))
        assertEquals("2001:db8::1", PreferenceRules.normalizeNtpServer(" 2001:db8::1 "))
    }

    @Test
    fun sinCatalogoDeZonasSeAceptaLoQueEscribaElUsuario() {
        val result = PreferenceRules.timeForm(TimeDto(applicable = true), "Europe/Madrid", "")

        val ready = assertIs<TimeFormResult.Ready>(result)
        assertEquals("Europe/Madrid", ready.request.zone)
    }

    @Test
    fun lasLucesSoloSeDanPorApagadasConBrilloLegible() {
        assertEquals(
            true,
            PreferenceRules.ledsAllOff(listOf(LedDto(brightness = 0), LedDto(brightness = 0))),
        )
        assertEquals(
            false,
            PreferenceRules.ledsAllOff(listOf(LedDto(brightness = 0), LedDto(brightness = 255))),
        )
        // -1 es "no se pudo leer": sin ninguno legible no se afirma nada.
        assertNull(PreferenceRules.ledsAllOff(listOf(LedDto(brightness = -1))))
        assertNull(PreferenceRules.ledsAllOff(emptyList()))
    }
}
