package dev.gnacho.netgrip.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Una flota se olvida entera (#128): las listas de routers no tienen forma de
 * quitar uno solo. Se comprueba sobre el codigo de la UI porque Compose no
 * corre en los tests de host.
 */
class NoSingleRouterRemovalTest {

    private val ui = File("src/commonMain/kotlin/dev/gnacho/netgrip/ui")

    @Test
    fun noScreenRemovesASingleRouter() {
        val sources = ui.walk().filter { it.extension == "kt" }.toList()
        assertTrue(sources.size > 10, "se leen los fuentes de la UI desde ${ui.absolutePath}")
        sources.forEach { file ->
            assertFalse(file.readText().contains("removeDevice("), "${file.name} quita un router suelto")
        }
    }

    @Test
    fun theRouterRowsHaveNoRemoveAction() {
        listOf("sites/SitesScreen.kt", "shell/SiteBar.kt").forEach { path ->
            val source = File(ui, path).readText()
            assertFalse(source.contains("onRemove"), "$path tiene una accion de quitar por router")
            assertFalse(source.contains("tr(\"Quitar dispositivo\")"), path)
            assertTrue(source.contains("ForgetNetworkDialog("), "$path olvida la red entera")
        }
    }
}
