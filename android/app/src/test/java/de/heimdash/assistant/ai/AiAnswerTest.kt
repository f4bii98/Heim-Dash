package de.heimdash.assistant.ai

import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.Cue
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.assistant.VoiceOutput
import de.heimdash.data.HomeState
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAnswerTest {
    private class Said(val heard: String) : SpeechToText {
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen(): Flow<Hearing> = flowOf(Hearing.Final(heard))
    }

    /** Liefert die Antwort in Stücken mit kurzen Pausen, wie ein echter Strom. */
    private class FakeProvider(
        private val chunks: List<String> = emptyList(),
        private val stop: AiStop = AiStop.Done,
        private val error: AiException? = null,
        private val hang: Boolean = false,
    ) : AiProvider {
        val requests = mutableListOf<AiRequest>()
        override fun turn(request: AiRequest): Flow<AiEvent> = flow {
            requests += request
            if (hang) awaitCancellation()
            for (chunk in chunks) {
                delay(5)
                emit(AiEvent.Text(chunk))
            }
            error?.let { throw it }
            emit(AiEvent.Finished(stop, AiUsage(input = 100, output = 20), reply = "antwort"))
        }
    }

    private class RecordingOutput : VoiceOutput {
        val spoken = mutableListOf<String>()
        override suspend fun beginListening() = Unit
        override suspend fun respond(cue: Cue, text: String) { spoken += "${cue.name}:$text" }
        override suspend fun continueAnswer(text: String) { spoken += "more:$text" }
        override fun end() = Unit
    }

    private fun ask(
        heard: String,
        provider: FakeProvider,
        output: RecordingOutput = RecordingOutput(),
        usage: MutableList<AiUsage> = mutableListOf(),
    ): AssistantCoordinator = runBlocking {
        val c = AssistantCoordinator(
            HomeState(), Said(heard), this, hereRoomId = { "kitchen" }, output = output,
            silenceLimit = 300, listenLimit = 800, firstAnswerLimit = 200,
            ai = { AiAssistant(provider, speaker = { "Flix" }, onUsage = { usage += it }) },
        )
        c.start(micAllowed = true)
        withTimeout(3_000) {
            delay(20)
            while (c.active) delay(10)
        }
        c
    }

    @Test fun missingSpeechCompletionReleasesTheAssistant() = runBlocking {
        var ended = false
        val output = object : VoiceOutput {
            override suspend fun beginListening() = Unit
            override suspend fun respond(cue: Cue, text: String) = awaitCancellation()
            override fun end() { ended = true }
        }
        val c = AssistantCoordinator(
            HomeState(), Said("wie hoch ist der Everest"), this, output = output,
            speechOutputLimit = 50,
            ai = { AiAssistant(FakeProvider(listOf("Er ist sehr hoch."))) },
        )
        c.start(true)
        withTimeout(2_000) { while (c.active) delay(10) }
        assertTrue(ended)
        assertTrue((c.state as AssistantState.Answer).finished)
        assertFalse(c.active)
    }

    @Test fun unknownQuestionIsAnsweredAndSpokenSentenceBySentence() {
        val output = RecordingOutput()
        val usage = mutableListOf<AiUsage>()
        val provider = FakeProvider(listOf("Der Mount Everest ist ", "8849 Meter hoch. Er liegt ", "im Himalaya."))
        val c = ask("wie hoch ist der mount everest", provider, output, usage)
        assertEquals(
            AssistantState.Answer("wie hoch ist der mount everest", "Der Mount Everest ist 8849 Meter hoch. Er liegt im Himalaya.", finished = true),
            c.state,
        )
        assertEquals(listOf("Answer:Der Mount Everest ist 8849 Meter hoch.", "more:Er liegt im Himalaya."), output.spoken)
        assertEquals(listOf(AiUsage(input = 100, output = 20)), usage)
        val question = provider.requests.single().history.single() as AiTurn.User
        assertTrue(question.text.endsWith("wie hoch ist der mount everest"))
        assertTrue(question.text.contains("Flix"))
    }

    @Test fun spokenAnswerTextFollowsTheVoice() = runBlocking {
        val seen = mutableListOf<String>()
        val output = object : VoiceOutput {
            override suspend fun beginListening() = Unit
            override suspend fun respond(cue: Cue, text: String) = Unit
            override fun end() = Unit
            override fun speaksAnswers() = true
            override val charsPerSecond get() = 10_000.0
            override suspend fun speakAnswer(text: String, first: Boolean, started: () -> Unit) {
                delay(100)
                started()
                delay(100)
            }
        }
        val c = AssistantCoordinator(
            HomeState(), Said("wie hoch ist der everest"), this, output = output,
            ai = { AiAssistant(FakeProvider(listOf("Er ist sehr hoch. ", "Und sehr kalt dort oben."))) },
        )
        c.start(true)
        withTimeout(3_000) {
            while (c.active) {
                (c.state as? AssistantState.Answer)?.let { if (!it.finished) seen += it.text }
                delay(5)
            }
        }
        // Erst sichtbar, wenn hörbar; der zweite Satz nicht, bevor der erste gesprochen ist.
        assertTrue(seen.isNotEmpty())
        assertTrue(seen.first().startsWith("Er"))
        assertFalse(seen.first().contains("kalt"))
        assertEquals("Er ist sehr hoch. Und sehr kalt dort oben.", (c.state as AssistantState.Answer).text)
    }

    @Test fun localCommandsNeverReachTheAi() {
        val provider = FakeProvider(listOf("Sollte nicht kommen."))
        val c = ask("Licht aus", provider)
        assertTrue(c.state is AssistantState.Done)
        assertTrue(provider.requests.isEmpty())
    }

    @Test fun badKeyIsExplained() {
        val c = ask("erzähl einen witz", FakeProvider(error = AiException(AiException.Kind.BadKey)))
        assertEquals(AssistantState.Failed("erzähl einen witz", AiException.Kind.BadKey.text), c.state)
    }

    @Test fun errorMidAnswerKeepsWhatWasSaid() {
        val c = ask("erzähl einen witz", FakeProvider(listOf("Treffen sich zwei Kerne. "), error = AiException(AiException.Kind.Offline)))
        val state = c.state as AssistantState.Answer
        assertTrue(state.finished)
        assertEquals("Treffen sich zwei Kerne. …", state.text)
    }

    @Test fun silentProviderTimesOut() {
        val c = ask("erzähl einen witz", FakeProvider(hang = true))
        assertEquals(AssistantState.Failed("erzähl einen witz", AiException.Kind.Timeout.text), c.state)
        assertFalse(c.active)
    }

    @Test fun refusalWithoutTextIsAPoliteNo() {
        val c = ask("etwas Verbotenes", FakeProvider(stop = AiStop.Refused))
        assertEquals(AssistantState.Failed("etwas Verbotenes", "Dabei kann ich nicht helfen"), c.state)
    }

    @Test fun withoutAiItStaysHonest() = runBlocking {
        val c = AssistantCoordinator(HomeState(), Said("erzähl einen witz"), this, silenceLimit = 300, listenLimit = 800)
        c.start(micAllowed = true)
        withTimeout(3_000) { delay(20); while (c.active) delay(10) }
        assertEquals(AssistantState.NotUnderstood("erzähl einen witz"), c.state)
    }

    @Test fun refusalsThatAreNoGuessStayLocal() {
        // „Kein Gerät gefunden“ wäre geraten; eine bewusste Sperre bleibt eine Absage, ohne KI.
        val provider = FakeProvider(listOf("Sollte nicht kommen."))
        val c = ask("Haustür aus", provider)
        assertTrue(c.state is AssistantState.Failed)
        assertTrue(provider.requests.isEmpty())
    }
}

class SentenceChunkerTest {
    private fun split(vararg deltas: String): List<String> {
        val chunker = SentenceChunker()
        return deltas.flatMap { chunker.add(it) } + listOfNotNull(chunker.rest())
    }

    @Test fun sentencesAcrossDeltas() =
        assertEquals(listOf("Das ist der erste Satz.", "Und hier der zweite!", "Fertig?"), split("Das ist der ers", "te Satz. Und hier", " der zweite! Fertig?"))

    @Test fun datesAndAbbreviationsDoNotSplit() =
        assertEquals(listOf("Am 3. Oktober ist z.B. ein Feiertag.", "Danach geht es weiter."), split("Am 3. Oktober ist z.B. ein Feiertag. Danach geht es weiter."))

    @Test fun shortPiecesAreJoined() =
        assertEquals(listOf("Ja. Das stimmt so.", "Gern geschehen."), split("Ja. Das stimmt so. Gern geschehen."))
}
