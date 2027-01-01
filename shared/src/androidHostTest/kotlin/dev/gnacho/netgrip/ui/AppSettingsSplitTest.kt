package dev.gnacho.netgrip.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Ajustes de la app separados de los del router (#162). Lo que vale para
 * todos los routers (tema, idioma, version de la app, bloqueo del movil) no
 * se pinta en la pestana de un router, que falla entera si el router no
 * responde; vive en su propia pantalla, a la que se llega desde la lista de
 * redes y desde los ajustes del router.
 */
class AppSettingsSplitTest {

    private val ui = File("src/commonMain/kotlin/dev/gnacho/netgrip/ui")

    /** Cuerpo de una funcion @Composable, hasta la siguiente de nivel superior. */
    private fun body(file: String, name: String): String {
        val text = File(ui, file).readText()
        val start = text.indexOf("fun $name(")
        assertTrue(start >= 0, "$name en $file")
        val next = Regex("""\n(?:internal |private )?fun |\n@Composable""").find(text, start + 1)
        return text.substring(start, next?.range?.first ?: text.length)
    }

    @Test
    fun theRouterSettingsDoNotShowTheAppCards() {
        val router = body("shell/SettingsScreen.kt", "SettingsScreen")
        listOf("AppearanceCard(", "AppCard(", "PhoneLockCard(").forEach { card ->
            assertTrue(card !in router, "$card en los ajustes del router")
        }
        assertTrue("AppSettingsLinkCard(" in router, "enlace a los ajustes de la app")
        val access = body("shell/SettingsScreen.kt", "WriteProtectionCard")
        assertTrue("setWriteProtection" !in access, "el interruptor global no esta en la tarjeta del router")
    }

    @Test
    fun theAppSettingsHoldTheAppWideCards() {
        val app = body("shell/AppSettingsScreen.kt", "AppSettingsScreen")
        listOf("AppearanceCard(", "AppCard(", "PhoneLockCard(").forEach { card ->
            assertTrue(card in app, "$card en los ajustes de la app")
        }
        assertTrue("setWriteProtection" in body("shell/SettingsScreen.kt", "PhoneLockCard"))
    }

    @Test
    fun theNetworksListOpensTheAppSettings() {
        val list = body("sites/SitesScreen.kt", "NetworksListScreen")
        assertTrue("IconButton(onClick = onOpenAppSettings)" in list, "icono junto al +")
        val app = File(ui, "App.kt").readText()
        assertTrue("SiteLevel.AppSettings ->" in app && "onOpenAppSettings = { level = SiteLevel.AppSettings }" in app)
    }
}
