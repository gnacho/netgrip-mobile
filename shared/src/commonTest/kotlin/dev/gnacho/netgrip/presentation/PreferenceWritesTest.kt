package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.NetGripApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val BASE = "https://router.local:8080"

private const val TIME_JSON = """{"applicable":true,"zone":"Europe/Madrid","posix_tz":"CET-1CEST",
 "ntp_server":"0.openwrt.pool.ntp.org","ntp_enabled":true,"ntp_synced":true,
 "local_time":"2026-12-18T23:10:00+01:00","utc":"2026-12-18T22:10:00Z",
 "zones":[{"id":"Europe/Madrid","label":"Europe/Madrid"},{"id":"Europe/Lisbon","label":"Europe/Lisbon"}]}"""

private const val MDNS_JSON = """{"installed":true,"enabled":true,"running":true,"domain":"local"}"""

private const val IPV6_JSON = """{"state":"enabled","lan_ipv6":"fd00::1/60","wan_ipv6":"2001:db8::2",
 "odhcpd_enabled":true,"odhcpd_running":true,"ra_mode":"server","dhcpv6_mode":"server",
 "dnsmasq_running":true,"has_wan":true}"""

private const val LEDS_EDIT_JSON = """{"applicable":true,"leds":[
 {"section":"led_power","name":"power","sysfs":"blue:power","brightness":0,"on":false}],
 "triggers":{},"devices":[]}"""

private const val KERNEL_CVE_JSON = """{"kernel":"6.12.112","findings":[
 {"id":"CVE-2026-139281","kernel":"6.12.112","branch":"6.12","fixed_in":"6.12.120",
  "what":"IPv6 route handling","updatable":true}]}"""

private const val RELEASE_JSON = """{"series":"23.05","version":"23.05.5","newest":"25.12",
 "state":"eol","checked":"2026-12-18T10:00:00Z"}"""

/**
 * Escrituras de preferencias del router: hora, mDNS, IPv6 y luces. Se mira el
 * cuerpo exacto, que no salga nada a la red cuando no hay cambios, y que un
 * rollback del router se cuente como error.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PreferenceWritesTest {

    @Test
    fun ajustesTraeHoraEIpv6ConElRestoDeLaPestana() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        val state = viewModel.settings.value
        assertEquals("Europe/Madrid", state.time?.zone)
        assertEquals(2, state.time?.zones?.size)
        assertEquals("enabled", state.ipv6?.state)
        assertTrue(state.mdns?.enabled == true)
    }

    @Test
    fun unRouterSinHoraNoRompeLaPestana() = runPreferenceTest(timeStatus = HttpStatusCode.BadGateway) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        val state = viewModel.settings.value
        assertNull(state.time)
        assertTrue(state.loaded)
        assertEquals("enabled", state.ipv6?.state)
    }

    @Test
    fun guardarLaHoraMandaSoloLoQueCambia() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.saveTime("Europe/Lisbon", "0.openwrt.pool.ntp.org")
        probe.pump()

        val post = probe.calls.single { it.path == "/api/time" && it.method == "POST" }
        assertEquals("""{"zone":"Europe/Lisbon"}""", post.body)
        assertEquals("Hora del router guardada", viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.preferenceBusy)
    }

    @Test
    fun unFormularioDeHoraSinCambiosNoLlamaAlRouter() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.saveTime("Europe/Madrid", "0.openwrt.pool.ntp.org")
        probe.pump()

        assertTrue(probe.calls.none { it.path == "/api/time" && it.method == "POST" })
        assertEquals("No hay nada que cambiar", viewModel.settings.value.actionError)
    }

    @Test
    fun unNtpInvalidoSeParaEnElMovil() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.saveTime("Europe/Madrid", "ntp con espacios")
        probe.pump()

        assertTrue(probe.calls.none { it.path == "/api/time" && it.method == "POST" })
        assertEquals(
            "El servidor NTP no parece un nombre de equipo válido",
            viewModel.settings.value.actionError,
        )
    }

    @Test
    fun apagarMdnsMandaElCuerpoYCuentaElResultado() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.setMdnsEnabled(false)
        probe.pump()

        val post = probe.calls.single { it.path == "/api/mdns" && it.method == "POST" }
        assertEquals("""{"enabled":false}""", post.body)
        assertEquals("mDNS desactivado", viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.mdns?.enabled == true)
    }

    @Test
    fun unRollbackDeIpv6SeMuestraComoError() = runPreferenceTest(ipv6RolledBack = true) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.setIpv6Enabled(false)
        probe.pump()

        assertEquals("El router deshizo el cambio", viewModel.settings.value.actionError)
        assertNull(viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.preferenceBusy)
    }

    @Test
    fun apagarLasLucesGuardaElInventarioQueDevuelveElRouter() = runPreferenceTest { probe, viewModel ->
        viewModel.loadDiagnostics()
        probe.pump()

        viewModel.setLedsOff(true)
        probe.pump()

        val post = probe.calls.single { it.path == "/api/leds/edit" && it.method == "POST" }
        assertEquals("""{"off":true}""", post.body)
        val state = viewModel.diagnostics.value
        assertEquals("Luces apagadas", state.ledsMessage)
        assertEquals(0, state.leds.single().brightness)
        assertFalse(state.ledsBusy)
    }

    @Test
    fun losAvisosDelPanelLleganConLaPestana() = runPreferenceTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        val state = viewModel.settings.value
        assertEquals("6.12.112", state.kernelCve?.kernel)
        assertEquals("CVE-2026-139281", state.kernelCve?.findings?.single()?.id)
        assertEquals("eol", state.releaseSupport?.state)
    }

    @Test
    fun unPanelViejoSinEsosAvisosNoRompeLaPestana() = runPreferenceTest(advisories = false) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        val state = viewModel.settings.value
        assertNull(state.kernelCve)
        assertNull(state.releaseSupport)
        assertTrue(state.loaded)
        assertEquals("Europe/Madrid", state.time?.zone)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private class Call(val path: String, val method: String, val body: String)

    private class Probe(val scope: TestScope) {
        val calls = mutableListOf<Call>()

        fun pump() {
            repeat(12) {
                scope.runCurrent()
                scope.advanceTimeBy(1)
            }
        }
    }

    private fun runPreferenceTest(
        timeStatus: HttpStatusCode = HttpStatusCode.OK,
        ipv6RolledBack: Boolean = false,
        advisories: Boolean = true,
        block: suspend TestScope.(Probe, ShellViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val probe = Probe(this)
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request: HttpRequestData ->
                val path = request.url.encodedPath
                val method = request.method.value
                probe.calls += Call(path, method, request.body.toByteArray().decodeToString())
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when {
                    path == "/api/time" && method == "POST" ->
                        respond("""{"status":"applied","state":$TIME_JSON}""", HttpStatusCode.OK, json)
                    path == "/api/time" -> respond(
                        if (timeStatus == HttpStatusCode.OK) TIME_JSON else "",
                        timeStatus,
                        json,
                    )
                    path == "/api/mdns" && method == "POST" -> respond(
                        """{"status":"applied","state":{"installed":true,"enabled":false,"running":false,"domain":"local"}}""",
                        HttpStatusCode.OK,
                        json,
                    )
                    path == "/api/mdns" -> respond(MDNS_JSON, HttpStatusCode.OK, json)
                    path == "/api/ipv6" && method == "POST" -> respond(
                        """{"status":"${if (ipv6RolledBack) "rolled_back" else "applied"}",
                           "rolled_back":$ipv6RolledBack,"state":$IPV6_JSON}""",
                        HttpStatusCode.OK,
                        json,
                    )
                    path == "/api/ipv6" -> respond(IPV6_JSON, HttpStatusCode.OK, json)
                    path == "/api/leds/edit" && method == "POST" ->
                        respond("""{"status":"applied","state":$LEDS_EDIT_JSON}""", HttpStatusCode.OK, json)
                    path == "/api/kernel-cve" -> if (advisories) {
                        respond(KERNEL_CVE_JSON, HttpStatusCode.OK, json)
                    } else {
                        respond("", HttpStatusCode.NotFound)
                    }
                    path == "/api/release-support" -> if (advisories) {
                        respond(RELEASE_JSON, HttpStatusCode.OK, json)
                    } else {
                        respond("", HttpStatusCode.NotFound)
                    }
                    path == "/api/logs" -> respond("""{"entries":[],"total":0}""", HttpStatusCode.OK, json)
                    path == "/api/leds" -> respond(
                        """{"applicable":true,"leds":[{"section":"led_power","name":"power",
                           "sysfs":"blue:power","brightness":255,"on":true}]}""",
                        HttpStatusCode.OK,
                        json,
                    )
                    else -> respond("{}", HttpStatusCode.OK, json)
                }
            }
            val viewModel = ShellViewModel(api = NetGripApi(MockEngine(config), BASE), now = { 1_000 })
            block(probe, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
