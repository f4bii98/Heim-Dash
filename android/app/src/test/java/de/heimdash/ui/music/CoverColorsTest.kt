package de.heimdash.ui.music

import org.junit.Assert.*
import org.junit.Test

class CoverColorsTest {
    private fun r(c: Int) = c shr 16 and 0xFF
    private fun g(c: Int) = c shr 8 and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test fun redCoverGivesDarkRedBackground() {
        val (top, bottom) = CoverColors.background(IntArray(576) { 0xFFE0202A.toInt() })
        assertTrue(r(top) > g(top) && r(top) > b(top))
        // Dunkel genug für weiße Schrift.
        assertTrue(r(top) <= 0.5 * 255)
        assertTrue(r(bottom) < r(top))
    }

    @Test fun secondColorComesFromAnotherHue() {
        val pixels = IntArray(576) { if (it < 400) 0xFF2050E0.toInt() else 0xFFF0C020.toInt() }
        val (top, bottom) = CoverColors.background(pixels)
        assertTrue("oben blau", b(top) > r(top))
        assertTrue("unten gelblich", r(bottom) > b(bottom))
    }

    @Test fun greyAndTransparentCoversStayCalm() {
        val (top, _) = CoverColors.background(IntArray(576) { 0xFF808080.toInt() })
        assertEquals(r(top), b(top))
        val (empty, _) = CoverColors.background(IntArray(16))
        assertEquals(0xFF, empty ushr 24)
    }
}
