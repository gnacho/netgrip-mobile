package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.dto.ClientDto
import dev.gnacho.netgrip.data.dto.QuotaDto
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val POLICY_BASE = "https://router.local:8080"
private const val DEVICE_MAC = "aa:bb:cc:dd:ee:01"
private const val OTHER_MAC = "aa:bb:cc:dd:ee:02"

private val QUOTAS_JSON = """{"applicable":true,"ts":1795714500,
 "quotas":{"$DEVICE_MAC":{"mac":"$DEVICE_MAC","ip":"192.168.1.50","period":"daily",
  "limit":10737418240,"action":"throttle","throttle_kbps":512}},
 "usage":{"$DEVICE_MAC":{"used":1073741824,"limit":10737418240,
  "remaining":9663676416,"period":"2026-11-26","throttled":false,"exceeded":false}}}"""

/** Forma real de GET /api/client-limits (internal/modules/client_limits.go). */
private fun clientLimitsJson(tcInstalled: Boolean) = """{"applicable":true,"tc_installed":$tcInstalled,
 "offload_bypasses":false,"bridge":"br-lan","limits":[
  {"mac":"$DEVICE_MAC","name":"portatil","ip":"192.168.1.50","down":50,"up":10,"active":$tcInstalled},
  {"mac":"$OTHER_MAC","ip":"192.168.1.60","down":20,"up":0,"active":$tcInstalled}]}"""

private val PARENTAL_JSON = """{"ts":1795714500,
 "rules":{"$DEVICE_MAC":{"mac":"$DEVICE_MAC","enabled":true,"days":[1,3,5],
  "start":"18:00","end":"20:00","paused":false}}}"""

private val PARENTAL_EMPTY_JSON = """{"ts":1795714501,"rules":{}}"""

@OptIn(ExperimentalCoroutinesApi::class)
class PoliciesViewModelTest {

    @Test
    fun loadsTheThreePoliciesInOnePass() = runPolicyTest { engine, viewModel ->
        viewModel.loadPolicies()
        advanceUntilIdle()
        val state = viewModel.policies.value
        assertTrue(state.loaded)
        assertNull(state.error)
        assertEquals(true, state.quotas?.applicable)
        assertEquals(10L * 1024 * 1024 * 1024, state.quotas?.quotas?.get(DEVICE_MAC)?.limit)
        assertEquals(true, state.qos?.tcInstalled)
        assertEquals(2, state.qos?.limits?.size)
        assertEquals(50, state.qos?.limits?.first { it.mac == DEVICE_MAC }?.down)
        assertEquals(10, state.qos?.limits?.first { it.mac == DEVICE_MAC }?.up)
        assertEquals(listOf(1, 3, 5), state.parental?.rules?.get(DEVICE_MAC)?.days)
        assertEquals(listOf("/api/quotas", "/api/client-limits", "/api/parental"), engine.reads)
        assertFalse(state.readOnly)
    }

    @Test
    fun savingAQuotaPostsItAndReReadsEverything() = runPolicyTest { engine, viewModel ->
        val device = ClientDto(mac = "AA:BB:CC:DD:EE:01", ip = "192.168.1.50", name = "portatil")
        viewModel.saveQuota(
            device,
            QuotaDto(
                mac = device.mac,
                ip = "",
                period = "daily",
                limit = 10L * 1024 * 1024 * 1024,
                action = "notify",
                throttleKbps = 0,
            ),
        )
        advanceUntilIdle()
        val state = viewModel.policies.value
        assertEquals("Cuota guardada", state.actionMessage)
        assertNull(state.actionError)
        assertNull(state.busyMac)
        // La MAC se normaliza y la IP sale del dispositivo, no del formulario.
        assertEquals(
            """{"mac":"$DEVICE_MAC","ip":"192.168.1.50","period":"daily","limit":10737418240,"action":"notify","throttle_kbps":0}""",
            engine.writes.single().body,
        )
        assertEquals(HttpMethod.Post, engine.writes.single().method)
        // Relectura de las tres politicas tras escribir.
        assertEquals(3, engine.reads.size)
    }

    @Test
    fun savingASpeedLimitReplacesOnlyThatDeviceInTheWholeList() = runPolicyTest { engine, viewModel ->
        val device = ClientDto(mac = "AA:BB:CC:DD:EE:01", ip = "192.168.1.50", name = "portatil")
        viewModel.saveQos(device, 30, 5)
        advanceUntilIdle()
        val state = viewModel.policies.value
        assertEquals("Velocidad guardada", state.actionMessage)
        assertNull(state.actionError)
        assertNull(state.busyMac)
        val write = engine.writes.single()
        assertEquals(HttpMethod.Post, write.method)
        assertTrue(write.path.startsWith("/api/client-limits?"), "path was ${write.path}")
        // El router sustituye el conjunto: va el otro dispositivo intacto y
        // este con el limite nuevo, en Mbit/s.
        assertEquals(
            """{"limits":[{"mac":"$OTHER_MAC","ip":"192.168.1.60","down":20,"up":0},""" +
                """{"mac":"$DEVICE_MAC","ip":"192.168.1.50","down":30,"up":5,"name":"portatil"}]}""",
            write.body,
        )
        // Lectura fresca antes de escribir y relectura de las tres despues.
        assertEquals("/api/client-limits", engine.reads.first())
        assertEquals(4, engine.reads.size)
    }

    @Test
    fun removingASpeedLimitSendsTheListWithoutThatDevice() = runPolicyTest { engine, viewModel ->
        viewModel.removeQos(ClientDto(mac = DEVICE_MAC, ip = "192.168.1.50"))
        advanceUntilIdle()
        val write = engine.writes.single()
        assertEquals(HttpMethod.Post, write.method)
        assertTrue(write.path.startsWith("/api/client-limits?"), "path was ${write.path}")
        assertEquals("""{"limits":[{"mac":"$OTHER_MAC","ip":"192.168.1.60","down":20,"up":0}]}""", write.body)
        assertEquals("Velocidad liberada", viewModel.policies.value.actionMessage)
    }

    @Test
    fun aPartialSpeedLimitApplyIsReportedAsAnError() = runPolicyTest(limitsRolledBack = true) { _, viewModel ->
        viewModel.saveQos(ClientDto(mac = DEVICE_MAC, ip = "192.168.1.50"), 30, 5)
        advanceUntilIdle()
        val state = viewModel.policies.value
        assertNull(state.actionMessage)
        assertEquals("El router guardó los límites pero no pudo aplicarlos todos", state.actionError)
        assertNull(state.busyMac)
    }

    @Test
    fun aRejectedWriteKeepsTheErrorAndDoesNotReRead() = runPolicyTest(failPost = true) { engine, viewModel ->
        val device = ClientDto(mac = DEVICE_MAC, ip = "192.168.1.50")
        viewModel.saveQos(device, 50, 10)
        advanceUntilIdle()
        val state = viewModel.policies.value
        assertTrue(state.actionError != null)
        assertNull(state.actionMessage)
        assertNull(state.busyMac)
        assertEquals(1, engine.writes.size)
        // Solo la lectura fresca previa: tras el rechazo no se relee nada.
        assertEquals(listOf("/api/client-limits"), engine.reads)
    }

    @Test
    fun withoutTcTheLimitsAreStoredButNotActive() = runPolicyTest(tcInstalled = false) { _, viewModel ->
        viewModel.loadPolicies()
        advanceUntilIdle()
        val qos = viewModel.policies.value.qos
        assertEquals(false, qos?.tcInstalled)
        assertEquals(true, qos?.applicable)
        assertTrue(qos?.limits.orEmpty().none { it.active })
        assertNull(viewModel.policies.value.install)
    }

    @Test
    fun installingTcPollsTheJobAndReReads() = runPolicyTest(tcInstalled = false) { engine, viewModel ->
        viewModel.loadPolicies()
        advanceUntilIdle()
        viewModel.installClientLimits()
        advanceUntilIdle()
        val install = engine.writes.single()
        assertEquals(HttpMethod.Post, install.method)
        assertTrue(install.path.startsWith("/api/client-limits/install"), "path was ${install.path}")
        assertEquals(2, engine.reads.count { it == "/api/wizard/job" })
        val state = viewModel.policies.value
        assertEquals("Soporte de límites instalado", state.actionMessage)
        assertNull(state.actionError)
        assertNull(state.install)
        assertEquals(true, state.qos?.tcInstalled)
    }

    @Test
    fun aViewerSessionDoesNotOfferNorStartTheInstall() = runPolicyTest(tcInstalled = false, role = "viewer") { engine, viewModel ->
        viewModel.loadPolicies()
        advanceUntilIdle()
        assertTrue(viewModel.policies.value.readOnly)
        viewModel.installClientLimits()
        advanceUntilIdle()
        assertTrue(engine.writes.isEmpty())
        assertNull(viewModel.policies.value.install)
    }

    @Test
    fun removingARuleUsesTheMacInTheQuery() = runPolicyTest { engine, viewModel ->
        viewModel.removeParental(DEVICE_MAC)
        advanceUntilIdle()
        val write = engine.writes.single()
        assertEquals(HttpMethod.Delete, write.method)
        assertTrue(write.path.startsWith("/api/parental?mac="), "path was ${write.path}")
        assertEquals("Horario quitado", viewModel.policies.value.actionMessage)
    }

    @Test
    fun unauthorizedMarksTheSessionExpired() = runPolicyTest(quotasStatus = HttpStatusCode.Unauthorized) { _, viewModel ->
        viewModel.loadPolicies()
        advanceUntilIdle()
        assertTrue(viewModel.sessionExpired.value)
        // El resto de politicas se pinta igual.
        assertEquals(2, viewModel.policies.value.qos?.limits?.size)
    }

    @Test
    fun ensureLoadsOnlyOnce() = runPolicyTest { engine, viewModel ->
        viewModel.ensurePolicies()
        advanceUntilIdle()
        viewModel.ensurePolicies()
        advanceUntilIdle()
        assertEquals(3, engine.reads.size)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private class Recorded(val method: HttpMethod, val path: String, val body: String)

    private class Probe(var tcInstalled: Boolean) {
        val reads = mutableListOf<String>()
        val writes = mutableListOf<Recorded>()
        var jobPolls = 0
    }

    private fun runPolicyTest(
        failPost: Boolean = false,
        quotasStatus: HttpStatusCode = HttpStatusCode.OK,
        tcInstalled: Boolean = true,
        limitsRolledBack: Boolean = false,
        role: String? = null,
        block: suspend TestScope.(Probe, ShellViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val probe = Probe(tcInstalled)
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            config.addHandler { request: HttpRequestData ->
                val path = request.url.encodedPath
                val isWrite = request.method == HttpMethod.Post || request.method == HttpMethod.Delete
                if (isWrite) {
                    val body = try {
                        request.body.toByteArray().decodeToString()
                    } catch (_: Throwable) {
                        ""
                    }
                    probe.writes += Recorded(request.method, request.url.encodedPath + "?" + request.url.encodedQuery, body)
                    if (failPost) {
                        return@addHandler respond(
                            content = """{"error":"limit must be positive"}""",
                            status = HttpStatusCode.BadRequest,
                            headers = jsonHeaders,
                        )
                    }
                    val patch = when (path) {
                        "/api/quotas" -> QUOTAS_JSON
                        "/api/client-limits" ->
                            """{"status":"applied","rolled_back":$limitsRolledBack,"state":${clientLimitsJson(probe.tcInstalled)}}"""
                        "/api/client-limits/install" -> """{"job":{"phase":"updating","total":3,"done":0}}"""
                        else -> PARENTAL_EMPTY_JSON
                    }
                    respond(content = patch, status = HttpStatusCode.OK, headers = jsonHeaders)
                } else {
                    probe.reads += path
                    val (body, status) = when (path) {
                        "/api/quotas" -> QUOTAS_JSON to quotasStatus
                        "/api/client-limits" -> clientLimitsJson(probe.tcInstalled) to HttpStatusCode.OK
                        "/api/parental" -> PARENTAL_JSON to HttpStatusCode.OK
                        "/api/wizard/job" -> {
                            probe.jobPolls++
                            if (probe.jobPolls < 2) {
                                """{"job":{"phase":"installing","total":3,"done":1,"current":"tc-tiny"}}""" to HttpStatusCode.OK
                            } else {
                                probe.tcInstalled = true
                                """{"job":{"phase":"done","total":3,"done":3}}""" to HttpStatusCode.OK
                            }
                        }
                        else -> null to HttpStatusCode.NotFound
                    }
                    if (body == null) {
                        respond("", status)
                    } else {
                        respond(content = body, status = status, headers = jsonHeaders)
                    }
                }
            }
            val api = NetGripApi(MockEngine(config), POLICY_BASE)
            api.role = role
            val viewModel = ShellViewModel(api)
            block(probe, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
