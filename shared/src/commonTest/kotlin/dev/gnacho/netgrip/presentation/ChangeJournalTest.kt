package dev.gnacho.netgrip.presentation

import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.dto.ChangeDto
import dev.gnacho.netgrip.data.dto.ChangeJournalDto
import dev.gnacho.netgrip.domain.changes.ChangeRules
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val BASE = "https://router.local:8080"

private const val CHANGES_JSON = """{"changes":[
 {"id":"c2","time":1766000000,"configs":["wireless"],"reloads":["wireless"]},
 {"id":"c1","time":1765900000,"configs":["network","firewall"],"reloads":["network"],"undone":true}
],"capped":false}"""

/**
 * Historial de cambios del panel y su deshacer. Lo que importa no es la
 * lista, es que deshacer abra la ventana de confirmacion del router: si no,
 * la app daria por cerrado un cambio que el equipo todavia puede revertir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChangeJournalTest {

    @Test
    fun lasReglasSoloOfrecenDeshacerLoQueSePuedeDeshacer() {
        val journal = ChangeJournalDto(
            changes = listOf(
                ChangeDto(id = "c3", time = 3, configs = listOf("wireless")),
                ChangeDto(id = "", time = 2, configs = listOf("network")),
                ChangeDto(id = "c1", time = 1, undone = true),
            ),
        )

        val recent = ChangeRules.recent(journal)
        assertEquals(listOf("c3", "c1"), recent.map { it.id })
        assertTrue(ChangeRules.canUndo(recent[0]))
        assertFalse(ChangeRules.canUndo(recent[1]))
        assertFalse(ChangeRules.showsCapped(journal))
    }

    @Test
    fun unaEntradaSinConfigsSeDescribePorSusRecargas() {
        val change = ChangeDto(id = "c1", reloads = listOf("network"))
        assertEquals(listOf("network"), ChangeRules.touched(change))
        assertEquals(emptyList(), ChangeRules.touched(ChangeDto(id = "c1")))
    }

    @Test
    fun unPanelViejoSinHistorialNoDibujaLaTarjeta() {
        assertFalse(ChangeRules.hasEntries(null))
        assertFalse(ChangeRules.hasEntries(ChangeJournalDto()))
        assertFalse(ChangeRules.showsCapped(ChangeJournalDto(capped = true)))
    }

    @Test
    fun laTarjetaCortaElHistorialLargo() {
        val journal = ChangeJournalDto(
            changes = (1..12).map { ChangeDto(id = "c$it", time = it.toLong()) },
            capped = true,
        )
        assertEquals(ChangeRules.VISIBLE, ChangeRules.recent(journal).size)
        assertTrue(ChangeRules.showsCapped(journal))
    }

    @Test
    fun ajustesTraeElHistorialConElRestoDeLaPestana() = runChangeTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        val changes = viewModel.settings.value.changes
        assertEquals(2, changes?.changes?.size)
        assertEquals("c2", changes?.changes?.first()?.id)
        assertTrue(probe.calls.any { it.path == "/api/changes" && it.method == "GET" })
    }

    @Test
    fun unPanelSinEndpointDeHistorialNoRompeAjustes() = runChangeTest(changesStatus = HttpStatusCode.NotFound) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        assertNull(viewModel.settings.value.changes)
        assertTrue(viewModel.settings.value.loaded)
        assertNull(viewModel.settings.value.error)
    }

    @Test
    fun deshacerAbreLaVentanaDeConfirmacionDelRouter() = runChangeTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.undoChange("c2")
        probe.pump()

        val post = probe.calls.single { it.path == "/api/changes/undo" }
        assertEquals("""{"id":"c2"}""", post.body)
        val window = viewModel.confirmWindow.value
        assertEquals("undo-1", window?.id)
        assertEquals(ConfirmOrigin.CHANGES, window?.origin)
        assertEquals(120, window?.secondsLeft)
        assertEquals(
            "Cambio deshecho. Confírmalo antes de que el router lo revierta.",
            viewModel.settings.value.actionMessage,
        )
        assertFalse(viewModel.settings.value.actionBusy)
        // El historial se relee: la entrada deshecha ya no ofrece deshacer.
        assertEquals(2, probe.calls.count { it.path == "/api/changes" })
    }

    @Test
    fun confirmarUnDeshacerDaFeedbackEnAjustesNoEnWifi() = runChangeTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()
        viewModel.undoChange("c2")
        probe.pump()

        viewModel.keepPendingChanges()
        probe.pump()

        assertNull(viewModel.confirmWindow.value)
        assertEquals("Cambios confirmados", viewModel.settings.value.actionMessage)
        assertNull(viewModel.wifi.value.actionMessage)
    }

    @Test
    fun siLaVentanaCaducaElHistorialSeReleeYSeAvisaEnAjustes() = runChangeTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()
        viewModel.undoChange("c2")
        probe.pump()

        probe.clock += 200
        probe.schedulerAdvance(1_000)
        probe.pump()

        assertNull(viewModel.confirmWindow.value)
        assertEquals(
            "El router deshizo el cambio al no confirmarse a tiempo",
            viewModel.settings.value.actionError,
        )
    }

    @Test
    fun conUnaVentanaAbiertaNoSeDeshaceOtroCambio() = runChangeTest { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()
        viewModel.undoChange("c2")
        probe.pump()

        viewModel.undoChange("c1")
        probe.pump()

        assertEquals(1, probe.calls.count { it.path == "/api/changes/undo" })
        assertEquals(
            "Hay un cambio sin confirmar: resuélvelo antes de deshacer otro.",
            viewModel.settings.value.actionError,
        )
    }

    @Test
    fun unDeshacerRechazadoPorElRouterSeCuentaComoError() = runChangeTest(undoStatus = HttpStatusCode.BadRequest) { probe, viewModel ->
        viewModel.loadSettings()
        probe.pump()

        viewModel.undoChange("c2")
        probe.pump()

        assertNull(viewModel.confirmWindow.value)
        assertFalse(viewModel.settings.value.actionBusy)
        assertTrue(viewModel.settings.value.actionError?.isNotBlank() == true)
        assertNull(viewModel.settings.value.actionMessage)
    }

    private class Call(val path: String, val method: String, val body: String)

    private class Probe(private val scope: TestScope) {
        val calls = mutableListOf<Call>()

        /** Reloj que ve el ViewModel, en segundos: el test lo adelanta a mano. */
        /** Reloj monotono de la cuenta atras: avanza con [clock]. */
        val ticks = TestTimeSource()
        var clock = 1_000L
            set(value) {
                ticks += (value - field).seconds
                field = value
            }

        @OptIn(ExperimentalCoroutinesApi::class)
        fun pump() {
            scope.advanceTimeBy(1)
            scope.runCurrent()
        }

        /** Adelanta el planificador para que corra el tic de la ventana. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun schedulerAdvance(millis: Long) {
            scope.advanceTimeBy(millis)
            scope.runCurrent()
        }
    }

    private fun runChangeTest(
        changesStatus: HttpStatusCode = HttpStatusCode.OK,
        undoStatus: HttpStatusCode = HttpStatusCode.OK,
        block: suspend TestScope.(Probe, ShellViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val probe = Probe(this)
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request: HttpRequestData ->
                val path = request.url.encodedPath
                val method = request.method.value
                probe.calls += Call(path, method, request.body.toByteArray().decodeToString())
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                when {
                    path == "/api/changes/undo" -> if (undoStatus == HttpStatusCode.OK) {
                        respond(
                            """{"status":"applied","configs":["wireless"],
                               "confirm":{"id":"undo-1","expires":1120}}""",
                            HttpStatusCode.OK,
                            json,
                        )
                    } else {
                        respond("""{"error":"change already undone"}""", undoStatus, json)
                    }
                    path == "/api/changes" -> if (changesStatus == HttpStatusCode.OK) {
                        respond(CHANGES_JSON, HttpStatusCode.OK, json)
                    } else {
                        respond("", changesStatus)
                    }
                    path == "/api/logs" -> respond("""{"entries":[],"total":0}""", HttpStatusCode.OK, json)
                    else -> respond("{}", HttpStatusCode.OK, json)
                }
            }
            val viewModel = ShellViewModel(api = NetGripApi(MockEngine(config), BASE), now = { probe.clock }, timeSource = probe.ticks)
            try {
                block(probe, viewModel)
            } finally {
                // La cuenta atras deja una corrutina esperando: se cancela
                // antes de devolver el dispatcher principal.
                viewModel.viewModelScope.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
