package de.heimdash.identity.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndOfSpeechTest {
    /** 100 ms bei 16 kHz, laut (Ton) oder still. */
    private fun chunk(loud: Boolean) = ShortArray(1_600) { i -> if (loud) (if (i % 20 < 10) 8_000 else -8_000).toShort() else 0 }

    private fun EndOfSpeech.feed(loud: Boolean, ms: Int): Boolean {
        var ended = false
        repeat(ms / 100) { ended = offer(chunk(loud), 1_600) || ended }
        return ended
    }

    @Test fun silenceBeforeSpeakingDoesNotStop() {
        assertFalse(EndOfSpeech().feed(loud = false, ms = 5_000))
    }

    @Test fun stopsAfterSentenceAndSilence() {
        val end = EndOfSpeech()
        assertFalse(end.feed(loud = true, ms = 2_000))
        assertTrue(end.feed(loud = false, ms = 1_100))
    }

    @Test fun shortPauseInsideTheSentenceContinues() {
        val end = EndOfSpeech()
        assertFalse(end.feed(loud = true, ms = 1_000))
        assertFalse(end.feed(loud = false, ms = 500))
        assertFalse(end.feed(loud = true, ms = 800))
        assertFalse(end.feed(loud = false, ms = 600))
    }

    @Test fun aSingleSoundIsNotASentence() {
        val end = EndOfSpeech()
        assertFalse(end.feed(loud = true, ms = 300))
        assertFalse(end.feed(loud = false, ms = 2_000))
    }
}
