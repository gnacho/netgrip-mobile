package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.SavedSites
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.OwnerVault
import dev.gnacho.netgrip.session.SiteStore
import dev.gnacho.netgrip.session.UnlockResult
import dev.gnacho.netgrip.session.VaultRead
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class TokenStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

/** Boveda en memoria: [available] simula si el movil tiene bloqueo de pantalla. */
private class FakeVault(var available: Boolean = true) : OwnerVault {
    val data = mutableMapOf<String, String>()
    var locked = false
    override suspend fun available(): Boolean = available
    override suspend fun contains(key: String): Boolean = key in data
    override suspend fun save(key: String, value: String): Boolean {
        if (!available) return false
        data[key] = value
        return true
    }
    override suspend fun read(key: String): VaultRead {
        val value = data[key] ?: return VaultRead.Missing
        if (locked) return VaultRead.Locked
        return VaultRead.Value(value)
    }
    override suspend fun delete(key: String) { data.remove(key) }
}

private class FakeUnlocker(var result: UnlockResult = UnlockResult.Ok) : DeviceUnlocker {
    var calls = 0
    override suspend fun unlock(title: String, subtitle: String): UnlockResult {
        calls++
        return result
    }
}

private class ResolvedProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

private data class Seen(val method: HttpMethod, val path: String, val auth: String?, val cookie: String?, val body: String)

/**
 * Router NetGrip simulado con lo que importa aqui: login con cookie, tokens
 * con rol y el rechazo del servidor a cualquier escritura con token viewer
 * (server.go: "viewer token: read only").
 */
private class FakeRouter(private val issueTokens: Boolean = true) {
    val seen = mutableListOf<Seen>()
    /** Se llama con la ruta de cada peticion, antes de responder. */
    var onRequest: (String) -> Unit = {}
    /** nombre -> (token, rol) */
    val tokens = mutableMapOf<String, Pair<String, String>>()
    private var counter = 0

    fun roleOf(auth: String?): String? {
        val bearer = auth?.removePrefix("Bearer ") ?: return null
        return tokens.values.firstOrNull { it.first == bearer }?.second
    }

    fun tokenOf(name: String): String? = tokens[name]?.first

    fun engine(scope: TestScope): MockEngine {
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { request -> handle(request) }
        return MockEngine(config)
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.handle(request: HttpRequestData) = run {
        val path = request.url.encodedPath
        val auth = request.headers[HttpHeaders.Authorization]
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        seen += Seen(request.method, path, auth, request.headers[HttpHeaders.Cookie], body)
        onRequest(path)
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
                if (!issueTokens) return@run respond("""{"error":"not found"}""", HttpStatusCode.NotFound, json)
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
                tokens.remove(path.removePrefix("/api/tokens/"))
                respond("", HttpStatusCode.NoContent)
            }
            path == "/api/reboot" -> respond("""{"status":"rebooting"}""", HttpStatusCode.OK, json)
            path == "/api/board" -> respond("""{"hostname":"casa"}""", HttpStatusCode.OK, json)
            path == "/api/fleet" -> respond("""{"nodes":[]}""", HttpStatusCode.OK, json)
            else -> respond("""{}""", HttpStatusCode.OK, json)
        }
    }
}

/**
 * Tokens por dispositivo (#114): entrar con contrasena emite un viewer para
 * leer sin pedir nada y un owner para los cambios, protegido por el bloqueo
 * del movil salvo que el usuario lo apague.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceTokensTest {

    private val url = "https://router.local"
    private val deviceId = "dev-https-router-local"

    private class Harness(
        val storage: TokenStorage,
        val vault: FakeVault,
        val unlocker: FakeUnlocker,
        val router: FakeRouter,
        val viewModel: SessionViewModel,
        val clock: LongArray,
    )

    private fun TestScope.harness(
        router: FakeRouter = FakeRouter(),
        vault: FakeVault = FakeVault(),
        storage: TokenStorage = TokenStorage(),
    ): Harness {
        val unlocker = FakeUnlocker()
        val clock = longArrayOf(0L)
        val access = OwnerAccess(storage, vault, nowMillis = { clock[0] })
        val engine = router.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            ownerAccess = access,
            endpointProbe = ResolvedProbe(),
            apiFactory = { baseUrl, _: CertificatePin? -> NetGripApi(engine, baseUrl) },
        )
        viewModel.bindUnlocker(unlocker)
        return Harness(storage, vault, unlocker, router, viewModel, clock)
    }

    private fun TestScope.login(h: Harness) {
        h.viewModel.login(url, "root", "secret")
        testScheduler.advanceUntilIdle()
        assertEquals(UiState.Ready, h.viewModel.uiState)
    }

    private fun Harness.writes(path: String) = router.seen.filter { it.path == path && it.method != HttpMethod.Get }

    private fun runTokens(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // El dialogo de conectar vive en la lista de routers y sale de pantalla en
    // cuanto hay sesion: su corrutina se cancela a mitad del login. Los tokens
    // se emiten igual, o el router se queda con la cookie de 12 horas.
    @Test
    fun aConnectCancelledByTheScreenStillMintsTheTokens() = runTokens {
        val h = harness()
        val screen = Job()
        h.router.onRequest = { path -> if (path == "/api/fleet") screen.cancel() }

        launch(screen) { h.viewModel.connectDevice(url, "root", "secret") }
        testScheduler.advanceUntilIdle()

        assertTrue(screen.isCancelled, "la pantalla se fue durante el login")
        assertTrue(h.router.seen.any { it.path == "/api/fleet" })
        val names = h.router.tokens.keys
        assertTrue(names.any { it.endsWith("-ro") }, "viewer emitido: $names")
        assertTrue(names.any { it.endsWith("-rw") }, "owner emitido: $names")
        assertEquals(1, h.vault.data.size)
        assertTrue(h.storage.data.keys.none { it.startsWith("session.") }, "no queda la cookie")
        assertEquals(UiState.Ready, h.viewModel.uiState)
    }

    @Test
    fun passwordLoginMintsBothTokensAndReadsUseTheViewer() = runTokens {
        val h = harness()
        login(h)

        val minted = h.router.seen.filter { it.path == "/api/tokens" && it.method == HttpMethod.Post }
        assertEquals(2, minted.size)
        assertTrue(minted.all { it.cookie == "__Secure-netgrip_session=sess" }, "se emiten con la cookie de propietario")
        val names = h.router.tokens.keys
        assertTrue(names.any { it.startsWith("netgrip-mobile-") && it.endsWith("-ro") })
        assertTrue(names.any { it.startsWith("netgrip-mobile-") && it.endsWith("-rw") })
        assertTrue(names.all { it.length <= 40 })
        // La cookie se cierra en el router y no se guarda.
        assertEquals("__Secure-netgrip_session=sess", h.router.seen.last { it.path == "/api/logout" }.cookie)
        assertTrue(h.storage.data.keys.none { it.startsWith("session.") })
        // El owner va a la boveda protegida, nunca al almacen normal.
        assertTrue(h.storage.data.keys.none { it.startsWith("owner.") })
        assertEquals(1, h.vault.data.size)

        val api = assertNotNull(h.viewModel.api)
        assertNull(api.sessionCookie)
        assertEquals("owner", h.viewModel.authRole)
        assertFalse(h.viewModel.readOnly)
        h.router.seen.clear()
        assertIs<ApiResult.Ok<*>>(api.board())
        assertEquals("viewer", h.router.roleOf(h.router.seen.single().auth))
        assertEquals(0, h.unlocker.calls, "leer no pide el bloqueo")
        assertEquals(DeviceAccess.TOKENS_PROTECTED, h.viewModel.access)
    }

    @Test
    fun writeAsksTheLockOnceUsesTheOwnerAndAsksAgainAfterFiveMinutesOrBackground() = runTokens {
        val h = harness()
        login(h)
        val api = assertNotNull(h.viewModel.api)

        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(1, h.unlocker.calls)
        assertEquals("owner", h.router.roleOf(h.writes("/api/reboot").single().auth))

        h.clock[0] += 4 * 60 * 1000L
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(1, h.unlocker.calls, "dentro de los 5 minutos no se vuelve a pedir")

        h.clock[0] += 61 * 1000L
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(2, h.unlocker.calls, "pasados 5 minutos se pide otra vez")

        h.viewModel.onAppBackground()
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(3, h.unlocker.calls, "volver de segundo plano lo pide otra vez")

        // Ninguna escritura llego con el viewer: el router no devolvio 403.
        assertTrue(h.writes("/api/reboot").all { h.router.roleOf(it.auth) == "owner" })
    }

    @Test
    fun cancellingTheLockSendsNothing() = runTokens {
        val h = harness()
        login(h)
        val api = assertNotNull(h.viewModel.api)
        h.unlocker.result = UnlockResult.Cancelled

        assertEquals(ApiResult.Cancelled, api.reboot())
        assertTrue(h.writes("/api/reboot").isEmpty())
        // No es una sesion caducada: la app sigue dentro.
        assertTrue(h.viewModel.loggedIn)
    }

    @Test
    fun aRouterWithoutTokensKeepsTheCookieAsBefore() = runTokens {
        val h = harness(router = FakeRouter(issueTokens = false))
        login(h)
        val api = assertNotNull(h.viewModel.api)

        assertEquals("__Secure-netgrip_session=sess", api.sessionCookie)
        assertNotNull(h.storage.data["session.device.$deviceId"])
        assertTrue(h.vault.data.isEmpty())
        assertTrue(h.router.seen.none { it.path == "/api/logout" })

        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(0, h.unlocker.calls)
        assertEquals("__Secure-netgrip_session=sess", h.writes("/api/reboot").single().cookie)
        assertEquals(DeviceAccess.COOKIE, h.viewModel.access)
    }

    @Test
    fun aNameAlreadyOnTheRouterIsReplaced() = runTokens {
        val h = harness()
        login(h)
        val firstOwner = h.router.tokens.values.first { it.second == "owner" }.first
        // Se pierde el estado local (reinstalar conservando el id, o borrar
        // datos): al volver a entrar los nombres ya existen en el router.
        h.storage.data.keys.filter { it.startsWith("token.") || it.startsWith("minted.") }.forEach { h.storage.data.remove(it) }
        h.vault.data.clear()
        h.viewModel.logout()
        testScheduler.advanceUntilIdle()
        login(h)

        assertEquals(2, h.router.tokens.size)
        assertTrue(h.router.tokens.values.none { it.first == firstOwner }, "el token viejo se revoca y se emite otro")
        assertEquals(1, h.vault.data.size)
    }

    @Test
    fun removingTheDeviceRevokesItsTokensAfterTheLock() = runTokens {
        val h = harness()
        login(h)
        assertEquals(2, h.router.tokens.size)
        val owner = h.router.tokens.values.single { it.second == "owner" }.first

        h.viewModel.removeDevice(deviceId)
        testScheduler.advanceUntilIdle()

        val deletes = h.router.seen.filter { it.method == HttpMethod.Delete }
        assertEquals(2, deletes.size)
        assertTrue(deletes.first().path.endsWith("-ro"), "el viewer primero, el owner al final")
        assertTrue(deletes.last().path.endsWith("-rw"))
        assertTrue(deletes.all { it.auth == "Bearer $owner" }, "las bajas van firmadas con el owner")
        assertTrue(h.router.tokens.isEmpty())
        assertEquals(1, h.unlocker.calls)
        assertTrue(h.vault.data.isEmpty())
        assertTrue(h.storage.data.keys.none { it.startsWith("token.") || it.startsWith("minted.") })
    }

    @Test
    fun cancellingTheLockOnRemovalForgetsLocallyAndSaysTheTokensRemain() = runTokens {
        val h = harness()
        login(h)
        h.unlocker.result = UnlockResult.Cancelled

        h.viewModel.removeDevice(deviceId)
        testScheduler.advanceUntilIdle()

        assertTrue(h.router.seen.none { it.method == HttpMethod.Delete })
        assertEquals(2, h.router.tokens.size)
        assertTrue(h.vault.data.isEmpty())
        assertTrue(h.viewModel.sites.networks.all { it.devices.isEmpty() })
        assertTrue(h.viewModel.siteMessage.orEmpty().contains("siguen en el router"))
    }

    @Test
    fun protectionIsOnByDefault() = runTokens {
        val h = harness()
        login(h)
        assertTrue(h.viewModel.protectionWanted)
        assertTrue(h.viewModel.lockAvailable)
    }

    @Test
    fun turningProtectionOffNeedsTheLockAndThenWritesDoNotPrompt() = runTokens {
        val h = harness()
        login(h)
        val api = assertNotNull(h.viewModel.api)

        h.unlocker.result = UnlockResult.Cancelled
        h.viewModel.setWriteProtection(false)
        testScheduler.advanceUntilIdle()
        assertTrue(h.viewModel.protectionWanted, "sin autenticarse no se apaga")
        assertEquals(1, h.vault.data.size)

        h.unlocker.result = UnlockResult.Ok
        h.viewModel.setWriteProtection(false)
        testScheduler.advanceUntilIdle()
        assertFalse(h.viewModel.protectionWanted)
        assertEquals(2, h.unlocker.calls)
        assertTrue(h.vault.data.isEmpty())
        assertNotNull(h.storage.data["owner.device.$deviceId"])
        assertTrue(h.viewModel.protectionNotice.orEmpty().contains("cualquiera"))

        h.viewModel.onAppBackground()
        h.clock[0] += 60 * 60 * 1000L
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(2, h.unlocker.calls, "con la proteccion apagada no se pide nada")
        assertEquals("owner", h.router.roleOf(h.writes("/api/reboot").single().auth))
        assertEquals(DeviceAccess.TOKENS, h.viewModel.access)
    }

    @Test
    fun turningProtectionBackOnPromptsAndMovesTheTokenBack() = runTokens {
        val h = harness()
        login(h)
        val api = assertNotNull(h.viewModel.api)
        h.viewModel.setWriteProtection(false)
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.unlocker.calls)

        h.viewModel.setWriteProtection(true)
        testScheduler.advanceUntilIdle()
        assertTrue(h.viewModel.protectionWanted)
        assertEquals(2, h.unlocker.calls, "activarla tambien pide el bloqueo")
        assertEquals(1, h.vault.data.size)
        assertNull(h.storage.data["owner.device.$deviceId"])

        h.viewModel.onAppBackground()
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(3, h.unlocker.calls, "el siguiente cambio vuelve a pedirlo")
        // El token sigue siendo el mismo tras ir y volver entre almacenes.
        assertEquals("owner", h.router.roleOf(h.writes("/api/reboot").single().auth))
    }

    @Test
    fun withoutAScreenLockWritesWorkWithoutPromptAndProtectionCannotBeEnabled() = runTokens {
        val h = harness(vault = FakeVault(available = false))
        login(h)
        val api = assertNotNull(h.viewModel.api)

        assertFalse(h.viewModel.lockAvailable)
        assertTrue(h.vault.data.isEmpty())
        assertNotNull(h.storage.data["owner.device.$deviceId"])
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(0, h.unlocker.calls)
        assertEquals("owner", h.router.roleOf(h.writes("/api/reboot").single().auth))

        h.viewModel.setWriteProtection(false)
        testScheduler.advanceUntilIdle()
        h.viewModel.setWriteProtection(true)
        testScheduler.advanceUntilIdle()
        assertEquals(0, h.unlocker.calls)
        assertTrue(h.viewModel.protectionNotice.orEmpty().contains("bloqueo de pantalla"))
    }

    @Test
    fun anOwnerPairLinkMovesItsTokenToTheVaultAndReadsWithANewViewer() = runTokens {
        val router = FakeRouter()
        router.tokens["phone"] = "ngt_link_owner" to "owner"
        val h = harness(router = router)

        h.viewModel.pair("netgrip://pair?u=https%3A%2F%2Frouter.local&t=ngt_link_owner&n=casa")
        h.viewModel.acceptPairPrompt()
        testScheduler.advanceUntilIdle()

        val mint = router.seen.single { it.path == "/api/tokens" && it.method == HttpMethod.Post }
        assertEquals("Bearer ngt_link_owner", mint.auth)
        assertEquals("ngt_link_owner", h.vault.data.values.single())
        assertTrue(h.storage.data.values.none { it == "ngt_link_owner" }, "el owner sale del almacen normal")
        val api = assertNotNull(h.viewModel.api)
        assertEquals("owner", h.viewModel.authRole)

        router.seen.clear()
        api.board()
        assertEquals("viewer", router.roleOf(router.seen.single().auth))
        assertIs<ApiResult.Ok<*>>(api.reboot())
        assertEquals(1, h.unlocker.calls)
        assertEquals("Bearer ngt_link_owner", h.writes("/api/reboot").single().auth)
    }

    @Test
    fun aSavedOwnerTokenFromBeforeIsMigratedOnStart() = runTokens {
        val router = FakeRouter()
        router.tokens["phone"] = "ngt_old_owner" to "owner"
        val storage = TokenStorage()
        storage.data["token.device.$deviceId"] = "ngt_old_owner"
        SiteStore(storage).save(
            SavedSites(
                networks = listOf(SavedNetwork("net-casa", "Casa", listOf(SavedDevice(id = deviceId, url = url, tokenRole = "owner")))),
                currentNetworkId = "net-casa",
                currentDeviceId = deviceId,
            ),
        )
        val h = harness(router = router, storage = storage)

        h.viewModel.autoRestore()
        testScheduler.advanceUntilIdle()

        assertEquals(UiState.Ready, h.viewModel.uiState)
        assertEquals("ngt_old_owner", h.vault.data.values.single())
        val viewer = assertNotNull(storage.data["token.device.$deviceId"])
        assertEquals("viewer", router.roleOf("Bearer $viewer"))
        assertEquals(DeviceAccess.TOKENS_PROTECTED, h.viewModel.access)
    }

    @Test
    fun theFleetSyncNeverPromptsForTheLock() = runTokens {
        val h = harness()
        login(h)
        val api = assertNotNull(h.viewModel.api)
        h.viewModel.onAppBackground()

        assertEquals(ApiResult.Cancelled, api.fleetPair(listOf("node-1"), "netgrip-mobile-test"))
        assertEquals(0, h.unlocker.calls)
        assertTrue(h.writes("/api/fleet/pair").isEmpty())
    }
}
