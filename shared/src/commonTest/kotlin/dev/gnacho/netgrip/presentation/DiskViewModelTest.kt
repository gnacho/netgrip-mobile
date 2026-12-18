package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.domain.disk.DiskRules
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val DISK_BASE = "https://router.local:8080"

private const val STORAGE_EMPTY_JSON = """{"applicable":true,"supported":true,
 "usb_present":false,"usb_storage_loaded":false,"devices":[],"services":[]}"""

private const val DISK_JSON = """{"consumers":[
 {"id":"adguard_querylog","size_bytes":41943040,"count":1,"cleanable":true,"detail":"grows"},
 {"id":"netgrip_snapshots","size_bytes":2097152,"count":7,"cleanable":true},
 {"id":"netgrip_preupdate","size_bytes":0,"count":0,"cleanable":false}]}"""

private const val DISK_CLEANED_JSON = """{"consumers":[
 {"id":"adguard_querylog","size_bytes":0,"count":1,"cleanable":true,"detail":"grows"},
 {"id":"netgrip_snapshots","size_bytes":2097152,"count":7,"cleanable":true},
 {"id":"netgrip_preupdate","size_bytes":0,"count":0,"cleanable":false}]}"""

/**
 * El reparto del overlay en la pestana Almacenamiento: se lee junto a los
 * discos, se limpia por consumidor y un panel que no lo sirve no rompe nada.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiskViewModelTest {

    @Test
    fun theOverlaySplitLoadsWithTheDisks() = runDiskTest { engine, viewModel ->
        viewModel.loadStorage()
        advanceUntilIdle()
        val state = viewModel.storage.value
        assertTrue(state.loaded)
        assertNull(state.error)
        assertEquals(3, state.disk?.consumers?.size)
        // El de cero que no se puede limpiar no se pinta.
        assertEquals(
            listOf("adguard_querylog", "netgrip_snapshots"),
            DiskRules.visible(state.disk).map { it.id },
        )
        assertTrue(engine.reads.contains("/api/disk"))
    }

    @Test
    fun cleaningPaintsWhatTheRouterReturns() = runDiskTest { engine, viewModel ->
        viewModel.loadStorage()
        advanceUntilIdle()
        viewModel.cleanDisk("adguard_querylog")
        advanceUntilIdle()
        val state = viewModel.storage.value
        assertEquals("""{"id":"adguard_querylog"}""", engine.writes.single().second)
        assertEquals("/api/disk/clean", engine.writes.single().first)
        assertNull(state.cleaning)
        assertNull(state.diskError)
        assertNotNull(state.diskMessage)
        // No se repinta lo que la app esperaba, sino lo que quedo.
        assertEquals(0L, state.disk?.consumers?.first()?.sizeBytes)
    }

    @Test
    fun anEmptyIdNeverReachesTheRouter() = runDiskTest { engine, viewModel ->
        viewModel.cleanDisk("   ")
        advanceUntilIdle()
        assertTrue(engine.writes.isEmpty())
    }

    @Test
    fun aRejectedCleanupKeepsItsMessage() = runDiskTest(failClean = true) { _, viewModel ->
        viewModel.loadStorage()
        advanceUntilIdle()
        viewModel.cleanDisk("netgrip_snapshots")
        advanceUntilIdle()
        val state = viewModel.storage.value
        assertNull(state.cleaning)
        assertNull(state.diskMessage)
        assertNotNull(state.diskError)
        // Lo que habia sigue en pantalla: el fallo no borra la lectura previa.
        assertEquals(3, state.disk?.consumers?.size)
    }

    @Test
    fun anOldPanelWithoutTheSplitIsNotAnError() = runDiskTest(serveDisk = false) { _, viewModel ->
        viewModel.loadStorage()
        advanceUntilIdle()
        val state = viewModel.storage.value
        assertTrue(state.loaded)
        assertNull(state.error)
        assertNull(state.disk)
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private class Probe {
        val reads = mutableListOf<String>()
        val writes = mutableListOf<Pair<String, String>>()
    }

    private fun runDiskTest(
        serveDisk: Boolean = true,
        failClean: Boolean = false,
        block: suspend TestScope.(Probe, ShellViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val probe = Probe()
            val config = MockEngineConfig()
            config.dispatcher = StandardTestDispatcher(testScheduler)
            config.addHandler { request: HttpRequestData ->
                val path = request.url.encodedPath
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                if (request.method == HttpMethod.Post) {
                    val body = try {
                        request.body.toByteArray().decodeToString()
                    } catch (_: Throwable) {
                        ""
                    }
                    probe.writes += path to body
                    if (failClean) {
                        respond("""{"error":"rm: read-only file system"}""", HttpStatusCode.BadRequest, json)
                    } else {
                        respond(DISK_CLEANED_JSON, HttpStatusCode.OK, json)
                    }
                } else {
                    probe.reads += path
                    when {
                        path == "/api/storage" -> respond(STORAGE_EMPTY_JSON, HttpStatusCode.OK, json)
                        path == "/api/disk" && serveDisk -> respond(DISK_JSON, HttpStatusCode.OK, json)
                        else -> respond("", HttpStatusCode.NotFound)
                    }
                }
            }
            val viewModel = ShellViewModel(NetGripApi(MockEngine(config), DISK_BASE))
            block(probe, viewModel)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
