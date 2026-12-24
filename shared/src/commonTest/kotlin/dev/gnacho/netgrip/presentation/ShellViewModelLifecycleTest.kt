package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.NetGripApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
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
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val LIFE_BASE = "https://router.local:8080"

/** Cierre del ViewModel de la shell al cambiar de router o cerrar la sesion. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellViewModelLifecycleTest {

    @Test
    fun cerrarCancelaLaEsperaDelReinicio() = runLifecycleTest { paths, newApi ->
        val viewModel = ShellViewModel(newApi(), now = { 1_000 })
        viewModel.rebootRouter()
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        val polls = paths.count { it == "/api/me" }
        assertTrue(polls >= 1, "el sondeo de vuelta deberia haber empezado")

        viewModel.close()
        advanceUntilIdle()

        assertTrue(viewModel.isClosed)
        assertEquals(polls, paths.count { it == "/api/me" })
    }

    @Test
    fun unViewModelCerradoNoLanzaLecturasNuevas() = runLifecycleTest { paths, newApi ->
        val viewModel = ShellViewModel(newApi(), now = { 1_000 })
        viewModel.close()

        viewModel.loadPanel()
        advanceUntilIdle()

        assertTrue(paths.isEmpty())
    }

    @Test
    fun elHolderConservaElViewModelMientrasNoCambiaLaSesion() = runLifecycleTest { _, newApi ->
        val holder = ShellViewModelHolder()
        val api = newApi()

        val first = holder.obtain(api)

        assertSame(first, holder.obtain(api))
        assertFalse(first.isClosed)
    }

    @Test
    fun otroRouterCierraElViewModelAnterior() = runLifecycleTest { paths, newApi ->
        val holder = ShellViewModelHolder()
        val old = holder.obtain(newApi())
        old.rebootRouter()
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        val polls = paths.count { it == "/api/me" }

        val next = holder.obtain(newApi())
        advanceUntilIdle()

        assertNotSame(old, next)
        assertTrue(old.isClosed)
        assertFalse(next.isClosed)
        assertEquals(polls, paths.count { it == "/api/me" })
    }

    @Test
    fun soltarLaSesionActivaLaCierraYUnaAntiguaNo() = runLifecycleTest { _, newApi ->
        val holder = ShellViewModelHolder()
        val stale = newApi()
        val api = newApi()
        val viewModel = holder.obtain(api)

        holder.release(stale)
        assertFalse(viewModel.isClosed)

        holder.release(api)
        assertTrue(viewModel.isClosed)
        assertNotSame(viewModel, holder.obtain(api))
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private fun runLifecycleTest(
        block: suspend TestScope.(MutableList<String>, () -> NetGripApi) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val paths = mutableListOf<String>()
            val newApi = {
                val config = MockEngineConfig()
                config.dispatcher = StandardTestDispatcher(testScheduler)
                config.addHandler { request: HttpRequestData ->
                    val path = request.url.encodedPath
                    paths += path
                    val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    when (path) {
                        "/api/reboot" -> respond("""{"started":true}""", HttpStatusCode.OK, json)
                        // El router no vuelve: el sondeo seguiria 3 minutos.
                        "/api/me" -> respond("", HttpStatusCode.BadGateway)
                        else -> respond("{}", HttpStatusCode.OK, json)
                    }
                }
                NetGripApi(MockEngine(config), LIFE_BASE)
            }
            block(paths, newApi)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
