package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HaAuthTest {
    @Test
    fun `nur 400 beim Erneuern ist endgültig`() {
        assertEquals(RefreshFailure.Revoked, refreshFailureOf(400))
    }

    @Test
    fun `IP-Sperre und Abweisungen werden später erneut versucht`() {
        assertEquals(RefreshFailure.Blocked, refreshFailureOf(403))
        assertEquals(RefreshFailure.Blocked, refreshFailureOf(401))
        assertEquals(RefreshFailure.Blocked, refreshFailureOf(429))
    }

    @Test
    fun `Serverfehler sind vorübergehend`() {
        assertEquals(RefreshFailure.Temporary, refreshFailureOf(500))
        assertEquals(RefreshFailure.Temporary, refreshFailureOf(502))
        assertEquals(RefreshFailure.Temporary, refreshFailureOf(504))
        assertEquals(RefreshFailure.Temporary, refreshFailureOf(404))
    }

    @Test
    fun `nackte IP bekommt http und Port 8123`() {
        assertEquals("http://192.168.1.5:8123", normalizeHaUrl("192.168.1.5"))
        assertEquals("http://homeassistant.local:8123", normalizeHaUrl(" homeassistant.local/ "))
    }

    @Test
    fun `vorhandener Port und https bleiben`() {
        assertEquals("http://homeassistant.local:8123", normalizeHaUrl("homeassistant.local:8123/"))
        assertEquals("http://10.0.0.2:80", normalizeHaUrl("http://10.0.0.2:80"))
        assertEquals("https://ha.example.org", normalizeHaUrl("https://ha.example.org/"))
    }

    @Test
    fun `IPv6 und leere Eingabe`() {
        assertEquals("http://[fe80::1]:8123", normalizeHaUrl("[fe80::1]"))
        assertEquals("http://[fe80::1]:8124", normalizeHaUrl("[fe80::1]:8124"))
        assertEquals("", normalizeHaUrl("   "))
    }
}
