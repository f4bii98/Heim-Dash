package de.heimdash.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityTrackerTest {
    private fun tracker() = ProximityTracker(
        nearEnter = 0.16f, approachFrom = 0.10f, nearLeave = 0.12f, dwellMs = 1_000, dwellGraceMs = 500, nearHoldMs = 2_000, roomHoldMs = 60_000,
        reachShare = 0.3f, reachHits = 2, reachHoldMs = 1_000,
    )

    private fun ProximityTracker.frame(now: Long, face: Float? = null, checked: Boolean = true, motion: Float = 0f, moved: Boolean = false) =
        offer(now, face, checked, motion, moved)

    @Test
    fun startsAway() {
        assertEquals(Nearness.Away, tracker().frame(0).nearness)
    }

    @Test
    fun motionMeansSomeoneIsInTheRoomUntilItGoesQuiet() {
        val t = tracker()
        assertEquals(Nearness.Room, t.frame(0, motion = 0.05f, moved = true).nearness)
        assertEquals(Nearness.Room, t.frame(59_000).nearness)
        assertEquals(Nearness.Away, t.frame(61_000).nearness)
    }

    @Test
    fun smallFaceIsInTheRoomLargeFaceIsNear() {
        val t = tracker()
        assertEquals(Nearness.Room, t.frame(0, face = 0.08f).nearness)
        // Erst nach einem Moment Draufschauen an der Schwelle.
        assertEquals(Nearness.Room, t.frame(200, face = 0.2f).nearness)
        assertEquals(Nearness.Room, t.frame(700, face = 0.2f).nearness)
        assertEquals(Nearness.Near, t.frame(1_200, face = 0.2f).nearness)
    }

    @Test
    fun aShortGlanceDoesNotSwitch() {
        val t = tracker()
        t.frame(0, face = 0.2f)
        t.frame(400, face = 0.08f)
        // Länger als die Toleranz unter der Schwelle: Das Draufschauen beginnt von vorn.
        assertEquals(Nearness.Room, t.frame(1_100, face = 0.08f).nearness)
        assertEquals(Nearness.Room, t.frame(1_200, face = 0.2f).nearness)
        assertEquals(Nearness.Room, t.frame(2_000, face = 0.2f).nearness)
        assertEquals(Nearness.Near, t.frame(2_300, face = 0.2f).nearness)
    }

    @Test
    fun aSingleMissedFaceDoesNotRestartTheDwell() {
        val t = tracker()
        t.frame(0, face = 0.2f)
        t.frame(300)
        t.frame(600, face = 0.2f)
        assertEquals(Nearness.Near, t.frame(1_000, face = 0.2f).nearness)
    }

    @Test
    fun nearHasHysteresisAndHoldsBriefly() {
        val t = tracker()
        t.frame(0, face = 0.17f)
        assertEquals(Nearness.Near, t.frame(1_000, face = 0.17f).nearness)
        // Zwischen den Schwellen bleibt es nah.
        assertEquals(Nearness.Near, t.frame(1_200, face = 0.13f).nearness)
        // Gesicht weg: noch kurz nah, dann im Raum.
        assertEquals(Nearness.Near, t.frame(2_500).nearness)
        assertEquals(Nearness.Room, t.frame(3_500).nearness)
        // Von unten kommend reicht die untere Schwelle nicht.
        assertEquals(Nearness.Room, t.frame(4_000, face = 0.13f).nearness)
        assertEquals(Nearness.Room, t.frame(5_500, face = 0.13f).nearness)
    }

    @Test
    fun framesWithoutFaceSearchKeepTheFaceState() {
        val t = tracker()
        t.frame(0, face = 0.2f)
        t.frame(1_000, face = 0.2f)
        assertEquals(Nearness.Near, t.frame(2_000, checked = false).nearness)
    }

    @Test
    fun largeMotionInARowIsAHandComing() {
        val t = tracker()
        assertFalse(t.frame(0, motion = 0.4f, moved = true).reaching)
        val reaching = t.frame(300, motion = 0.45f, moved = true)
        assertTrue(reaching.reaching)
        // Eine Hand allein schaltet nicht um; dafür muss jemand draufschauen.
        assertEquals(Nearness.Room, reaching.nearness)
        assertTrue(t.frame(900).reaching)
        assertFalse(t.frame(1_400).reaching)
    }

    @Test
    fun singleLargeChangeIsNotAHand() {
        val t = tracker()
        t.frame(0, motion = 0.5f, moved = true)
        assertFalse(t.frame(300, motion = 0.05f, moved = true).reaching)
    }

    @Test
    fun resetForgetsEverything() {
        val t = tracker()
        t.frame(0, face = 0.2f)
        t.reset()
        assertEquals(Nearness.Away, t.state.nearness)
        assertEquals(Nearness.Away, t.frame(100).nearness)
    }

    @Test
    fun approachGrowsWithFaceSize() {
        val t = tracker()
        assertEquals(0f, t.frame(0, face = 0.09f).approach)
        val mid = t.frame(200, face = 0.13f)
        assertEquals(Nearness.Room, mid.nearness)
        assertEquals(0.5f, mid.approach, 0.001f)
        assertEquals(1f, t.frame(400, face = 0.2f).approach)
    }

    @Test
    fun approachSurvivesAMissedFrame() {
        val t = tracker()
        t.frame(0, face = 0.13f)
        // Bei einem Bild pro Sekunde fehlt das Gesicht mal in einem Bild; der Stand bleibt.
        assertEquals(0.5f, t.frame(1_000).approach, 0.001f)
        assertEquals(0.5f, t.frame(2_000).approach, 0.001f)
        assertEquals(0f, t.frame(3_000).approach)
    }

    @Test
    fun approachIgnoresFramesWithoutFaceSearch() {
        val t = tracker()
        t.frame(0, face = 0.13f)
        assertEquals(0.5f, t.frame(300, checked = false).approach, 0.001f)
    }
}
