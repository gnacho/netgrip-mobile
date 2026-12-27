package dev.gnacho.netgrip.i18n

import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.wifi.ScheduleEditRules
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class I18nTest {

    @BeforeTest
    fun reset() {
        I18n.set(Lang.ES)
    }

    @AfterTest
    fun restore() {
        I18n.set(Lang.ES)
    }

    @Test
    fun source_language_returns_the_text() {
        assertEquals("Guardar", tr("Guardar"))
    }

    @Test
    fun english_returns_the_translation() {
        I18n.set(Lang.EN)
        assertEquals("Save", tr("Guardar"))
        assertEquals("Settings", tr("Ajustes"))
    }

    @Test
    fun placeholders_are_replaced() {
        I18n.set(Lang.EN)
        assertEquals("2 clients", tr("{0} clientes", 2))
        assertEquals("1 client", tr("1 cliente"))
    }

    @Test
    fun back_label_names_the_current_network() {
        assertEquals("Dispositivos de Casa", tr("Dispositivos de {0}", "Casa"))
        I18n.set(Lang.EN)
        assertEquals("Devices in Casa", tr("Dispositivos de {0}", "Casa"))
        assertEquals("All networks", tr("Todas las redes"))
    }

    @Test
    fun the_app_card_speaks_english_too() {
        I18n.set(Lang.EN)
        assertEquals("Check for updates", tr("Buscar actualizaciones"))
        assertEquals("Build", tr("Compilación"))
        assertEquals("Unknown version", tr("Versión desconocida"))
        assertEquals("Asking GitHub", tr("Preguntando a GitHub"))
        assertEquals("See version 0.10.0", tr("Ver la versión {0}", "0.10.0"))
        assertEquals(
            "GitHub answered something unexpected (code 502).",
            tr("GitHub ha respondido algo inesperado (código {0}).", 502),
        )
        listOf(
            "La app no consulta nada por su cuenta: pulsa para preguntar si hay una versión nueva.",
            "La app no instala nada: abre la página de la versión y el APK se instala a mano.",
            "No se sabe qué versión lleva este móvil, así que no hay nada que comparar",
            "GitHub ha limitado las consultas desde esta red. Inténtalo dentro de un rato.",
            "No se ha podido llegar a GitHub. Comprueba que este móvil tiene salida a Internet.",
        ).forEach { source ->
            assertNotEquals(source, tr(source), "sin traducir: $source")
        }
    }

    @Test
    fun missing_translation_falls_back_to_the_source() {
        I18n.set(Lang.EN)
        assertEquals("Sin traduccion", tr("Sin traduccion"))
    }

    @Test
    fun decimals_follow_the_language() {
        val bytes = 537_290_342L
        assertEquals("512,4 MiB", Formats.bytes(bytes))
        I18n.set(Lang.EN)
        assertEquals("512.4 MiB", Formats.bytes(bytes))
    }

    @Test
    fun day_names_follow_the_language() {
        assertEquals("todos los días", ScheduleEditRules.daysSummary(setOf(0, 1, 2, 3, 4, 5, 6)))
        I18n.set(Lang.EN)
        assertEquals("every day", ScheduleEditRules.daysSummary(setOf(0, 1, 2, 3, 4, 5, 6)))
        assertEquals("S", ScheduleEditRules.dayNames[0])
    }

    @Test
    fun a_missing_translation_falls_back_to_english_then_to_the_source() {
        val english = mapOf("Guardar" to "Save", "Ajustes" to "Settings")
        val german = mapOf("Guardar" to "Speichern")
        assertEquals("Speichern", lookup("Guardar", german, english))
        assertEquals("Settings", lookup("Ajustes", german, english))
        assertEquals("Nada", lookup("Nada", german, english))
    }

    @Test
    fun every_language_but_the_source_has_a_catalog() {
        Lang.entries.forEach { lang ->
            if (lang == Lang.ES) {
                assertEquals(null, catalogFor(lang))
            } else {
                assertNotEquals(null, catalogFor(lang), "sin catalogo: ${lang.code}")
            }
        }
        assertEquals(15, Lang.entries.size)
    }

    @Test
    fun a_new_install_starts_in_the_system_language_or_english() {
        assertEquals(Lang.DE, Lang.initial(null, "de"))
        assertEquals(Lang.PT, Lang.initial(null, "pt-PT"))
        assertEquals(Lang.ZH, Lang.initial(null, "zh_CN"))
        assertEquals(Lang.EN, Lang.initial(null, "pl"))
        assertEquals(Lang.EN, Lang.initial(null, null))
        assertEquals(Lang.ES, Lang.initial("es", "ja"))
        assertEquals(Lang.JA, Lang.initial("ja", "es"))
        assertEquals(Lang.EN, Lang.initial("xx", "pl"))
    }

    @Test
    fun a_stored_code_that_is_not_in_the_list_keeps_the_old_default() {
        assertEquals(Lang.ES, Lang.parse("xx"))
        assertEquals(Lang.ES, Lang.parse(null))
        assertEquals(Lang.KO, Lang.parse("ko"))
    }

    @Test
    fun the_decimal_separator_is_the_one_of_each_language() {
        val bytes = 537_290_342L
        I18n.set(Lang.DE)
        assertEquals("512,4 MiB", Formats.bytes(bytes))
        I18n.set(Lang.JA)
        assertEquals("512.4 MiB", Formats.bytes(bytes))
        I18n.set(Lang.HI)
        assertEquals("512.4 MiB", Formats.bytes(bytes))
    }
}
