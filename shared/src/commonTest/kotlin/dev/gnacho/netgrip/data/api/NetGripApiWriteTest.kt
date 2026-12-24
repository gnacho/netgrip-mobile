package dev.gnacho.netgrip.data.api

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.data.dto.ClientMetaDto
import dev.gnacho.netgrip.data.dto.ConfirmStatusDto
import dev.gnacho.netgrip.data.dto.TimeSetRequest
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.NetworkWriteResponse
import dev.gnacho.netgrip.data.dto.LedEditDto
import dev.gnacho.netgrip.data.dto.RadioEditRequest
import dev.gnacho.netgrip.data.dto.WifiEditRequest
import dev.gnacho.netgrip.data.dto.ClientWriteResponseDto
import dev.gnacho.netgrip.data.dto.WolResponseDto
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val BASE = "https://router.local:8080"
private const val MAC = "aa:bb:cc:dd:ee:ff"

/** Escrituras: metodo, ruta, cuerpo exacto, respuesta 200 y error JSON. */
class NetGripApiWriteTest {

    private class Recorded(val method: HttpMethod, val path: String, val body: String, val cookie: String?)

    private fun apiWith(
        status: HttpStatusCode = HttpStatusCode.OK,
        responseBody: String = "{}",
        recorded: MutableList<Recorded>,
        contentType: String = ContentType.Application.Json.toString(),
    ): NetGripApi {
        val engine = MockEngine { request ->
            recorded += Recorded(
                method = request.method,
                path = request.url.encodedPath,
                body = request.body.toByteArray().decodeToString(),
                cookie = request.headers[HttpHeaders.Cookie],
            )
            respond(
                content = responseBody,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, contentType),
            )
        }
        return NetGripApi(engine, BASE).also { it.restoreSessionCookie("netgrip_http_session=abc123") }
    }

    @Test
    fun metaHacePostConElCuerpoCompletoYDevuelveElMapa() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            responseBody = """{"meta":{"$MAC":{"name":"Pixel","device_type":"phone"}}}""",
            recorded = recorded,
        )
        val result = api.setClientMeta(MAC, "Pixel", "phone")

        assertIs<ApiResult.Ok<ClientMetaDto>>(result)
        assertEquals("Pixel", result.value.meta.getValue(MAC).name)
        assertEquals("phone", result.value.meta.getValue(MAC).deviceType)
        val request = recorded.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/clients/meta", request.path)
        assertEquals("""{"mac":"$MAC","name":"Pixel","device_type":"phone"}""", request.body)
        assertTrue(request.cookie?.contains("netgrip_http_session=abc123") == true)
    }

    @Test
    fun metaVaciaElCuerpoCuandoSeBorraElOverride() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"meta":{}}""", recorded = recorded)

        api.setClientMeta(MAC, "", "")

        assertEquals("""{"mac":"$MAC","name":"","device_type":""}""", recorded.single().body)
    }

    @Test
    fun blockHacePostConTipoYBandasExactos() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"rolled_back":false,"status":"applied"}""", recorded = recorded)

        val result = api.blockClient(MAC, "wifi", "5g", blocked = true)

        assertIs<ApiResult.Ok<ClientWriteResponseDto>>(result)
        assertEquals("applied", result.value.status)
        assertEquals(false, result.value.rolledBack)
        val request = recorded.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/clients/block", request.path)
        assertEquals("""{"mac":"$MAC","type":"wifi","band":"5g","blocked":true}""", request.body)
    }

    @Test
    fun blockConTodasLasBandasEnviaLaBandaVacia() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"rolled_back":false,"status":"applied"}""", recorded = recorded)

        api.blockClient(MAC, "cable", "", blocked = false)

        assertEquals("""{"mac":"$MAC","type":"cable","band":"","blocked":false}""", recorded.single().body)
    }

    @Test
    fun reserveHacePostConLaIpYLaMarca() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"rolled_back":false,"status":"applied"}""", recorded = recorded)

        val result = api.reserveClient(MAC, "192.168.8.50", reserved = true)

        assertIs<ApiResult.Ok<ClientWriteResponseDto>>(result)
        assertEquals(HttpMethod.Post, recorded.single().method)
        assertEquals("/api/clients/reserve", recorded.single().path)
        assertEquals("""{"mac":"$MAC","ip":"192.168.8.50","reserved":true}""", recorded.single().body)
    }

    @Test
    fun wolHacePostSoloConLaMac() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"status":"sent"}""", recorded = recorded)

        val result = api.wakeOnLan(MAC)

        assertIs<ApiResult.Ok<WolResponseDto>>(result)
        assertEquals("sent", result.value.status)
        assertEquals("/api/wol", recorded.single().path)
        assertEquals("""{"mac":"$MAC"}""", recorded.single().body)
    }

    @Test
    fun unErrorJsonSeConservaParaMostrarlo() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.BadRequest,
            responseBody = """{"error":"invalid mac/ip"}""",
            recorded = recorded,
        )

        assertEquals(ApiResult.HttpError(400, "invalid mac/ip"), api.reserveClient(MAC, "", true))
        assertEquals(ApiResult.HttpError(400, "invalid mac/ip"), api.blockClient(MAC, "wifi", "", true))
        assertEquals(ApiResult.HttpError(400, "invalid mac/ip"), api.setClientMeta(MAC, "x", "phone"))
        assertEquals(ApiResult.HttpError(400, "invalid mac/ip"), api.wakeOnLan(MAC))
    }

    @Test
    fun unCuerpoDeErrorSinJsonNoRompeLaApp() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.BadGateway,
            responseBody = "ubus caido",
            recorded = recorded,
        )

        assertEquals(ApiResult.HttpError(502, null), api.wakeOnLan(MAC))
    }

    @Test
    fun unCuatrocientosUnoCaducaLaSesion() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.Unauthorized,
            responseBody = """{"error":"unauthorized"}""",
            recorded = recorded,
        )

        assertEquals(ApiResult.Unauthorized, api.setClientMeta(MAC, "x", "phone"))
        assertEquals(ApiResult.Unauthorized, api.blockClient(MAC, "wifi", "", true))
        assertEquals(ApiResult.Unauthorized, api.reserveClient(MAC, "192.168.8.50", true))
        assertEquals(ApiResult.Unauthorized, api.wakeOnLan(MAC))
    }

    @Test
    fun laRespuestaConRollbackSeExponeTalCual() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"rolled_back":true,"status":"applied"}""", recorded = recorded)

        val result = api.blockClient(MAC, "wifi", "", true)

        assertIs<ApiResult.Ok<ClientWriteResponseDto>>(result)
        assertEquals(true, result.value.rolledBack)
    }

    @Test
    fun elEditorWifiEnviaSoloLoQueCambia() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            responseBody = """{"status":"applied","state":{},"confirm":{"id":"abc","expires":1790000000}}""",
            recorded = recorded,
        )

        val result = api.setWifi(
            WifiEditRequest(
                section = "default_radio0",
                sections = listOf("default_radio0", "default_radio1"),
                ssid = "casa",
                key = "clave-larga",
                encryption = "sae",
                hidden = false,
                disabled = false,
                confirm = true,
            ),
        )

        assertIs<ApiResult.Ok<*>>(result)
        val request = recorded.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/wifi", request.path)
        assertEquals(
            """{"section":"default_radio0","sections":["default_radio0","default_radio1"],""" +
                """"ssid":"casa","key":"clave-larga","encryption":"sae","hidden":false,""" +
                """"disabled":false,"confirm":true}""",
            request.body,
        )
        assertTrue(request.body.contains("\"key\":\"clave-larga\""))
    }

    @Test
    fun apagarUnaRedEnviaDisabledYNoEnviaClave() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"status":"applied","state":{}}""", recorded = recorded)

        api.setWifi(
            WifiEditRequest(
                section = "default_radio0",
                sections = listOf("default_radio0", "default_radio1"),
                ssid = "casa",
                encryption = "psk2",
                hidden = false,
                disabled = true,
                confirm = true,
            ),
        )

        val body = recorded.single().body
        assertTrue(body.contains("\"disabled\":true"))
        assertTrue(!body.contains("\"key\""))
    }

    @Test
    fun losCamposNulosNoViajanEnElCuerpo() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"status":"applied","state":{}}""", recorded = recorded)

        api.setWifi(WifiEditRequest(section = "default_radio0", ssid = "casa"))

        assertEquals("""{"section":"default_radio0","ssid":"casa"}""", recorded.single().body)
    }

    @Test
    fun laRadioEnviaCanalAnchoYPotencia() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"status":"applied","state":{"name":"radio0"}}""", recorded = recorded)

        api.setWifiRadio(
            RadioEditRequest(radio = "radio0", channel = "36", htmode = "HE80", txpower = 20, confirm = true),
        )

        assertEquals("/api/wifi/radio", recorded.single().path)
        assertEquals(
            """{"radio":"radio0","channel":"36","htmode":"HE80","txpower":20,"confirm":true}""",
            recorded.single().body,
        )
    }

    @Test
    fun laVentanaDeConfirmacionSeLeeMantieneYDeshace() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            responseBody = """{"pending":true,"id":"abc","expires":1790000000}""",
            recorded = recorded,
        )

        val status = api.confirmStatus()
        assertIs<ApiResult.Ok<ConfirmStatusDto>>(status)
        assertTrue(status.value.pending)
        assertEquals("abc", status.value.id)

        api.keepConfirm("abc")
        api.revertConfirm("abc")

        assertEquals(listOf("/api/config/confirm", "/api/config/confirm", "/api/config/confirm/rollback"), recorded.map { it.path })
        assertEquals(HttpMethod.Post, recorded[1].method)
        assertEquals("""{"id":"abc"}""", recorded[1].body)
        assertEquals("""{"id":"abc"}""", recorded[2].body)
    }

    @Test
    fun laHoraViajaComoZonaYServidorNtpOpcionales() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            responseBody = """{"status":"applied","state":{"applicable":true,"zone":"Europe/Madrid"}}""",
            recorded = recorded,
        )

        val result = api.setTime(TimeSetRequest(zone = "Europe/Madrid"))

        assertIs<ApiResult.Ok<NetworkWriteResponse<TimeDto>>>(result)
        assertEquals("applied", result.value.status)
        assertEquals("Europe/Madrid", result.value.state?.zone)
        val request = recorded.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/time", request.path)
        // El campo nulo no se serializa: el router rechaza un cuerpo vacio y
        // acepta cada campo por separado.
        assertEquals("""{"zone":"Europe/Madrid"}""", request.body)
    }

    @Test
    fun mdnsEIpv6CompartenElCuerpoDeEncendido() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(responseBody = """{"status":"applied","state":{}}""", recorded = recorded)

        api.setMdns(true)
        api.setIpv6(false)

        assertEquals(listOf("/api/mdns", "/api/ipv6"), recorded.map { it.path })
        assertEquals("""{"enabled":true}""", recorded[0].body)
        assertEquals("""{"enabled":false}""", recorded[1].body)
    }

    @Test
    fun apagarLasLucesMandaSoloOffYDevuelveElInventario() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            responseBody = """{"status":"applied","state":{"applicable":true,
                "leds":[{"section":"led_power","name":"power","brightness":0}]}}""",
            recorded = recorded,
        )

        val result = api.setLedsOff(true)

        assertIs<ApiResult.Ok<NetworkWriteResponse<LedEditDto>>>(result)
        assertEquals(0, result.value.state?.leds?.single()?.brightness)
        val request = recorded.single()
        assertEquals("/api/leds/edit", request.path)
        assertEquals("""{"off":true}""", request.body)
    }

    @Test
    fun unQuinientosConRollbackConservaRolledBackYState() = runTest {
        // Forma de writeModuleResult en internal/server/server.go.
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.InternalServerError,
            responseBody = """{"status":"rolled_back","rolled_back":true,"state":{"interfaces":[]},"error":"wifi healthcheck failed, rolled back"}""",
            recorded = recorded,
        )

        val result = api.setWifi(WifiEditRequest(section = "default_radio0", ssid = "x", confirm = true))

        assertIs<ApiResult.HttpError>(result)
        assertEquals(500, result.code)
        assertEquals("wifi healthcheck failed, rolled back", result.message)
        assertEquals(true, result.rolledBack)
        assertEquals("""{"interfaces":[]}""", result.state.toString())
    }

    @Test
    fun unQuinientosSinRollbackLoDiceYSinStateNulo() = runTest {
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.InternalServerError,
            responseBody = """{"status":"failed","rolled_back":false,"state":null,"error":"nothing to change"}""",
            recorded = recorded,
        )

        assertEquals(
            ApiResult.HttpError(500, "nothing to change", rolledBack = false, state = null),
            api.setWifi(WifiEditRequest(section = "default_radio0", confirm = true)),
        )
    }

    @Test
    fun elErrorEnTextoPlanoDeTelegramYNtfyLlegaConSuMotivo() = runTest {
        // http.Error de Go: el JSON va como text/plain y con salto de linea.
        val recorded = mutableListOf<Recorded>()
        val telegram = apiWith(
            status = HttpStatusCode.BadRequest,
            responseBody = "{\"error\":\"telegram not configured or disabled\"}\n",
            recorded = recorded,
            contentType = "text/plain; charset=utf-8",
        )
        assertEquals(ApiResult.HttpError(400, "telegram not configured or disabled"), telegram.testTelegram())

        val ntfy = apiWith(
            status = HttpStatusCode.BadRequest,
            responseBody = "{\"error\":\"ntfy not configured or disabled\"}\n",
            recorded = recorded,
            contentType = "text/plain; charset=utf-8",
        )
        assertEquals(ApiResult.HttpError(400, "ntfy not configured or disabled"), ntfy.testNtfy())
    }

    @Test
    fun unErrorDeGoConComillasSinEscaparSeLeeIgual() = runTest {
        // telegram.go pega err.Error() dentro del JSON sin escaparlo.
        val recorded = mutableListOf<Recorded>()
        val api = apiWith(
            status = HttpStatusCode.BadRequest,
            responseBody = "{\"error\":\"Post \"https://api.telegram.org\": dial tcp: i/o timeout\"}\n",
            recorded = recorded,
            contentType = "text/plain; charset=utf-8",
        )

        assertEquals(
            ApiResult.HttpError(400, "Post \"https://api.telegram.org\": dial tcp: i/o timeout"),
            api.testTelegram(),
        )
    }

    @Test
    fun laCabeceraDateFijaElRelojDelRouter() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"pending":false}""",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    HttpHeaders.Date to listOf("Fri, 15 Jan 2027 08:00:00 GMT"),
                ),
            )
        }
        val api = NetGripApi(engine, BASE)
        assertNull(api.serverClock)

        api.confirmStatus()

        val now = api.serverClock?.nowEpochSeconds()
        assertTrue(now != null && now in 1_799_999_000L..1_800_000_010L, "hora del router: $now")
    }
}
