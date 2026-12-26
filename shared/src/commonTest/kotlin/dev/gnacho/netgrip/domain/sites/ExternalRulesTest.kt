package dev.gnacho.netgrip.domain.sites

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.data.dto.ExternalAccessDto
import dev.gnacho.netgrip.data.dto.ExternalCandidateDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExternalRulesTest {

    private val tunnel = ExternalAccessDto(
        url = "https://rt1.example.org:8443",
        host = "rt1.example.org",
        source = "tunnel",
        https = true,
        candidates = listOf(
            ExternalCandidateDto("rt1.example.org", "https://rt1.example.org:8443", "tunnel"),
            ExternalCandidateDto("casa.example.org", "https://casa.example.org", "ddns"),
        ),
    )
    private val lan = CertificatePin("192.168.1.1", "ab".repeat(32))

    @Test
    fun unaDireccionVaciaSeRellenaConLaDelRouter() {
        assertEquals("https://rt1.example.org:8443", ExternalRules.externalToSave("", tunnel))
        val ddns = ExternalAccessDto(url = "https://casa.example.org/", source = "ddns")
        assertEquals("https://casa.example.org", ExternalRules.externalToSave("", ddns))
    }

    @Test
    fun elTunelSustituyeSoloLoQueElRouterOfrecia() {
        assertEquals("https://rt1.example.org:8443", ExternalRules.externalToSave("https://casa.example.org/", tunnel))
        // Escrita a mano: no la ofrecia el router.
        assertNull(ExternalRules.externalToSave("https://mi-vpn.example.net", tunnel))
        // Ya es el tunel.
        assertNull(ExternalRules.externalToSave("https://rt1.example.org:8443", tunnel))
        // Sin tunel, una guardada no se cambia.
        val ddns = tunnel.copy(url = "https://otra.example.org", source = "ddns")
        assertNull(ExternalRules.externalToSave("https://casa.example.org", ddns))
        // El router no sabe de ninguna.
        assertNull(ExternalRules.externalToSave("https://casa.example.org", ExternalAccessDto()))
    }

    @Test
    fun elTunelHeredaLaHuellaDeLaLan() {
        val pin = ExternalRules.tunnelPin("https://rt1.example.org:8443", tunnel, lan)
        assertEquals("rt1.example.org", pin?.host)
        assertEquals(lan.sha256, pin?.sha256)
    }

    @Test
    fun soloElTunelPorHttpsYConHuellaEnLaLan() {
        // DDNS o WireGuard pueden servir otro certificado.
        assertNull(ExternalRules.tunnelPin("https://rt1.example.org:8443", tunnel.copy(source = "ddns"), lan))
        // Sin huella en la LAN no hay nada que copiar.
        assertNull(ExternalRules.tunnelPin("https://rt1.example.org:8443", tunnel, null))
        // La guardada no es la que anuncia el router.
        assertNull(ExternalRules.tunnelPin("https://mi-vpn.example.net", tunnel, lan))
        // Por http no hay certificado.
        val http = tunnel.copy(url = "http://rt1.example.org:8080")
        assertNull(ExternalRules.tunnelPin("http://rt1.example.org:8080", http, lan))
        // Mismo host que la LAN: ya esta fijada.
        val same = tunnel.copy(url = "https://192.168.1.1:8443")
        assertNull(ExternalRules.tunnelPin("https://192.168.1.1:8443", same, lan))
    }
}
