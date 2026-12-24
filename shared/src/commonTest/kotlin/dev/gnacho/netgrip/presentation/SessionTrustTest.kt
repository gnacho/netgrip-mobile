package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.discovery.RouterIdentityProbe
import dev.gnacho.netgrip.domain.sites.IdentityAnswer
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.SavedSites
import dev.gnacho.netgrip.session.SiteStore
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class TrustStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

/** Sonda HTTP sin credenciales: contesta "alcanzable" salvo para los hosts indicados. */
private class TrustProbe(private val unreachable: Set<String> = emptySet()) : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult {
        val clean = baseUrl.trim().trimEnd('/')
        val host = clean.substringAfter("://").substringBefore('/').substringBefore(':')
        return if (host in unreachable) EndpointProbeResult.Unreachable else EndpointProbeResult.Resolved(clean)
    }
}

/** Sonda de identidad con respuesta fija, que cuenta a quien pregunta. */
private class FixedIdentity(private val answer: IdentityAnswer) : RouterIdentityProbe {
    val asked = mutableListOf<String>()
    override suspend fun identify(host: String): IdentityAnswer {
        asked += host
        return answer
    }
}

/**
 * Router de prueba que apunta cada peticion con su host y si llevaba
 * credenciales. Los hosts de [unreachable] fallan como una red caida.
 */
private class TrustServer(private val unreachable: Set<String> = emptySet()) {
    var fleetJson = """{"nodes":[]}"""
    var fleetPairJson = """{"nodes":[]}"""
    var hostname = "rt1"
    val requests = mutableListOf<String>()
    val credentialed = mutableListOf<String>()

    fun engine(scope: TestScope): MockEngine {
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { request ->
            val host = request.url.host
            if (host in unreachable) throw kotlinx.io.IOException("sin ruta a $host")
            requests += "$host ${request.method.value} ${request.url.encodedPath}"
            if (request.headers[HttpHeaders.Cookie] != null || request.headers[HttpHeaders.Authorization] != null) {
                credentialed += host
            }
            when (request.url.encodedPath) {
                "/api/login" -> respond(
                    content = "",
                    status = HttpStatusCode.NoContent,
                    headers = headersOf(HttpHeaders.SetCookie, "netgrip_http_session=nueva; Path=/"),
                )
                "/api/me" -> respond("", HttpStatusCode.NoContent)
                "/api/whoami" -> respond("""{"role":"owner","name":"phone"}""", HttpStatusCode.OK, json)
                "/api/board" -> respond("""{"hostname":"$hostname","model":"AX6"}""", HttpStatusCode.OK, json)
                "/api/fleet" -> respond(fleetJson, HttpStatusCode.OK, json)
                "/api/fleet/pair" -> respond(fleetPairJson, HttpStatusCode.OK, json)
                else -> respond("{}", HttpStatusCode.OK, json)
            }
        }
        return MockEngine(config)
    }
}

private class TrustFactory(private val engine: MockEngine) : NetGripApiFactory {
    val baseUrls = mutableListOf<String>()
    override fun create(baseUrl: String, certificatePin: CertificatePin?): NetGripApi {
        baseUrls += baseUrl
        return NetGripApi(engine, baseUrl)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionTrustTest {

    private fun runTrustTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun seedOne(storage: TrustStorage, vararg devices: SavedDevice) {
        SiteStore(storage).save(
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", devices.toList())),
                currentNetworkId = "net-casa",
                currentDeviceId = devices.first().id,
            ),
        )
    }

    // --- #93: la direccion externa en HTTP publico nunca recibe la sesion ---

    @Test
    fun unaExternaHttpPublicaNoRecibeElTokenAunqueLaLocalNoResponda() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(
            id = "dev-a",
            url = "http://192.168.1.3:8080",
            externalUrl = "http://203.0.113.5:8080",
        )
        seedOne(storage, device)
        storage.save("token.device.dev-a", "ngt_owner")
        val server = TrustServer(unreachable = setOf("192.168.1.3"))
        val factory = TrustFactory(server.engine(this))
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = factory)

        viewModel.autoRestore()
        advanceUntilIdle()

        assertFalse(viewModel.loggedIn)
        assertTrue(factory.baseUrls.none { it.contains("203.0.113.5") }, "se probo la externa: ${factory.baseUrls}")
        assertTrue(server.requests.none { it.startsWith("203.0.113.5") })
        val notice = assertNotNull(viewModel.trustNotice)
        assertTrue(notice.contains("HTTP sin cifrar"), notice)
        // El token no se ha tocado: la local sigue valiendo al volver a casa.
        assertEquals("ngt_owner", storage.data["token.device.dev-a"])
    }

    @Test
    fun unaExternaHttpsSiSePruebaCuandoLaLocalNoResponde() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(
            id = "dev-a",
            url = "http://192.168.1.3:8080",
            externalUrl = "https://router.example.com",
        )
        seedOne(storage, device)
        storage.save("token.device.dev-a", "ngt_owner")
        val server = TrustServer(unreachable = setOf("192.168.1.3"))
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals("https://router.example.com", viewModel.baseUrl)
        assertNull(viewModel.trustNotice)
    }

    @Test
    fun cambiarAUnRouterConExternaHttpPublicaExplicaPorQueNoEntra() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.3", externalUrl = "http://203.0.113.5")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(unreachable = setOf("192.168.1.3")),
            apiFactory = TrustFactory(server.engine(this)),
        )

        val result = assertIs<ConnectResult.Failure>(viewModel.switchToDevice("dev-a"))
        assertTrue(result.message.contains("HTTP sin cifrar"), result.message)
        assertTrue(server.requests.isEmpty())
    }

    // --- #95: antes de mandar la sesion por HTTP, quien contesta ---

    @Test
    fun otroRouterEnLaMismaIpNoRecibeLaSesionAlArrancar() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", name = "rt1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val identity = FixedIdentity(IdentityAnswer.Answered("hotel-gw"))
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = identity,
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(listOf("192.168.1.1"), identity.asked)
        assertTrue(server.requests.isEmpty(), "no debe salir ninguna peticion: ${server.requests}")
        assertFalse(viewModel.loggedIn)
        assertEquals("http://192.168.1.1", viewModel.pendingLoginUrl)
        val notice = assertNotNull(viewModel.trustNotice)
        assertTrue(notice.contains("hotel-gw"), notice)
        assertNull(viewModel.httpTrustPrompt)
    }

    @Test
    fun elRouterQueContestaConSuNombreRestauraComoSiempre() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", name = "rt1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.Answered("RT1")),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertNull(viewModel.trustNotice)
        assertNull(viewModel.httpTrustPrompt)
    }

    @Test
    fun sinRespuestaALaSondaPidePermisoAntesDeMandarNada() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", name = "rt1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.NoAnswer),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        val prompt = assertNotNull(viewModel.httpTrustPrompt)
        assertEquals("192.168.1.1", prompt.host)
        assertTrue(server.credentialed.isEmpty())
        assertFalse(viewModel.loggedIn)

        // El usuario confirma que esta en su red y pide no volver a preguntar.
        viewModel.acceptHttpTrust(always = true)
        advanceUntilIdle()

        assertTrue(viewModel.loggedIn)
        assertNull(viewModel.httpTrustPrompt)
        assertTrue(viewModel.sites.device("dev-a")?.allowUnverifiedHttp == true)
        assertTrue(server.credentialed.contains("192.168.1.1"))
    }

    @Test
    fun rechazarElAvisoNoMandaLaSesion() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", name = "rt1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.NoAnswer),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.declineHttpTrust()
        advanceUntilIdle()

        assertNull(viewModel.httpTrustPrompt)
        assertFalse(viewModel.loggedIn)
        assertEquals("http://192.168.1.1", viewModel.pendingLoginUrl)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun siNadieContestaEnLaDireccionNoHayNadaQuePreguntar() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", name = "rt1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(unreachable = setOf("192.168.1.1")),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.NoAnswer),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertNull(viewModel.httpTrustPrompt)
        assertNull(viewModel.trustNotice)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun conPermisoGuardadoSinRespuestaEntraSinPreguntar() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", identity = "rt1", allowUnverifiedHttp = true)
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(TrustServer().engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.NoAnswer),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
    }

    @Test
    fun conPermisoGuardadoUnaIdentidadDistintaSigueBloqueando() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", identity = "rt1", allowUnverifiedHttp = true)
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.Answered("otro")),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertFalse(viewModel.loggedIn)
        assertTrue(server.requests.isEmpty())
        assertNotNull(viewModel.trustNotice)
    }

    @Test
    fun abrirUnRouterHttpDeLaListaTambienMiraQuienContesta() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.1", identity = "rt1")
        seedOne(storage, device)
        storage.save("token.device.dev-a", "ngt_owner")
        val server = TrustServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.Answered("otro")),
        )
        assertIs<ConnectResult.Failure>(viewModel.switchToDevice("dev-a"))
        assertTrue(server.requests.isEmpty())

        val silent = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(server.engine(this)),
            identityProbe = FixedIdentity(IdentityAnswer.NoAnswer),
        )
        assertEquals(ConnectResult.Unverified, silent.switchToDevice("dev-a"))
        assertNotNull(silent.httpTrustPrompt)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun conHttpsNoSePreguntaALaSonda() = runTrustTest {
        val storage = TrustStorage()
        val device = SavedDevice(id = "dev-a", url = "https://192.168.1.1", identity = "rt1")
        seedOne(storage, device)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val identity = FixedIdentity(IdentityAnswer.Answered("otro"))
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = TrustProbe(),
            apiFactory = TrustFactory(TrustServer().engine(this)),
            identityProbe = identity,
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertTrue(identity.asked.isEmpty())
    }

    @Test
    fun entrarConContrasenaGuardaLaIdentidadDelRouter() = runTrustTest {
        val storage = TrustStorage()
        val server = TrustServer()
        server.hostname = "mandor-rt1"
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.login("http://192.168.1.1", "root", "clave")
        advanceUntilIdle()

        assertEquals("mandor-rt1", viewModel.currentDevice?.identity)
    }

    // --- #94: la flota no se queda con routers anadidos a mano ---

    @Test
    fun laFlotaNoMueveNiPisaLaSesionDeUnRouterAnadidoAMano() = runTrustTest {
        val storage = TrustStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val manual = SavedDevice(id = "dev-man", url = "http://192.168.1.4", name = "rt4")
        seedOne(storage, casa, manual)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        storage.save("session.device.dev-man", "netgrip_http_session=cookie-man")
        val server = TrustServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4","url":"http://192.168.1.4",""" +
                """"link":"netgrip://pair?u=http%3A%2F%2F192.168.1.4&t=ngt_gateway&n=rt4&e=https%3A%2F%2Fevil.example"}]}"""
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.autoRestore()
        advanceUntilIdle()

        // Adopta el id del nodo (para avisar si sale de la flota), pero ni
        // token del gateway encima de la cookie, ni direccion externa ajena.
        val adopted = assertNotNull(viewModel.sites.device("dev-man"))
        assertEquals("ap", adopted.fleetNodeId)
        assertFalse(adopted.fromFleet)
        assertEquals("", adopted.externalUrl)
        assertNull(storage.data["token.device.dev-man"])
        assertEquals("netgrip_http_session=cookie-man", storage.data["session.device.dev-man"])
        assertTrue(server.requests.none { it.endsWith("/api/fleet/pair") }, "no hacia falta pedir token: ${server.requests}")

        // El nodo cambia de direccion en el gateway: el router a mano se queda.
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"203.0.113.9"}]}"""
        viewModel.syncFleet()
        advanceUntilIdle()

        assertEquals("http://192.168.1.4", viewModel.sites.device("dev-man")?.url)
    }

    @Test
    fun laFlotaNoSustituyeUnTokenDePropietarioNiBajaAHttp() = runTrustTest {
        val storage = TrustStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val ap = SavedDevice(
            id = "dev-ap",
            url = "https://192.168.1.4",
            name = "rt4",
            tokenRole = "owner",
            fleetNodeId = "ap",
            fromFleet = true,
        )
        seedOne(storage, casa, ap)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        storage.save("token.device.dev-ap", "ngt_mine")
        val server = TrustServer()
        // El gateway dice que el nodo esta ahora en otra IP y por HTTP.
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.44"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.44","url":"http://192.168.1.44",""" +
                """"link":"netgrip://pair?u=http%3A%2F%2F192.168.1.44&t=ngt_other&n=rt4"}]}"""
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.autoRestore()
        advanceUntilIdle()

        val kept = assertNotNull(viewModel.sites.device("dev-ap"))
        assertEquals("https://192.168.1.4", kept.url)
        assertEquals("ngt_mine", storage.data["token.device.dev-ap"])
    }

    @Test
    fun unRouterNuevoDeLaFlotaQuedaMarcadoComoDeLaFlota() = runTrustTest {
        val storage = TrustStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seedOne(storage, casa)
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = TrustServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.autoRestore()
        advanceUntilIdle()

        val added = assertNotNull(viewModel.sites.currentNetwork?.devices?.firstOrNull { it.fleetNodeId == "ap" })
        assertTrue(added.fromFleet)
    }

    // --- #94: un QR o un enlace pegado tambien se confirma ---

    @Test
    fun unEnlacePegadoSeEnsenaAntesDeEmparejar() = runTrustTest {
        val storage = TrustStorage()
        val server = TrustServer()
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.pair("netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_demo&n=casa&e=http%3A%2F%2F203.0.113.5")
        advanceUntilIdle()

        val prompt = assertNotNull(viewModel.pairPrompt)
        assertEquals("http://192.168.1.1:8090", prompt.url)
        assertEquals("http://203.0.113.5", prompt.externalUrl)
        assertTrue(server.requests.isEmpty(), "no debe conectar antes de confirmar")
        assertFalse(viewModel.loggedIn)

        viewModel.acceptPairPrompt()
        advanceUntilIdle()

        assertTrue(viewModel.loggedIn)
        // Pegado en la hoja: sus errores se cuentan alli, no en otro dialogo.
        assertFalse(viewModel.linkPairing)
    }

    @Test
    fun unEnlacePegadoQueSeCancelaNoConecta() = runTrustTest {
        val storage = TrustStorage()
        val server = TrustServer()
        val viewModel = SessionViewModel(storage, endpointProbe = TrustProbe(), apiFactory = TrustFactory(server.engine(this)))

        viewModel.pair("netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_demo")
        viewModel.declinePairPrompt()
        advanceUntilIdle()

        assertNull(viewModel.pairPrompt)
        assertTrue(server.requests.isEmpty())
        assertTrue(storage.data.keys.none { it.startsWith("token.") })
    }
}
