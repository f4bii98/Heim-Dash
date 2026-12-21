package de.heimdash.assistant

import org.junit.Rule
import de.heimdash.data.HomeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OutputTest {
    @get:Rule val language = AssistantLanguageRule()

    @Test fun reactionPerMode() {
        assertEquals(Reaction(Earcon.Done, false), Reaction.of(FeedbackMode.Auto, Cue.Done))
        assertEquals(Reaction(null, true), Reaction.of(FeedbackMode.Auto, Cue.Answer))
        assertEquals(Reaction(null, true), Reaction.of(FeedbackMode.Auto, Cue.Question))
        assertEquals(Reaction(null, true), Reaction.of(FeedbackMode.Auto, Cue.Problem))
        assertEquals(Reaction(null, true), Reaction.of(FeedbackMode.Speech, Cue.Done))
        assertEquals(Reaction(Earcon.Problem, false), Reaction.of(FeedbackMode.Tone, Cue.Problem))
        assertEquals(Reaction(Earcon.Done, false), Reaction.of(FeedbackMode.Tone, Cue.Answer))
        assertEquals(Reaction(null, false), Reaction.of(FeedbackMode.Silent, Cue.Problem))
    }

    @Test fun displayTextIsReadable() {
        assertEquals("Küche, 40 Prozent", spokenText("Küche · 40 %"))
        assertEquals("Noch 3 Minuten 12 Sekunden", spokenText("Noch 3 Minuten 12 Sekunden"))
        assertEquals("Kein Gerät Kronleuchter gefunden", spokenText("Kein Gerät „Kronleuchter“ gefunden"))
        assertEquals("Draußen 14 Grad, gefühlt 12 Grad", spokenText("Draußen 14 °C, gefühlt 12°"))
    }

    @Test fun earconsAreSoftAndClickFree() {
        for (earcon in Earcon.entries) {
            val pcm = EarconSynth.render(earcon)
            val ms = EarconSynth.durationMs(pcm)
            assertTrue("$earcon dauert $ms ms", ms in 150..600)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$earcon zu laut: $peak", peak in 3_000..(0.3 * Short.MAX_VALUE).toInt())
            assertTrue("$earcon knackt am Anfang", abs(pcm.first().toInt()) < 200)
            assertTrue("$earcon knackt am Ende", abs(pcm.last().toInt()) < 200)
        }
    }

    /** Merkt sich, was ausgegeben wurde. */
    private class RecordingOutput : VoiceOutput {
        val log = mutableListOf<String>()
        override suspend fun beginListening() { log += "begin" }
        override suspend fun respond(cue: Cue, text: String) { log += "$cue: $text" }
        override fun end() { log += "end" }
    }

    private class OneShot(private val text: String?) : SpeechToText {
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen(): Flow<Hearing> = flow {
            delay(10)
            emit(if (text == null) Hearing.Error(HearingError.NothingHeard) else Hearing.Final(text))
        }
    }

    private fun feedbackFor(said: String?, here: String? = "kitchen"): List<String> = runBlocking {
        val out = RecordingOutput()
        val c = AssistantCoordinator(HomeState(), OneShot(said), this, hereRoomId = { here }, output = out, followUps = 0)
        c.start(micAllowed = true)
        delay(200)
        out.log
    }

    @Test fun coordinatorAnnouncesEachOutcome() {
        assertEquals(listOf("begin", "Done: Küche aus", "end"), feedbackFor("Licht aus"))
        assertEquals(listOf("begin", "Answer: Es läuft kein Timer", "end"), feedbackFor("Wie lange noch"))
        assertEquals(listOf("begin", "Question: In welchem Raum?", "end"), feedbackFor("Licht an", here = null))
        assertEquals(listOf("begin", "Problem: Das kann ich noch nicht", "end"), feedbackFor("Erzähl mir einen Witz"))
        assertEquals(listOf("begin", "Problem: Ich habe nichts gehört", "end"), feedbackFor(null))
    }

    @Test fun cancelEndsOutputAtOnce() = runBlocking {
        val out = RecordingOutput()
        val never = object : SpeechToText {
            override suspend fun availability() = SpeechAvailability.Ready
            override fun listen(): Flow<Hearing> = flow { delay(60_000) }
        }
        val c = AssistantCoordinator(HomeState(), never, this, output = out)
        c.start(micAllowed = true)
        delay(50)
        c.cancel()
        delay(20)
        assertEquals("begin", out.log.first())
        assertTrue(out.log.drop(1).all { it == "end" } && out.log.size >= 2)
    }
}
