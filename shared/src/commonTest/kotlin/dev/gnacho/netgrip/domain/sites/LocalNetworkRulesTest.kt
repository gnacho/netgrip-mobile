package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Que direcciones necesitan el permiso de red local de Android 17. */
class LocalNetworkRulesTest {

    @Test
    fun lasDireccionesDeLaLanLoNecesitan() {
        listOf(
            "http://192.168.1.1:8090",
            "http://10.0.2.2:18091",
            "https://172.16.0.1",
            "http://172.31.255.254",
            "http://169.254.10.20",
            "http://router",
            "http://openwrt.lan",
            "https://router.local:8443",
            "http://gw.home.arpa",
            "http://nas.internal",
            "http://[fe80::1%25wlan0]:8090",
            "http://[fd12:3456::1]",
            "192.168.8.1:8090",
        ).forEach { url -> assertTrue(LocalNetworkRules.needsPermission(url), url) }
    }

    @Test
    fun loopbackNoLoNecesita() {
        listOf(
            "http://127.0.0.1:8090",
            "http://localhost:8090",
            "http://[::1]:8090",
        ).forEach { url -> assertFalse(LocalNetworkRules.needsPermission(url), url) }
    }

    @Test
    fun laTailnetNoLoNecesita() {
        listOf(
            "http://100.64.0.1",
            "http://100.101.102.103:8090",
            "http://100.127.255.254",
            "https://casa.tail1234.ts.net",
            "http://[fd7a:115c:a1e0::1]:8090",
        ).forEach { url -> assertFalse(LocalNetworkRules.needsPermission(url), url) }
    }

    @Test
    fun lasDireccionesPublicasNoLoNecesitan() {
        listOf(
            "https://203.0.113.7:8443",
            "https://router.example.com",
            "http://8.8.8.8",
            "http://172.32.0.1",
            "http://100.128.0.1",
            "http://[2001:db8::1]",
        ).forEach { url -> assertFalse(LocalNetworkRules.needsPermission(url), url) }
    }

    @Test
    fun unaUrlVaciaOInvalidaNoPidePermiso() {
        assertFalse(LocalNetworkRules.needsPermission(""))
        assertFalse(LocalNetworkRules.needsPermission("   "))
    }
}
