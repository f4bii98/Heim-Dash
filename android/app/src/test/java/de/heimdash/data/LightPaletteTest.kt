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

    @Test
    fun flowerHasWhitesThenRecentColors() {
        val palette = listOf(LightColor.Hs(200f, 80f), LightColor.White(3000), LightColor.Hs(120f, 85f))
        val f = LightPalette.flower(palette, current = LightColor.Hs(0f, 90f), ColorSupport.Full, 2000, 6500)
        assertEquals(LightPalette.FlowerSize, f.size)
        assertEquals(listOf(LightColor.White(6000), LightColor.White(4000), LightColor.White(2700)), f.take(3))
        assertEquals(listOf(LightColor.Hs(0f, 90f), LightColor.Hs(200f, 80f)), f.drop(3))
    }

    @Test
    fun flowerForWhiteOnlyLightsSpansItsRange() {
        val f = LightPalette.flower(LightPalette.Defaults, null, ColorSupport.Temperature, 2200, 5000)
        assertEquals(LightColor.White(5000), f.first())
        assertEquals(LightColor.White(2200), f.last())
        assertEquals(emptyList<LightColor>(), LightPalette.flower(LightPalette.Defaults, null, ColorSupport.None, 2000, 6500))
    }

    @Test
    fun usedMovesColorToFront() {
        val palette = listOf(LightColor.White(2700), LightColor.Hs(0f, 85f), LightColor.Hs(120f, 85f))
        assertEquals(
            listOf(LightColor.Hs(121f, 84f), LightColor.White(2700), LightColor.Hs(0f, 85f)),
            LightPalette.used(palette, LightColor.Hs(121f, 84f)),
        )
        assertEquals(palette, LightPalette.used(palette, LightColor.White(4000)))
    }
}
