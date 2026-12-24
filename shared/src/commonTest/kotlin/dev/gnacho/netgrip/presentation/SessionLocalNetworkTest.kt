package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.discovery.RouterIdentityProbe
import dev.gnacho.netgrip.domain.sites.IdentityAnswer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class LanStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class CountingProbe : EndpointProbe {
    var calls = 0
    override suspend fun probe(baseUrl: String): EndpointProbeResult {
        calls += 1
        return EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
    }
}

/** Puerta del permiso que responde lo que diga el test y cuenta las veces. */
private class FakeGate(var answer: Boolean) {
    var calls = 0
    suspend fun ensure(): Boolean {
        calls += 1
        return answer
    }
}

/**
 * Android 17 bloquea la LAN sin ACCESS_LOCAL_NETWORK. La sesion pide el
 * permiso antes de tocar una direccion local y, si se deniega, no lanza
 * ninguna peticion y lo dice en vez de "router inalcanzable".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionLocalNetworkTest {

    /** Orden en que se piden el permiso y la sonda de identidad. */
    private val events = mutableListOf<String>()

    private val lanLink = "netgrip://pair?u=http%3A%2F%2F10.0.2.2%3A18091&t=ngt_demo&n=casa"

    @Test
    fun unLoginALaLanSinPermisoNoHaceNingunaPeticion() = runLanTest { engine, probe, gate, viewModel ->
        gate.answer = false

        viewModel.login("http://192.168.1.1:8090", "root", "clave")
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.LocalNetworkDenied, viewModel.uiState)
        assertEquals(1, gate.calls)
        assertEquals(0, probe.calls)
        assertTrue(engine.requestHistory.isEmpty())
        assertNull(viewModel.api)
    }

    @Test
    fun unLoginALaLanConPermisoConecta() = runLanTest { engine, _, gate, viewModel ->
        viewModel.login("http://192.168.1.1:8090", "root", "clave")
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals(1, gate.calls)
        assertTrue(engine.requestHistory.isNotEmpty())
    }

    @Test
    fun direccionesPublicasLoopbackYTailnetNoPidenPermiso() = runLanTest { _, _, gate, viewModel ->
        gate.answer = false
        listOf(
            "https://router.example.com",
            "http://127.0.0.1:8090",
            "http://100.101.102.103:8090",
            "https://casa.tail1234.ts.net",
        ).forEach { url ->
            viewModel.resetLoginState()
            viewModel.login(url, "root", "clave")
            testScheduler.advanceUntilIdle()
            assertEquals(UiState.Ready, viewModel.uiState, url)
        }

        assertEquals(0, gate.calls)
    }

    @Test
    fun unEnlaceALaLanSinPermisoNoEmparejaYReintentarLoVuelveAPedir() = runLanTest { engine, _, gate, viewModel ->
        gate.answer = false

        viewModel.pair(lanLink)
        viewModel.acceptPairPrompt()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.LocalNetworkDenied, viewModel.uiState)
        assertTrue(engine.requestHistory.isEmpty())

        gate.answer = true
        viewModel.retryLocalNetwork()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals(2, gate.calls)
        assertEquals("viewer", viewModel.authRole)
    }

    @Test
    fun alArrancarSinPermisoNoSeRestauraNiSePideEnBucle() = runLanTest(
        lastUrl = "http://192.168.1.1:8090",
    ) { engine, _, gate, viewModel ->
        gate.answer = false

        viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.LocalNetworkDenied, viewModel.uiState)
        assertEquals(1, gate.calls)
        assertTrue(engine.requestHistory.isEmpty())
        assertEquals("http://192.168.1.1:8090", viewModel.pendingLoginUrl)
    }

    @Test
    fun cerrarElAvisoNoVuelveAPedir() = runLanTest { _, _, gate, viewModel ->
        gate.answer = false
        viewModel.login("http://192.168.1.1:8090", "root", "clave")
        testScheduler.advanceUntilIdle()

        viewModel.dismissLocalNetwork()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Idle, viewModel.uiState)
        assertEquals(1, gate.calls)
    }

    @Test
    fun conectarDesdeUnDialogoDevuelveElMotivoSinPeticiones() = runLanTest { engine, _, gate, viewModel ->
        gate.answer = false

        val result = viewModel.connectDevice("http://192.168.1.2:8090", "root", "clave")

        assertIs<ConnectResult.Failure>(result)
        assertEquals(localNetworkPermissionMessage(), result.message)
        assertTrue(engine.requestHistory.isEmpty())
    }

    @Test
    fun laPuertaEnlazadaSustituyeALaDelConstructor() = runLanTest { _, _, gate, viewModel ->
        val bound = FakeGate(answer = false)
        viewModel.bindLocalNetworkGate { bound.ensure() }

        viewModel.login("http://192.168.1.1:8090", "root", "clave")
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.LocalNetworkDenied, viewModel.uiState)
        assertEquals(1, bound.calls)
        assertEquals(0, gate.calls)

        viewModel.bindLocalNetworkGate(null)
        viewModel.retryLocalNetwork()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals(1, gate.calls)
    }

    @Test
    fun laSondaDeIdentidadEsperaAlPermiso() = runLanTest(
        lastUrl = "http://192.168.1.1:8090",
    ) { engine, _, gate, viewModel ->
        gate.answer = false
        viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        // Denegado: ni la sonda UDP de identidad ni HTTP.
        assertEquals(UiState.LocalNetworkDenied, viewModel.uiState)
        assertEquals(listOf("gate"), events)
        assertTrue(engine.requestHistory.isEmpty())

        events.clear()
        gate.answer = true
        viewModel.retryLocalNetwork()
        testScheduler.advanceUntilIdle()

        // Concedido: primero el permiso y luego la sonda. Sin identidad
        // guardada sigue el flujo de confianza de HTTP.
        assertEquals(listOf("gate", "identity 192.168.1.1"), events)
        assertTrue(viewModel.httpTrustPrompt != null)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private fun runLanTest(
        lastUrl: String? = null,
        block: suspend TestScope.(MockEngine, CountingProbe, FakeGate, SessionViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = LanStorage()
            if (lastUrl != null) {
                storage.save("last.url", lastUrl)
                storage.save("session.default", "__Secure-netgrip_session=session")
            }
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request ->
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (request.url.encodedPath) {
                    "/api/whoami" -> respond("""{"role":"viewer","name":"phone"}""", HttpStatusCode.OK, json)
                    "/api/board" -> respond("""{"hostname":"casa"}""", HttpStatusCode.OK, json)
                    "/api/mode" -> respond("{}", HttpStatusCode.OK, json)
                    else -> respond(
                        content = "",
                        status = HttpStatusCode.NoContent,
                        headers = headersOf(HttpHeaders.SetCookie, "__Secure-netgrip_session=session; Path=/"),
                    )
                }
            }
            val engine = MockEngine(config)
            val probe = CountingProbe()
            val gate = FakeGate(answer = true)
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = probe,
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? -> NetGripApi(engine, baseUrl) },
                identityProbe = RouterIdentityProbe { host ->
                    events += "identity $host"
                    IdentityAnswer.Answered("casa")
                },
                ensureLocalNetwork = {
                    events += "gate"
                    gate.ensure()
                },
            )
            block(engine, probe, gate, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
