package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class PairStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class PairProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

/**
 * Emparejamiento por enlace: el router resuelve el rol, la app lo guarda y el
 * cliente deja de mandar escrituras cuando el rol es viewer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {

    private val linkViewer = "netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_demo&n=casa"

    @Test
    fun unEnlaceDeViewerEntraEnSoloLecturaYNoMandaEscrituras() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            var writes = 0
            config.addHandler { request ->
                val path = request.url.encodedPath
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (path) {
                    "/api/whoami" -> respond("""{"role":"viewer","name":"phone"}""", HttpStatusCode.OK, json)
                    "/api/board" -> respond("""{"hostname":"casa","model":"Flint 2"}""", HttpStatusCode.OK, json)
                    "/api/mode" -> respond("""{}""", HttpStatusCode.OK, json)
                    else -> {
                        if (request.method.value != "GET") writes += 1
                        respond("""{"status":"applied"}""", HttpStatusCode.OK, json)
                    }
                }
            }
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )

            viewModel.pair(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            assertTrue(viewModel.loggedIn, "el enlace debería dejar la sesión lista, estado=${viewModel.uiState}")
            assertEquals("viewer", viewModel.authRole)
            assertTrue(viewModel.readOnly)
            val device = assertNotNull(viewModel.sites.networks.firstOrNull()?.devices?.firstOrNull())
            assertEquals("casa", device.name)
            assertTrue(storage.data.keys.any { it.startsWith("token.device.") })

            val api = assertNotNull(viewModel.api)
            val result = api.reboot()
            assertIs<ApiResult.HttpError>(result)
            assertEquals(403, result.code)
            assertEquals(0, writes, "un viewer no debe llegar a mandar la escritura")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unEnlaceDeOwnerEntraYLasEscriturasSalen() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            var writes = 0
            config.addHandler { request ->
                val path = request.url.encodedPath
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (path) {
                    "/api/whoami" -> respond("""{"role":"owner","name":"owner"}""", HttpStatusCode.OK, json)
                    // Panel sin tokens: el owner del enlace se queda como esta.
                    "/api/tokens" -> respond("""{"error":"not found"}""", HttpStatusCode.NotFound, json)
                    "/api/board" -> respond("""{"hostname":"casa"}""", HttpStatusCode.OK, json)
                    "/api/mode" -> respond("""{}""", HttpStatusCode.OK, json)
                    else -> {
                        if (request.method.value != "GET") writes += 1
                        respond("""{"status":"applied"}""", HttpStatusCode.OK, json)
                    }
                }
            }
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )

            viewModel.pair(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            assertEquals("owner", viewModel.authRole)
            assertFalse(viewModel.readOnly)
            val api = assertNotNull(viewModel.api)
            api.reboot()
            assertEquals(1, writes)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unTextoQueNoEsEnlaceSeRechazaSinLlamarAlRouter() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            var requests = 0
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler {
                requests += 1
                respond("", HttpStatusCode.OK)
            }
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )
            viewModel.pair("hola")
            advanceUntilIdle()
            assertIs<UiState.Error>(viewModel.uiState)
            assertEquals(0, requests)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unEnlaceExternoNoEmparejaHastaQueElUsuarioAcepta() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            var requests = 0
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request ->
                requests += 1
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (request.url.encodedPath) {
                    "/api/whoami" -> respond("""{"role":"owner","name":"phone"}""", HttpStatusCode.OK, json)
                    else -> respond("""{}""", HttpStatusCode.OK, json)
                }
            }
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )

            // Una web abre netgrip://pair: se enseña, no se conecta.
            viewModel.offerPairLink(linkViewer)
            advanceUntilIdle()
            assertEquals("http://192.168.1.1:8090", viewModel.pairPrompt?.url)
            assertFalse(viewModel.loggedIn)
            assertEquals(0, requests, "no debe tocar el router antes de aceptar")
            assertTrue(storage.data.keys.none { it.startsWith("token.") })

            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            assertEquals(null, viewModel.pairPrompt)
            assertTrue(viewModel.loggedIn, "estado=${viewModel.uiState}")
            assertFalse(viewModel.linkPairing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unEnlaceExternoRechazadoNoDejaRastro() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            var requests = 0
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler {
                requests += 1
                respond("", HttpStatusCode.OK)
            }
            val viewModel = SessionViewModel(
                storage = storage,
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )
            viewModel.offerPairLink(linkViewer)
            viewModel.declinePairPrompt()
            advanceUntilIdle()
            assertEquals(null, viewModel.pairPrompt)
            assertFalse(viewModel.loggedIn)
            assertEquals(0, requests)
            assertTrue(viewModel.sites.networks.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unEnlaceExternoRotoSeAvisaFueraDelLogin() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { respond("", HttpStatusCode.OK) }
            val viewModel = SessionViewModel(
                storage = PairStorage(),
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )
            viewModel.offerPairLink("netgrip://pair?u=ftp%3A%2F%2Fx&t=ngt")
            assertTrue(viewModel.linkPairing)
            assertIs<UiState.Error>(viewModel.uiState)
            viewModel.dismissLinkPairing()
            assertFalse(viewModel.linkPairing)
            assertEquals(UiState.Idle, viewModel.uiState)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Probe que exige confirmar el certificado: el router es autofirmado. */
    private class PinProbe : EndpointProbe {
        override suspend fun probe(baseUrl: String): EndpointProbeResult =
            EndpointProbeResult.CertificateConfirmationRequired(
                baseUrl = baseUrl,
                host = "192.168.1.1",
                fingerprint = "22:D7:30:34:B4:61:28:47:15:88:55:24:8E:E3:0D:D5:CC:3C:0E:ED:94:D4:8C:24:85:CB:F7:FA:05:47:DE:5B",
            )
    }

    /**
     * Un enlace externo a un router autofirmado tiene que enseñar el dialogo
     * de certificado aunque el usuario este en la lista de redes, y al
     * aceptarlo empareja. Antes el dialogo vivia solo en AccessScreen y esta
     * ruta se quedaba colgada sin decir nada.
     */
    @Test
    fun unEnlaceExternoConCertificadoConfirmaYParea() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request ->
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (request.url.encodedPath) {
                    "/api/whoami" -> respond("""{"role":"owner","name":"phone"}""", HttpStatusCode.OK, json)
                    else -> respond("""{}""", HttpStatusCode.OK, json)
                }
            }
            val viewModel = SessionViewModel(
                storage = PairStorage(),
                endpointProbe = PinProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )
            viewModel.offerPairLink(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            assertIs<UiState.CertificateConfirmation>(viewModel.uiState)
            assertTrue(viewModel.linkPairing)

            viewModel.confirmCertificate()
            advanceUntilIdle()
            assertTrue(viewModel.loggedIn, "estado=${viewModel.uiState}")
            assertFalse(viewModel.linkPairing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.pairWithFingerprint(
        fingerprint: String,
        storage: PairStorage,
        requests: MutableList<String>,
        probe: EndpointProbe = PinProbe(),
    ): SessionViewModel {
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(testScheduler)
        config.addHandler { request ->
            requests += request.url.encodedPath
            val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            when (request.url.encodedPath) {
                "/api/whoami" -> respond("""{"role":"viewer","name":"phone"}""", HttpStatusCode.OK, json)
                else -> respond("""{}""", HttpStatusCode.OK, json)
            }
        }
        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = probe,
            apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? -> NetGripApi(MockEngine(config), baseUrl) },
        )
        viewModel.pair("netgrip://pair?u=https%3A%2F%2F192.168.1.1&t=ngt_demo&n=casa&f=$fingerprint")
        viewModel.acceptPairPrompt()
        advanceUntilIdle()
        return viewModel
    }

    private val routerFingerprint = "22d73034b4612847158855248ee30dd5cc3c0eed94d48c2485cbf7fa0547de5b"

    @Test
    fun laHuellaDelEnlaceEvitaLaPreguntaDelCertificado() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            val viewModel = pairWithFingerprint(routerFingerprint, storage, mutableListOf())
            assertTrue(viewModel.loggedIn, "estado=${viewModel.uiState}")
            assertEquals(routerFingerprint, storage.read("tls.fingerprint.192.168.1.1"))
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unaHuellaDistintaNoEmparejaNiMandaElToken() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = PairStorage()
            val requests = mutableListOf<String>()
            val viewModel = pairWithFingerprint("ab".repeat(32), storage, requests)
            assertIs<UiState.Error>(viewModel.uiState)
            assertFalse(viewModel.loggedIn)
            assertEquals(emptyList(), requests.toList())
            assertEquals(null, storage.read("tls.fingerprint.192.168.1.1"))
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Un enlace no puede cambiar en silencio la huella de un router ya guardado. */
    @Test
    fun laHuellaDelEnlaceNoSustituyeSolaALaGuardada() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val changed = object : EndpointProbe {
                override suspend fun probe(baseUrl: String): EndpointProbeResult =
                    EndpointProbeResult.CertificateChanged("192.168.1.1", "cd".repeat(32), routerFingerprint, baseUrl)
            }
            val requests = mutableListOf<String>()
            val viewModel = pairWithFingerprint(routerFingerprint, PairStorage(), requests, changed)
            assertIs<UiState.CertificateConfirmation>(viewModel.uiState)
            assertEquals(emptyList(), requests.toList())
        } finally {
            Dispatchers.resetMain()
        }
    }

    /**
     * Cancelar el certificado de un enlace externo no deja la app colgada en
     * Loading ni con el aviso de error abierto.
     */    @Test
    fun cancelarElCertificadoDeUnEnlaceExternoVuelveAlInicio() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = SessionViewModel(
                storage = PairStorage(),
                endpointProbe = PinProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(MockEngineConfig()), baseUrl)
                },
            )
            viewModel.offerPairLink(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            viewModel.cancelCertificateConfirmation()
            advanceUntilIdle()
            assertFalse(viewModel.linkPairing)
            assertFalse(viewModel.loggedIn)
            assertEquals(UiState.Idle, viewModel.uiState)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /**
     * Arranque en frio con el enlace: la app esta restaurando sesion (Loading)
     * cuando llega el enlace. Se ofrece igual y no se pierde, y el boton de
     * aceptar espera a que la restauracion acabe.
     */
    @Test
    fun unEnlaceQueLlegaMientrasRestauraSesionSeOfreceIgual() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request ->
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when (request.url.encodedPath) {
                    "/api/whoami" -> respond("""{"role":"owner","name":"phone"}""", HttpStatusCode.OK, json)
                    else -> respond("""{}""", HttpStatusCode.OK, json)
                }
            }
            val viewModel = SessionViewModel(
                storage = PairStorage(),
                endpointProbe = PairProbe(),
                apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
                    NetGripApi(MockEngine(config), baseUrl)
                },
            )
            viewModel.offerPairLink(linkViewer)
            assertNotNull(viewModel.pairPrompt, "un enlace valido no debe perderse")
            advanceUntilIdle()
            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            assertTrue(viewModel.loggedIn, "estado=${viewModel.uiState}")
            assertFalse(viewModel.linkPairing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // #137: "Nueva red" con enlace crea una red propia con el nombre del
    // enlace; sin el flag el router sigue entrando en la red actual.
    private val linkMontesol = "netgrip://pair?u=https%3A%2F%2F10.0.1.1&t=ngt_ms&n=montesol"

    private fun twoRouterViewModel(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        rejectMontesol: Boolean = false,
    ): SessionViewModel {
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scheduler)
        config.addHandler { request ->
            val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            val montesol = request.url.host == "10.0.1.1"
            when (request.url.encodedPath) {
                "/api/whoami" ->
                    if (montesol && rejectMontesol) respond("""{"error":"bad token"}""", HttpStatusCode.Unauthorized, json)
                    else respond("""{"role":"viewer","name":"phone"}""", HttpStatusCode.OK, json)
                "/api/board" -> respond(if (montesol) """{"hostname":"montesol"}""" else """{"hostname":"casa"}""", HttpStatusCode.OK, json)
                else -> respond("""{}""", HttpStatusCode.OK, json)
            }
        }
        return SessionViewModel(
            storage = PairStorage(),
            endpointProbe = PairProbe(),
            apiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? -> NetGripApi(MockEngine(config), baseUrl) },
        )
    }

    @Test
    fun unEnlaceDesdeNuevaRedCreaUnaRedConElNombreDelEnlace() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = twoRouterViewModel(testScheduler)
            viewModel.pair(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            val home = assertNotNull(viewModel.sites.networks.singleOrNull())
            val pairsBefore = viewModel.pairCount

            viewModel.pair(linkMontesol, intoNewNetwork = true)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            assertEquals(2, viewModel.sites.networks.size, "estado=${viewModel.uiState}")
            val created = viewModel.sites.networks.first { it.id != home.id }
            assertEquals("montesol", created.name)
            assertEquals(listOf("montesol"), created.devices.map { it.name })
            assertEquals(1, viewModel.sites.networks.first { it.id == home.id }.devices.size, "casa no recibe el router nuevo")
            assertEquals(created.id, viewModel.sites.currentNetworkId)
            assertEquals(pairsBefore + 1, viewModel.pairCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sinNuevaRedElEnlaceEntraEnLaRedActual() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = twoRouterViewModel(testScheduler)
            viewModel.pair(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            viewModel.pair(linkMontesol)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            val only = assertNotNull(viewModel.sites.networks.singleOrNull())
            assertEquals(2, only.devices.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unEnlaceRechazadoDesdeNuevaRedNoDejaUnaRedVacia() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = twoRouterViewModel(testScheduler, rejectMontesol = true)
            viewModel.pair(linkViewer)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()
            val pairsBefore = viewModel.pairCount

            viewModel.pair(linkMontesol, intoNewNetwork = true)
            viewModel.acceptPairPrompt()
            advanceUntilIdle()

            assertIs<UiState.Error>(viewModel.uiState)
            assertEquals(1, viewModel.sites.networks.size)
            assertEquals(pairsBefore, viewModel.pairCount)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
