package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MgmtStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class MgmtProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

/** Redes y dispositivo: nota, olvidar, cambiar dirección y flota al conectar. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsManagementTest {

    @Test
    fun laNotaDeAccesoSeGuardaConElNombre() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = MgmtStorage()
            val viewModel = SessionViewModel(storage = storage, endpointProbe = MgmtProbe(), apiFactory = factory(storage))
            viewModel.addNetwork("Casa")
            advanceUntilIdle()
            val id = assertNotNull(viewModel.sites.currentNetwork?.id)

            viewModel.updateNetwork(id, "Casa", "  FRP por el puerto 7000  ")
            advanceUntilIdle()

            assertEquals("FRP por el puerto 7000", viewModel.sites.network(id)?.note)
            // La nota sobrevive a una recarga desde el almacenamiento.
            assertEquals("FRP por el puerto 7000", SiteStore(storage).load(null).network(id)?.note)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun olvidarUnDispositivoBorraSuToken() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = MgmtStorage()
            seed(storage)
            storage.save("token.device.dev-a", "ngt_secreto")
            val viewModel = SessionViewModel(storage = storage, endpointProbe = MgmtProbe(), apiFactory = factory(storage))
            // La lista se carga al arrancar; sin ella no hay dispositivo que quitar.
            viewModel.autoRestore()
            advanceUntilIdle()

            viewModel.removeDevice("dev-a")
            advanceUntilIdle()

            assertNull(viewModel.sites.device("dev-a"))
            assertNull(storage.data["token.device.dev-a"], "el token no debe quedarse huérfano")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cambiarLaDireccionReconectaYQuitaElRegistroViejoEnLaMismaRed() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = MgmtStorage()
            seed(storage)
            val vm = SessionViewModel(storage = storage, endpointProbe = MgmtProbe(), apiFactory = factory(storage))

            val result = vm.changeDeviceAddress("dev-a", "http://new-router:8090", "root", "secreto")
            advanceUntilIdle()

            assertIs<ConnectResult.Ok>(result)
            val network = assertNotNull(vm.sites.currentNetwork)
            assertEquals("net-casa", network.id)
            assertNull(vm.sites.device("dev-a"), "la entrada vieja se retira")
            val fresh = assertNotNull(vm.sites.device(vm.sites.currentDeviceId))
            assertEquals("http://new-router:8090", fresh.url)
            assertEquals(network.id, vm.sites.networks.first { it.devices.any { d -> d.id == fresh.id } }.id)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun alConectarSeTraeLaFlotaALaMismaRed() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storage = MgmtStorage()
            seed(storage)
            val vm = SessionViewModel(storage = storage, endpointProbe = MgmtProbe(), apiFactory = factory(storage))

            vm.connectDevice("http://new-router:8090", "root", "secreto", networkId = "net-casa")
            advanceUntilIdle()

            val network = assertNotNull(vm.sites.network("net-casa"))
            val urls = network.devices.map { it.url }
            assertTrue(urls.any { it.contains("192.168.1.2") }, "falta el router de la flota: $urls")
            assertTrue(urls.any { it.contains("192.168.1.3") }, "falta el router de la flota: $urls")
            assertTrue(network.devices.size >= 3, "esperaba el conectado y dos de la flota: $urls")
        } finally {
            Dispatchers.resetMain()
        }
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private suspend fun seed(storage: SecureStorage) {
        val device = SavedDevice(id = "dev-a", url = "http://old-router:8090", name = "Viejo")
        val network = SavedNetwork(id = "net-casa", name = "Casa", devices = listOf(device), note = "LAN")
        SiteStore(storage).save(
            SavedSites(networks = listOf(network), currentNetworkId = network.id, currentDeviceId = device.id),
        )
    }

    private fun factory(storage: SecureStorage): NetGripApiFactory = NetGripApiFactory { baseUrl, _: CertificatePin? ->
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher()
        config.addHandler { request ->
            val path = request.url.encodedPath
            val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            when (path) {
                "/api/login" -> respond(
                    "",
                    HttpStatusCode.NoContent,
                    headersOf(HttpHeaders.SetCookie, "netgrip_http_session=abc; Path=/"),
                )
                "/api/me" -> respond("", HttpStatusCode.NoContent)
                "/api/whoami" -> respond("""{"role":"owner","name":"phone"}""", HttpStatusCode.OK, json)
                "/api/board" -> respond("""{"hostname":"casa"}""", HttpStatusCode.OK, json)
                "/api/mode" -> respond("""{}""", HttpStatusCode.OK, json)
                "/api/fleet" -> respond(
                    """{"nodes":[{"name":"rt2","address":"192.168.1.2"},{"name":"rt3","address":"http://192.168.1.3:8090"}]}""",
                    HttpStatusCode.OK,
                    json,
                )
                else -> respond("""{}""", HttpStatusCode.OK, json)
            }
        }
        NetGripApi(MockEngine(config), baseUrl)
    }
}
