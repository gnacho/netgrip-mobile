package dev.gnacho.netgrip.domain.sites

import dev.gnacho.netgrip.data.dto.BoardDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DeviceNameRulesTest {

    @Test
    fun theDisplayNameWinsOverTheHostname() {
        val board = BoardDto(hostname = "AX9000", model = "Xiaomi AX9000", displayName = "Salón", displayNameCustom = true)
        assertEquals("Salón", DeviceNameRules.effectiveName(board))
    }

    @Test
    fun anOlderRouterFallsBackToTheHostname() {
        assertEquals("rt2", DeviceNameRules.effectiveName(BoardDto(hostname = "rt2", model = "Redmi AX6")))
        assertEquals("rt3", DeviceNameRules.effectiveName(BoardDto(hostname = " rt3 ", displayName = "  ")))
        assertNull(DeviceNameRules.effectiveName(BoardDto()))
        assertNull(DeviceNameRules.effectiveName(null))
    }

    @Test
    fun lengthCountsCharactersLikeTheRouter() {
        assertEquals(5, DeviceNameRules.length("Salón"))
        assertEquals(1, DeviceNameRules.length("📡"), "un emoji es un caracter, no dos unidades UTF-16")
        assertEquals(3, DeviceNameRules.length("  abc  "))
    }

    @Test
    fun validationMatchesTheServer() {
        assertNull(DeviceNameRules.error(""), "vacio vuelve al hostname")
        assertNull(DeviceNameRules.error("Desván AP"))
        assertNull(DeviceNameRules.error("a".repeat(48)))
        assertNotNull(DeviceNameRules.error("a".repeat(49)))
        assertNull(DeviceNameRules.error("📡".repeat(48)))
        assertNotNull(DeviceNameRules.error("uno\ndos"))
        assertNotNull(DeviceNameRules.error("tab\tname"))
        assertNotNull(DeviceNameRules.error("a;b"))
        assertNotNull(DeviceNameRules.error("a`b"))
    }

    @Test
    fun theListShowsTheModelUnderTheName() {
        val lines = DeviceNameRules.listLines(
            SavedDevice(id = "d", url = "https://192.168.1.1", name = "Salón", model = "Xiaomi AX9000"),
        )
        assertEquals(DeviceLines("Salón", "Xiaomi AX9000", "https://192.168.1.1"), lines)
    }

    @Test
    fun aFleetImportNotOpenedYetHasNoModelLine() {
        val lines = DeviceNameRules.listLines(SavedDevice(id = "d", url = "https://192.168.1.3", name = "Desván", fromFleet = true))
        assertEquals("Desván", lines.title)
        assertNull(lines.model)
        val unnamed = DeviceNameRules.listLines(SavedDevice(id = "d", url = "https://192.168.1.4"))
        assertEquals("192.168.1.4", unnamed.title)
    }
}
