package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.OwnerVault
import dev.gnacho.netgrip.session.SessionManager
import dev.gnacho.netgrip.session.UnlockResult
import dev.gnacho.netgrip.session.VaultRead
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class KeepStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class KeepVault : OwnerVault {
    val data = mutableMapOf<String, String>()
    override suspend fun available(): Boolean = true
    override suspend fun contains(key: String): Boolean = key in data
    override suspend fun save(key: String, value: String): Boolean {
        data[key] = value
        return true
    }
    override suspend fun read(key: String): VaultRead = data[key]?.let { VaultRead.Value(it) } ?: VaultRead.Missing
    override suspend fun delete(key: String) { data.remove(key) }
}

private class KeepUnlocker(var result: UnlockResult = UnlockResult.Ok) : DeviceUnlocker {
    var calls = 0
    val prompts = mutableListOf<Pair<String, String>>()
    override suspend fun unlock(title: String, subtitle: String): UnlockResult {
        calls++
        prompts += title to subtitle
        return result
    }
}

private class KeepProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

/**
 * Router con tokens de dispositivo, que ademas puede quedarse sin red
 * ([offline]) o rechazar /api/fleet ([fleetUnauthorized]).
 */
private class KeepRouter {
    val tokens = mutableMapOf<String, Pair<String, String>>()
    var offline = false
    var fleetUnauthorized = false
    var whoamiCalls = 0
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
        if (offline) throw kotlinx.io.IOException("sin red")
        val path = request.url.encodedPath
        val auth = request.headers[HttpHeaders.Authorization]
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val role = roleOf(auth)
        when {
            path == "/api/login" -> respond(
                "",
                HttpStatusCode.NoContent,
                headersOf(HttpHeaders.SetCookie, "__Secure-netgrip_session=sess; Path=/"),
            )
            path == "/api/logout" -> respond("", HttpStatusCode.NoContent)
            path == "/api/whoami" -> {
                whoamiCalls++
                if (role == null) respond("", HttpStatusCode.Unauthorized) else respond("""{"role":"$role"}""", HttpStatusCode.OK, json)
            }
            path == "/api/tokens" && request.method == HttpMethod.Post -> {
                val req = Json.parseToJsonElement(body).jsonObject
                val name = req["name"]!!.jsonPrimitive.content
                val tokenRole = req["role"]!!.jsonPrimitive.content
                if (name in tokens) {
                    respond("""{"error":"a token named \"$name\" already exists"}""", HttpStatusCode.BadRequest, json)
                } else {
                    counter++
                    val plain = "ngt_${tokenRole}_$counter"
                    tokens[name] = plain to tokenRole
                    respond("""{"name":"$name","role":"$tokenRole","token":"$plain"}""", HttpStatusCode.OK, json)
                }
            }
            path.startsWith("/api/tokens/") && request.method == HttpMethod.Delete -> {
                if (role != "owner") return@run respond("", HttpStatusCode.Unauthorized)
                tokens.remove(path.removePrefix("/api/tokens/"))
                respond("", HttpStatusCode.NoContent)
            }
            path == "/api/fleet" ->
                if (fleetUnauthorized) respond("", HttpStatusCode.Unauthorized) else respond("""{"nodes":[]}""", HttpStatusCode.OK, json)
            else -> respond("""{}""", HttpStatusCode.OK, json)
        }
    }
}

/**
 * Un router emparejado no vuelve a pedir la contrasena salvo que el usuario
 * lo desempareje a proposito (#170): ni al cancelar el cierre de sesion, ni
 * por un 401 suelto, ni sin red.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeepPairingTest {

    private val url = "https://router.local"
    private val deviceId = "dev-https-router-local"
    private val tokenKey = "token.device.dev-https-router-local"

    private class Harness(
        val storage: KeepStorage,
        val vault: KeepVault,
        val unlocker: KeepUnlocker,
        val router: KeepRouter,
        val viewModel: SessionViewModel,
    )

    private fun TestScope.harness(
        router: KeepRouter = KeepRouter(),
        storage: KeepStorage = KeepStorage(),
        vault: KeepVault = KeepVault(),
    ): Harness {
        val unlocker = KeepUnlocker()
        val access = OwnerAccess(storage, vault, nowMillis = { 0L })
        val engine = router.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            ownerAccess = access,
            endpointProbe = KeepProbe(),
            apiFactory = { baseUrl, _: CertificatePin? -> NetGripApi(engine, baseUrl) },
        )
        viewModel.bindUnlocker(unlocker)
        return Harness(storage, vault, unlocker, router, viewModel)
    }

    private fun TestScope.paired(): Harness {
        val h = harness()
        h.viewModel.login(url, "root", "secret")
        testScheduler.advanceUntilIdle()
        assertEquals(UiState.Ready, h.viewModel.uiState)
        assertEquals(2, h.router.tokens.size)
        assertNotNull(h.storage.data[tokenKey])
        assertEquals(1, h.vault.data.size)
        // Como recien abierta: la proxima escritura pide el bloqueo.
        h.viewModel.onAppBackground()
        return h
    }

    private fun Harness.assertPaired() {
        assertNotNull(storage.data[tokenKey], "el viewer sigue guardado")
        assertEquals(1, vault.data.size, "el owner sigue guardado")
    }

    private fun runPairing(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun aCancelledSignOutKeepsTheSessionAndTheTokens() = runPairing {
        val h = paired()
        h.unlocker.result = UnlockResult.Cancelled

        h.viewModel.logout()
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.unlocker.calls)
        assertTrue(h.viewModel.loggedIn, "sigue conectado")
        assertNull(h.viewModel.pendingLoginUrl)
        h.assertPaired()
        assertEquals(2, h.router.tokens.size)
    }

    @Test
    fun aSpurious401KeepsTheSession() = runPairing {
        val h = paired()
        val api = h.viewModel.api

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()

        assertTrue(h.viewModel.loggedIn)
        assertTrue(api === h.viewModel.api)
        assertNull(h.viewModel.pendingLoginUrl)
        h.assertPaired()
        assertEquals(0, h.unlocker.calls, "con el viewer valido no se pide nada")
    }

    @Test
    fun aRevokedViewerWithAValidOwnerStaysConnectedAndGetsANewViewer() = runPairing {
        val h = paired()
        val oldViewer = h.storage.data[tokenKey]
        h.router.tokens.entries.removeAll { it.value.second == "viewer" }

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()

        assertTrue(h.viewModel.loggedIn)
        assertNull(h.viewModel.pendingLoginUrl)
        h.assertPaired()
        val viewer = assertNotNull(h.storage.data[tokenKey])
        assertTrue(viewer != oldViewer, "se emite un viewer nuevo")
        assertEquals("viewer", h.router.roleOf("Bearer $viewer"))
        assertIs<ApiResult.Ok<*>>(assertNotNull(h.viewModel.api).board())
    }

    @Test
    fun aRevokedViewerWithAValidOwnerRestoresOnStart() = runPairing {
        val first = paired()
        first.router.tokens.entries.removeAll { it.value.second == "viewer" }
        val h = harness(router = first.router, storage = first.storage, vault = first.vault)

        h.viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Ready, h.viewModel.uiState)
        assertTrue(h.viewModel.loggedIn)
        h.assertPaired()
        assertEquals("viewer", h.router.roleOf("Bearer ${h.storage.data[tokenKey]}"))
    }

    @Test
    fun whenTheRouterRejectsBothTokensTheyAreForgottenAndThePasswordIsAsked() = runPairing {
        val h = paired()
        h.router.tokens.clear()

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()

        assertNull(h.viewModel.api)
        assertEquals(url, h.viewModel.pendingLoginUrl)
        assertNull(h.storage.data[tokenKey])
        assertTrue(h.vault.data.isEmpty())
    }

    @Test
    fun aRecheckWithoutNetworkTouchesNothing() = runPairing {
        val h = paired()
        h.router.offline = true

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()

        assertTrue(h.viewModel.loggedIn)
        assertNull(h.viewModel.pendingLoginUrl)
        h.assertPaired()
    }

    @Test
    fun startingAwayFromTheRouterKeepsTheTokensAndDoesNotAskThePassword() = runPairing {
        val first = paired()
        first.router.offline = true
        val h = harness(router = first.router, storage = first.storage, vault = first.vault)

        h.viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        assertNull(h.viewModel.api)
        assertNull(h.viewModel.pendingLoginUrl)
        assertNotNull(h.viewModel.siteMessage)
        h.assertPaired()
    }

    @Test
    fun openingAnUnreachableRouterSaysOfflineInsteadOfAskingThePassword() = runPairing {
        val first = paired()
        first.router.offline = true
        val h = harness(router = first.router, storage = first.storage, vault = first.vault)
        h.viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        val result = h.viewModel.switchToDevice(deviceId)

        assertIs<ConnectResult.Offline>(result)
        assertEquals(result.message, h.viewModel.siteMessage)
        h.assertPaired()

        first.router.offline = false
        assertEquals(ConnectResult.Ok, h.viewModel.switchToDevice(deviceId), "volver a tocarlo reintenta")
    }

    @Test
    fun aFleet401DoesNotTouchTheCurrentSession() = runPairing {
        val h = paired()
        h.router.fleetUnauthorized = true
        h.router.whoamiCalls = 0

        h.viewModel.importFleet()
        testScheduler.advanceUntilIdle()

        assertEquals(0, h.router.whoamiCalls, "ni siquiera se recomprueba la sesion")
        assertTrue(h.viewModel.loggedIn)
        assertNull(h.viewModel.pendingLoginUrl)
        h.assertPaired()
    }

    @Test
    fun aRevokedViewerWithALockedOwnerKeepsBothWhenTheLockIsCancelled() = runPairing {
        val h = paired()
        h.router.tokens.entries.removeAll { it.value.second == "viewer" }
        h.unlocker.result = UnlockResult.Cancelled

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.unlocker.calls)
        assertNull(h.viewModel.api)
        h.assertPaired()
    }

    @Test
    fun theRecheckLockSaysWhyAndWritesKeepTheirOwnText() = runPairing {
        val h = paired()
        h.router.tokens.entries.removeAll { it.value.second == "viewer" }

        h.viewModel.onSessionExpired()
        testScheduler.advanceUntilIdle()
        assertEquals(
            listOf("Confirmar para seguir conectado a este router" to "El router no aceptó el acceso de lectura de este móvil."),
            h.unlocker.prompts,
        )

        h.viewModel.onAppBackground()
        assertIs<ApiResult.Ok<*>>(assertNotNull(h.viewModel.api).reboot())
        assertEquals(
            "Confirmar el cambio" to "Usa la huella, la cara o el PIN del móvil para cambiar el router",
            h.unlocker.prompts.last(),
        )
        assertEquals(2, h.unlocker.prompts.size)
    }

    @Test
    fun recheckWithACookieForgetsItWithoutAskingTheRouter() = runPairing {
        val storage = KeepStorage()
        val router = KeepRouter()
        val manager = SessionManager(storage)
        val api = NetGripApi(router.engine(this), url)
        api.restoreSessionCookie("c=1")
        storage.save("session.device.x", "c=1")
        router.offline = true
        assertEquals(SessionManager.Recheck.REJECTED, manager.recheck(api, "x"))
        assertNull(storage.data["session.device.x"])
    }
}
