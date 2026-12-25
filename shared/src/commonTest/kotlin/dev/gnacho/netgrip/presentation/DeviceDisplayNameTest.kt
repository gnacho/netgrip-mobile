package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.OwnerVault
import dev.gnacho.netgrip.session.UnlockResult
import dev.gnacho.netgrip.session.VaultRead
import dev.gnacho.netgrip.ui.sites.unsupportedRenameMessage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class NameStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class NameVault : OwnerVault {
    val data = mutableMapOf<String, String>()
    override suspend fun available(): Boolean = true
    override suspend fun contains(key: String): Boolean = key in data
    override suspend fun save(key: String, value: String): Boolean { data[key] = value; return true }
    override suspend fun read(key: String): VaultRead = data[key]?.let { VaultRead.Value(it) } ?: VaultRead.Missing
    override suspend fun delete(key: String) { data.remove(key) }
}

private class NameUnlocker(var result: UnlockResult = UnlockResult.Ok) : DeviceUnlocker {
    var calls = 0
    override suspend fun unlock(title: String, subtitle: String): UnlockResult {
        calls++
        return result
    }
}

private class NameProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

private data class NameRequest(val method: HttpMethod, val path: String, val auth: String?, val body: String)

/**
 * Router NetGrip simulado con el nombre visible (gnacho/netgrip#1496): el
 * board lo lleva si [supportsName], POST /api/system/display-name lo cambia
 * (404 en un router antiguo) y un token viewer no puede escribir.
 */
private class NameRouter(
    private val supportsName: Boolean = true,
    var displayName: String = "",
) {
    val seen = mutableListOf<NameRequest>()
    val tokens = mutableMapOf<String, Pair<String, String>>()
    private var counter = 0

    fun roleOf(auth: String?): String? {
        val bearer = auth?.removePrefix("Bearer ") ?: return null
        return tokens.values.firstOrNull { it.first == bearer }?.second
    }

    fun engine(scope: TestScope): MockEngine {
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { request -> handle(request) }
        return MockEngine(config)
    }

    private fun MockRequestHandleScope.handle(request: HttpRequestData) = run {
        val path = request.url.encodedPath
        val auth = request.headers[HttpHeaders.Authorization]
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        seen += NameRequest(request.method, path, auth, body)
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val role = roleOf(auth)
        if (role == "viewer" && request.method != HttpMethod.Get) {
            return@run respond("""{"error":"viewer token: read only"}""", HttpStatusCode.Forbidden, json)
        }
        when {
            path == "/api/login" -> respond(
                "",
                HttpStatusCode.NoContent,
                headersOf(HttpHeaders.SetCookie, "__Secure-netgrip_session=sess; Path=/"),
            )
            path == "/api/logout" -> respond("", HttpStatusCode.NoContent)
            path == "/api/whoami" ->
                if (role == null) respond("", HttpStatusCode.Unauthorized) else respond("""{"role":"$role"}""", HttpStatusCode.OK, json)
            path == "/api/tokens" && request.method == HttpMethod.Post -> {
                val req = Json.parseToJsonElement(body).jsonObject
                val name = req["name"]!!.jsonPrimitive.content
                val tokenRole = req["role"]!!.jsonPrimitive.content
                counter++
                val plain = "ngt_${tokenRole}_$counter"
                tokens[name] = plain to tokenRole
                respond("""{"name":"$name","role":"$tokenRole","token":"$plain"}""", HttpStatusCode.OK, json)
            }
            path == "/api/board" -> respond(board(), HttpStatusCode.OK, json)
            path == "/api/system/display-name" && request.method == HttpMethod.Post -> {
                if (!supportsName) return@run respond("404 page not found", HttpStatusCode.NotFound)
                displayName = Json.parseToJsonElement(body).jsonObject["display_name"]!!.jsonPrimitive.content.trim()
                val custom = displayName.isNotEmpty()
                val shown = if (custom) displayName else HOSTNAME
                respond("""{"display_name":"$shown","display_name_custom":$custom}""", HttpStatusCode.OK, json)
            }
            else -> respond("""{}""", HttpStatusCode.OK, json)
        }
    }

    private fun board(): String {
        val base = """"hostname":"$HOSTNAME","model":"Xiaomi AX9000","board_name":"xiaomi,ax9000""""
        if (!supportsName) return "{$base}"
        val custom = displayName.isNotEmpty()
        val shown = if (custom) displayName else HOSTNAME
        return """{$base,"display_name":"$shown","display_name_custom":$custom}"""
    }

    companion object {
        const val HOSTNAME = "AX9000"
    }
}

/** Nombre visible del router en la app (#122). */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceDisplayNameTest {

    private val url = "https://router.local"
    private val deviceId = "dev-https-router-local"

    private class Harness(val router: NameRouter, val unlocker: NameUnlocker, val viewModel: SessionViewModel)

    private fun TestScope.harness(router: NameRouter): Harness {
        val storage = NameStorage()
        val unlocker = NameUnlocker()
        val engine = router.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            ownerAccess = OwnerAccess(storage, NameVault()),
            endpointProbe = NameProbe(),
            apiFactory = { baseUrl, _: CertificatePin? -> NetGripApi(engine, baseUrl) },
        )
        viewModel.bindUnlocker(unlocker)
        return Harness(router, unlocker, viewModel)
    }

    private fun TestScope.login(h: Harness) {
        h.viewModel.login(url, "root", "secret")
        testScheduler.advanceUntilIdle()
        assertEquals(UiState.Ready, h.viewModel.uiState)
    }

    private fun Harness.renames() = router.seen.filter { it.path == "/api/system/display-name" }

    private fun runNames(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theDisplayNameIsPreferredAndTheHostnameStaysTheIdentity() = runNames {
        val h = harness(NameRouter(displayName = "Salón"))
        login(h)

        val device = assertNotNull(h.viewModel.currentDevice)
        assertEquals("Salón", device.name)
        assertTrue(device.displayNameCustom)
        assertEquals("Xiaomi AX9000", device.model)
        assertEquals(NameRouter.HOSTNAME, device.identity, "la sonda de HTTP sigue comparando con el hostname")
    }

    @Test
    fun anOlderRouterKeepsTheHostname() = runNames {
        val h = harness(NameRouter(supportsName = false))
        login(h)

        val device = assertNotNull(h.viewModel.currentDevice)
        assertEquals(NameRouter.HOSTNAME, device.name)
        assertFalse(device.displayNameCustom)
    }

    @Test
    fun renameSendsTheOwnerTokenAfterTheLockAndStoresWhatTheRouterSays() = runNames {
        val h = harness(NameRouter())
        login(h)
        assertTrue(h.viewModel.canRenameDevice(deviceId))

        assertEquals(RenameResult.Ok, h.viewModel.renameDevice(deviceId, "  Desván AP  "))

        assertEquals(1, h.unlocker.calls)
        val write = h.renames().single()
        assertEquals("owner", h.router.roleOf(write.auth))
        assertEquals("Desván AP", Json.parseToJsonElement(write.body).jsonObject["display_name"]!!.jsonPrimitive.content)
        val device = assertNotNull(h.viewModel.currentDevice)
        assertEquals("Desván AP", device.name)
        assertTrue(device.displayNameCustom)

        assertEquals(RenameResult.Ok, h.viewModel.renameDevice(deviceId, ""))
        assertEquals(NameRouter.HOSTNAME, h.viewModel.currentDevice?.name, "vacio vuelve al hostname")
        assertFalse(h.viewModel.currentDevice!!.displayNameCustom)
    }

    @Test
    fun cancellingTheLockSendsNothing() = runNames {
        val h = harness(NameRouter())
        login(h)
        h.unlocker.result = UnlockResult.Cancelled

        assertEquals(RenameResult.Cancelled, h.viewModel.renameDevice(deviceId, "Salón"))

        assertTrue(h.renames().isEmpty())
        assertEquals(NameRouter.HOSTNAME, h.viewModel.currentDevice?.name)
    }

    @Test
    fun aRouterWithoutTheEndpointKeepsNothingLocally() = runNames {
        val h = harness(NameRouter(supportsName = false))
        login(h)

        assertEquals(RenameResult.Unsupported, h.viewModel.renameDevice(deviceId, "Salón"))

        assertEquals(1, h.renames().size)
        assertEquals(NameRouter.HOSTNAME, h.viewModel.currentDevice?.name, "sin nombre local de recambio")
        assertTrue(unsupportedRenameMessage().contains("NetGrip"))
    }

    @Test
    fun anInvalidNameIsRefusedBeforeSending() = runNames {
        val h = harness(NameRouter())
        login(h)

        val result = h.viewModel.renameDevice(deviceId, "x".repeat(49))

        assertTrue(result is RenameResult.Failed)
        assertTrue(h.renames().isEmpty())
        assertEquals(0, h.unlocker.calls)
    }

    @Test
    fun aViewerSessionCannotRename() = runNames {
        val router = NameRouter()
        router.tokens["phone"] = "ngt_link_viewer" to "viewer"
        val h = harness(router)

        h.viewModel.pair("netgrip://pair?u=https%3A%2F%2Frouter.local&t=ngt_link_viewer&n=casa")
        h.viewModel.acceptPairPrompt()
        testScheduler.advanceUntilIdle()

        assertTrue(h.viewModel.readOnly)
        assertFalse(h.viewModel.canRenameDevice(deviceId))
    }

    @Test
    fun onlyTheOpenDeviceCanBeRenamed() = runNames {
        val h = harness(NameRouter())
        login(h)

        assertFalse(h.viewModel.canRenameDevice("dev-other"))
        assertTrue(h.viewModel.renameDevice("dev-other", "Salón") is RenameResult.Failed)
        assertTrue(h.renames().isEmpty())
    }
}
