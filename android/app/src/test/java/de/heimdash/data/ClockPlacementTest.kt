package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockPlacementTest {
    @Test
    fun withoutPeopleTheClockStaysLargeAndPlain() {
        val p = placeClock(null)
        assertEquals(0.30f, p.fontSize)
        assertFalse(p.depth)
    }

    @Test
    fun freeSpaceKeepsTheLargestClockWithDepth() {
        val p = placeClock({ _, _ -> 0f })
        assertEquals(ClockPlacement(0.30f, 0.06f, depth = true), p)
    }

    @Test
    fun coveredDigitsShrinkTheClock() {
        // Personen bedecken alles unterhalb von 30 % der Höhe; kleinere Uhren passen darüber.
        val p = placeClock({ size, top -> if (top + size > 0.30f) 0.5f else 0f })
        assertTrue(p.depth)
        assertTrue(p.fontSize + p.top <= 0.30f)
        assertEquals(0.27f, p.fontSize)
    }

    @Test
    fun hiddenEverywhereDropsTheDepthEffect() {
        val p = placeClock({ _, _ -> 0.8f })
        assertFalse(p.depth)
        assertEquals(0.30f, p.fontSize)
    }

    @Test
    fun minTopKeepsTheClockBelowTheLiveTab() {
        // Ohne Personen steht die Uhr sonst ganz oben; unter der Lasche rückt sie tiefer.
        val p = placeClock(null, minTop = 0.3f)
        assertEquals(0.3f, p.top)
        // Mit Tiefeneffekt kommen nur Oberkanten ab minTop in Frage.
        var lowest = 1f
        placeClock({ _, top -> lowest = minOf(lowest, top); 0f }, minTop = 0.25f)
        assertTrue(lowest >= 0.25f)
    }

    @Test
    fun coverageAveragesTheMaskInARectangle() {
        // Linke Hälfte voll bedeckt, rechte frei.
        val w = 8
        val h = 4
        val pixels = IntArray(w * h) { if (it % w < w / 2) 0xFF shl 24 else 0 }
        val c = SubjectCoverage.fromAlpha(pixels, w, h)
        assertEquals(1f, c.average(0f, 0f, 0.5f, 1f), 0.01f)
        assertEquals(0f, c.average(0.5f, 0f, 1f, 1f), 0.01f)
        assertEquals(0.5f, c.average(0f, 0f, 1f, 1f), 0.05f)
        assertEquals(0f, c.at(-0.1f, 0.5f))
    }
}
