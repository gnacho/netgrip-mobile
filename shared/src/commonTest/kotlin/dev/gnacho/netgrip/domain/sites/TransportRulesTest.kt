package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HTTP en la LAN o en la tailnet es normal; HTTP a una IP publica merece aviso. */
class TransportRulesTest {

    @Test
    fun httpEnLaLanNoAvisa() {
        listOf(
            "http://192.168.1.1:8090",
            "http://10.0.0.1",
            "http://172.20.3.4:8080",
            "http://169.254.1.1",
            "http://127.0.0.1:8090",
            "http://router",
            "http://openwrt.lan",
            "http://router.local:8090",
            "http://gw.home.arpa",
            "http://[fe80::1]:8090",
            "http://[fd12:3456::1]",
        ).forEach { url -> assertFalse(TransportRules.isCleartextToRemote(url), url) }
    }

    @Test
    fun httpPorTailscaleNoAvisa() {
        assertFalse(TransportRules.isCleartextToRemote("http://100.101.102.103:8090"))
        assertFalse(TransportRules.isCleartextToRemote("http://casa.tail1234.ts.net"))
    }

    @Test
    fun httpsNuncaAvisa() {
        assertFalse(TransportRules.isCleartextToRemote("https://203.0.113.7:8443"))
        assertFalse(TransportRules.isCleartextToRemote("https://router.example.com"))
    }

    @Test
    fun httpAUnaDireccionPublicaAvisa() {
        listOf(
            "http://203.0.113.7:8090",
            "http://router.example.com",
            "http://casa.duckdns.org:8090",
            "http://100.128.0.1", // fuera de 100.64.0.0/10
            "http://172.32.0.1", // fuera de 172.16.0.0/12
            "http://[2001:db8::1]:8090",
        ).forEach { url -> assertTrue(TransportRules.isCleartextToRemote(url), url) }
    }

    @Test
    fun loQueNoSeEntiendeNoAvisa() {
        assertFalse(TransportRules.isCleartextToRemote(""))
        assertFalse(TransportRules.isCleartextToRemote("no es una url"))
    }
}
