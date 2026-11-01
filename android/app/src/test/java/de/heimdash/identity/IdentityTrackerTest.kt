package de.heimdash.identity

import de.heimdash.identity.IdentityDecision.Household
import de.heimdash.identity.IdentityDecision.SignIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityTrackerTest {
    private val anna = Sighting.Known("anna")
    private val jonas = Sighting.Known("jonas")
    private fun tracker() = IdentityTracker(stableHits = 3, maxGapMs = 1_500, cooldownMs = 8_000, absentMs = 15_000)

    @Test
    fun switchesOnlyAfterThreeStableHits() {
        val t = tracker()
        assertNull(t.offer(anna, 0))
        assertNull(t.offer(anna, 200))
        assertEquals(SignIn("anna"), t.offer(anna, 400))
        // Weitere Treffer melden nichts Neues.
        assertNull(t.offer(anna, 600))
        assertNull(t.offer(anna, 10_000))
    }

    @Test
    fun differentSightingRestartsCount() {
        val t = tracker()
        t.offer(anna, 0)
        t.offer(anna, 200)
        assertNull(t.offer(jonas, 400))
        assertNull(t.offer(anna, 600))
        assertNull(t.offer(anna, 800))
        assertEquals(SignIn("anna"), t.offer(anna, 1_000))
    }

    @Test
    fun longGapRestartsCount() {
        val t = tracker()
        t.offer(anna, 0)
        t.offer(anna, 200)
        assertNull(t.offer(anna, 2_000))
        assertNull(t.offer(anna, 2_200))
        assertEquals(SignIn("anna"), t.offer(anna, 2_400))
    }

    @Test
    fun unclearFacesNeitherCountNorBreakTheRun() {
        val t = tracker()
        t.offer(anna, 0)
        assertNull(t.offer(Sighting.Unclear, 200))
        t.offer(anna, 400)
        assertEquals(SignIn("anna"), t.offer(anna, 600))
    }

    @Test
    fun anotherKnownPersonTakesOverRightAway() {
        val t = tracker()
        t.offer(anna, 0); t.offer(anna, 200); t.offer(anna, 400)
        // Jonas direkt danach: nach drei stabilen Treffern, ohne Ruhezeit.
        assertNull(t.offer(jonas, 600))
        assertNull(t.offer(jonas, 800))
        assertEquals(SignIn("jonas"), t.offer(jonas, 1_000))
    }

    @Test
    fun cooldownKeepsHouseholdFromFlickering() {
        val t = tracker()
        t.offer(anna, 0); t.offer(anna, 200); t.offer(anna, 400)
        // Gleich danach mehrere Gesichter: die Haushaltsansicht erst nach der Ruhezeit.
        var decision: IdentityDecision? = null
        var now = 400L
        while (decision == null && now < 9_000) {
            now += 200
            decision = t.offer(Sighting.Several, now)
        }
        assertEquals(Household, decision)
        assertTrue(now >= 8_400)
    }

    @Test
    fun severalPeopleShowHousehold() {
        val t = tracker()
        t.offer(Sighting.Several, 0)
        t.offer(Sighting.Several, 200)
        assertEquals(Household, t.offer(Sighting.Several, 400))
    }

    @Test
    fun unknownPersonShowsHouseholdAfterKnown() {
        val t = tracker()
        t.offer(anna, 0); t.offer(anna, 200); t.offer(anna, 400)
        var now = 9_000L
        assertNull(t.offer(Sighting.Unknown, now))
        assertNull(t.offer(Sighting.Unknown, now + 200))
        assertEquals(Household, t.offer(Sighting.Unknown, now + 400))
    }

    @Test
    fun absenceShowsHouseholdAfterTimeout() {
        val t = tracker()
        t.offer(anna, 0); t.offer(anna, 200); t.offer(anna, 400)
        assertNull(t.offer(Sighting.Nobody, 5_000))
        assertNull(t.offer(Sighting.Nobody, 15_000))
        assertEquals(Household, t.offer(Sighting.Nobody, 15_400))
        assertNull(t.offer(Sighting.Nobody, 20_000))
    }

    @Test
    fun absenceCountsFromStartWhenNobodyWasSeen() {
        val t = tracker()
        assertNull(t.offer(Sighting.Nobody, 1_000))
        assertNull(t.offer(Sighting.Nobody, 15_000))
        assertEquals(Household, t.offer(Sighting.Nobody, 16_000))
    }

    @Test
    fun restartResetsAbsenceClock() {
        val t = tracker()
        t.offer(Sighting.Nobody, 0)
        t.restart(14_000)
        assertNull(t.offer(Sighting.Nobody, 16_000))
        assertEquals(Household, t.offer(Sighting.Nobody, 29_000))
    }

    @Test
    fun manualChoiceLocksUntilPersonLeaves() {
        val t = tracker()
        t.manual("anna", 0)
        assertTrue(t.locked)
        var now = 10_000L
        repeat(10) { assertNull(t.offer(jonas, now)); now += 200 }
        repeat(5) { assertNull(t.offer(Sighting.Several, now)); now += 200 }
        // Niemand mehr da: Haushaltsansicht und Sperre aufgehoben.
        assertNull(t.offer(Sighting.Nobody, now))
        assertEquals(Household, t.offer(Sighting.Nobody, now + 15_000))
        assertFalse(t.locked)
        now += 30_000
        t.offer(jonas, now); t.offer(jonas, now + 200)
        assertEquals(SignIn("jonas"), t.offer(jonas, now + 400))
    }

    @Test
    fun manualChoiceOfRecognizedProfileIsNotRepeated() {
        val t = tracker()
        t.manual("anna", 0)
        assertEquals(SignIn("anna"), t.current)
    }
}

class IdentityTrackerStableTest {
    @Test
    fun stableNeedsThreeHitsAndResetsOnNobody() {
        val t = IdentityTracker()
        t.offer(Sighting.Known("anna"), 0)
        t.offer(Sighting.Known("anna"), 200)
        assertNull(t.stable)
        t.offer(Sighting.Known("anna"), 400)
        assertEquals(Sighting.Known("anna"), t.stable)
        t.offer(Sighting.Nobody, 600)
        assertNull(t.stable)
    }
}
