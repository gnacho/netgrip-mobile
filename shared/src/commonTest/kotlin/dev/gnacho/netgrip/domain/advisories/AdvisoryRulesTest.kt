package dev.gnacho.netgrip.domain.advisories

import dev.gnacho.netgrip.data.dto.KernelCveDto
import dev.gnacho.netgrip.data.dto.KernelCveFindingDto
import dev.gnacho.netgrip.data.dto.ReleaseSupportDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Que se puede afirmar de los dos avisos y que no. */
class AdvisoryRulesTest {

    @Test
    fun sinKernelNoSeAfirmaNada() {
        assertEquals(KernelVerdict.UNKNOWN, AdvisoryRules.kernelVerdict(null))
        assertEquals(KernelVerdict.UNKNOWN, AdvisoryRules.kernelVerdict(KernelCveDto(kernel = "")))
    }

    @Test
    fun unKernelSinHallazgosEstaLimpio() {
        assertEquals(
            KernelVerdict.CLEAN,
            AdvisoryRules.kernelVerdict(KernelCveDto(kernel = "6.12.120")),
        )
    }

    @Test
    fun conArregloDisponibleElVeredictoEsAccionable() {
        val probe = KernelCveDto(
            kernel = "6.12.112",
            findings = listOf(
                KernelCveFindingDto(id = "CVE-2026-139281", fixedIn = "6.12.120", updatable = true),
            ),
        )

        assertEquals(KernelVerdict.FIXABLE, AdvisoryRules.kernelVerdict(probe))
    }

    @Test
    fun sinRamaMantenidaNoSePrometeArreglo() {
        val probe = KernelCveDto(
            kernel = "5.15.1",
            findings = listOf(KernelCveFindingDto(id = "CVE-2026-1", updatable = false)),
        )

        assertEquals(KernelVerdict.NO_FIX, AdvisoryRules.kernelVerdict(probe))
    }

    @Test
    fun losHallazgosConArregloVanPrimero() {
        val probe = KernelCveDto(
            kernel = "6.12.112",
            findings = listOf(
                KernelCveFindingDto(id = "CVE-2026-2", updatable = false),
                KernelCveFindingDto(id = "CVE-2026-1", updatable = true),
            ),
        )

        assertEquals(
            listOf("CVE-2026-1", "CVE-2026-2"),
            AdvisoryRules.sortedFindings(probe).map { it.id },
        )
    }

    @Test
    fun unaSerieMantenidaNoEsNoticia() {
        val supported = ReleaseSupportDto(series = "25.12", state = "supported")

        assertEquals(ReleaseVerdict.SUPPORTED, AdvisoryRules.releaseVerdict(supported))
        assertFalse(AdvisoryRules.showsReleaseWarning(supported))
    }

    @Test
    fun unaSerieEolOUnaDesconocidaConSerieSiAvisan() {
        val eol = ReleaseSupportDto(series = "23.05", state = "eol", newest = "25.12")
        val unknown = ReleaseSupportDto(series = "25.12", state = "unknown", reason = "sin red")

        assertEquals(ReleaseVerdict.EOL, AdvisoryRules.releaseVerdict(eol))
        assertTrue(AdvisoryRules.showsReleaseWarning(eol))
        assertEquals(ReleaseVerdict.UNKNOWN, AdvisoryRules.releaseVerdict(unknown))
        assertTrue(AdvisoryRules.showsReleaseWarning(unknown))
        // Sin serie no hay nada que contar, ni siquiera la duda.
        assertFalse(AdvisoryRules.showsReleaseWarning(ReleaseSupportDto(state = "unknown")))
        assertFalse(AdvisoryRules.showsReleaseWarning(null))
    }
}
