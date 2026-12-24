package dev.gnacho.netgrip.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InfoRowLayoutTest {

    @Test
    fun bothOnOneLineKeepTheValueAtItsNaturalWidth() {
        val split = InfoRowLayout.split(width = 300, gap = 16, labelMax = 80, valueMax = 100, labelMin = 40, valueMin = 60)
        assertFalse(split.stacked)
        assertEquals(100, split.valueWidth)
        assertEquals(184, split.labelWidth)
    }

    @Test
    fun wrapsByWordsWithTheClassicSplitWhenNoWordHasToBreak() {
        // "Puerta de enlace" junto a una IP: la etiqueta baja de linea por palabras.
        val split = InfoRowLayout.split(width = 216, gap = 16, labelMax = 130, valueMax = 110, labelMin = 60, valueMin = 110)
        assertFalse(split.stacked)
        assertEquals(90, split.labelWidth)
        assertEquals(110, split.valueWidth)
    }

    @Test
    fun stacksWhenAWordWouldBreakLetterByLetter() {
        // Sonda "cluster_thermal" junto a "54 °C · límite 110 °C" en 344 dp con letra grande.
        val split = InfoRowLayout.split(width = 276, gap = 16, labelMax = 150, valueMax = 200, labelMin = 150, valueMin = 70)
        assertTrue(split.stacked)
        assertEquals(276, split.labelWidth)
        assertEquals(276, split.valueWidth)
    }

    @Test
    fun stacksWhenTheValueWordDoesNotFitItsColumn() {
        val split = InfoRowLayout.split(width = 276, gap = 16, labelMax = 70, valueMax = 240, labelMin = 70, valueMin = 240)
        assertTrue(split.stacked)
    }
}
