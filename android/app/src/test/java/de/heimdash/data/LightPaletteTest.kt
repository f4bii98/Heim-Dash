package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightPaletteTest {
    @Test
    fun roundTrip() {
        val colors = listOf(LightColor.White(2700), LightColor.Hs(123.5f, 64f))
        assertEquals(colors, LightPalette.decode(LightPalette.encode(colors)))
        assertEquals(LightPalette.Defaults, LightPalette.decode(LightPalette.encode(LightPalette.Defaults)))
    }

    @Test
    fun emptyStaysEmptyAndJunkIsSkipped() {
        assertEquals(emptyList<LightColor>(), LightPalette.decode(""))
        assertEquals(listOf(LightColor.White(4000)), LightPalette.decode("x:1;w:4000;hs:abc:1;w"))
    }

    @Test
    fun matchesAcrossHueWrap() {
        assertTrue(LightPalette.matches(LightColor.Hs(357f, 84f), LightColor.Hs(2f, 85f)))
        assertFalse(LightPalette.matches(LightColor.Hs(0f, 30f), LightColor.Hs(0f, 85f)))
        assertTrue(LightPalette.matches(LightColor.White(2750), LightColor.White(2700)))
        assertFalse(LightPalette.matches(LightColor.White(2700), LightColor.Hs(30f, 85f)))
    }
}
