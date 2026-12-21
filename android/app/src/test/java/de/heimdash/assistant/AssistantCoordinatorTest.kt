package de.heimdash.assistant

import org.junit.Rule
import de.heimdash.data.HomeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantCoordinatorTest {
    @get:Rule val language = AssistantLanguageRule()

    /** Spielt eine Aufnahme ab: Ereignisse mit Pausen dazwischen; `null` heißt: danach nichts mehr. */
    private class FakeSpeech(
        private val availability: SpeechAvailability = SpeechAvailability.Ready,
        private val script: List<Pair<Long, Hearing?>>,
    ) : SpeechToText {
        var listening = false
        override suspend fun availability() = availability
        override fun listen(): Flow<Hearing> = flow {
            listening = true
            try {
                for ((wait, h) in script) {
                    delay(wait)
                    if (h == null) awaitCancellation()
                    emit(h)
                }
            } finally {
                listening = false
            }
        }
    }

    private fun run(
        speech: FakeSpeech,
        here: String? = "kitchen",
        home: HomeState = HomeState(),
        block: suspend CoroutineScope.(AssistantCoordinator) -> Unit = {},
    ): AssistantCoordinator = runBlocking {
        val c = AssistantCoordinator(home, speech, this, hereRoomId = { here }, silenceLimit = 300, listenLimit = 800, followUps = 0)
        c.start(micAllowed = true)
        settle(c)
        block(c)
        c
    }

    private suspend fun settle(c: AssistantCoordinator) = withTimeout(3_000) {
        delay(20)
        while (c.state is AssistantState.Listening || c.state is AssistantState.Working || c.state == AssistantState.Idle) delay(10)
    }

    @Test fun newDomainsBypassTheLocalLightAndTimerParser() {
        assertTrue(requiresExtendedTools("Stelle einen Wecker morgen um sieben Uhr"))
        assertTrue(requiresExtendedTools("Mach die Musik auf 30 Prozent"))
        assertTrue(requiresExtendedTools("Erinnere mich in fünf Minuten an die Wäsche"))
        assertTrue(requiresExtendedTools("Heizung auf 22 Grad"))
        assertFalse(requiresExtendedTools("Timer fünf Minuten"))
        assertFalse(requiresExtendedTools("Licht in der Küche an"))
    }

    @Test fun liveTextHidesPrematureSentenceEndings() {
        assertEquals("wie ist das Wetter", liveTranscript("wie ist das Wetter."))
        assertEquals("Timer für 1.5 Minuten", liveTranscript("Timer für 1.5 Minuten… "))
        assertEquals("am 3. Oktober", liveTranscript("am 3. Oktober?"))
    }

    @Test fun activeWhileRunningSoTheWakewordPauses() = runBlocking {
        val c = AssistantCoordinator(HomeState(), FakeSpeech(script = listOf(10L to Hearing.Ready, 0L to null)), this, silenceLimit = 5_000)
        assertFalse(c.active)
        c.start(micAllowed = true)
        assertTrue(c.active)
        delay(50)
        assertTrue(c.active)
        c.cancel()
        assertFalse(c.active)
        // Ein beendeter Ablauf gibt das Mikrofon ebenfalls frei.
        c.start(micAllowed = true)
        c.cancel()
        val done = run(FakeSpeech(script = listOf(10L to Hearing.Final("Licht aus"))))
        assertFalse(done.active)
    }

    @Test fun finalResultIsExecuted() {
        val home = HomeState()
        val c = run(FakeSpeech(script = listOf(10L to Hearing.Partial("Licht"), 10L to Hearing.Final("Licht aus"))), home = home)
        assertEquals(AssistantState.Done("Licht aus", "Küche aus"), c.state)
        assertFalse(home.device("l3")!!.isOn)
    }

    @Test fun partialCountsWhenTimeRunsOut() {
        val c = run(FakeSpeech(script = listOf(10L to Hearing.Partial("Timer 5 Minuten"), 0L to null)))
        assertEquals(AssistantState.Done("Timer 5 Minuten", "Timer 5 Minuten", app = AnswerApp.Timer), c.state)
    }

    @Test fun partialCountsWhenRecognizerGivesUp() {
        val c = run(FakeSpeech(script = listOf(10L to Hearing.Partial("Stehlampe an"), 10L to Hearing.Error(HearingError.NothingHeard))))
        assertEquals(AssistantState.Done("Stehlampe an", "Stehlampe an"), c.state)
    }

    @Test fun silenceStopsListening() {
        val speech = FakeSpeech(script = listOf(10L to Hearing.Ready, 0L to null))
        val c = run(speech)
        assertEquals(AssistantState.Failed(null, "Ich habe nichts gehört"), c.state)
        assertFalse(speech.listening)
    }

    @Test fun showsPartialTextWhileListening() = runBlocking {
        val speech = FakeSpeech(script = listOf(10L to Hearing.Partial("Licht im"), 10L to Hearing.Level(0.5f), 0L to null))
        val c = AssistantCoordinator(HomeState(), speech, this, silenceLimit = 5_000, listenLimit = 5_000)
        c.start(micAllowed = true)
        delay(150)
        assertEquals(AssistantState.Listening("Licht im", 0.5f), c.state)
        c.cancel()
        delay(20)
        assertEquals(AssistantState.Idle, c.state)
        assertFalse(speech.listening)
    }

    @Test fun clarifyThenChoose() {
        val home = HomeState()
        val c = run(FakeSpeech(script = listOf(10L to Hearing.Final("Licht an"))), here = null, home = home) { c ->
            val choose = c.state as AssistantState.Choose
            assertEquals("In welchem Raum?", choose.question)
            c.choose(choose.options.first { it.label == "Büro" })
            settle(c)
        }
        assertEquals(AssistantState.Done("Licht an", "Schreibtisch an"), c.state)
        assertTrue(home.device("l6")!!.isOn)
    }

    @Test fun timerReplacementAsksFirst() {
        val home = HomeState().apply { timers.start(java.time.Duration.ofMinutes(3), "Pizza") }
        val said = "Stell den Pizza-Timer auf 10 Minuten"
        val c = run(FakeSpeech(script = listOf(10L to Hearing.Final(said))), home = home) { c ->
            val confirm = c.state as AssistantState.Choose
            assertTrue(confirm.question.startsWith("Es läuft schon ein Pizza-Timer"))
            c.choose(confirm.options.single())
            settle(c)
        }
        assertEquals(AssistantState.Done(said, "Pizza-Timer 10 Minuten", app = AnswerApp.Timer), c.state)
        assertEquals(1, home.timers.entries.size)
    }

    @Test fun reportsWhatItCannotDo() {
        assertEquals(
            AssistantState.NotUnderstood("Erzähl mir einen Witz"),
            run(FakeSpeech(script = listOf(10L to Hearing.Final("Erzähl mir einen Witz")))).state,
        )
        assertEquals(
            AssistantState.Failed("Fernseher aus", "Fernseher kann ich per Sprache noch nicht steuern"),
            run(FakeSpeech(script = listOf(10L to Hearing.Final("Fernseher aus")))).state,
        )
    }

    @Test fun permissionAndAvailability() = runBlocking {
        val c = AssistantCoordinator(HomeState(), FakeSpeech(script = emptyList()), this)
        c.start(micAllowed = false)
        assertEquals(AssistantState.NeedsPermission, c.state)
        assertEquals(
            AssistantState.Unavailable(canDownload = true),
            run(FakeSpeech(SpeechAvailability.NeedsDownload, emptyList())).state,
        )
        assertEquals(
            AssistantState.Unavailable(canDownload = false),
            run(FakeSpeech(script = listOf(10L to Hearing.Error(HearingError.LanguageMissing)))).state,
        )
    }
}
