package de.heimdash.assistant.stt

import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.stt.RecognitionLoop.Companion.WindowMs
import de.heimdash.assistant.stt.RecognitionLoop.Companion.WindowSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionLoopTest {
    /** Merkt sich das Audio; liefert als Zwischenstand, was der Test vorgibt. */
    private class FakeDecoder : SttDecoder {
        var received = 0
        var nextPartial: String? = null
        var finalText = "licht an"
        var finishCalls = 0

        override fun accept(samples: FloatArray) { received += samples.size }
        override fun partial(): String? = nextPartial.also { nextPartial = null }
        override fun finish(): String { finishCalls++; return finalText }
    }

    /** Sprache, solange [speech] wahr ist; zählt die Fenster. */
    private class FakeVad : VoiceActivity {
        var speech = false
        var windows = 0
        override fun isSpeech(window: FloatArray): Boolean {
            assertEquals(WindowSamples, window.size)
            windows++
            return speech
        }
    }

    private fun audio(samples: Int, value: Short = 1_000) = ShortArray(samples) { value }
    private fun windowsFor(ms: Int) = (ms + WindowMs - 1) / WindowMs

    @Test fun cutsAnyChunkSizeIntoVadWindows() {
        val decoder = FakeDecoder()
        val vad = FakeVad()
        val loop = RecognitionLoop(decoder, vad)
        loop.accept(audio(300), 300)
        assertEquals(0, vad.windows)
        loop.accept(audio(1_000), 1_000)
        assertEquals(2, vad.windows)
        assertEquals(2 * WindowSamples, decoder.received)
    }

    @Test fun reportsLevelForEveryBlock() {
        val loop = RecognitionLoop(FakeDecoder(), FakeVad())
        val events = loop.accept(audio(100, value = 16_000), 100)
        val level = events.filterIsInstance<Hearing.Level>().single().value
        assertTrue(level > 0.8f)
        assertEquals(0f, loop.accept(audio(100, value = 0), 100).filterIsInstance<Hearing.Level>().single().value)
    }

    @Test fun partialsAreTidiedAndOnlySentWhenChanged() {
        val decoder = FakeDecoder()
        val loop = RecognitionLoop(decoder, FakeVad())
        decoder.nextPartial = " mach  das"
        assertEquals(listOf(Hearing.Partial("Mach das")), loop.accept(audio(10), 10).filterIsInstance<Hearing.Partial>())
        decoder.nextPartial = "mach das"
        assertTrue(loop.accept(audio(10), 10).none { it is Hearing.Partial })
        decoder.nextPartial = ""
        assertTrue(loop.accept(audio(10), 10).none { it is Hearing.Partial })
    }

    @Test fun endsAfterSpeechAndOneSecondOfSilence() {
        val decoder = FakeDecoder()
        val vad = FakeVad()
        val loop = RecognitionLoop(decoder, vad)
        vad.speech = true
        loop.accept(audio(WindowSamples * windowsFor(500)), WindowSamples * windowsFor(500))
        vad.speech = false
        val silence = WindowSamples * (windowsFor(Endpointer.TrailingSilenceMs) - 1)
        assertTrue(loop.accept(audio(silence), silence).none { it is Hearing.Final })
        assertFalse(loop.finished)
        val events = loop.accept(audio(WindowSamples * 4), WindowSamples * 4)
        assertEquals(Hearing.Final("Licht an"), events.last())
        assertTrue(loop.finished)
        // Danach zählt nichts mehr.
        assertTrue(loop.accept(audio(WindowSamples), WindowSamples).isEmpty())
        assertEquals(1, decoder.finishCalls)
    }

    @Test fun silenceAloneNeverEnds() {
        val vad = FakeVad()
        val loop = RecognitionLoop(FakeDecoder(), vad)
        repeat(100) { loop.accept(audio(WindowSamples * 10), WindowSamples * 10) }
        assertFalse(loop.finished)
    }

    @Test fun emptyResultMeansNothingHeard() {
        val decoder = FakeDecoder().apply { finalText = "  " }
        val loop = RecognitionLoop(decoder, FakeVad())
        assertEquals(Hearing.Error(HearingError.NothingHeard), loop.finish())
    }

    @Test fun finishHandsOverTheUnfinishedWindow() {
        val decoder = FakeDecoder()
        val loop = RecognitionLoop(decoder, FakeVad())
        loop.accept(audio(WindowSamples + 100), WindowSamples + 100)
        loop.finish()
        assertEquals(WindowSamples + 100, decoder.received)
    }
}

class EndpointerTest {
    @Test fun aShortClickIsNotSpeech() {
        val e = Endpointer(trailingSilenceMs = 1_000, minSpeechMs = 250)
        assertFalse(e.offer(true, 100))
        assertFalse(e.offer(false, 2_000))
        assertFalse(e.heardSpeech)
    }

    @Test fun silenceCountsAgainFromZeroAfterSpeech() {
        val e = Endpointer(trailingSilenceMs = 1_000, minSpeechMs = 250)
        assertFalse(e.offer(true, 300))
        assertFalse(e.offer(false, 900))
        assertFalse(e.offer(true, 32))
        assertFalse(e.offer(false, 900))
        assertTrue(e.offer(false, 100))
    }
}

class PartialScheduleTest {
    @Test fun dueAfterTheMinimumStep() {
        val s = PartialSchedule(minStepSamples = 1_000)
        s.add(999)
        assertFalse(s.due)
        s.add(1)
        assertTrue(s.due)
        s.decoded(decodeMs = 10)
        assertFalse(s.due)
    }

    @Test fun slowDecodingStretchesTheStep() {
        val s = PartialSchedule(minStepSamples = 1_000)
        s.add(1_000)
        // 500 ms Rechenzeit → frühestens nach 1 s neuem Audio wieder.
        s.decoded(decodeMs = 500)
        s.add(15_999)
        assertFalse(s.due)
        s.add(1)
        assertTrue(s.due)
    }
}

class TidyTest {
    @Test fun capitalizesAndCollapsesSpaces() {
        assertEquals("Wie wird das Wetter.", tidy("  wie  wird das\tWetter. "))
        assertEquals("Über mir", tidy("über mir"))
        assertEquals("", tidy("   "))
    }
}

class PcmAssemblerTest {
    @Test fun samplesSplitAcrossReadsStayIntact() {
        val samples = shortArrayOf(1, -2, 300, Short.MIN_VALUE, Short.MAX_VALUE)
        val bytes = ByteArray(samples.size * 2)
        de.heimdash.assistant.wake.pcmBytes(samples, 0, samples.size, bytes)
        val pcm = PcmAssembler()
        val out = ShortArray(8)
        val got = mutableListOf<Short>()
        // Ungerade Stücke: 3, 4, 3 Bytes
        for ((from, to) in listOf(0 to 3, 3 to 7, 7 to 10)) {
            val n = pcm.assemble(bytes.copyOfRange(from, to), to - from, out)
            got += out.take(n)
        }
        assertEquals(samples.toList(), got)
    }
}
