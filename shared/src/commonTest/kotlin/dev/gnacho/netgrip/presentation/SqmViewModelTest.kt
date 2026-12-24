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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SQM_BASE = "https://router.local"

private const val SQM_JSON = """{"installed":true,"web_ui_app":true,"has_wan":true,"active":true,
"running":true,"interface":"eth1","download":"90000","upload":"30000","profile":"","qdisc":"cake","script":""}"""

private const val BLOAT_JSON = """{"baseline_ms":12.0,"loaded_ms":48.5,"delta_ms":36.5,
"grade":"C","timestamp":"2026-12-01T10:00:00Z","samples_loaded":[40.0,48.5]}"""

private const val HISTORY_JSON = """{"entries":[$BLOAT_JSON]}"""

/** SQM: leer, medir y aplicar. Los numeros son del router, no de la app. */
@OptIn(ExperimentalCoroutinesApi::class)
class SqmViewModelTest {

    @Test
    fun cargaEstadoEHistorico() = runSqmTest { probe, viewModel ->
        viewModel.loadSqm()
        probe.pump()

        val state = viewModel.sqm.value
        assertTrue(state.loaded)
        assertEquals("eth1", state.probe?.iface)
        assertEquals("90000", state.probe?.download)
        assertEquals(1, state.history.size)
        assertEquals("C", state.history.first().grade)
        assertNull(state.error)
    }

    @Test
    fun medirGuardaElResultadoDelRouter() = runSqmTest { probe, viewModel ->
        viewModel.runBufferbloatTest()
        probe.pump()

        val state = viewModel.sqm.value
        assertFalse(state.testing)
        assertEquals("C", state.lastResult?.grade)
        assertEquals("Medición terminada: C", state.actionMessage)
        assertEquals(1, probe.calls.count { it.path == "/api/sqm/test" && it.method == "POST" })
    }

    @Test
    fun aplicarMandaLasTasasTalCualYReleeElEstado() = runSqmTest { probe, viewModel ->
        viewModel.applySqm(true, "90000", "30000", "")
        probe.pump()

        val post = probe.calls.first { it.path == "/api/sqm" && it.method == "POST" }
        assertEquals("""{"enabled":true,"download":"90000","upload":"30000"}""", post.body)
        assertEquals("SQM aplicado", viewModel.sqm.value.actionMessage)
        // El estado que se muestra es el que devolvio el router.
        assertEquals("eth1", viewModel.sqm.value.probe?.iface)
    }

    @Test
    fun siElRouterDeshaceElCambioSeMuestraSuMotivoYSeRelee() = runSqmTest(
        applyStatus = HttpStatusCode.InternalServerError,
        applyBody = """{"status":"rolled_back","rolled_back":true,"error":"sqm reload failed","state":null}""",
    ) { probe, viewModel ->
        viewModel.loadSqm()
        probe.pump()
        val readsBefore = probe.calls.count { it.path == "/api/sqm" && it.method == "GET" }

        viewModel.applySqm(true, "90000", "30000", "")
        probe.pump()

        assertEquals("sqm reload failed (el router deshizo el cambio)", viewModel.sqm.value.actionError)
        assertFalse(viewModel.sqm.value.applying)
        assertTrue(
            probe.calls.count { it.path == "/api/sqm" && it.method == "GET" } > readsBefore,
            "tras un rollback hay que releer el estado real",
        )
    }

    @Test
    fun unErrorDeRedSeMuestraYNoDejaLaPantallaColgada() = runSqmTest(
        testStatus = HttpStatusCode.InternalServerError,
        testBody = """{"error":"no curl on this router"}""",
    ) { probe, viewModel ->
        viewModel.runBufferbloatTest()
        probe.pump()

        assertEquals("no curl on this router", viewModel.sqm.value.actionError)
        assertFalse(viewModel.sqm.value.testing)
        assertNull(viewModel.sqm.value.lastResult)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private class Call(val path: String, val method: String, val body: String)

    private class Probe(val scope: TestScope) {
        val calls = mutableListOf<Call>()

        fun pump() {
            repeat(16) {
                scope.runCurrent()
                scope.advanceTimeBy(1)
            }
        }
    }

    private fun runSqmTest(
        applyStatus: HttpStatusCode = HttpStatusCode.OK,
        applyBody: String = """{"status":"applied","rolled_back":false,"state":$SQM_JSON}""",
        testStatus: HttpStatusCode = HttpStatusCode.OK,
        testBody: String = BLOAT_JSON,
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
                val body = request.body.toByteArray().decodeToString()
                probe.calls += Call(path, method, body)
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when {
                    path == "/api/sqm" && method == "GET" -> respond(SQM_JSON, HttpStatusCode.OK, json)
                    path == "/api/sqm" && method == "POST" -> respond(applyBody, applyStatus, json)
                    path == "/api/sqm/test" -> respond(testBody, testStatus, json)
                    path == "/api/sqm/history" -> respond(HISTORY_JSON, HttpStatusCode.OK, json)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            }
            val viewModel = ShellViewModel(api = NetGripApi(MockEngine(config), SQM_BASE), now = { 1_000 })
            block(probe, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
