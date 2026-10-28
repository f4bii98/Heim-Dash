package de.heimdash.data.ytmusic

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class YouTubeSafetyTest {
    @Test fun acceptsFirstPartySignInOnly() {
        assertTrue(YouTubeSafety.allowedLoginUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"))
        assertTrue(YouTubeSafety.allowedLoginUrl("https://accounts.google.de/accounts/SetSID"))
        assertTrue(YouTubeSafety.allowedLoginUrl("https://accounts.google.co.uk/accounts/SetSID"))
        assertTrue(YouTubeSafety.allowedLoginUrl("https://gds.google.com/web/recoveryoptions?continue=https%3A%2F%2Fmusic.youtube.com"))
        assertTrue(YouTubeSafety.isMusicOrigin("https://music.youtube.com/library"))
        listOf("http://accounts.google.com/", "http://accounts.google.de/", "https://accounts.google.de.evil.test/", "https://accounts.google.evil/", "https://accounts.google.co.xx/", "https://accounts.google.com.zz/","https://accounts.googlexde/","https://accounts.google.com.evil.test/", "https://evil.test@accounts.google.com/", "https://accounts.google.com:444/", "intent://music", "javascript:alert(1)", "https://accounts.google.com\\@evil.test/").forEach {
            assertFalse(it, YouTubeSafety.allowedLoginUrl(it))
        }
        assertFalse(YouTubeSafety.isMusicOrigin("https://accounts.google.com/"))
        assertFalse(YouTubeSafety.isMusicOrigin(null))
    }
    @Test fun rejectsMediaOutsideYouTubeCdn() {
        assertTrue(YouTubeSafety.isMediaUrl("https://rr1---sn-test.googlevideo.com/videoplayback?expire=123"))
        listOf("https://googlevideo.com.attacker.test/audio", "http://rr1.googlevideo.com/audio", "file:///etc/passwd", "https://token@rr1.googlevideo.com/audio", "https://127.0.0.1/audio").forEach { assertFalse(it, YouTubeSafety.isMediaUrl(it)) }
    }
    @Test fun readsAtLimitAndRejectsOversizedBodies() {
        assertArrayEquals(byteArrayOf(1, 2, 3), ByteArrayInputStream(byteArrayOf(1, 2, 3)).readBounded(3))
        assertArrayEquals(byteArrayOf(), ByteArrayInputStream(byteArrayOf()).readBounded(3))
        assertThrows(IllegalArgumentException::class.java) { ByteArrayInputStream(ByteArray(9000)).readBounded(8192) }
    }
}
