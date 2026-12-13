package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WasherLiveTest {
    private val now = Instant.parse("2026-12-13T19:00:00Z")
    private val zone = ZoneOffset.UTC

    @Test
    fun runningShowsProgressAndEta() {
        val s = WasherLive.Snapshot(WasherLive.Running, "daily_wash", remainingMinutes = 30, totalMinutes = 120)
        val a = WasherLive.activity(s, null, now, zone)!!
        assertEquals("Waschmaschine: Läuft", a.title)
        assertEquals("Alltag", a.subtitle)
        assertEquals(0.75f, a.progress!!, 0.001f)
        assertEquals(now.plusSeconds(30 * 60), a.eta)
    }

    @Test
    fun standbyWithoutFinishShowsNothing() {
        assertNull(WasherLive.activity(WasherLive.Snapshot("standby"), null, now, zone))
    }

    @Test
    fun finishedStaysUntilDoorOpens() {
        WasherLive.reset()
        WasherLive.apply(WasherLive.Snapshot(WasherLive.Running, remainingMinutes = 1, totalMinutes = 100), now)
        WasherLive.apply(WasherLive.Snapshot("standby", remainingMinutes = 0), now.plusSeconds(60))
        val done = WasherLive.activity(now.plusSeconds(3600))
        assertNotNull(done)
        assertEquals("Bitte ausräumen", done!!.subtitle)
        WasherLive.apply(WasherLive.Snapshot("standby", doorOpen = true), now.plusSeconds(7200))
        assertNull(WasherLive.activity(now.plusSeconds(7300)))
    }

    @Test
    fun finishedStaysUntilDismissed() {
        WasherLive.reset()
        WasherLive.apply(WasherLive.Snapshot(WasherLive.Running, remainingMinutes = 1, totalMinutes = 100), now)
        WasherLive.apply(WasherLive.Snapshot("standby"), now.plusSeconds(60))
        assertNotNull(WasherLive.activity(now.plusSeconds(3 * 86400)))
        WasherLive.dismiss()
        assertNull(WasherLive.activity(now.plusSeconds(3 * 86400)))
    }
}
