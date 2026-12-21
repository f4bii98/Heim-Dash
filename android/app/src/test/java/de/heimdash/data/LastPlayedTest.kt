package de.heimdash.data

import de.heimdash.data.music.MusicEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastPlayedTest {
    private val song = MusicEntry("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/x/hq.jpg", video = true)
    private val track = MusicEntry("spotify:track:4uLU6hMCjMI75M1A2tKUQC", "Bohemian Rhapsody", "Queen", null, video = true, params = "354000")

    @Test fun roundTripKeepsEntryAndTime() {
        val last = LastTrack(MusicService.MusicAssistant, song, 1_700_000_000_000)
        assertEquals(last, decodeLastTrack(MusicService.MusicAssistant, encodeLastTrack(last)))
    }

    @Test fun roundTripKeepsMissingCoverAndParams() {
        val last = LastTrack(MusicService.Spotify, track, 42)
        val decoded = decodeLastTrack(MusicService.Spotify, encodeLastTrack(last))!!
        assertNull(decoded.entry.artwork)
        assertEquals("354000", decoded.entry.params)
        assertEquals(last, decoded)

        val plain = LastTrack(MusicService.Spotify, track.copy(params = null), 42)
        assertNull(decodeLastTrack(MusicService.Spotify, encodeLastTrack(plain))!!.entry.params)
    }

    @Test fun rejectsGarbage() {
        assertNull(decodeLastTrack(MusicService.Spotify, null))
        assertNull(decodeLastTrack(MusicService.Spotify, ""))
        assertNull(decodeLastTrack(MusicService.Spotify, "kein json"))
        assertNull(decodeLastTrack(MusicService.Spotify, """{"title":"ohne id"}"""))
        assertNull(decodeLastTrack(MusicService.Spotify, """{"id":"","title":"leer"}"""))
    }

    @Test fun latestIsMostRecentlyStarted() {
        val yt = LastTrack(MusicService.MusicAssistant, song, 200)
        val spotify = LastTrack(MusicService.Spotify, track, 100)
        assertEquals(yt, latestTrack(listOf(spotify, yt)) { true })
        assertEquals(spotify, latestTrack(listOf(spotify, yt.copy(at = 50))) { true })
    }

    @Test fun latestSkipsDisconnectedServices() {
        val yt = LastTrack(MusicService.MusicAssistant, song, 200)
        val spotify = LastTrack(MusicService.Spotify, track, 100)
        assertEquals(spotify, latestTrack(listOf(spotify, yt)) { it == MusicService.Spotify })
        assertNull(latestTrack(listOf(spotify, yt)) { false })
        assertNull(latestTrack(emptyList()) { true })
    }
}
