package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.data.dto.FleetWifiDriftDto
import dev.gnacho.netgrip.data.dto.FleetWifiMemberDto
import dev.gnacho.netgrip.domain.fleet.WifiDriftRules.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Que veredicto se cuenta de la comparativa de WiFi y cuando se calla. */
class WifiDriftRulesTest {

    private fun miembros(n: Int) = (1..n).map {
        FleetWifiMemberDto(id = "rt$it", name = "rt$it", reachable = true, ssids = listOf("temiscira"))
    }

    @Test
    fun conMenosDeDosNodosNoHayNadaQueComparar() {
        assertFalse(WifiDriftRules.showsCard(null))
        assertFalse(WifiDriftRules.showsCard(FleetWifiDriftDto()))
        assertFalse(WifiDriftRules.showsCard(FleetWifiDriftDto(members = miembros(1))))
        assertTrue(WifiDriftRules.showsCard(FleetWifiDriftDto(members = miembros(2))))
    }

    @Test
    fun todoIgualSoloCuandoElRouterLoAfirma() {
        val drift = FleetWifiDriftDto(equal = true, keysCompared = true, members = miembros(3))
        assertEquals(Verdict.EQUAL, WifiDriftRules.verdict(drift))
    }

    @Test
    fun unSsidDistintoTapaCualquierOtraCosa() {
        val drift = FleetWifiDriftDto(
            ssidMismatch = true,
            keyMismatch = true,
            unreachable = 1,
            members = miembros(3),
        )
        assertEquals(Verdict.SSID_MISMATCH, WifiDriftRules.verdict(drift))
    }

    @Test
    fun mismasRedesConClaveDistintaEsDerivaDeClave() {
        val drift = FleetWifiDriftDto(keyMismatch = true, keysCompared = true, members = miembros(2))
        assertEquals(Verdict.KEY_MISMATCH, WifiDriftRules.verdict(drift))
    }

    @Test
    fun unNodoSinContestarDejaElVeredictoIncompleto() {
        val drift = FleetWifiDriftDto(equal = true, unreachable = 1, members = miembros(3))
        assertEquals(Verdict.INCOMPLETE, WifiDriftRules.verdict(drift))
    }

    @Test
    fun sinRouterNoHayVeredicto() {
        assertEquals(Verdict.INCOMPLETE, WifiDriftRules.verdict(null))
        // Ni igual ni distinto: la app tampoco se moja.
        assertEquals(Verdict.INCOMPLETE, WifiDriftRules.verdict(FleetWifiDriftDto(members = miembros(2))))
    }

    @Test
    fun lasClavesSinCompararSeAvisanAparte() {
        assertFalse(WifiDriftRules.keysUnknown(null))
        assertTrue(WifiDriftRules.keysUnknown(FleetWifiDriftDto(equal = true, members = miembros(2))))
        assertFalse(
            WifiDriftRules.keysUnknown(FleetWifiDriftDto(equal = true, keysCompared = true, members = miembros(2))),
        )
    }

    @Test
    fun losNodosSinRespuestaVanAlFinal() {
        val drift = FleetWifiDriftDto(
            unreachable = 1,
            members = listOf(
                FleetWifiMemberDto(id = "rt1", reachable = false),
                FleetWifiMemberDto(id = "rt2", reachable = true),
                FleetWifiMemberDto(id = "rt3", reachable = true),
            ),
        )
        assertEquals(listOf("rt2", "rt3", "rt1"), WifiDriftRules.members(drift).map { it.id })
        assertTrue(WifiDriftRules.members(null).isEmpty())
    }

    @Test
    fun deUnNodoCaidoNoSeEnsenanSusRedes() {
        val caido = FleetWifiMemberDto(id = "rt1", reachable = false, ssids = listOf("temiscira"))
        assertTrue(WifiDriftRules.ssids(caido).isEmpty())
        assertEquals(
            listOf("temiscira"),
            WifiDriftRules.ssids(caido.copy(reachable = true, ssids = listOf("temiscira", "  "))),
        )
    }
}
