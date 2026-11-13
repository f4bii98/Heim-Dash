package de.heimdash.data.recipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepTimesTest {
    private fun seconds(text: String) = StepTimes.find(text).map { it.seconds }

    @Test
    fun findsMinutesAndMarksTheRange() {
        val text = "Im Ofen 25 Minuten backen."
        val m = StepTimes.find(text).single()
        assertEquals(25 * 60, m.seconds)
        assertEquals("25 Minuten", text.substring(m.start, m.end))
    }

    @Test
    fun spansUseTheLargerValue() {
        assertEquals(listOf(120), seconds("Unter Rühren 1–2 Minuten köcheln."))
        assertEquals(listOf(12 * 60), seconds("10 bis 12 Min. garen"))
        assertEquals(listOf(5 * 60), seconds("3-5 min ruhen lassen"))
    }

    @Test
    fun hoursSecondsAndDecimals() {
        assertEquals(listOf(3600), seconds("1 Stunde gehen lassen"))
        assertEquals(listOf(90 * 60), seconds("1,5 Std. schmoren"))
        assertEquals(listOf(30), seconds("30 Sekunden mixen"))
    }

    @Test
    fun severalMentionsInOneStep() {
        assertEquals(listOf(10 * 60, 5 * 60), seconds("10 Minuten kochen, dann 5 Minuten ziehen lassen."))
    }

    @Test
    fun ignoresAmountsAndWordsThatOnlyStartLikeAUnit() {
        assertTrue(seconds("200 g Mehl und 2 Eier").isEmpty())
        assertTrue(seconds("3 Minzblätter").isEmpty())
        assertTrue(seconds("Ofen auf 180 Grad").isEmpty())
    }
}
