package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IdentityRulesTest {

    @Test
    fun soloHttpFueraDeLaTailnetNecesitaComprobarse() {
        assertTrue(IdentityRules.needsCheck("http://192.168.1.1"))
        assertTrue(IdentityRules.needsCheck("http://router.lan:8080"))
        assertFalse(IdentityRules.needsCheck("https://192.168.1.1"))
        assertFalse(IdentityRules.needsCheck("http://100.100.1.2"))
        assertFalse(IdentityRules.needsCheck("http://casa.tail1234.ts.net"))
    }

    @Test
    fun elMismoNombreDejaPasarSinMirarMayusculas() {
        assertEquals(
            IdentityRules.Verdict.Match,
            IdentityRules.verdict("http://192.168.1.1", "Mandor-RT1", IdentityAnswer.Answered("mandor-rt1 ")),
        )
    }

    @Test
    fun otroNetGripEnLaMismaIpNoEsElRouterGuardado() {
        assertEquals(
            IdentityRules.Verdict.Mismatch("rt1", "hotel-gw"),
            IdentityRules.verdict("http://192.168.1.1", "rt1", IdentityAnswer.Answered("hotel-gw")),
        )
    }

    @Test
    fun sinRespuestaOSinNadaConQueCompararNoSeSabeQuienEs() {
        assertEquals(
            IdentityRules.Verdict.Unverifiable,
            IdentityRules.verdict("http://192.168.1.1", "rt1", IdentityAnswer.NoAnswer),
        )
        assertEquals(
            IdentityRules.Verdict.Unverifiable,
            IdentityRules.verdict("http://192.168.1.1", "", IdentityAnswer.Answered("rt1")),
        )
    }

    @Test
    fun conHttpsNoSeMiraLaSonda() {
        assertEquals(
            IdentityRules.Verdict.NotNeeded,
            IdentityRules.verdict("https://192.168.1.1", "rt1", IdentityAnswer.Answered("otro")),
        )
    }

    @Test
    fun unaPlataformaSinSondaSigueComoAntes() {
        assertEquals(
            IdentityRules.Verdict.Unsupported,
            IdentityRules.verdict("http://192.168.1.1", "rt1", IdentityAnswer.Unsupported),
        )
    }

    @Test
    fun laIdentidadDeUnDispositivoViejoSaleDelNombreSiYaSeLeyoLaPlaca() {
        assertEquals("rt1", IdentityRules.expectedName(SavedDevice("d", "http://a", identity = "rt1", name = "otro")))
        assertEquals("rt1", IdentityRules.expectedName(SavedDevice("d", "http://a", name = "rt1", model = "AX6")))
        // Sin modelo el nombre puede venir del enlace o del panel: no vale.
        assertEquals("", IdentityRules.expectedName(SavedDevice("d", "http://a", name = "casa")))
    }
}
