package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class TimersTest {
    private var now = Instant.parse("2026-10-28T12:00:00Z")
    private fun timers() = Timers { now }
    private fun later(seconds: Long) { now = now.plusSeconds(seconds) }

    private class MemoryStorage(var data: String? = null) : TimerStorage {
        override fun load() = data
        override fun save(data: String) { this.data = data }
    }

    @Test fun remainingCountsDownAndPauses() {
        val t = timers()
        val pizza = t.start(Duration.ofMinutes(10), "Pizza")
        later(90)
        assertEquals(Duration.ofSeconds(510), t.get(pizza.id)!!.remaining(now))
        t.pause(pizza.id)
        later(600)
        assertEquals(Duration.ofSeconds(510), t.get(pizza.id)!!.remaining(now))
        t.resume(pizza.id)
        later(10)
        assertEquals(Duration.ofSeconds(500), t.get(pizza.id)!!.remaining(now))
        assertEquals(500f / 600f, t.get(pizza.id)!!.fraction(now), 0.001f)
    }

    @Test fun severalTimersRingIndependently() {
        val t = timers()
        val tea = t.start(Duration.ofMinutes(3), "Tee")
        val roast = t.start(Duration.ofMinutes(45), "Braten")
        t.start(Duration.ofSeconds(30))
        assertEquals(3, t.entries.size)
        assertEquals(now.plusSeconds(30), t.nextEnd())

        later(31)
        assertEquals(listOf<String?>(null), t.tick().map { it.name })
        later(150)
        assertEquals(listOf("Tee"), t.tick().map { it.name })
        assertTrue(t.tick().isEmpty())
        assertEquals(2, t.ringing.size)
        assertEquals(listOf(roast.id), t.active.map { it.id })
        assertEquals(roast.endsAt, t.nextEnd())

        t.stopRinging()
        assertEquals(listOf("Braten"), t.entries.map { it.name })
        assertNull(t.get(tea.id))
    }

    @Test fun ringingTimerCanBeExtendedOrRepeated() {
        val t = timers()
        val eggs = t.start(Duration.ofMinutes(7), "Eier")
        later(7 * 60)
        t.tick()
        t.addMinute(eggs.id)
        assertEquals(TimerPhase.Running, t.get(eggs.id)!!.phase)
        assertEquals(Duration.ofMinutes(1), t.get(eggs.id)!!.remaining(now))
        later(60)
        t.tick()
        t.repeat(eggs.id)
        assertEquals(Duration.ofMinutes(7), t.get(eggs.id)!!.remaining(now))
        t.addMinute(eggs.id)
        assertEquals(Duration.ofMinutes(8), t.get(eggs.id)!!.remaining(now))
        assertEquals(1f, t.get(eggs.id)!!.fraction(now), 0.001f)
    }

    @Test fun namesMatchLoosely() {
        val t = timers()
        t.start(Duration.ofMinutes(5), "Brötchen")
        t.start(Duration.ofMinutes(5), "Pizza")
        assertEquals(1, t.named("broetchen").size)
        assertEquals(1, t.named("PIZZA").size)
        assertTrue(t.named("Nudeln").isEmpty())
    }

    @Test fun survivesRestart() {
        val storage = MemoryStorage()
        val before = timers().apply { attach(storage) }
        val pizza = before.start(Duration.ofMinutes(10), "Pizza\tmit Tab")
        val paused = before.start(Duration.ofMinutes(20))
        before.pause(paused.id)
        later(120)

        val after = timers().apply { attach(storage) }
        assertEquals(2, after.entries.size)
        assertEquals("Pizza mit Tab", after.get(pizza.id)!!.name)
        assertEquals(Duration.ofMinutes(8), after.get(pizza.id)!!.remaining(now))
        assertEquals(TimerPhase.Paused, after.get(paused.id)!!.phase)
        assertEquals(Duration.ofMinutes(20), after.get(paused.id)!!.remaining(now))
        assertEquals(listOf(RecentTimer(null, Duration.ofMinutes(20)), RecentTimer("Pizza mit Tab", Duration.ofMinutes(10))), after.recents)
    }

    @Test fun expiredWhileClosedRingsButOldOnesAreDropped() {
        val storage = MemoryStorage()
        timers().apply {
            attach(storage)
            start(Duration.ofMinutes(5), "Kurz")
            start(Duration.ofMinutes(60), "Lang")
        }
        later(10 * 60)
        val after = timers().apply { attach(storage) }
        assertEquals(listOf("Kurz"), after.ringing.map { it.name })
        assertEquals(listOf("Lang"), after.active.map { it.name })

        // Viel später: der verpasste Ablauf klingelt nicht mehr.
        later(3 * 3600)
        val much = timers().apply { attach(storage) }
        assertTrue(much.entries.isEmpty())
    }

    @Test fun recentsAreDistinctAndLimited() {
        val t = timers()
        repeat(8) { t.start(Duration.ofMinutes(it + 1L)) }
        t.start(Duration.ofMinutes(8))
        t.start(Duration.ofMinutes(8), "Pizza")
        assertEquals(Timers.MaxRecents, t.recents.size)
        assertEquals(RecentTimer("Pizza", Duration.ofMinutes(8)), t.recents[0])
        assertEquals(RecentTimer(null, Duration.ofMinutes(8)), t.recents[1])
        assertEquals(1, t.recents.count { it == RecentTimer(null, Duration.ofMinutes(8)) })
    }

    @Test fun scheduledAlertsSurviveRestartAndOldTimerStorageStillLoads() {
        val storage = MemoryStorage()
        val t = timers().apply { attach(storage) }
        t.start(Duration.ofHours(19), "Frühdienst", TimerKind.Alarm)
        t.start(Duration.ofHours(2), "Wäsche", TimerKind.Reminder)
        later(3600)
        val restored = timers().apply { attach(storage) }
        assertEquals(listOf(TimerKind.Alarm, TimerKind.Reminder), restored.entries.map { it.kind })
        assertEquals(Duration.ofHours(18), restored.entries.first().remaining(now))
        assertTrue(restored.recents.isEmpty())
        val legacy = "T\t1\tRunning\t60000\t60000\t${now.plusSeconds(60).toEpochMilli()}\t0\tTee"
        assertEquals(TimerKind.Timer, TimerCodec.decode(legacy).first.single().kind)
    }

    @Test fun rebootRestoresNextAlarmWithoutRevivingOldOrPausedOnes() {
        val t = timers()
        val future = t.start(Duration.ofHours(2), "Wecker", TimerKind.Alarm)
        val paused = t.start(Duration.ofMinutes(5))
        t.pause(paused.id)
        assertEquals(future.endsAt, nextRestoredAlarm(t.entries, now))
        later(2 * 3600 + 60)
        assertEquals(now.plusSeconds(1), nextRestoredAlarm(t.entries, now))
        later(20 * 60)
        assertNull(nextRestoredAlarm(t.entries, now))
    }

    @Test fun codecIgnoresBrokenLines() {
        val (entries, recents) = TimerCodec.decode("T\tkaputt\nR\t60000\tTee\nX\n")
        assertTrue(entries.isEmpty())
        assertEquals(listOf(RecentTimer("Tee", Duration.ofMinutes(1))), recents)
    }

    @Test fun alarmSoundRampsUp() {
        val samples = AlarmSynth.render()
        assertTrue(samples.size > AlarmSynth.SampleRate / 2)
        assertEquals(0, samples.last().toInt())
        assertEquals(0.15f, AlarmSynth.volumeAt(0), 0.001f)
        assertTrue(AlarmSynth.volumeAt(10_000) in 0.5f..0.7f)
        assertEquals(1f, AlarmSynth.volumeAt(60_000), 0.001f)
    }
}
