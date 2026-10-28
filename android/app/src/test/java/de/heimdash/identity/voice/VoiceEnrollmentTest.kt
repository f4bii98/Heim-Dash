package de.heimdash.identity.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VoiceEnrollmentTest {
    private fun tone(samples: ShortArray, from: Int, to: Int, amplitude: Double = 0.2) {
        for (n in from until to) samples[n] = (amplitude * 32767 * sin(2 * PI * 200 * n / 16000)).toInt().toShort()
    }

    @Test
    fun voicedRatioSeparatesSpeechFromSilence() {
        val s = ShortArray(32_000)
        assertEquals(0f, VoiceActivity.voicedRatio(s, 0, s.size), 0f)
        tone(s, 0, 16_000)
        assertEquals(0.5f, VoiceActivity.voicedRatio(s, 0, s.size), 0.01f)
        // Sehr leise (−60 dBFS) zählt nicht.
        val quiet = ShortArray(32_000)
        tone(quiet, 0, 32_000, amplitude = 0.001)
        assertEquals(0f, VoiceActivity.voicedRatio(quiet, 0, quiet.size), 0f)
    }

    @Test
    fun windowsSkipSilenceAndShortRecordings() {
        val s = ShortArray(6 * 16_000)
        tone(s, 0, 3 * 16_000)
        // Fenster ab 0, 0,5, 1 und 1,5 s (bei 2 s noch genau halb gesprochen) und 2 s: 50 % gesprochen.
        assertEquals(listOf(0, 8_000, 16_000, 24_000, 32_000), VoiceActivity.windows(s, s.size))
        assertTrue(VoiceActivity.windows(s, 20_000).isEmpty())
    }

    @Test
    fun sessionWalksThroughSentencesAndKeepsOnlyVectors() {
        val session = VoiceEnrollmentSession("anna", listOf("eins", "zwei"))
        assertEquals("eins", session.current)
        assertFalse("leer heißt: Satz wiederholen", session.offer(emptyList()))
        assertEquals("eins", session.current)
        val v = floatArrayOf(1f, 0f)
        assertTrue(session.offer(listOf(v, floatArrayOf(0f, 1f))))
        v[0] = 9f
        assertEquals(1f, session.embeddings()[0][0], 0f)
        assertEquals("zwei", session.current)
        assertTrue(session.offer(listOf(floatArrayOf(1f, 1f))))
        assertTrue(session.done)
        assertNull(session.current)
        assertEquals(3, session.samples)
        assertFalse(session.offer(listOf(floatArrayOf(1f, 1f))))
    }

    @Test
    fun defaultSentencesFitTheRecordingLength() {
        val s = VoiceEnrollmentSession.Sentences
        assertTrue(s.size in 3..5)
        assertTrue(s.first().contains("Jarvis"))
    }
}
