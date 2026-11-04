package de.heimdash.data.recipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingPlannerTest {
    private val salmon = SampleRecipes.salmon
    private fun plan(r: Recipe) = CookingPlanner.plan(r.steps)

    @Test fun dependenciesComeFirst() {
        for (r in SampleRecipes.all) {
            val p = plan(r)
            for (s in r.steps) for (a in s.after) {
                assertTrue("${r.title}: ${s.id} nach $a", p.of(s.id)!!.start >= p.of(a)!!.end)
            }
        }
    }

    @Test fun handsNeverOverlap() {
        for (r in SampleRecipes.all) {
            val p = plan(r).steps.filter { it.handsEnd > it.start }.sortedBy { it.start }
            p.zipWithNext().forEach { (a, b) -> assertTrue("${r.title}: ${a.stepId}/${b.stepId}", b.start >= a.handsEnd) }
        }
    }

    @Test fun ovenAndPrepRunInParallel() {
        val p = plan(salmon)
        // Nacheinander wären es 88 Minuten; parallel bestimmen Schneiden, Kartoffeln und Servieren die Zeit.
        assertTrue("Gesamt ${p.totalMinutes}", p.totalMinutes <= 58)
        // Der Lachs kommt erst gegen Ende der Kartoffeln in den Ofen, beide sind gleichzeitig fertig.
        assertEquals(p.of("s4")!!.end, p.of("s7")!!.end)
        // Vorheizen endet kurz vor dem ersten Backen, nicht lange vorher.
        val gap = p.of("s4")!!.start - p.of("s1")!!.end
        assertTrue("Ofen wartet $gap min: ${p.steps}", gap in 0..5)
    }

    @Test fun pastaIsQuick() {
        val p = plan(SampleRecipes.aglio)
        assertTrue("Gesamt ${p.totalMinutes}", p.totalMinutes in 20..24)
    }

    @Test fun cycleFallsBackToSequence() {
        val steps = listOf(
            Step("a", "A", 5, after = listOf("b")),
            Step("b", "B", 5, after = listOf("a")),
        )
        assertEquals(10, CookingPlanner.plan(steps).totalMinutes)
    }

    @Test fun livePlanShiftsWithDelay() {
        val static = plan(SampleRecipes.aglio)
        // Zehn Minuten nichts getan: alles rutscht nach hinten.
        val live = CookingPlanner.live(SampleRecipes.aglio.steps, static, emptyMap(), now = 10)
        assertEquals(static.totalMinutes + 10, live.totalMinutes)
    }

    @Test fun runningStepKeepsItsEnd() {
        val r = SampleRecipes.aglio
        val static = plan(r)
        val progress = mapOf("s1" to StepProgress.Running(0))
        val live = CookingPlanner.live(r.steps, static, progress, now = 2)
        assertEquals(10, live.of("s1")!!.end)
        assertTrue(live.of("s3")!!.start >= 10)
    }
}
