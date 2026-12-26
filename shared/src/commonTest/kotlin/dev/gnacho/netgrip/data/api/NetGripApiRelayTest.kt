package dev.gnacho.netgrip.data.api

import dev.gnacho.netgrip.core.network.ApiResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val RELAY_BASE = "https://rt1.example.org:8443/api/fleet/relay/ap"

class NetGripApiRelayTest {

    private val jsonType = ContentType.Application.Json.toString()

    @Test
    fun elTokenDelNodoViajaEnSuCabeceraYElDelMaestroEnAuthorization() = runTest {
        var seen: HttpRequestData? = null
        val engine = MockEngine { request ->
            seen = request
            respond(
                """{"role":"viewer"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf(jsonType), NetGripApi.RELAY_MARK to listOf("1")),
            )
        }
        val api = NetGripApi(engine, RELAY_BASE)
        api.useToken("ngt_node")
        api.useRelay(RelayRoute("ngt_manager", "ab".repeat(32)))
        // Despues del token, no antes: useToken ya deja la cookie a null, y
        // asi lo unico que la quita del puente es el propio puente. Un login
        // dentro de la sesion vuelve a fijarla, asi que el caso es real.
        api.restoreSessionCookie("__Secure-netgrip_session=x")

        assertIs<ApiResult.Ok<*>>(api.whoami())

        val request = seen!!
        assertEquals("/api/fleet/relay/ap/api/whoami", request.url.encodedPath)
        assertEquals("Bearer ngt_manager", request.headers[HttpHeaders.Authorization])
        assertEquals("ngt_node", request.headers[NetGripApi.RELAY_NODE_TOKEN])
        assertEquals("ab".repeat(32), request.headers[NetGripApi.RELAY_NODE_PIN])
        assertNull(request.headers[HttpHeaders.Cookie])
    }

    @Test
    fun loQueContestaElMaestroNoEsUn401DelNodo() = runTest {
        val engine = MockEngine {
            respond(
                """{"error":"update this router","problem":"node_outdated"}""",
                HttpStatusCode.BadGateway,
                headersOf(HttpHeaders.ContentType, jsonType),
            )
        }
        val api = NetGripApi(engine, RELAY_BASE)
        api.useToken("ngt_node")
        api.useRelay(RelayRoute("ngt_manager", null))
        assertEquals(ApiResult.Unreachable, api.whoami())
        assertEquals("node_outdated", api.relayProblem)

        // Un 401 de la puerta del maestro (su token caducado) tampoco.
        val door = MockEngine { respond("""{"error":"a paired device is required"}""", HttpStatusCode.Unauthorized) }
        val viaDoor = NetGripApi(door, RELAY_BASE).apply {
            useToken("ngt_node")
            useRelay(RelayRoute("ngt_old", null))
        }
        assertEquals(ApiResult.Unreachable, viaDoor.whoami())
    }

    @Test
    fun un401ConLaMarcaDelNodoSiEsDelNodo() = runTest {
        val engine = MockEngine {
            respond("", HttpStatusCode.Unauthorized, headersOf(NetGripApi.RELAY_MARK, "1"))
        }
        val api = NetGripApi(engine, RELAY_BASE).apply {
            useToken("ngt_revoked")
            useRelay(RelayRoute("ngt_manager", null))
        }
        assertEquals(ApiResult.Unauthorized, api.whoami())
    }
}
