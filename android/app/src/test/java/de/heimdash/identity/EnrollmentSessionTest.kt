package de.heimdash.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnrollmentSessionTest {
    /** Deutlich verschiedene Vektoren: jeder zeigt in eine eigene Achse. */
    private fun distinct(i: Int) = FloatArray(16).also { it[i] = 1f }

    @Test
    fun collectsFrontalThenBothSidesThenFrontal() {
        val s = EnrollmentSession("anna", target = 8)
        var now = 0L
        fun offer(i: Int, yaw: Float): Boolean { now += 500; return s.offer(distinct(i), yaw, now) }

        assertEquals(EnrollStep.Frontal, s.step)
        assertTrue(offer(0, 2f)); assertTrue(offer(1, -3f)); assertTrue(offer(2, 0f))
        assertEquals(EnrollStep.Side, s.step)
        assertFalse("frontal zählt jetzt nicht", offer(3, 0f))
        assertTrue(offer(3, 20f)); assertTrue(offer(4, 15f))
        assertEquals(EnrollStep.OtherSide, s.step)
        assertFalse("dieselbe Seite ist voll", offer(5, 18f))
        assertTrue(offer(5, -18f)); assertTrue(offer(6, -12f))
        assertEquals(EnrollStep.Frontal, s.step)
        assertTrue(offer(7, 1f))
        assertTrue(s.done)
        assertEquals(EnrollStep.Done, s.step)
        assertEquals(8, s.samples().size)
        assertFalse(offer(8, 0f))
    }

    @Test
    fun rejectsNearDuplicatesAndTooFastCaptures() {
        val s = EnrollmentSession("anna")
        assertTrue(s.offer(distinct(0), 0f, 1_000))
        assertFalse("zu schnell", s.offer(distinct(1), 0f, 1_100))
        val almostSame = distinct(0).also { it[1] = 0.05f }
        assertFalse("fast gleich", s.offer(almostSame, 0f, 2_000))
        assertTrue(s.offer(distinct(1), 0f, 2_500))
        assertEquals(2, s.count)
    }

    @Test
    fun automaticCaptureAcceptsSmallNaturalMovement() {
        val session = EnrollmentSession("anna")
        assertTrue(session.offer(distinct(0), 0f, 1_000))
        // Same person, small pose/expression change: cosine about 0.98.
        val moved = distinct(0).also { it[1] = 0.2f }
        assertTrue(session.offer(moved, 3f, 1_500))
    }

    @Test
    fun rejectsTooStrongTurn() {
        val s = EnrollmentSession("anna")
        var now = 0L
        repeat(3) { s.offer(distinct(it), 0f, (now + 500).also { t -> now = t }) }
        assertFalse(s.offer(distinct(5), 45f, now + 500))
    }

    @Test
    fun offeredVectorIsCopied() {
        val s = EnrollmentSession("anna")
        val v = distinct(0)
        s.offer(v, 0f, 0)
        v[0] = 0f
        assertEquals(1f, s.samples().single()[0], 0f)
    }

    @Test
    fun manualCaptureIgnoresPoseButNotDuplicates() {
        val s = EnrollmentSession("anna")
        // Kopf schief: automatisch nicht, von Hand schon, auch ohne Mindestabstand.
        assertFalse(s.offer(distinct(0), 25f, 0))
        assertTrue(s.offer(distinct(0), 25f, 1, force = true))
        assertFalse("dasselbe Bild nicht doppelt", s.offer(distinct(0), 25f, 2, force = true))
        assertTrue(s.offer(distinct(1), 25f, 3, force = true))
        assertEquals(2, s.count)
    }
}
