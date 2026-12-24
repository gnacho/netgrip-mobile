package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.NetGripApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SYS_BASE = "https://router.local:8080"

/** Reinicio y contrasena: confirmacion, sondeo de vuelta y sesion perdida. */
@OptIn(ExperimentalCoroutinesApi::class)
class SystemActionsViewModelTest {

    @Test
    fun elReinicioSeConfirmaCuandoElRouterVuelve() = runSystemTest(meFailures = 2) { probe, viewModel ->
        viewModel.rebootRouter()
        probe.pumpUntilIdle()

        assertEquals("El router ha vuelto a responder", viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.rebooting)
        assertFalse(viewModel.settings.value.actionBusy)
        assertEquals("{}", probe.calls.first { it.path == "/api/reboot" }.body)
        assertTrue(probe.calls.count { it.path == "/api/me" } >= 3)
    }

    @Test
    fun siElRouterNoVuelveSeDiceSinFingirExito() = runSystemTest(alwaysDown = true) { probe, viewModel ->
        viewModel.rebootRouter()
        probe.pumpUntilIdle()

        assertTrue(viewModel.settings.value.actionError?.contains("no responde todavía") == true)
        assertNull(viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.rebooting)
        assertEquals(60, probe.calls.count { it.path == "/api/me" })
    }

    @Test
    fun siLaSesionNoSobreviveAlReinicioSeVuelveAlLogin() = runSystemTest(unauthorizedAfterReboot = true) { probe, viewModel ->
        viewModel.rebootRouter()
        probe.pumpUntilIdle()

        assertTrue(viewModel.sessionExpired.value)
        assertFalse(viewModel.settings.value.rebooting)
    }

    @Test
    fun cambiarLaContrasenaCierraLaSesionDeLaApp() = runSystemTest(passwordStatus = HttpStatusCode.NoContent) { probe, viewModel ->
        viewModel.changePassword("vieja-clave", "nueva-clave")
        probe.pumpUntilIdle()

        assertTrue(viewModel.passwordChanged.value)
        val post = probe.calls.first { it.path == "/api/password" }
        assertEquals("""{"current":"vieja-clave","next":"nueva-clave"}""", post.body)
        assertNull(viewModel.settings.value.actionError)
    }

    @Test
    fun unaContrasenaActualIncorrectaSeMuestraTalCual() = runSystemTest(
        passwordStatus = HttpStatusCode.BadRequest,
        passwordError = """{"error":"current password is wrong"}""",
    ) { probe, viewModel ->
        viewModel.changePassword("mala", "nueva-clave")
        probe.pumpUntilIdle()

        assertFalse(viewModel.passwordChanged.value)
        assertEquals("current password is wrong", viewModel.settings.value.actionError)
        assertFalse(viewModel.settings.value.actionBusy)
    }

    @Test
    fun elFirmwareSeConfirmaCuandoElRouterSeCaeYVuelve() = runSystemTest(
        firmware = true,
        owutPolls = 3,
        downPolls = 4..6,
    ) { probe, viewModel ->
        viewModel.installFirmware()
        probe.pumpUntilIdle()

        val post = probe.calls.first { it.path == "/api/update" && it.method == "POST" }
        assertEquals("""{"confirm":true}""", post.body)
        assertEquals("El router ha vuelto tras el firmware", viewModel.settings.value.actionMessage)
        assertNull(viewModel.settings.value.actionError)
        assertFalse(viewModel.settings.value.firmwareRunning)
        assertNull(viewModel.settings.value.updateProgress)
        assertTrue(probe.calls.any { it.path == "/api/update/status" })
    }

    @Test
    fun elFirmwareNoSeDaPorHechoMientrasElRouterNoSeCae() = runSystemTest(
        firmware = true,
        owutPolls = Int.MAX_VALUE,
    ) { probe, viewModel ->
        viewModel.installFirmware()
        advanceTimeBy(60_000)
        runCurrent()

        // /api/me responde todo el rato: owut sigue en la cola del ASU.
        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.rebooting)
        assertEquals(
            "Esperando en la cola de compilación: hay 3 imágenes por delante.",
            viewModel.settings.value.updateProgress,
        )

        probe.pumpUntilIdle()
        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.actionError?.contains("no ha terminado tras 30 min") == true)
        assertFalse(viewModel.settings.value.rebooting)
        assertFalse(viewModel.settings.value.firmwareRunning)
    }

    @Test
    fun unCorteSueltoNoCuentaComoElReinicioDelFirmware() = runSystemTest(
        firmware = true,
        owutPolls = Int.MAX_VALUE,
        downPolls = 2..2,
    ) { probe, viewModel ->
        viewModel.installFirmware()
        probe.pumpUntilIdle()

        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.actionError?.contains("no ha terminado") == true)
    }

    @Test
    fun unFalloDeOwutSeMuestraSinFingirExito() = runSystemTest(
        firmware = true,
        owutPolls = 2,
        owutError = "ASU build failed",
    ) { probe, viewModel ->
        viewModel.installFirmware()
        probe.pumpUntilIdle()

        assertNull(viewModel.settings.value.actionMessage)
        assertEquals("ASU build failed", viewModel.settings.value.actionError)
        assertFalse(viewModel.settings.value.firmwareRunning)
    }

    @Test
    fun elPanelSeConfirmaCuandoCambiaLaVersionAunqueNoSeVeaCaer() = runSystemTest(
        selfUpdate = true,
        downloadPolls = 3,
        phaseAfterDownload = "restarting",
        versionChangeAt = 5,
    ) { probe, viewModel ->
        viewModel.updateNetGrip()
        probe.pumpUntilIdle()

        val post = probe.calls.first { it.path == "/api/selfupdate" && it.method == "POST" }
        assertEquals("""{"confirm":true}""", post.body)
        assertEquals("El panel se ha actualizado a la v2", viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.selfUpdateRunning)
        assertNull(viewModel.settings.value.updateProgress)
    }

    @Test
    fun elPanelNoSeDaPorHechoMientrasLaVersionNoCambia() = runSystemTest(
        selfUpdate = true,
        downloadPolls = Int.MAX_VALUE,
    ) { probe, viewModel ->
        viewModel.updateNetGrip()
        advanceTimeBy(30_000)
        runCurrent()

        // El panel responde mientras descarga: eso no es haber vuelto.
        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.selfUpdateRunning)
        assertEquals("Descargando la nueva versión del panel (40 %).", viewModel.settings.value.updateProgress)

        probe.pumpUntilIdle()
        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.actionError?.contains("no ha terminado tras 10 min") == true)
        assertFalse(viewModel.settings.value.selfUpdateRunning)
    }

    @Test
    fun elPanelQueSeCaeYVuelveConVersionNuevaSeConfirma() = runSystemTest(
        selfUpdate = true,
        downloadPolls = 2,
        selfDownPolls = 3..4,
        versionChangeAt = 5,
    ) { probe, viewModel ->
        viewModel.updateNetGrip()
        probe.pumpUntilIdle()

        assertEquals("El panel se ha actualizado a la v2", viewModel.settings.value.actionMessage)
        assertNull(viewModel.settings.value.actionError)
    }

    @Test
    fun elPanelQueVuelveConLaMismaVersionNoEsExito() = runSystemTest(
        selfUpdate = true,
        downloadPolls = 2,
        selfDownPolls = 3..4,
    ) { probe, viewModel ->
        viewModel.updateNetGrip()
        probe.pumpUntilIdle()

        assertNull(viewModel.settings.value.actionMessage)
        assertTrue(viewModel.settings.value.actionError?.contains("sigue en la versión v1") == true)
    }

    @Test
    fun unErrorDeLaDescargaDelPanelSeMuestraTalCual() = runSystemTest(
        selfUpdate = true,
        downloadPolls = 1,
        selfError = "cannot download the release asset",
    ) { probe, viewModel ->
        viewModel.updateNetGrip()
        probe.pumpUntilIdle()

        assertNull(viewModel.settings.value.actionMessage)
        assertEquals("cannot download the release asset", viewModel.settings.value.actionError)
    }

    @Test
    fun laProgramacionDelPanelEnviaSoloLoQueCambia() = runSystemTest(schedule = true) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pumpUntilIdle()

        viewModel.saveSelfUpdateSchedule(intervalHours = 24, windowStart = 4, windowEnd = 6)
        probe.pumpUntilIdle()

        val put = probe.calls.first { it.path == "/api/selfupdate/schedule" && it.method == "PUT" }
        assertEquals("""{"intervalHours":24,"windowStart":4,"windowEnd":6}""", put.body)
        assertEquals("Programación guardada", viewModel.settings.value.actionMessage)
        assertFalse(viewModel.settings.value.scheduleSaving)
        assertEquals(24, viewModel.settings.value.selfUpdateSchedule?.config?.intervalHours)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private class Call(val path: String, val method: String, val body: String)

    private class Probe(val scope: TestScope) {
        val calls = mutableListOf<Call>()

        fun pumpUntilIdle() {
            repeat(200) {
                scope.runCurrent()
                scope.advanceUntilIdle()
            }
        }
    }

    private fun runSystemTest(
        meFailures: Int = 0,
        alwaysDown: Boolean = false,
        unauthorizedAfterReboot: Boolean = false,
        passwordStatus: HttpStatusCode = HttpStatusCode.NoContent,
        passwordError: String = "",
        firmware: Boolean = false,
        selfUpdate: Boolean = false,
        schedule: Boolean = false,
        // Firmware: sondeos de /api/me tras lanzarlo que fallan, y cuantos
        // de ellos ve owut aun trabajando.
        downPolls: IntRange = IntRange.EMPTY,
        owutPolls: Int = 0,
        owutError: String = "",
        // Panel: sondeos de /api/selfupdate/status descargando, fase despues,
        // sondeos caidos y a partir de cual /api/version da la v2.
        downloadPolls: Int = 0,
        phaseAfterDownload: String = "idle",
        selfDownPolls: IntRange = IntRange.EMPTY,
        versionChangeAt: Int? = null,
        selfError: String = "",
        block: suspend TestScope.(Probe, ShellViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val probe = Probe(this)
            var meCount = 0
            var statusCount = 0
            var started = false
            var scheduleInterval = 168
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request: HttpRequestData ->
                val path = request.url.encodedPath
                val method = request.method.value
                val body = request.body.toByteArray().decodeToString()
                probe.calls += Call(path, method, body)
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when {
                    path == "/api/reboot" -> {
                        started = true
                        respond("""{"started":true}""", HttpStatusCode.OK, json)
                    }
                    path == "/api/me" -> {
                        meCount += 1
                        when {
                            !started -> respond("", HttpStatusCode.NoContent)
                            unauthorizedAfterReboot -> respond("", HttpStatusCode.Unauthorized)
                            alwaysDown -> respond("", HttpStatusCode.BadGateway)
                            firmware && meCount in downPolls -> respond("", HttpStatusCode.BadGateway)
                            firmware -> respond("", HttpStatusCode.NoContent)
                            meCount > meFailures -> respond("", HttpStatusCode.NoContent)
                            else -> respond("", HttpStatusCode.BadGateway)
                        }
                    }
                    path == "/api/password" ->
                        respond(passwordError, passwordStatus, json)
                    path == "/api/update" && method == "POST" -> {
                        started = true
                        respond("""{"started":true,"reboot_pending":true}""", HttpStatusCode.OK, json)
                    }
                    path == "/api/selfupdate" && method == "POST" -> {
                        started = true
                        respond("""{"status":"started"}""", HttpStatusCode.OK, json)
                    }
                    path == "/api/update/status" -> respond(
                        when {
                            meCount <= owutPolls ->
                                """{"upgrade_started":true,"progress":{"phase":"queued","queue_ahead":3}}"""
                            owutError.isNotBlank() -> """{"upgrade_started":false,"upgrade_error":"$owutError"}"""
                            else -> "{}"
                        },
                        HttpStatusCode.OK,
                        json,
                    )
                    path == "/api/selfupdate/status" -> {
                        statusCount += 1
                        when {
                            statusCount in selfDownPolls -> respond("", HttpStatusCode.BadGateway)
                            selfError.isNotBlank() && statusCount > downloadPolls -> respond(
                                """{"phase":"error","progress":0,"message":"$selfError"}""",
                                HttpStatusCode.OK,
                                json,
                            )
                            statusCount <= downloadPolls ->
                                respond("""{"phase":"downloading","progress":40}""", HttpStatusCode.OK, json)
                            else -> respond("""{"phase":"$phaseAfterDownload","progress":100}""", HttpStatusCode.OK, json)
                        }
                    }
                    path == "/api/version" -> {
                        val changed = started && versionChangeAt != null && statusCount >= versionChangeAt
                        when {
                            started && statusCount in selfDownPolls -> respond("", HttpStatusCode.BadGateway)
                            else -> respond(
                                """{"version":"${if (changed) "v2" else "v1"}"}""",
                                HttpStatusCode.OK,
                                json,
                            )
                        }
                    }
                    path == "/api/update" -> respond("{}", HttpStatusCode.OK, json)
                    path == "/api/selfupdate/schedule" && method == "PUT" -> {
                        if (body.contains("\"intervalHours\":24")) scheduleInterval = 24
                        respond(
                            """{"config":{"enabled":false,"intervalHours":$scheduleInterval,""" +
                                """"windowStart":4,"windowEnd":6}}""",
                            HttpStatusCode.OK,
                            json,
                        )
                    }
                    path == "/api/selfupdate/schedule" -> respond(
                        """{"config":{"enabled":false,"intervalHours":$scheduleInterval,""" +
                            """"windowStart":3,"windowEnd":5},
                            "state":{"lastResult":"up-to-date","lastCheck":1000}}""",
                        HttpStatusCode.OK,
                        json,
                    )
                    path == "/api/board" -> respond("{}", HttpStatusCode.OK, json)
                    path == "/api/mode" -> respond("{}", HttpStatusCode.OK, json)
                    path == "/api/access" -> respond("{}", HttpStatusCode.OK, json)
                    path == "/api/mdns" -> respond("{}", HttpStatusCode.OK, json)
                    path == "/api/selfupdate" -> respond("{}", HttpStatusCode.OK, json)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            }
            val viewModel = ShellViewModel(api = NetGripApi(MockEngine(config), SYS_BASE), now = { 1_000 })
            block(probe, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
