package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.EndpointProbe
import dev.gnacho.netgrip.core.network.EndpointProbeResult
import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.dto.FleetNodeDto
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.OwnerVault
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
import io.ktor.http.encodeURLParameter
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemStorage : SecureStorage {
    val data = mutableMapOf<String, String>()
    override suspend fun save(key: String, value: String) { data[key] = value }
    override suspend fun read(key: String): String? = data[key]
    override suspend fun delete(key: String) { data.remove(key) }
}

private class MemVault : OwnerVault {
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

private class CountingUnlocker(var result: UnlockResult = UnlockResult.Ok) : DeviceUnlocker {
    var calls = 0
    override suspend fun unlock(title: String, subtitle: String): UnlockResult {
        calls++
        return result
    }
}

private class DirectProbe : EndpointProbe {
    override suspend fun probe(baseUrl: String): EndpointProbeResult =
        EndpointProbeResult.Resolved(baseUrl.trim().trimEnd('/'))
}

private data class Hit(val host: String, val method: HttpMethod, val path: String, val auth: String?, val cookie: String?, val body: String) {
    val json: JsonObject get() = Json.parseToJsonElement(body.ifBlank { "{}" }).jsonObject
}

/**
 * Un router de la flota simulada. [viewerPair] dice si el panel ya acepta un
 * token viewer en POST /api/fleet/pair (netgrip#1495); [supportsManager] si
 * manda `manager`/`self` y sirve claim/handover.
 */
private class Node(
    val id: String,
    val name: String,
    val host: String,
    var manager: Boolean = false,
    var managedBy: String = "",
    val viewerPair: Boolean = true,
    val supportsManager: Boolean = true,
) {
    val url get() = "https://$host"
    val address get() = url
    val tokens = mutableMapOf<String, Pair<String, String>>()
    var members: List<String> = emptyList()
    var claimCode: String? = null
    var counter = 0
    /** Apagado: cualquier peticion falla como si no hubiera red. */
    var down = false
    /** El maestro recibe la peticion por la puerta remota (#149). */
    var remote = false
    /** Maestro que lo sustituyo tras un takeover (superseded_by). */
    var supersededBy = ""
    /** Miembros que esperan su contrasena tras un takeover. */
    val needsPassword = mutableSetOf<String>()
    var claimFrom = ""
    /** Peers que este maestro no ve por baliza: /api/fleet/adopt los rechaza. */
    val undiscovered = mutableSetOf<String>()

    fun mint(name: String, role: String): String {
        counter++
        val plain = "ngt_${id}_${role}_$counter"
        tokens[name] = plain to role
        return plain
    }

    fun roleOf(auth: String?, cookie: String?): String? {
        auth?.removePrefix("Bearer ")?.let { bearer -> tokens.values.firstOrNull { it.first == bearer }?.let { return it.second } }
        return if (cookie?.contains("sess") == true) "owner" else null
    }
}

private class Fleet(vararg nodes: Node) {
    val nodes = nodes.toList()
    val hits = mutableListOf<Hit>()

    fun byId(id: String) = nodes.first { it.id == id }
    fun byHost(host: String) = nodes.first { it.host == host }
    fun writes(path: String, host: String? = null) =
        hits.filter { it.path == path && it.method != HttpMethod.Get && (host == null || it.host == host) }

    fun engine(scope: TestScope): MockEngine {
        val config = MockEngineConfig()
        config.dispatcher = StandardTestDispatcher(scope.testScheduler)
        config.addHandler { request -> handle(request) }
        return MockEngine(config)
    }

    private fun ref(node: Node) = """{"id":"${node.id}","name":"${node.name}","address":"${node.address}"}"""

    private fun fleetJson(node: Node): String {
        val manager = node.managedBy.takeIf { it.isNotBlank() }?.let { byId(it) }
        // Un miembro ve la lista que le sincroniza el maestro.
        val members = (if (node.members.isEmpty() && manager != null) manager.members else node.members)
            .filter { it != node.id }.map { byId(it) }
        val list = (members + listOfNotNull(manager?.takeIf { it !in members })).joinToString(",") {
            """{"id":"${it.id}","name":"${it.name}","address":"${it.address}","reachable":${!it.down},"manager":${it == manager},"needs_password":${it.id in node.needsPassword}}"""
        }
        if (!node.supportsManager) return """{"nodes":[$list],"can_manage":${node.manager},"managed_by":"${node.managedBy}"}"""
        val managerRef = when {
            node.manager -> ref(node)
            manager != null -> ref(manager)
            else -> "null"
        }
        val superseded = node.supersededBy.takeIf { it.isNotBlank() }?.let { ",\"superseded_by\":${ref(byId(it))}" }.orEmpty()
        return """{"nodes":[$list],"can_manage":${node.manager},"managed_by":"${node.managedBy}","manager":$managerRef,"self":${ref(node)}$superseded}"""
    }

    /**
     * POST /api/fleet/adopt: solo peers vistos por baliza. El maestro entra en
     * el peer con la contrasena que le llega: aqui vale `pw-<id>`.
     */
    private fun MockRequestHandleScope.adopt(node: Node, role: String?, hit: Hit, json: io.ktor.http.Headers) = run {
        if (!node.manager || role != "owner") {
            return@run respond("""{"error":"not the manager"}""", HttpStatusCode.Forbidden, json)
        }
        val id = hit.json["id"]!!.jsonPrimitive.content
        if (id in node.undiscovered) {
            return@run respond("""{"error":"peer not discovered"}""", HttpStatusCode.BadRequest, json)
        }
        if (hit.json["password"]?.jsonPrimitive?.content != "pw-$id") {
            return@run respond("""{"error":"login failed"}""", HttpStatusCode.BadRequest, json)
        }
        val peer = byId(id)
        peer.manager = false
        peer.managedBy = node.id
        node.members = (node.members + id).distinct()
        respond("""{"status":"adopted"}""", HttpStatusCode.OK, json)
    }

    private fun MockRequestHandleScope.handle(request: HttpRequestData) = run {
        val host = request.url.host
        val node = byHost(host)
        val path = request.url.encodedPath
        val auth = request.headers[HttpHeaders.Authorization]
        val cookie = request.headers[HttpHeaders.Cookie]
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        val hit = Hit(host, request.method, path, auth, cookie, body)
        hits += hit
        if (node.down) throw kotlinx.io.IOException("$host is down")
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val role = node.roleOf(auth, cookie)
        fun forbidden(message: String) = respond("""{"error":"$message"}""", HttpStatusCode.Forbidden, json)
        if (role == "viewer" && request.method != HttpMethod.Get && path != "/api/fleet/pair") {
            return@run forbidden("viewer token: read only")
        }
        when {
            path == "/api/login" -> respond("", HttpStatusCode.NoContent, headersOf(HttpHeaders.SetCookie, "__Secure-netgrip_session=sess; Path=/"))
            path == "/api/logout" -> respond("", HttpStatusCode.NoContent)
            path == "/api/whoami" ->
                if (role == null) respond("", HttpStatusCode.Unauthorized) else respond("""{"role":"$role"}""", HttpStatusCode.OK, json)
            path == "/api/tokens" && request.method == HttpMethod.Post -> {
                val name = hit.json["name"]!!.jsonPrimitive.content
                val tokenRole = hit.json["role"]!!.jsonPrimitive.content
                val plain = node.mint(name, tokenRole)
                respond("""{"name":"$name","role":"$tokenRole","token":"$plain"}""", HttpStatusCode.OK, json)
            }
            path == "/api/tokens" && request.method == HttpMethod.Get -> {
                if (role == null) return@run respond("", HttpStatusCode.Unauthorized)
                val list = node.tokens.entries.joinToString(",") { (name, token) -> """{"name":"$name","role":"${token.second}"}""" }
                respond("""{"tokens":[$list]}""", HttpStatusCode.OK, json)
            }
            path.startsWith("/api/tokens/") && request.method == HttpMethod.Delete -> {
                node.tokens.remove(path.removePrefix("/api/tokens/"))
                respond("", HttpStatusCode.NoContent)
            }
            path == "/api/fleet/adopt" -> adopt(node, role, hit, json)
            // Alta directa (handleFleetAdd): guarda el nodo sin entrar en el
            // router y sin mirar ninguna contrasena.
            path == "/api/fleet" && request.method == HttpMethod.Post -> {
                if (!node.manager || role != "owner") return@run forbidden("not the manager")
                val id = hit.json["id"]?.jsonPrimitive?.content.orEmpty()
                val name = hit.json["name"]?.jsonPrimitive?.content.orEmpty()
                val address = hit.json["address"]?.jsonPrimitive?.content.orEmpty()
                if (id.isBlank() || name.isBlank() || address.isBlank()) {
                    return@run respond("""{"error":"id, name and address required"}""", HttpStatusCode.BadRequest, json)
                }
                node.members = (node.members + id).distinct()
                respond("""{"status":"added"}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet" && request.method == HttpMethod.Delete -> {
                if (!node.manager || role != "owner") return@run forbidden("not the manager")
                val id = hit.json["id"]!!.jsonPrimitive.content
                node.members = node.members - id
                respond("""{"status":"deleted"}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet" -> respond(fleetJson(node), HttpStatusCode.OK, json)
            path == "/api/fleet/pair" -> {
                val wanted = hit.json["role"]?.jsonPrimitive?.content.orEmpty().ifBlank { "owner" }
                if (!node.manager) return@run forbidden("not the fleet manager")
                if (role == null) return@run respond("", HttpStatusCode.Unauthorized)
                if (role == "viewer" && (!node.viewerPair || wanted != "viewer")) return@run forbidden("viewer token: read only")
                val name = hit.json["name"]!!.jsonPrimitive.content
                val ids = hit.json["ids"]?.jsonArray?.map { it.jsonPrimitive.content } ?: node.members
                val rows = ids.joinToString(",") { id ->
                    val member = byId(id)
                    // Tras un takeover el miembro sigue al viejo: no hay token.
                    if (id in node.needsPassword) {
                        return@joinToString """{"id":"$id","name":"${member.name}","address":"${member.address}","error":"needs its password"}"""
                    }
                    val token = member.mint(name, wanted)
                    val link = "netgrip://pair?u=${member.url.encodeURLParameter()}&t=$token&n=${name.encodeURLParameter()}"
                    """{"id":"$id","name":"${member.name}","address":"${member.address}","link":"$link"}"""
                }
                respond("""{"nodes":[$rows]}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet/claim" -> {
                if (!node.supportsManager) return@run respond("""{"error":"not found"}""", HttpStatusCode.NotFound, json)
                if (role != "owner") return@run forbidden("owner only")
                if (node.manager) return@run respond("""{"error":"already the manager"}""", HttpStatusCode.Conflict, json)
                node.claimCode = "CODE-${node.id}"
                node.claimFrom = hit.json["from_address"]?.jsonPrimitive?.content.orEmpty()
                respond("""{"code":"${node.claimCode}","expires_in":600,"from_address":""}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet/claim/confirm" -> {
                if (role != "owner") return@run forbidden("owner only")
                if (hit.json["code"]?.jsonPrimitive?.content != node.claimCode) return@run forbidden("invalid code")
                node.manager = true
                node.claimCode = null
                respond("""{"status":"manager"}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet/handover" -> {
                if (!node.manager || role != "owner") return@run forbidden("not the manager")
                val password = hit.json["self_password"]?.jsonPrimitive?.content.orEmpty()
                if (password.isNotEmpty() && password != "rootpw") {
                    return@run respond("""{"error":"self_password is not this router's root password"}""", HttpStatusCode.BadRequest, json)
                }
                val target = byId(hit.json["to_id"]!!.jsonPrimitive.content)
                if (hit.json["code"]?.jsonPrimitive?.content != target.claimCode) {
                    return@run respond(
                        """{"error":"peer rejected the code","problem":"code_rejected","peer_status":403}""",
                        HttpStatusCode.BadGateway,
                        json,
                    )
                }
                target.manager = true
                target.managedBy = ""
                target.claimCode = null
                target.members = node.members.filter { it != target.id } + node.id
                node.manager = false
                node.managedBy = target.id
                node.members = node.members.filter { it != target.id }
                respond("""{"status":"handed_over","manager":${ref(target)},"imported":${target.members.size}}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet/takeover" -> {
                if (role != "owner") return@run forbidden("owner only")
                if (node.manager) return@run respond("""{"error":"this node already manages the fleet"}""", HttpStatusCode.Conflict, json)
                val old = node.managedBy.takeIf { it.isNotBlank() }?.let { byId(it) }
                    ?: return@run respond("""{"error":"nobody manages this fleet: confirm the claim instead"}""", HttpStatusCode.Conflict, json)
                if (!old.down) {
                    return@run respond("""{"error":"the fleet manager answers: hand the fleet over from it instead"}""", HttpStatusCode.Conflict, json)
                }
                if (hit.json["code"]?.jsonPrimitive?.content != node.claimCode || node.claimFrom != old.address) return@run forbidden("invalid code")
                val typed = hit.json["confirm"]?.jsonPrimitive?.content.orEmpty().trim().lowercase()
                if (typed != old.name.lowercase() && typed != old.id.lowercase()) {
                    return@run respond("""{"error":"type the current manager's name to confirm the takeover"}""", HttpStatusCode.BadRequest, json)
                }
                node.manager = true
                node.managedBy = ""
                node.claimCode = null
                node.members = old.members.filter { it != node.id }
                node.needsPassword.addAll(node.members)
                old.supersededBy = node.id
                respond(
                    """{"status":"manager","manager":${ref(node)},"previous":${ref(old)},"needs_password":${node.needsPassword.size}}""",
                    HttpStatusCode.OK,
                    json,
                )
            }
            path == "/api/fleet/address" -> {
                if (node.remote) {
                    return@run respond("""{"error":"not available from outside: connect at home to do this"}""", HttpStatusCode.Forbidden, json)
                }
                if (!node.manager || role != "owner") return@run forbidden("not the manager")
                val id = hit.json["id"]!!.jsonPrimitive.content
                if (id !in node.members) return@run respond("""{"error":"fleet node not found"}""", HttpStatusCode.NotFound, json)
                val member = byId(id)
                // AuthorizeFleetNode entra en el router: apagado, 502.
                if (member.down) {
                    return@run respond("""{"error":"unreachable","problem":"unreachable"}""", HttpStatusCode.BadGateway, json)
                }
                val password = hit.json["password"]?.jsonPrimitive?.content.orEmpty()
                val token = member.tokens.values.firstOrNull { it.first == password }
                if (password != "pw-$id" && token?.second != "owner") {
                    return@run respond("""{"error":"wrong password","problem":"wrong_password"}""", HttpStatusCode.BadRequest, json)
                }
                member.managedBy = node.id
                node.needsPassword.remove(id)
                respond("""{"status":"taken_over"}""", HttpStatusCode.OK, json)
            }
            path == "/api/fleet/leave" -> {
                if (role != "owner") return@run forbidden("owner only")
                if (node.manager && node.supersededBy.isBlank()) {
                    return@run respond("""{"error":"this node manages its fleet: hand it over instead"}""", HttpStatusCode.Conflict, json)
                }
                val successor = node.supersededBy
                node.manager = false
                node.managedBy = successor
                node.supersededBy = ""
                node.members = emptyList()
                respond("""{"status":"member","managed_by":"$successor"}""", HttpStatusCode.OK, json)
            }
            else -> respond("{}", HttpStatusCode.OK, json)
        }
    }
}

/**
 * Flota con maestro (#121): los nodos entran solos con un viewer, pasan a
 * owner al desbloquear el movil y el maestro se ve y se cambia con dos
 * confirmaciones.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FleetManagerTest {

    private class Harness(
        val storage: MemStorage,
        val vault: MemVault,
        val unlocker: CountingUnlocker,
        val fleet: Fleet,
        val viewModel: SessionViewModel,
        val access: OwnerAccess,
    )

    private fun TestScope.harness(fleet: Fleet): Harness {
        val storage = MemStorage()
        val vault = MemVault()
        val unlocker = CountingUnlocker()
        val clock = longArrayOf(0L)
        val access = OwnerAccess(storage, vault, nowMillis = { clock[0] })
        val engine = fleet.engine(this)
        val viewModel = SessionViewModel(
            storage = storage,
            ownerAccess = access,
            endpointProbe = DirectProbe(),
            apiFactory = { baseUrl, _: CertificatePin? -> NetGripApi(engine, baseUrl) },
        )
        viewModel.bindUnlocker(unlocker)
        return Harness(storage, vault, unlocker, fleet, viewModel, access)
    }

    private fun TestScope.login(h: Harness, node: Node) {
        h.viewModel.login(node.url, "root", "secret")
        testScheduler.advanceUntilIdle()
        assertEquals(UiState.Ready, h.viewModel.uiState)
    }

    private fun run(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun deviceOf(node: Node) = SiteRules.deviceId(node.url)
    private fun refOf(node: Node) = FleetRefDto(node.id, node.name, node.address)

    /** Maestro m con los miembros a y b (b aun fuera de la flota). */
    private fun managedFleet(viewerPair: Boolean = true, supportsManager: Boolean = true): Triple<Node, Node, Node> {
        val m = Node("m-id", "maestro", "m.example.net", manager = true, viewerPair = viewerPair, supportsManager = supportsManager)
        val a = Node("a-id", "salon", "a.example.net", managedBy = "m-id", supportsManager = supportsManager)
        val b = Node("b-id", "garaje", "b.example.net", managedBy = "m-id", supportsManager = supportsManager)
        m.members = listOf("a-id")
        a.members = emptyList()
        b.members = emptyList()
        return Triple(m, a, b)
    }

    // --- #128: olvidar la flota entera y alta en la flota desde el movil ---

    @Test
    fun forgettingANetworkRevokesThisPhoneOnEveryRouterAndAnOfflineOneDoesNotStopIt() = run {
        val (m, a, b) = managedFleet()
        m.members = listOf("a-id", "b-id")
        val h = harness(Fleet(m, a, b))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        assertEquals(3, network.devices.size)
        // El router renombra el token de flota si ya existia (-2..-9), y en
        // los routers hay tokens de otros moviles que no se tocan.
        val fleetViewer = a.tokens.keys.single { it.endsWith("-ro") }
        a.tokens["$fleetViewer-2"] = "ngt_old" to "viewer"
        a.tokens["otro-movil"] = "ngt_other" to "owner"
        m.tokens["otro-movil"] = "ngt_other_m" to "owner"
        assertTrue(m.tokens.size > 1 && b.tokens.isNotEmpty())
        b.down = true
        h.fleet.hits.clear()

        h.viewModel.forgetNetwork(network.id)
        testScheduler.advanceUntilIdle()

        assertEquals(setOf("otro-movil"), m.tokens.keys, "en el maestro no queda nada de este movil")
        assertEquals(setOf("otro-movil"), a.tokens.keys, "ni en el miembro, sufijos incluidos")
        assertTrue(b.tokens.isNotEmpty(), "el apagado sigue con su permiso")
        val deletes = h.fleet.hits.filter { it.method == HttpMethod.Delete && it.path.startsWith("/api/tokens/") }
        assertEquals(m.host, deletes.last().host, "el maestro se revoca el ultimo")
        assertEquals(1, h.unlocker.calls, "el bloqueo se pide una sola vez")
        assertNull(h.viewModel.sites.network(network.id))
        val ids = network.devices.map { it.id }
        assertTrue(h.storage.data.keys.none { key -> ids.any { key.contains(it) } }, "sin credenciales locales")
        assertTrue(h.vault.data.keys.none { key -> ids.any { key.contains(it) } }, "sin owner en el almacen")
        assertTrue(h.access.awaitingOwner().isEmpty())
        val notice = assertNotNull(h.viewModel.forgetNotice)
        assertEquals(1, notice.failed)
        assertNull(h.viewModel.forgettingNetworkId)
    }

    @Test
    fun cancellingTheUnlockStillForgetsTheNetworkAndCountsTheRouters() = run {
        val (m, a, _) = managedFleet()
        val h = harness(Fleet(m, a))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        h.unlocker.result = UnlockResult.Cancelled

        h.viewModel.forgetNetwork(network.id)
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.unlocker.calls, "cancelado una vez, no se vuelve a pedir")
        assertNull(h.viewModel.sites.network(network.id))
        assertEquals(2, h.viewModel.forgetNotice?.failed)
    }

    @Test
    fun theTypedNetworkNameConfirmsForgetting() {
        assertTrue(SiteRules.forgetConfirmMatches("  Casa ", "casa"))
        assertTrue(!SiteRules.forgetConfirmMatches("", ""))
        assertTrue(!SiteRules.forgetConfirmMatches("cas", "casa"))
    }

    @Test
    fun addingARouterOutsideTheFleetAsksTheManagerToAdoptItWithTheTypedPassword() = run {
        val (m, a, _) = managedFleet()
        // Router suelto en modo router: se presenta como maestro de una flota vacia.
        val solo = Node("s-id", "taller", "s.example.net", manager = true)
        val h = harness(Fleet(m, a, solo))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        h.fleet.hits.clear()

        val result = h.viewModel.connectDevice(solo.url, "root", "pw-s-id", networkId = network.id)
        testScheduler.advanceUntilIdle()

        assertIs<ConnectResult.Ok>(result)
        val adopt = h.fleet.writes("/api/fleet/adopt", m.host).single()
        assertEquals("s-id", adopt.json["id"]!!.jsonPrimitive.content)
        assertEquals("s.example.net", adopt.json["address"]!!.jsonPrimitive.content)
        assertEquals("pw-s-id", adopt.json["password"]!!.jsonPrimitive.content, "la contrasena recien escrita")
        assertEquals("owner", m.roleOf(adopt.auth, adopt.cookie))
        assertEquals("m-id", solo.managedBy)
        val saved = assertNotNull(h.viewModel.sites.network(network.id))
        assertEquals(deviceOf(m), saved.fleetManagerId, "el principal no cambia")
        assertEquals("s-id", h.viewModel.sites.device(deviceOf(solo))?.fleetNodeId)
        assertTrue(h.storage.data.values.none { it.contains("pw-s-id") }, "la contrasena no se guarda")
        assertTrue(h.vault.data.values.none { it.contains("pw-s-id") })
        assertNull(h.viewModel.fleetJoinNotice)
    }

    @Test
    fun aRouterTheManagerDoesNotSeeByBeaconIsAddedDirectly() = run {
        val (m, a, _) = managedFleet()
        val solo = Node("s-id", "taller", "s.example.net", manager = true)
        m.undiscovered += "s-id"
        val h = harness(Fleet(m, a, solo))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        h.fleet.hits.clear()

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(solo.url, "root", "pw-s-id", networkId = network.id))
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.fleet.writes("/api/fleet/adopt", m.host).size)
        val add = h.fleet.writes("/api/fleet", m.host).single()
        assertEquals(HttpMethod.Post, add.method)
        assertEquals("s-id", add.json["id"]!!.jsonPrimitive.content)
        assertNull(add.json["password"], "el alta sin comprobar no lleva la contrasena")
        val authorize = h.fleet.writes("/api/fleet/address", m.host).single()
        assertEquals("pw-s-id", authorize.json["password"]!!.jsonPrimitive.content)
        assertEquals("s.example.net", authorize.json["address"]!!.jsonPrimitive.content)
        assertEquals("m-id", solo.managedBy)
        assertTrue("s-id" in m.members)
        assertEquals("s-id", h.viewModel.sites.device(deviceOf(solo))?.fleetNodeId)
        assertTrue(h.storage.data.values.none { it.contains("pw-s-id") }, "la contrasena no se guarda")
        assertTrue(h.vault.data.values.none { it.contains("pw-s-id") })
        assertNull(h.viewModel.fleetJoinNotice)
    }

    @Test
    fun aWrongPasswordOnTheDirectAddRemovesTheNodeAndKeepsTheRouterOnThePhone() = run {
        val (m, a, _) = managedFleet()
        val solo = Node("s-id", "taller", "s.example.net", manager = true)
        m.undiscovered += "s-id"
        val h = harness(Fleet(m, a, solo))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        h.fleet.hits.clear()

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(solo.url, "root", "clave-mala-123", networkId = network.id))
        testScheduler.advanceUntilIdle()

        val steps = h.fleet.hits.filter { it.host == m.host && it.path in setOf("/api/fleet", "/api/fleet/address") && it.method != HttpMethod.Get }
        assertEquals(
            listOf(HttpMethod.Post to "/api/fleet", HttpMethod.Post to "/api/fleet/address", HttpMethod.Delete to "/api/fleet"),
            steps.map { it.method to it.path },
        )
        assertEquals("s-id", steps.last().json["id"]!!.jsonPrimitive.content)
        assertTrue("s-id" !in m.members, "sin nodo roto en la flota")
        assertEquals("", solo.managedBy)
        assertNotNull(h.viewModel.fleetJoinNotice)
        assertNotNull(h.viewModel.sites.device(deviceOf(solo)), "queda en el movil")
        assertEquals(deviceOf(m), h.viewModel.sites.network(network.id)?.fleetManagerId)
        assertTrue(h.storage.data.values.none { it.contains("clave-mala-123") })
        assertTrue(h.vault.data.values.none { it.contains("clave-mala-123") })
    }

    @Test
    fun awayFromHomeTheDirectAddSaysSoInsteadOfBlamingPermissions() = run {
        val (m, a, _) = managedFleet()
        val solo = Node("s-id", "taller", "s.example.net", manager = true)
        m.undiscovered += "s-id"
        val h = harness(Fleet(m, a, solo))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        m.remote = true
        h.fleet.hits.clear()

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(solo.url, "root", "pw-s-id", networkId = network.id))
        testScheduler.advanceUntilIdle()

        val notice = assertNotNull(h.viewModel.fleetJoinNotice)
        assertTrue("Esto solo se puede hacer conectado a la red de casa del router" in notice, notice)
        assertTrue("propietario" !in notice, notice)
        // El alta a medias se deshace igual que con una clave mala.
        assertTrue("s-id" !in m.members, "sin nodo roto en la flota")
        assertNotNull(h.viewModel.sites.device(deviceOf(solo)), "queda en el movil")
    }

    @Test
    fun whenTheManagerIsDownTheRouterStaysOnThePhoneWithANotice() = run {
        val (m, a, _) = managedFleet()
        val solo = Node("s-id", "taller", "s.example.net", manager = true)
        val h = harness(Fleet(m, a, solo))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        m.down = true

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(solo.url, "root", "pw-s-id", networkId = network.id))
        testScheduler.advanceUntilIdle()

        assertNotNull(h.viewModel.fleetJoinNotice)
        assertNotNull(h.viewModel.sites.device(deviceOf(solo)), "queda en el movil")
        assertEquals(deviceOf(m), h.viewModel.sites.network(network.id)?.fleetManagerId, "sin pisar el principal")
        assertEquals("", solo.managedBy)
    }

    @Test
    fun addingTheManagerItselfAdoptsNothing() = run {
        val (m, a, _) = managedFleet()
        val h = harness(Fleet(m, a))
        login(h, m)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        h.fleet.hits.clear()

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(m.url, "root", "pw-m-id", networkId = network.id))
        testScheduler.advanceUntilIdle()

        assertTrue(h.fleet.hits.none { it.path == "/api/fleet/adopt" || (it.path == "/api/fleet" && it.method == HttpMethod.Post) })
        assertNull(h.viewModel.fleetJoinNotice)
    }

    @Test
    fun addingARouterToANetworkWithoutManagerAdoptsNothing() = run {
        val x = Node("x-id", "ap1", "x.example.net")
        val y = Node("y-id", "ap2", "y.example.net")
        val h = harness(Fleet(x, y))
        login(h, x)
        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        assertEquals("", network.fleetManagerId)
        h.fleet.hits.clear()

        assertIs<ConnectResult.Ok>(h.viewModel.connectDevice(y.url, "root", "pw-y-id", networkId = network.id))
        testScheduler.advanceUntilIdle()

        assertTrue(h.fleet.hits.none { it.path == "/api/fleet/adopt" || (it.path == "/api/fleet" && it.method == HttpMethod.Post) })
        assertEquals(2, h.viewModel.sites.network(network.id)?.devices?.size)
        assertNull(h.viewModel.fleetJoinNotice)
    }

    @Test
    fun theBackgroundSyncImportsNewNodesWithAViewerAndNoUnlock() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        // Un nodo nuevo en la flota mientras la app esta abierta.
        m.members = listOf("a-id", "b-id")
        h.fleet.hits.clear()

        h.viewModel.syncFleet()
        testScheduler.advanceUntilIdle()

        val pair = h.fleet.writes("/api/fleet/pair", m.host).single()
        assertEquals("viewer", pair.json["role"]!!.jsonPrimitive.content)
        assertEquals(listOf("b-id"), pair.json["ids"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("viewer", m.roleOf(pair.auth, pair.cookie), "va con la credencial de lectura")
        assertTrue(pair.json["name"]!!.jsonPrimitive.content.endsWith("-ro"))
        assertEquals("true", pair.json["replace"]?.jsonPrimitive?.content, "sustituye su token, no apila -2 (netgrip-mobile#125)")
        assertTrue(Regex("^netgrip-mobile-[0-9a-f]{8}-ro$").matches(pair.json["name"]!!.jsonPrimitive.content), "8 hex en instalaciones nuevas")
        assertEquals(0, h.unlocker.calls, "nunca pide el bloqueo")
        val saved = assertNotNull(h.viewModel.sites.device(deviceOf(b)))
        assertEquals("viewer", saved.tokenRole)
        assertEquals("viewer", b.roleOf("Bearer ${h.storage.data["token.device.${deviceOf(b)}"]}", null))
        assertEquals(setOf(deviceOf(a), deviceOf(b)), h.access.awaitingOwner())
        assertTrue(h.vault.data.keys.none { it.contains(deviceOf(b)) }, "todavia sin owner")
    }

    @Test
    fun anOldServerThatRefusesViewerPairingFallsBackAndDoesNotRetryEveryMinute() = run {
        val (m, a, b) = managedFleet(viewerPair = false, supportsManager = false)
        val h = harness(Fleet(m, a, b))
        login(h, m)
        m.members = listOf("a-id", "b-id")
        h.fleet.hits.clear()

        h.viewModel.syncFleet()
        testScheduler.advanceUntilIdle()
        h.viewModel.syncFleet()
        testScheduler.advanceUntilIdle()

        val pairs = h.fleet.writes("/api/fleet/pair", m.host)
        assertEquals(1, pairs.size, "el 403 al viewer se recuerda")
        assertEquals("viewer", pairs.single().json["role"]!!.jsonPrimitive.content)
        // El owner esta bloqueado: no sale ninguna peticion ni se pide nada.
        assertEquals(0, h.unlocker.calls)
        val saved = assertNotNull(h.viewModel.sites.device(deviceOf(b)), "entra con su direccion")
        assertNull(h.storage.data["token.device.${deviceOf(b)}"])
        assertTrue(deviceOf(b) in h.access.awaitingOwner())
        assertEquals("", saved.tokenRole)
    }

    @Test
    fun unlockingThePhoneUpgradesTheMembersToOwnerWithoutASecondPrompt() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        assertEquals(setOf(deviceOf(a)), h.access.awaitingOwner())
        h.fleet.hits.clear()

        val api = assertNotNull(h.viewModel.api)
        assertIs<ApiResult.Ok<*>>(api.reboot())
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.unlocker.calls, "un solo aviso: el de la escritura")
        val pair = h.fleet.writes("/api/fleet/pair", m.host).single()
        assertEquals("owner", pair.json["role"]!!.jsonPrimitive.content)
        assertEquals("owner", m.roleOf(pair.auth, pair.cookie))
        assertEquals("true", pair.json["replace"]?.jsonPrimitive?.content, "sustituye su token, no apila -2 (netgrip-mobile#125)")
        val owner = assertNotNull(h.vault.data["owner.device.${deviceOf(a)}"], "el owner va al almacen protegido")
        assertEquals("owner", a.roleOf("Bearer $owner", null))
        assertTrue(h.storage.data.keys.none { it == "owner.device.${deviceOf(a)}" })
        assertTrue(h.access.awaitingOwner().isEmpty())
    }

    @Test
    fun aWriteToAMemberWithoutOwnerUnlocksUpgradesAndThenWrites() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        assertIs<ConnectResult.Ok>(h.viewModel.switchToDevice(deviceOf(a)))
        testScheduler.advanceUntilIdle()
        h.fleet.hits.clear()

        val api = assertNotNull(h.viewModel.api)
        assertEquals(deviceOf(a), h.viewModel.currentDevice?.id)
        assertIs<ApiResult.Ok<*>>(api.reboot())
        testScheduler.advanceUntilIdle()

        assertEquals(1, h.unlocker.calls)
        val order = h.fleet.hits.filter { it.method != HttpMethod.Get && it.path in setOf("/api/fleet/pair", "/api/reboot") }
        assertEquals(listOf(m.host to "/api/fleet/pair", a.host to "/api/reboot"), order.map { it.host to it.path }.distinct())
        val reboot = h.fleet.writes("/api/reboot", a.host).single()
        assertEquals("owner", a.roleOf(reboot.auth, reboot.cookie))
    }

    @Test
    fun pairingAMemberFirstFindsTheManagerAddsItAndOffersToSignIn() = run {
        val (m, a, b) = managedFleet()
        a.members = emptyList()
        val h = harness(Fleet(m, a, b))
        login(h, a)

        val network = assertNotNull(h.viewModel.sites.currentNetwork)
        assertEquals(deviceOf(m), network.fleetManagerId, "la pildora Maestro va en m")
        assertEquals(deviceOf(m), h.viewModel.fleetManagerId)
        val manager = assertNotNull(h.viewModel.sites.device(deviceOf(m)))
        assertEquals("m-id", manager.fleetNodeId)
        assertEquals(deviceOf(m), h.viewModel.managerOffer?.deviceId)
        assertTrue(h.fleet.writes("/api/fleet/pair").isEmpty(), "sin sesion en el maestro no se pide nada")
    }

    // Un miembro no sale en su propia lista ni lista al maestro como nodo:
    // sincronizar estando dentro de el no puede marcar a nadie como retirado.
    private suspend fun TestScope.syncFromAMemberFlagsNobody(supportsManager: Boolean) {
        val (m, a, b) = managedFleet(supportsManager = supportsManager)
        m.members = listOf("a-id", "b-id")
        val h = harness(Fleet(m, a, b))
        login(h, m)
        login(h, a)

        h.viewModel.syncFleet()
        testScheduler.advanceUntilIdle()

        listOf(m, a, b).forEach { node ->
            assertNotNull(h.viewModel.sites.device(deviceOf(node)), "${node.name} sigue guardado")
            assertNull(h.viewModel.pairIssues[deviceOf(node)], "${node.name} no se marca como retirado")
        }
    }

    @Test
    fun syncingFromAMemberDoesNotFlagItselfAsGone() = run { syncFromAMemberFlagsNobody(supportsManager = true) }

    @Test
    fun syncingFromAMemberOfAnOldPanelDoesNotFlagItselfAsGone() = run { syncFromAMemberFlagsNobody(supportsManager = false) }

    // Solo el principal se identifica con contrasena. Un miembro que pierde
    // su token (revocado, cierre de sesion) lo pide al maestro al abrirlo, sin
    // pasar por el login ni por el bloqueo del movil.
    @Test
    fun openingAMemberWithoutASessionAsksTheManagerInsteadOfTheLogin() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        assertNotNull(h.viewModel.sites.device(deviceOf(a)))
        a.tokens.clear()
        h.fleet.hits.clear()

        val result = h.viewModel.switchToDevice(deviceOf(a))
        testScheduler.advanceUntilIdle()

        assertEquals(ConnectResult.Ok, result)
        val pair = h.fleet.writes("/api/fleet/pair", m.host).single()
        assertEquals("viewer", pair.json["role"]!!.jsonPrimitive.content)
        assertEquals(listOf("a-id"), pair.json["ids"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(0, h.unlocker.calls)
        assertEquals("true", pair.json["replace"]?.jsonPrimitive?.content, "sustituye su token, no apila -2 (netgrip-mobile#125)")
        assertEquals("viewer", a.roleOf("Bearer ${h.storage.data["token.device.${deviceOf(a)}"]}", null))
        assertTrue(deviceOf(a) in h.access.awaitingOwner(), "el owner llega en el siguiente desbloqueo")
        assertEquals(deviceOf(a), h.viewModel.sites.currentDeviceId)
    }

    @Test
    fun openingAMemberFallsBackToTheLoginWhenTheManagerHasNoSessionEither() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        a.tokens.clear()
        m.tokens.clear()

        val result = h.viewModel.switchToDevice(deviceOf(a))
        testScheduler.advanceUntilIdle()

        assertTrue(result is ConnectResult.Failure, "sin maestro con sesion toca la contrasena: $result")
        assertNull(h.storage.data["token.device.${deviceOf(a)}"])
    }

    @Test
    fun theManagerOnTheGatewayIsSelf() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        assertEquals(deviceOf(m), h.viewModel.sites.currentNetwork?.fleetManagerId)
        assertNull(h.viewModel.managerOffer)
    }

    @Test
    fun changingTheManagerClaimsOnTheNewOneAndHandsOverOnTheOld() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.fleet.hits.clear()

        h.viewModel.beginManagerChange(refOf(a), refOf(m))
        assertTrue(h.fleet.hits.isEmpty(), "elegir no manda nada")
        h.viewModel.confirmManagerTarget()
        testScheduler.advanceUntilIdle()
        val step = assertNotNull(h.viewModel.managerChange)
        assertEquals(ManagerChange.Step.SOURCE, step.step)
        assertEquals("CODE-a-id", step.code)
        assertNull(step.error)

        var done = 0
        h.viewModel.confirmManagerSource("rootpw") { done++ }
        testScheduler.advanceUntilIdle()

        val steps = h.fleet.hits.filter { it.path == "/api/fleet/claim" || it.path == "/api/fleet/handover" }
        assertEquals(listOf(a.host to "/api/fleet/claim", m.host to "/api/fleet/handover"), steps.map { it.host to it.path })
        val claim = steps[0]
        assertEquals("owner", a.roleOf(claim.auth, claim.cookie))
        assertEquals(m.address, claim.json["from_address"]!!.jsonPrimitive.content)
        val handover = steps[1].json
        assertEquals(a.address, handover["to_address"]!!.jsonPrimitive.content)
        assertEquals("a-id", handover["to_id"]!!.jsonPrimitive.content)
        assertEquals("CODE-a-id", handover["code"]!!.jsonPrimitive.content)
        assertEquals("rootpw", handover["self_password"]!!.jsonPrimitive.content)
        assertEquals("owner", m.roleOf(steps[1].auth, steps[1].cookie))
        assertEquals(1, h.unlocker.calls)
        assertEquals(1, done)
        assertNull(h.viewModel.managerChange)
        assertNotNull(h.viewModel.managerNotice)
        assertTrue(a.manager && !m.manager)
        assertEquals(deviceOf(a), h.viewModel.sites.currentNetwork?.fleetManagerId, "la pildora pasa a a")
    }

    @Test
    fun aWrongOwnPasswordKeepsTheSecondStepWithAClearMessage() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.viewModel.beginManagerChange(refOf(a), refOf(m))
        h.viewModel.confirmManagerTarget()
        testScheduler.advanceUntilIdle()

        h.viewModel.confirmManagerSource("wrong")
        testScheduler.advanceUntilIdle()

        val step = assertNotNull(h.viewModel.managerChange)
        assertEquals(ManagerChange.Step.SOURCE, step.step, "el codigo sigue valiendo")
        assertEquals("La contraseña de maestro no es correcta.", step.error)
        assertTrue(m.manager)
    }

    @Test
    fun cancellingTheFirstConfirmationSendsNothing() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.fleet.hits.clear()

        h.viewModel.beginManagerChange(refOf(a), refOf(m))
        h.viewModel.cancelManagerChange()
        testScheduler.advanceUntilIdle()

        assertNull(h.viewModel.managerChange)
        assertTrue(h.fleet.hits.none { it.method != HttpMethod.Get })
        assertEquals(0, h.unlocker.calls)
    }

    @Test
    fun cancellingTheSecondConfirmationSendsNothingMore() = run {
        val (m, a, b) = managedFleet()
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.viewModel.beginManagerChange(refOf(a), refOf(m))
        h.viewModel.confirmManagerTarget()
        testScheduler.advanceUntilIdle()
        val before = h.fleet.hits.size

        h.viewModel.cancelManagerChange()
        testScheduler.advanceUntilIdle()

        assertNull(h.viewModel.managerChange)
        assertEquals(1, h.fleet.writes("/api/fleet/claim").size)
        assertTrue(h.fleet.writes("/api/fleet/handover").isEmpty())
        assertTrue(h.fleet.hits.drop(before).none { it.path.startsWith("/api/fleet/") && it.method != HttpMethod.Get })
        assertTrue(m.manager && !a.manager)
    }

    @Test
    fun aFleetWithoutManagerIsClaimedAndConfirmedOnTheSameRouter() = run {
        val f = Node("f-id", "nuevo", "f.example.net")
        val g = Node("g-id", "otro", "g.example.net")
        f.members = listOf("g-id")
        val h = harness(Fleet(f, g))
        login(h, f)
        assertEquals("", h.viewModel.sites.currentNetwork?.fleetManagerId)
        assertTrue(h.fleet.writes("/api/fleet/pair").isEmpty(), "sin maestro nadie empareja")
        h.fleet.hits.clear()

        h.viewModel.beginManagerChange(refOf(f), null)
        h.viewModel.confirmManagerTarget()
        testScheduler.advanceUntilIdle()
        assertEquals(ManagerChange.Step.SOURCE, h.viewModel.managerChange?.step)
        h.viewModel.confirmManagerSource()
        testScheduler.advanceUntilIdle()

        val steps = h.fleet.hits.filter { it.method != HttpMethod.Get && it.path.startsWith("/api/fleet/claim") }
        assertEquals(listOf("/api/fleet/claim", "/api/fleet/claim/confirm"), steps.map { it.path })
        assertTrue(steps.all { it.host == f.host })
        assertEquals("CODE-f-id", steps[1].json["code"]!!.jsonPrimitive.content)
        assertTrue(h.fleet.writes("/api/fleet/handover").isEmpty())
        assertTrue(f.manager)
        assertNull(h.viewModel.managerChange)
        assertEquals(deviceOf(f), h.viewModel.sites.currentNetwork?.fleetManagerId)
    }

    /** Maestro m caido; la app entra en el miembro a. */
    private fun TestScope.lostManager(): Pair<Harness, Triple<Node, Node, Node>> {
        val (m, a, b) = managedFleet()
        m.members = listOf("a-id", "b-id")
        m.down = true
        val h = harness(Fleet(m, a, b))
        login(h, a)
        return h to Triple(m, a, b)
    }

    @Test
    fun takingOverClaimsAndTakesOverWithTheTypedName() = run {
        val (h, nodes) = lostManager()
        val (m, a, _) = nodes
        h.fleet.hits.clear()

        h.viewModel.beginManagerChange(refOf(a), refOf(m), ManagerChange.Mode.TAKEOVER)
        var done = 0
        h.viewModel.confirmManagerTarget("  MAESTRO ") { done++ }
        testScheduler.advanceUntilIdle()

        val steps = h.fleet.hits.filter { it.method != HttpMethod.Get && it.path in setOf("/api/fleet/claim", "/api/fleet/takeover", "/api/fleet/handover") }
        assertEquals(listOf(a.host to "/api/fleet/claim", a.host to "/api/fleet/takeover"), steps.map { it.host to it.path })
        assertEquals(m.address, steps[0].json["from_address"]!!.jsonPrimitive.content)
        assertEquals("CODE-a-id", steps[1].json["code"]!!.jsonPrimitive.content)
        assertEquals("MAESTRO", steps[1].json["confirm"]!!.jsonPrimitive.content)
        assertEquals("owner", a.roleOf(steps[1].auth, steps[1].cookie))
        assertEquals(1, done)
        assertNull(h.viewModel.managerChange)
        assertTrue(h.viewModel.managerNotice.orEmpty().contains("1 routers necesitan su contraseña"))
        assertTrue(a.manager)
        assertEquals("a-id", m.supersededBy)
        assertEquals(deviceOf(a), h.viewModel.sites.currentNetwork?.fleetManagerId)
    }

    @Test
    fun takingOverWithAWrongNameSendsNothing() = run {
        val (h, nodes) = lostManager()
        val (m, a, _) = nodes
        h.fleet.hits.clear()

        h.viewModel.beginManagerChange(refOf(a), refOf(m), ManagerChange.Mode.TAKEOVER)
        h.viewModel.confirmManagerTarget("salon")
        testScheduler.advanceUntilIdle()

        assertEquals("Escribe el nombre de maestro para confirmar.", h.viewModel.managerChange?.error)
        assertTrue(h.fleet.hits.none { it.method != HttpMethod.Get })
        h.viewModel.cancelManagerChange()
        assertNull(h.viewModel.managerChange)
        assertEquals(0, h.unlocker.calls)
    }

    @Test
    fun takingOverNeedsAConcreteManager() = run {
        val (h, nodes) = lostManager()
        h.viewModel.beginManagerChange(refOf(nodes.second), null, ManagerChange.Mode.TAKEOVER)
        assertNull(h.viewModel.managerChange)
    }

    private fun TestScope.takenOver(): Pair<Harness, Triple<Node, Node, Node>> {
        val (h, nodes) = lostManager()
        val (m, a, _) = nodes
        h.viewModel.beginManagerChange(refOf(a), refOf(m), ManagerChange.Mode.TAKEOVER)
        h.viewModel.confirmManagerTarget("maestro")
        testScheduler.advanceUntilIdle()
        assertTrue(a.manager)
        h.fleet.hits.clear()
        return h to nodes
    }

    @Test
    fun aMemberFollowsTheNewManagerWithItsPassword() = run {
        val (h, nodes) = takenOver()
        val (_, a, b) = nodes

        h.viewModel.beginMemberTakeover(refOf(b), refOf(a))
        testScheduler.advanceUntilIdle()
        assertEquals(false, h.viewModel.memberTakeover?.savedToken)
        var done = 0
        h.viewModel.confirmMemberTakeover("pw-b-id") { done++ }
        testScheduler.advanceUntilIdle()

        val call = h.fleet.writes("/api/fleet/address").single()
        assertEquals(a.host, call.host, "va al maestro nuevo")
        assertEquals("b-id", call.json["id"]!!.jsonPrimitive.content)
        assertEquals("pw-b-id", call.json["password"]!!.jsonPrimitive.content)
        assertEquals("owner", a.roleOf(call.auth, call.cookie))
        assertEquals(1, done)
        assertNull(h.viewModel.memberTakeover)
        assertEquals("garaje sigue ahora a este maestro.", h.viewModel.managerNotice)
        assertEquals("a-id", b.managedBy)
    }

    @Test
    fun theSavedOwnerTokenCanStandInForTheMemberPassword() = run {
        val (h, nodes) = takenOver()
        val (_, a, b) = nodes
        val owner = b.mint("phone", "owner")
        h.vault.data["owner.device.${deviceOf(b)}"] = owner

        h.viewModel.beginMemberTakeover(refOf(b), refOf(a))
        testScheduler.advanceUntilIdle()
        assertEquals(true, h.viewModel.memberTakeover?.savedToken)
        h.viewModel.confirmMemberTakeover(null)
        testScheduler.advanceUntilIdle()

        val call = h.fleet.writes("/api/fleet/address").single()
        assertEquals(owner, call.json["password"]!!.jsonPrimitive.content)
        assertNull(h.viewModel.memberTakeover)
        assertEquals("a-id", b.managedBy)
    }

    @Test
    fun aWrongMemberPasswordKeepsTheDialogWithTheReason() = run {
        val (h, nodes) = takenOver()
        val (_, a, b) = nodes

        h.viewModel.beginMemberTakeover(refOf(b), refOf(a))
        h.viewModel.confirmMemberTakeover("nope")
        testScheduler.advanceUntilIdle()

        val state = assertNotNull(h.viewModel.memberTakeover)
        assertEquals(
            "garaje no acepta esa contraseña. Si usaste un permiso guardado, puede que sea de solo lectura.",
            state.error,
        )
        assertTrue(!state.busy)
        assertEquals("m-id", b.managedBy)
    }

    @Test
    fun aSupersededManagerBecomesAMemberAfterConfirming() = run {
        val (m, a, b) = managedFleet()
        m.manager = true
        m.supersededBy = "a-id"
        a.manager = true
        a.managedBy = ""
        a.members = listOf("b-id", "m-id")
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.fleet.hits.clear()

        h.viewModel.beginLeaveFleet()
        assertTrue(h.fleet.hits.none { it.method != HttpMethod.Get }, "abrir el aviso no manda nada")
        var done = 0
        h.viewModel.confirmLeaveFleet { done++ }
        testScheduler.advanceUntilIdle()

        val leave = h.fleet.writes("/api/fleet/leave").single()
        assertEquals(m.host, leave.host)
        assertEquals("owner", m.roleOf(leave.auth, leave.cookie))
        assertEquals(1, done)
        assertNull(h.viewModel.leaveFleet)
        assertEquals("a-id", m.managedBy)
        assertTrue(h.viewModel.managerNotice.orEmpty().contains("miembro"))
    }

    @Test
    fun cancellingLeaveSendsNothing() = run {
        val (m, a, b) = managedFleet()
        m.supersededBy = "a-id"
        val h = harness(Fleet(m, a, b))
        login(h, m)
        h.fleet.hits.clear()

        h.viewModel.beginLeaveFleet()
        h.viewModel.cancelLeaveFleet()
        testScheduler.advanceUntilIdle()

        assertNull(h.viewModel.leaveFleet)
        assertTrue(h.fleet.writes("/api/fleet/leave").isEmpty())
    }

    @Test
    fun aSupersededManagerPointsToItsSuccessor() {
        val state = FleetState(
            nodes = listOf(FleetNodeDto(id = "b", name = "garaje", address = "b:443", reachable = true, needsPassword = true)),
            canManage = false,
            manager = FleetRefDto("m", "maestro", "m:443"),
            self = FleetRefDto("m", "maestro", "m:443"),
            supersededBy = FleetRefDto("a", "salon", "a:443"),
        )
        assertEquals("a", state.managerId)
        assertEquals("salon", state.managerRef?.name)
    }

    @Test
    fun theFleetStateKnowsTheManagerAndTheCandidates() {
        val state = FleetState(
            nodes = listOf(
                FleetNodeDto(id = "a", name = "salon", address = "a:443", reachable = true),
                FleetNodeDto(id = "b", name = "garaje", address = "b:443", reachable = false),
                FleetNodeDto(id = "m", name = "maestro", address = "m:443", reachable = true, manager = true),
            ),
            canManage = false,
            managedBy = "m",
            manager = FleetRefDto("m", "maestro", "m:443"),
            self = FleetRefDto("a", "salon", "a:443"),
        )
        assertEquals("m", state.managerId)
        assertTrue(state.managerReachable)
        assertEquals(listOf("a"), state.managerCandidates.map { it.id }, "este router, no el que no responde")
        val fresh = FleetState(nodes = state.nodes, canManage = false, self = FleetRefDto("x", "x", "x:443"))
        assertEquals("", fresh.managerId)
        assertNull(fresh.managerRef)
        assertEquals(listOf("x", "a", "m"), fresh.managerCandidates.map { it.id })
        val old = FleetState(nodes = state.nodes, canManage = true)
        assertTrue(!old.supportsManager)
    }
}
