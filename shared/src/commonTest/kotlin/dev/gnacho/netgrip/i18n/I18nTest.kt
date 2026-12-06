package dev.gnacho.netgrip.i18n

import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.wifi.ScheduleEditRules
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
