package dev.gnacho.netgrip.presentation

import kotlinx.io.IOException
import io.ktor.client.request.HttpRequestData
import dev.gnacho.netgrip.core.network.CertificateChangedException
import dev.gnacho.netgrip.core.network.CertificateFingerprintStore
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.SavedSites
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.session.SiteStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import dev.gnacho.netgrip.domain.fleet.FleetPairRules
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
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MapStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

/** Resuelve siempre a la URL pedida, como un router accesible. */
private class PassThroughProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult {
        val clean = baseUrl.trim().trimEnd('/')
        val url = if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "http://$clean"
        return EndpointProbeResult.Resolved(url)
    }
}

/** Pide confirmacion de huella hasta que se guarda. */
private class StoredPinProbe(
    private val storage: SecureStorage,
    private val host: String,
    private val fingerprint: String,
) : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        if (CertificateFingerprintStore(storage).read(host) == null) {
            EndpointProbeResult.CertificateConfirmationRequired(baseUrl, host, fingerprint)
        } else {
            EndpointProbeResult.Resolved(baseUrl)
        }
}

/** Como un router que ha renovado su certificado: la huella guardada ya no vale. */
private class RenewedCertificateProbe(
    private val storage: SecureStorage,
    private val host: String,
    private val fingerprint: String,
) : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult {
        val pin = CertificateFingerprintStore(storage).read(host)
        return when {
            pin == null -> EndpointProbeResult.CertificateConfirmationRequired(baseUrl, host, fingerprint)
            pin.sha256 == fingerprint -> EndpointProbeResult.Resolved(baseUrl, pin)
            else -> EndpointProbeResult.CertificateChanged(host, pin.sha256, fingerprint, baseUrl)
        }
    }
}

private class Factory(private val engine: MockEngine) : NetGripApiFactory {
    val baseUrls = mutableListOf<String>()
    val pins = mutableListOf<CertificatePin?>()
    override fun create(baseUrl: String, certificatePin: CertificatePin?): NetGripApi {
        baseUrls += baseUrl
        pins += certificatePin
        return NetGripApi(engine, baseUrl)
    }
}

private class RouterServer(var hostname: String = "casa") {
    var fleetJson = """{"nodes":[]}"""
    var fleetPairJson = """{"nodes":[]}"""
    var fleetPairStatus: HttpStatusCode = HttpStatusCode.OK
    var externalJson = "{}"
    val calls = mutableListOf<String>()

    fun engine(scope: TestScope): MockEngine {
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { request ->
            val path = request.url.encodedPath
            calls += "${request.method.value} $path"
            when (path) {
                "/api/login" -> respond(
                    content = "",
                    status = HttpStatusCode.NoContent,
                    headers = headersOf(HttpHeaders.SetCookie, "__Secure-netgrip_session=session; Path=/"),
                )
                "/api/me" -> respond("", HttpStatusCode.NoContent)
                "/api/board" -> respond("""{"hostname":"$hostname","model":"AX6"}""", HttpStatusCode.OK, json)
                "/api/mode" -> respond(
                    """{"mode":"router","role":"router","has_wifi":true,"port_count":5}""",
                    HttpStatusCode.OK,
                    json,
                )
                "/api/fleet" -> respond(fleetJson, HttpStatusCode.OK, json)
                "/api/fleet/pair" -> respond(fleetPairJson, fleetPairStatus, json)
                "/api/external-access" -> respond(externalJson, HttpStatusCode.OK, json)
                else -> respond("{}", HttpStatusCode.OK, json)
            }
        }
        return MockEngine(config)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionSitesTest {

    private fun runSitesTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun seed(storage: SecureStorage, sites: SavedSites) {
        SiteStore(storage).save(sites)
    }

    @Test
    fun elLoginCreaLaRedYElDispositivoConSuNombre() = runSitesTest {
        val storage = MapStorage()
        val server = RouterServer(hostname = "rt3")
        val engine = server.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(engine),
        )

        viewModel.login("http://192.168.1.3:8080", "root", "clave")
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        val network = assertNotNull(viewModel.sites.currentNetwork)
        assertEquals(SiteRules.DEFAULT_NETWORK_NAME, network.name)
        val device = assertNotNull(viewModel.currentDevice)
        assertEquals("rt3", device.name)
        assertEquals("http://192.168.1.3:8080", device.url)
        assertNotNull(storage.data["session.device.${device.id}"])
    }

    @Test
    fun alArrancarVuelveAlDispositivoGuardado() = runSitesTest {
        val storage = MapStorage()
        val device = SavedDevice(id = SiteRules.deviceId("http://192.168.1.3:8080"), url = "http://192.168.1.3:8080")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(device))),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.${device.id}", "__Secure-netgrip_session=session")

        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals("http://192.168.1.3:8080", viewModel.baseUrl)
    }

    @Test
    fun cadaDispositivoTieneSuPropiaCookie() = runSitesTest {
        val storage = MapStorage()
        val a = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080")
        val b = SavedDevice(id = "dev-b", url = "http://192.168.1.4:8080")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(a, b))),
                currentNetworkId = "net-casa",
                currentDeviceId = a.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        storage.save("session.device.dev-b", "netgrip_http_session=cookie-b")
        val engine = RouterServer().engine(this)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = Factory(engine))

        viewModel.autoRestore()
        advanceUntilIdle()
        assertEquals("http://192.168.1.3:8080", viewModel.baseUrl)
        assertEquals("netgrip_http_session=cookie-a", viewModel.api?.sessionCookie)

        val changed = viewModel.trySwitchDevice("dev-b")
        advanceUntilIdle()

        assertTrue(changed)
        assertEquals("http://192.168.1.4:8080", viewModel.baseUrl)
        assertEquals("netgrip_http_session=cookie-b", viewModel.api?.sessionCookie)
        assertEquals("dev-b", viewModel.sites.currentDeviceId)
    }

    @Test
    fun conectarUnRouterNuevoLoAnadeALaRedActual() = runSitesTest {
        val storage = MapStorage()
        val a = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(a))),
                currentNetworkId = "net-casa",
                currentDeviceId = a.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val engine = RouterServer(hostname = "rt4").engine(this)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = Factory(engine))
        viewModel.autoRestore()
        advanceUntilIdle()

        val result = viewModel.connectDevice("192.168.1.4:8080", "root", "clave")
        advanceUntilIdle()

        assertIs<ConnectResult.Ok>(result)
        val network = assertNotNull(viewModel.sites.currentNetwork)
        assertEquals("Casa", network.name)
        assertEquals(2, network.devices.size)
        assertEquals("rt4", viewModel.currentDevice?.name)
        assertEquals("http://192.168.1.4:8080", viewModel.baseUrl)
    }

    @Test
    fun elCertificadoNuevoSePideAntesDeEnviarCredenciales() = runSitesTest {
        val storage = MapStorage()
        val server = RouterServer()
        val engine = server.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = StoredPinProbe(storage, "router.local", "42".repeat(32)),
            apiFactory = Factory(engine),
        )

        val first = viewModel.connectDevice("https://router.local:8080", "root", "clave")
        assertIs<ConnectResult.Certificate>(first)
        assertTrue(server.calls.none { it.contains("/api/login") })

        val second = viewModel.connectDevice(
            "https://router.local:8080",
            "root",
            "clave",
            trustHost = first.host,
            trustFingerprint = first.fingerprint,
        )
        advanceUntilIdle()

        assertIs<ConnectResult.Ok>(second)
        assertEquals("42".repeat(32), CertificateFingerprintStore(storage).read("router.local")?.sha256)
        assertTrue(server.calls.any { it == "POST /api/login" })
    }

    @Test
    fun lasRedesSeCreanRenombranYBorran() = runSitesTest {
        val storage = MapStorage()
        val device = SavedDevice(id = "dev-a", url = "http://a")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(device))),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()

        viewModel.addNetwork("Oficina")
        advanceUntilIdle()
        assertEquals(2, viewModel.sites.networks.size)
        assertEquals("Oficina", viewModel.sites.currentNetwork?.name)

        val officeId = viewModel.sites.currentNetworkId!!
        viewModel.renameNetwork(officeId, "Oficina centro")
        assertEquals("Oficina centro", viewModel.sites.network(officeId)?.name)

        viewModel.forgetNetwork(officeId)
        advanceUntilIdle()
        assertEquals(1, viewModel.sites.networks.size)
        assertEquals("Casa", viewModel.sites.currentNetwork?.name)
    }

    @Test
    fun unaRedSinDispositivosPideLogin() = runSitesTest {
        val storage = MapStorage()
        val device = SavedDevice(id = "dev-a", url = "http://a")
        seed(
            storage,
            SavedSites(
                networks = listOf(
                    SavedNetwork("net-casa", "Casa", listOf(device)),
                    SavedNetwork("net-ofi", "Oficina"),
                ),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()
        assertEquals(UiState.Ready, viewModel.uiState)

        viewModel.selectNetwork("net-ofi")
        advanceUntilIdle()

        assertNull(viewModel.api)
        assertNull(viewModel.pendingLoginUrl)
        assertEquals(UiState.Idle, viewModel.uiState)
    }

    @Test
    fun importarElFleetAnadeLosRoutersYNoDuplicaLosRepetidos() = runSitesTest {
        val storage = MapStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(device))),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"AP salón","address":"192.168.1.4:8080"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()

        viewModel.importFleet()
        advanceUntilIdle()

        val devices = viewModel.sites.currentNetwork?.devices.orEmpty()
        assertEquals(2, devices.size)
        assertTrue(devices.any { it.name == "AP salón" && it.url == "http://192.168.1.4:8080" })

        viewModel.importFleet()
        advanceUntilIdle()
        assertEquals(2, viewModel.sites.currentNetwork?.devices?.size)
        assertTrue(viewModel.siteMessage?.contains("No hay routers nuevos") == true)
    }

    @Test
    fun quitarUnDispositivoQueNoEsElActualNoCambiaLaSesion() = runSitesTest {
        val storage = MapStorage()
        val a = SavedDevice(id = "dev-a", url = "http://a")
        val b = SavedDevice(id = "dev-b", url = "http://b")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(a, b))),
                currentNetworkId = "net-casa",
                currentDeviceId = a.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()

        viewModel.removeDevice("dev-b")
        advanceUntilIdle()

        assertEquals(listOf("dev-a"), viewModel.sites.currentNetwork?.devices?.map { it.id })
        assertEquals("http://a", viewModel.baseUrl)
        assertEquals(UiState.Ready, viewModel.uiState)
    }

    @Test
    fun elCierreDeSesionBorraLaCookieDelDispositivo() = runSitesTest {
        val storage = MapStorage()
        val a = SavedDevice(id = "dev-a", url = "http://a")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(a))),
                currentNetworkId = "net-casa",
                currentDeviceId = a.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.autoRestore()
        advanceUntilIdle()

        viewModel.logout()
        advanceUntilIdle()

        assertNull(viewModel.api)
        assertNull(storage.data["session.device.dev-a"])
        assertEquals("http://a", viewModel.pendingLoginUrl)
        assertFalse(viewModel.loggedIn)
        assertEquals(1, viewModel.sites.networks.single().devices.size)
    }

    @Test
    fun elJsonGuardadoSobreviveAlCambioDeRed() = runSitesTest {
        val storage = MapStorage()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )
        viewModel.addNetwork("Casa")
        advanceUntilIdle()
        val stored = Json.decodeFromString(SavedSites.serializer(), storage.data.getValue("sites.v1"))
        assertEquals("Casa", stored.networks.single().name)
        assertEquals(stored.networks.single().id, stored.currentNetworkId)
    }

    @Test
    fun conectarDesdeElLoginCambiaTambienLaRedActual() = runSitesTest {
        val storage = MapStorage()
        val device = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080")
        seed(
            storage,
            SavedSites(
                networks = listOf(
                    SavedNetwork("net-casa", "Casa", listOf(device)),
                    SavedNetwork("net-ofi", "Oficina"),
                ),
                currentNetworkId = "net-ofi",
                currentDeviceId = null,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )

        val changed = viewModel.trySwitchDevice("dev-a")
        advanceUntilIdle()

        assertTrue(changed)
        assertEquals("net-casa", viewModel.sites.currentNetworkId)
        assertEquals("dev-a", viewModel.sites.currentDeviceId)
        assertEquals("Casa", viewModel.currentNetwork?.name)
    }

    @Test
    fun anadirDesdeUnaRedLaGuardaEnEsaRedYNoEnLaActual() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "casa")
        seed(
            storage,
            SavedSites(
                networks = listOf(
                    SavedNetwork("net-casa", "Casa", listOf(casa)),
                    SavedNetwork("net-ofi", "Oficina"),
                ),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val engine = RouterServer(hostname = "ofi").engine(this)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = Factory(engine))
        viewModel.autoRestore()
        advanceUntilIdle()

        val result = viewModel.connectDevice(
            url = "http://192.168.1.9:8080",
            username = "root",
            password = "clave",
            networkId = "net-ofi",
        )
        advanceUntilIdle()

        assertIs<ConnectResult.Ok>(result)
        assertEquals("net-ofi", viewModel.sites.currentNetworkId)
        // El conectado va a la red pedida; la flota de su panel también.
        val oficina = viewModel.sites.network("net-ofi")?.devices.orEmpty()
        assertTrue(oficina.any { it.url == "http://192.168.1.9:8080" }, "falta el router conectado: $oficina")
        assertEquals(1, viewModel.sites.network("net-casa")?.devices?.size)
    }

    @Test
    fun elRouterAdoptadoEntraEnSuRedSinSacarLaSesionActual() = runSitesTest {
        val storage = MapStorage()
        val casaUrl = "http://192.168.1.3:8080"
        val casa = SavedDevice(id = SiteRules.deviceId(casaUrl), url = casaUrl)
        seed(
            storage,
            SavedSites(
                networks = listOf(
                    SavedNetwork("net-casa", "Casa", listOf(casa)),
                    SavedNetwork("net-ofi", "Oficina"),
                ),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )

        viewModel.addAdoptedDevice("192.168.1.77:8080", "Salón", "net-ofi")
        advanceUntilIdle()

        val ofi = assertNotNull(viewModel.sites.network("net-ofi"))
        assertEquals(listOf("Salón"), ofi.devices.map { it.name })
        assertEquals("http://192.168.1.77:8080", ofi.devices.single().url)
        // Adoptar no mueve al usuario de red ni de dispositivo.
        assertEquals("net-casa", viewModel.sites.currentNetworkId)
        assertEquals(casa.id, viewModel.sites.currentDeviceId)
        // Y queda guardado para el próximo arranque.
        assertTrue(storage.data.values.any { it.contains("Salón") })
    }

    @Test
    fun adoptarUnRouterQueYaEstaEnLasRedesNoLoDuplica() = runSitesTest {
        val storage = MapStorage()
        val casaUrl = "http://192.168.1.3:8080"
        val casa = SavedDevice(id = SiteRules.deviceId(casaUrl), url = casaUrl)
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        val viewModel = SessionViewModel(
            storage = storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(RouterServer().engine(this)),
        )

        viewModel.addAdoptedDevice("http://192.168.1.3:8080", "Casa otra vez", null)
        advanceUntilIdle()

        assertEquals(1, viewModel.sites.currentNetwork?.devices?.size)
        assertEquals("Ese router ya está en tus redes", viewModel.siteMessage)
    }

    @Test
    fun unNodoDeLaFlotaEntraConSuTokenSinContrasena() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"AP salón","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"AP salón","address":"192.168.1.4","url":"https://192.168.1.4",""" +
                """"external_url":"","link":"netgrip://pair?u=https%3A%2F%2F192.168.1.4&t=ngt_ap&n=ap"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        val ap = assertNotNull(viewModel.sites.currentNetwork?.devices?.firstOrNull { it.url == "https://192.168.1.4" })
        assertEquals("AP salón", ap.name)
        // Lee con el viewer de la flota y, sin proteccion, el owner llega
        // en el mismo paso y se guarda aparte (#121).
        assertEquals("viewer", ap.tokenRole)
        assertEquals("ngt_ap", storage.data["token.device.${ap.id}"])
        assertEquals("ngt_ap", storage.data["owner.device.${ap.id}"])
        assertEquals(2, server.calls.count { it == "POST /api/fleet/pair" })
    }

    private suspend fun importFleetNodeWithFingerprint(storage: MapStorage, scope: TestScope, fp: String): SessionViewModel {
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"AP salón","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"AP salón","address":"192.168.1.4","url":"https://192.168.1.4",""" +
                """"external_url":"","link":"netgrip://pair?u=https%3A%2F%2F192.168.1.4&t=ngt_ap&n=ap&f=$fp"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(scope)),
        )
        viewModel.autoRestore()
        scope.advanceUntilIdle()
        return viewModel
    }

    private val tunnelJson =
        """{"url":"https://rt1.example.org:8443","host":"rt1.example.org","source":"tunnel","https":true,""" +
            """"candidates":[{"host":"rt1.example.org","url":"https://rt1.example.org:8443","source":"tunnel"},""" +
            """{"host":"casa.example.org","url":"https://casa.example.org","source":"ddns"}]}"""

    private suspend fun restoreHttpsRouter(storage: MapStorage, scope: TestScope, external: String): SessionViewModel {
        val casa = SavedDevice(id = "dev-a", url = "https://192.168.1.3", name = "rt1", externalUrl = external)
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "__Secure-netgrip_session=cookie-a")
        val server = RouterServer()
        server.externalJson = tunnelJson
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(scope)),
        )
        viewModel.autoRestore()
        scope.advanceUntilIdle()
        return viewModel
    }

    @Test
    fun elTunelHeredaLaHuellaDeLaLanYSustituyeLaDdnsQueOfreciaElRouter() = runSitesTest {
        val storage = MapStorage()
        val lan = "ab".repeat(32)
        storage.save("tls.fingerprint.192.168.1.3", lan)

        val viewModel = restoreHttpsRouter(storage, this, external = "https://casa.example.org")

        // Desde fuera no pedira aceptar el certificado: es el mismo (#142).
        assertEquals(lan, storage.data["tls.fingerprint.rt1.example.org"])
        assertEquals("https://rt1.example.org:8443", viewModel.sites.currentNetwork?.devices?.single()?.externalUrl)
    }

    @Test
    fun unaDireccionEscritaAManoYUnaHuellaYaGuardadaNoSeTocan() = runSitesTest {
        val storage = MapStorage()
        storage.save("tls.fingerprint.192.168.1.3", "ab".repeat(32))
        val other = "cd".repeat(32)
        storage.save("tls.fingerprint.rt1.example.org", other)

        val viewModel = restoreHttpsRouter(storage, this, external = "https://mi-vpn.example.net")

        assertEquals("https://mi-vpn.example.net", viewModel.sites.currentNetwork?.devices?.single()?.externalUrl)
        assertEquals(other, storage.data["tls.fingerprint.rt1.example.org"])
    }

    private suspend fun TestScope.relayFixture(storage: MapStorage, doorAccepts: Boolean): Pair<Factory, MutableList<HttpRequestData>> {
        val manager = SavedDevice(id = "dev-rt1", url = "https://192.168.1.1", name = "rt1", externalUrl = "https://rt1.example.org:8443")
        val ap = SavedDevice(id = "dev-ap", url = "https://192.168.1.4", name = "ap", fleetNodeId = "ap")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(manager, ap), fleetManagerId = manager.id)),
                currentNetworkId = "net-casa",
                currentDeviceId = ap.id,
            ),
        )
        storage.save("token.device.dev-rt1", "ngt_manager")
        storage.save("token.device.dev-ap", "ngt_ap")
        storage.save("tls.fingerprint.rt1.example.org", "ab".repeat(32))
        storage.save("tls.fingerprint.192.168.1.4", "cd".repeat(32))
        val relayed = mutableListOf<HttpRequestData>()
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(testScheduler)
        config.addHandler { request ->
            // Fuera de casa: la LAN no contesta, solo el tunel del maestro.
            if (request.url.host != "rt1.example.org") throw IOException("no route to host")
            relayed += request
            if (!doorAccepts) return@addHandler respond("""{"error":"a paired device is required"}""", HttpStatusCode.Unauthorized)
            val mark = headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-NetGrip-Relay" to listOf("1"))
            when (request.url.encodedPath.removePrefix("/api/fleet/relay/ap")) {
                "/api/whoami" -> respond("""{"role":"owner"}""", HttpStatusCode.OK, mark)
                "/api/board" -> respond("""{"hostname":"ap","model":"AX6"}""", HttpStatusCode.OK, mark)
                else -> respond("{}", HttpStatusCode.OK, mark)
            }
        }
        return Factory(MockEngine(config)) to relayed
    }

    @Test
    fun unPuntoDeAccesoSinLanEntraPorElPuenteDelMaestro() = runSitesTest {
        val storage = MapStorage()
        val (factory, relayed) = relayFixture(storage, doorAccepts = true)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = factory)

        viewModel.autoRestore()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals("https://rt1.example.org:8443/api/fleet/relay/ap", viewModel.baseUrl)
        assertTrue(relayed.isNotEmpty())
        for (request in relayed) {
            assertEquals("Bearer ngt_manager", request.headers[HttpHeaders.Authorization])
            assertEquals("ngt_ap", request.headers["X-NetGrip-Node-Token"])
            assertEquals("cd".repeat(32), request.headers["X-NetGrip-Node-Pin"])
        }
        // El TLS del puente es el del maestro.
        assertEquals("ab".repeat(32), factory.pins.last()?.sha256)
        assertEquals("ngt_ap", storage.data["token.device.dev-ap"])
    }

    @Test
    fun siElMaestroRechazaSuTokenElDelPuntoDeAccesoNoSeBorra() = runSitesTest {
        val storage = MapStorage()
        val (factory, relayed) = relayFixture(storage, doorAccepts = false)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = factory)

        viewModel.autoRestore()
        advanceUntilIdle()

        assertTrue(relayed.isNotEmpty())
        assertTrue(viewModel.uiState != UiState.Ready)
        assertEquals("ngt_ap", storage.data["token.device.dev-ap"])
    }

    @Test
    fun laHuellaDelEnlaceDeUnNodoSeFijaAlImportarLaFlota() = runSitesTest {
        val storage = MapStorage()
        val fp = "ab".repeat(32)

        val viewModel = importFleetNodeWithFingerprint(storage, this, fp)

        assertNotNull(viewModel.sites.currentNetwork?.devices?.firstOrNull { it.url == "https://192.168.1.4" })
        // El router no pedira aceptar su certificado a mano al abrirlo (#140).
        assertEquals(fp, storage.data["tls.fingerprint.192.168.1.4"])
    }

    @Test
    fun laHuellaDelEnlaceNoSustituyeUnaYaGuardada() = runSitesTest {
        val storage = MapStorage()
        val saved = "cd".repeat(32)
        storage.save("tls.fingerprint.192.168.1.4", saved)

        importFleetNodeWithFingerprint(storage, this, "ab".repeat(32))

        // Ese cambio lo acepta siempre el usuario, como en #139.
        assertEquals(saved, storage.data["tls.fingerprint.192.168.1.4"])
    }

    @Test
    fun elErrorDeUnNodoSeCuentaYNoSePideOtraVezEnElSiguienteTic() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4",""" +
                """"error":"no fleet password stored for rt4"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        val ap = assertNotNull(
            viewModel.sites.currentNetwork?.devices?.firstOrNull { SiteRules.hostOf(it.url) == "192.168.1.4" },
        )
        assertEquals(FleetPairRules.Failure.NO_PASSWORD, viewModel.pairIssues[ap.id]?.kind)
        assertNull(storage.data["token.device.${ap.id}"])
        val afterFirst = server.calls.count { it == "POST /api/fleet/pair" }
        assertEquals(1, afterFirst)

        // El tic de cada minuto no vuelve a pedirlo: una contrasena que el
        // gateway no guarda sigue sin estar un minuto despues, y cada intento
        // le cuesta al gateway un login de 10 s contra ese router.
        viewModel.syncFleet()
        advanceUntilIdle()

        assertEquals(1, server.calls.count { it == "POST /api/fleet/pair" })
        assertEquals(FleetPairRules.Failure.NO_PASSWORD, viewModel.pairIssues[ap.id]?.kind)
    }

    @Test
    fun unPanelSinEmparejamientoDeFlotaNoSeReintentaEnBucle() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        server.fleetPairStatus = HttpStatusCode.NotFound
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.syncFleet()
        advanceUntilIdle()

        val ap = assertNotNull(
            viewModel.sites.currentNetwork?.devices?.firstOrNull { SiteRules.hostOf(it.url) == "192.168.1.4" },
        )
        assertEquals(FleetPairRules.Failure.UNSUPPORTED, viewModel.pairIssues[ap.id]?.kind)
        // El viewer y, como antes, el owner: una vez, no en cada tic.
        assertEquals(2, server.calls.count { it == "POST /api/fleet/pair" })
    }

    @Test
    fun unNodoQueCambiaDeIpMueveSuRouterEnVezDeDuplicarlo() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val ap = SavedDevice(
            id = "dev-ap",
            url = "http://192.168.1.4:8080",
            name = "rt4",
            fleetNodeId = "ap",
            fromFleet = true,
        )
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa, ap))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        storage.save("session.device.dev-ap", "netgrip_http_session=cookie-ap")
        val server = RouterServer()
        // El mismo nodo, ahora en otra direccion: el DHCP le dio otra IP.
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.44"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.syncFleet()
        advanceUntilIdle()

        val devices = assertNotNull(viewModel.sites.currentNetwork?.devices)
        assertEquals(2, devices.size)
        val moved = assertNotNull(devices.firstOrNull { it.id == "dev-ap" })
        assertEquals("192.168.1.44", SiteRules.hostOf(moved.url))
        assertTrue(devices.none { SiteRules.hostOf(it.url) == "192.168.1.4" })
        // La sesion del router se queda donde estaba: la llave es el id, no la
        // direccion desde la que se usa.
        assertEquals("netgrip_http_session=cookie-ap", storage.read("session.device.dev-ap"))
    }

    @Test
    fun unRouterRetiradoDeLaFlotaSeAvisaPeroSeQueda() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val ap = SavedDevice(
            id = "dev-ap",
            url = "http://192.168.1.4:8080",
            name = "rt4",
            fleetNodeId = "ap",
        )
        val aMano = SavedDevice(id = "dev-man", url = "http://10.0.0.5:8080", name = "suelto")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa, ap, aMano))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        // La flota sigue viva, pero ya no incluye al que estaba guardado.
        server.fleetJson = """{"nodes":[{"id":"otro","name":"rt9","address":"192.168.1.9"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.syncFleet()
        advanceUntilIdle()

        val devices = assertNotNull(viewModel.sites.currentNetwork?.devices)
        assertTrue(devices.any { it.id == "dev-ap" })
        assertEquals(FleetPairRules.Failure.NOT_IN_FLEET, viewModel.pairIssues["dev-ap"]?.kind)
        // El que se anadio a mano nunca entra en esta cuenta.
        assertEquals(null, viewModel.pairIssues["dev-man"])
    }

    @Test
    fun unRouterGuardadoAntesDeLaIdentidadLaAdoptaAlVerloEnLaFlota() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val viejo = SavedDevice(id = "dev-ap", url = "http://192.168.1.4:8080", name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa, viejo))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.syncFleet()
        advanceUntilIdle()

        val devices = assertNotNull(viewModel.sites.currentNetwork?.devices)
        assertEquals(2, devices.size)
        assertEquals("ap", devices.firstOrNull { it.id == "dev-ap" }?.fleetNodeId)
    }

    @Test
    fun importarAManoReintentaLoQueFalloSinEsperarAlPlazo() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4",""" +
                """"error":"no fleet password stored for rt4"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()
        assertEquals(1, server.calls.count { it == "POST /api/fleet/pair" })

        // El usuario arregla la contrasena en el gateway y pulsa importar: eso
        // es una orden suya, no un tic, y tiene que reintentar ya.
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4","url":"http://192.168.1.4",""" +
                """"link":"netgrip://pair?u=http%3A%2F%2F192.168.1.4&t=ngt_ap&n=rt4"}]}"""
        viewModel.importFleet()
        advanceUntilIdle()

        val ap = assertNotNull(
            viewModel.sites.currentNetwork?.devices?.firstOrNull { SiteRules.hostOf(it.url) == "192.168.1.4" },
        )
        // Viewer al importar y owner justo despues (sin proteccion).
        assertEquals(3, server.calls.count { it == "POST /api/fleet/pair" })
        assertEquals("ngt_ap", storage.data["token.device.${ap.id}"])
        assertNull(viewModel.pairIssues[ap.id])
    }

    @Test
    fun unTokenViewerViejoSeRenuevaSoloParaPoderEditar() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val ap = SavedDevice(id = "dev-ap", url = "http://192.168.1.4", name = "rt4", tokenRole = "viewer")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa, ap))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        storage.save("token.device.dev-ap", "ngt_viejo_viewer")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"rt4","address":"192.168.1.4","url":"http://192.168.1.4",""" +
                """"link":"netgrip://pair?u=http%3A%2F%2F192.168.1.4&t=ngt_owner&n=rt4"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        // El viewer sigue leyendo y el owner se guarda aparte (#121).
        val updated = assertNotNull(viewModel.sites.device("dev-ap"))
        assertEquals("viewer", updated.tokenRole)
        assertEquals("ngt_viejo_viewer", storage.data["token.device.dev-ap"])
        assertEquals("ngt_owner", storage.data["owner.device.dev-ap"])
        assertTrue(server.calls.contains("POST /api/fleet/pair"))
    }

    @Test
    fun elNodoNoSeDuplicaSiYaEstablaDireccionEnHttp() = runSitesTest {
        val storage = MapStorage()
        val casa = SavedDevice(id = "dev-a", url = "http://192.168.1.3:8080", name = "rt3")
        val ap = SavedDevice(id = "dev-ap-http", url = "http://192.168.1.4", name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(casa, ap))),
                currentNetworkId = "net-casa",
                currentDeviceId = casa.id,
            ),
        )
        storage.save("session.device.dev-a", "netgrip_http_session=cookie-a")
        val server = RouterServer()
        server.fleetJson = """{"nodes":[{"id":"ap","name":"Otro nombre","address":"192.168.1.4"}]}"""
        server.fleetPairJson =
            """{"nodes":[{"id":"ap","name":"otro","address":"192.168.1.4","url":"https://192.168.1.4",""" +
                """"link":"netgrip://pair?u=https%3A%2F%2F192.168.1.4&t=ngt_ap&n=otro"}]}"""
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = PassThroughProbe(),
            apiFactory = Factory(server.engine(this)),
        )

        viewModel.autoRestore()
        advanceUntilIdle()

        val devices = viewModel.sites.currentNetwork?.devices.orEmpty()
        assertEquals(2, devices.size)
        assertEquals("rt4", devices.first { it.url.startsWith("http://192.168.1.4") }.name)
        assertEquals("ngt_ap", storage.data["token.device.dev-ap-http"])
    }

    @Test
    fun abrirUnRouterConTokenPideLaHuellaYEntraConElla() = runSitesTest {
        val storage = MapStorage()
        val url = "https://192.168.1.4:8080"
        val ap = SavedDevice(id = SiteRules.deviceId(url), url = url, name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(ap))),
                currentNetworkId = "net-casa",
                currentDeviceId = null,
            ),
        )
        storage.save("token.device.${ap.id}", "ngt_ap")
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = StoredPinProbe(storage, "192.168.1.4", "42".repeat(32)),
            apiFactory = Factory(RouterServer().engine(this)),
        )

        val first = assertIs<ConnectResult.Certificate>(viewModel.switchToDevice(ap.id))

        val second = viewModel.switchToDevice(ap.id, first.host, first.fingerprint)
        advanceUntilIdle()
        assertIs<ConnectResult.Ok>(second)
        assertEquals(UiState.Ready, viewModel.uiState)
    }

    @Test
    fun unCertificadoCambiadoAlConectarEnsenaLasDosHuellas() = runSitesTest {
        val storage = MapStorage()
        val store = CertificateFingerprintStore(storage)
        store.save("192.168.1.1", OLD_FINGERPRINT)
        val server = RouterServer()
        val factory = Factory(server.engine(this))
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = RenewedCertificateProbe(storage, "192.168.1.1", NEW_FINGERPRINT),
            apiFactory = factory,
        )

        val first = assertIs<ConnectResult.Certificate>(
            viewModel.connectDevice("https://192.168.1.1", "root", "clave"),
        )
        assertEquals("192.168.1.1", first.host)
        assertEquals(OLD_FINGERPRINT, first.previousFingerprint)
        assertEquals(NEW_FINGERPRINT, first.fingerprint)
        assertTrue(server.calls.isEmpty())
        // Cancelar es no volver a llamar: la huella vieja sigue guardada.
        assertEquals(OLD_FINGERPRINT, store.read("192.168.1.1")?.sha256)

        val second = viewModel.connectDevice(
            "https://192.168.1.1",
            "root",
            "clave",
            trustHost = first.host,
            trustFingerprint = first.fingerprint,
        )
        advanceUntilIdle()

        assertIs<ConnectResult.Ok>(second)
        assertEquals(NEW_FINGERPRINT, store.read("192.168.1.1")?.sha256)
        assertEquals(NEW_FINGERPRINT, factory.pins.first()?.sha256)
        assertTrue(server.calls.any { it == "POST /api/login" })
    }

    @Test
    fun unCertificadoCambiadoAlAbrirUnRouterGuardadoSePuedeAceptar() = runSitesTest {
        val storage = MapStorage()
        val store = CertificateFingerprintStore(storage)
        val url = "https://192.168.1.4:8080"
        val ap = SavedDevice(id = SiteRules.deviceId(url), url = url, name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(ap))),
                currentNetworkId = "net-casa",
                currentDeviceId = null,
            ),
        )
        storage.save("token.device.${ap.id}", "ngt_ap")
        store.save("192.168.1.4", OLD_FINGERPRINT)
        val server = RouterServer()
        val viewModel = SessionViewModel(
            storage,
            endpointProbe = RenewedCertificateProbe(storage, "192.168.1.4", NEW_FINGERPRINT),
            apiFactory = Factory(server.engine(this)),
        )

        val first = assertIs<ConnectResult.Certificate>(viewModel.switchToDevice(ap.id))
        assertEquals(OLD_FINGERPRINT, first.previousFingerprint)
        assertEquals(NEW_FINGERPRINT, first.fingerprint)
        assertTrue(server.calls.isEmpty())
        assertEquals(OLD_FINGERPRINT, store.read("192.168.1.4")?.sha256)

        val second = viewModel.switchToDevice(ap.id, first.host, first.fingerprint)
        advanceUntilIdle()

        assertIs<ConnectResult.Ok>(second)
        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals(NEW_FINGERPRINT, store.read("192.168.1.4")?.sha256)
    }

    @Test
    fun alArrancarConElCertificadoCambiadoSePreguntaYSeRestaura() = runSitesTest {
        val storage = MapStorage()
        val store = CertificateFingerprintStore(storage)
        val url = "https://192.168.1.4:8080"
        val device = SavedDevice(id = SiteRules.deviceId(url), url = url, name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(device))),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.${device.id}", "__Secure-netgrip_session=session")
        store.save("192.168.1.4", OLD_FINGERPRINT)
        val factory = RenewedCertificateFactory(this, NEW_FINGERPRINT)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = factory)

        viewModel.autoRestore()
        advanceUntilIdle()

        val confirmation = assertIs<UiState.CertificateConfirmation>(viewModel.uiState)
        assertEquals(OLD_FINGERPRINT, confirmation.previousFingerprint)
        assertEquals(NEW_FINGERPRINT, confirmation.fingerprint)
        assertNull(viewModel.api)

        viewModel.confirmCertificate()
        advanceUntilIdle()

        assertEquals(UiState.Ready, viewModel.uiState)
        assertEquals(NEW_FINGERPRINT, store.read("192.168.1.4")?.sha256)
    }

    @Test
    fun alArrancarCancelarElCambioNoTocaLaHuella() = runSitesTest {
        val storage = MapStorage()
        val store = CertificateFingerprintStore(storage)
        val url = "https://192.168.1.4:8080"
        val device = SavedDevice(id = SiteRules.deviceId(url), url = url, name = "rt4")
        seed(
            storage,
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(device))),
                currentNetworkId = "net-casa",
                currentDeviceId = device.id,
            ),
        )
        storage.save("session.device.${device.id}", "__Secure-netgrip_session=session")
        store.save("192.168.1.4", OLD_FINGERPRINT)
        val factory = RenewedCertificateFactory(this, NEW_FINGERPRINT)
        val viewModel = SessionViewModel(storage, endpointProbe = PassThroughProbe(), apiFactory = factory)

        viewModel.autoRestore()
        advanceUntilIdle()
        viewModel.cancelCertificateConfirmation()
        advanceUntilIdle()

        assertEquals(UiState.Idle, viewModel.uiState)
        assertEquals(OLD_FINGERPRINT, store.read("192.168.1.4")?.sha256)
        assertEquals(url, viewModel.pendingLoginUrl)
    }
}

private val OLD_FINGERPRINT = "42".repeat(32)
private val NEW_FINGERPRINT = "24".repeat(32)

/**
 * Cliente que, como el motor con huella, corta la conexion si la huella
 * guardada no es la del certificado que presenta el router.
 */
private class RenewedCertificateFactory(
    private val scope: TestScope,
    private val fingerprint: String,
) : NetGripApiFactory {
    private val engine = RouterServer().engine(scope)

    override fun create(baseUrl: String, certificatePin: CertificatePin?): NetGripApi {
        val pin = certificatePin
        if (pin == null || pin.sha256 == fingerprint) return NetGripApi(engine, baseUrl)
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { throw CertificateChangedException(pin.host, pin.sha256, fingerprint) }
        return NetGripApi(MockEngine(config), baseUrl)
    }
}
