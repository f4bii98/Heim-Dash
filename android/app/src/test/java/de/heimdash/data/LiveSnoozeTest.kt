package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class LiveSnoozeTest {
    private val t0 = Instant.parse("2026-12-02T17:00:00Z")
    private val waste = WasteSchedule.Id

    @Test
    fun snoozeHidesUntilTheChosenTime() {
        val s = LiveSnoozeState().snooze(waste, t0, Duration.ofMinutes(30))
        assertTrue(s.isHidden(waste, t0))
        assertTrue(s.isHidden(waste, t0.plusSeconds(29 * 60)))
        assertFalse(s.isHidden(waste, t0.plusSeconds(30 * 60)))
        assertFalse(s.isHidden("sensor.other", t0))
    }

    @Test
    fun nothingDueBeforeTheTime() {
        val s = LiveSnoozeState().snooze(waste, t0, Duration.ofHours(1))
        val (due, next) = s.takeDue(t0.plusSeconds(59 * 60))
        assertTrue(due.isEmpty())
        assertEquals(s, next)
    }

    @Test
    fun dueOnceThenGone() {
        val s = LiveSnoozeState().snooze(waste, t0, Duration.ofMinutes(30))
        val (due, next) = s.takeDue(t0.plusSeconds(30 * 60 + 5))
        assertEquals(listOf(waste), due)
        assertTrue(next.until.isEmpty())
        assertTrue(next.takeDue(t0.plusSeconds(31 * 60)).first.isEmpty())
    }

    @Test
    fun resnoozeReplacesTheEarlierTime() {
        val s = LiveSnoozeState()
            .snooze(waste, t0, Duration.ofMinutes(30))
            .snooze(waste, t0.plusSeconds(60), Duration.ofHours(1))
        assertTrue(s.isHidden(waste, t0.plusSeconds(45 * 60)))
        assertEquals(t0.plusSeconds(61 * 60), s.until[waste])
    }

    @Test
    fun longOverdueComesBackSilently() {
        val s = LiveSnoozeState().snooze(waste, t0, Duration.ofMinutes(30))
        val (due, next) = s.takeDue(t0.plus(Duration.ofHours(5)))
        assertTrue(due.isEmpty())
        assertTrue(next.until.isEmpty())
        assertFalse(next.isHidden(waste, t0.plus(Duration.ofHours(5))))
    }

    @Test
    fun severalDueInOrderOfTheirTime() {
        val s = LiveSnoozeState()
            .snooze("b", t0, Duration.ofMinutes(60))
            .snooze("a", t0, Duration.ofMinutes(30))
            .snooze("c", t0, Duration.ofMinutes(90))
        val (due, next) = s.takeDue(t0.plusSeconds(75 * 60))
        assertEquals(listOf("a", "b"), due)
        assertEquals(setOf("c"), next.until.keys)
    }

    @Test
    fun clearEndsWithoutReminder() {
        val s = LiveSnoozeState().snooze(waste, t0, Duration.ofMinutes(30)).clear(waste)
        assertFalse(s.isHidden(waste, t0))
        assertTrue(s.takeDue(t0.plusSeconds(3600)).first.isEmpty())
    }

    @Test
    fun survivesEncodeDecode() {
        val s = LiveSnoozeState()
            .snooze(waste, t0, Duration.ofMinutes(30))
            .snooze("input_text.heimdash_live_a|b", t0, Duration.ofHours(1))
        assertEquals(s, LiveSnoozeState.decode(s.encode()))
    }

    @Test
    fun decodeSkipsBrokenEntries() {
        val s = LiveSnoozeState.decode(setOf("abc|x", "|y", "123|", "noBar", "${t0.toEpochMilli()}|ok"))
        assertEquals(mapOf("ok" to t0), s.until)
        assertTrue(LiveSnoozeState.decode(null).until.isEmpty())
    }

    @Test
    fun labels() {
        assertEquals("In 30 Min.", snoozeLabel(30))
        assertEquals("In 1 Std.", snoozeLabel(60))
        assertEquals("In 1 Std. 30 Min.", snoozeLabel(90))
        assertEquals(LiveSnoozeState.Choices.map(::snoozeLabel), listOf("In 30 Min.", "In 1 Std."))
    }
}
