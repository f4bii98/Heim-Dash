package de.heimdash.assistant

import org.junit.Rule
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AiEvent
import de.heimdash.assistant.ai.AiProvider
import de.heimdash.assistant.ai.AiRequest
import de.heimdash.assistant.ai.AiStop
import de.heimdash.assistant.ai.AiToolbox
import de.heimdash.assistant.ai.AiTurn
import de.heimdash.assistant.ai.AiUsage
import de.heimdash.assistant.ai.ExpectsReplyTool
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.data.HomeState
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ausblenden der Sprachblase und Rückfragen mit erneutem Zuhören. */
class ConversationTest {
    @get:Rule val language = AssistantLanguageRule()

    // --- Ausblende-Zeit ---

    @Test fun lingerGrowsWithTextLengthBetweenFourAndTwelveSeconds() {
        assertTrue(AutoClose.linger("Erledigt") < AutoClose.MinLinger + 500)
        assertEquals(AutoClose.MinLinger, AutoClose.linger(""))
        val medium = AutoClose.linger("Morgen wird es sonnig bei bis zu 18 Grad, am Abend zieht leichter Regen auf.")
        assertTrue(medium in (AutoClose.MinLinger + 1)..<AutoClose.MaxLinger)
        assertEquals(AutoClose.MaxLinger, AutoClose.linger("Wort ".repeat(200)))
    }

    @Test fun everyResultClosesOnceSpeechHasEnded() {
        // Früher ohne Zeitlimit: Fehler und „nicht verstanden“ blieben für immer stehen.
        val failed = AssistantState.Failed(null, "Ich habe nichts gehört")
        assertEquals(AutoClose.linger(failed.text), AutoClose.delay(failed, active = false))
        assertEquals(AutoClose.linger(AutoClose.NotUnderstoodText), AutoClose.delay(AssistantState.NotUnderstood("bla"), active = false))
        val answer = AssistantState.Answer("frage", "Eine längere Antwort mit Quellen.", finished = true, actions = listOf("Küche · 40 %"))
        assertEquals(AutoClose.linger(answer.text), AutoClose.delay(answer, active = false))
        assertEquals(AutoClose.linger("Noch 3 Minuten"), AutoClose.delay(AssistantState.Done("t", "Noch 3 Minuten", answer = true), active = false))
        // Ein ausgeführter Befehl bestätigt nur kurz (1,5–2 s), eine Auskunft bleibt zum Lesen stehen.
        assertEquals(AutoClose.QuickLinger, AutoClose.delay(AssistantState.Done("Licht aus", "Küche aus"), active = false))
        assertTrue(AutoClose.QuickLinger in 1_500L..2_000L)
        assertEquals(AutoClose.ChooseLinger, AutoClose.delay(AssistantState.Choose("t", "Welcher Raum?", emptyList()), active = false))
    }

    @Test fun whileSpeakingAFallbackClosesEvenIfSpeechNeverEnds() {
        val text = "Das ist eine Antwort, deren Sprachausgabe nie fertig meldet."
        val speaking = AutoClose.delay(AssistantState.Answer("t", text, finished = true), active = true)!!
        assertTrue(speaking > AutoClose.linger(text))
        assertTrue(speaking < 60_000)
        assertEquals(speaking, AutoClose.delay(AssistantState.Failed("t", text), active = true))
        // Eine Antwort, die nicht weiterwächst, gilt nach einer Weile als hängend.
        assertEquals(AutoClose.StallLimit, AutoClose.delay(AssistantState.Answer("t", "Halb", finished = false), active = true))
        assertEquals(AutoClose.StallLimit, AutoClose.delay(AssistantState.Working("t"), active = true))
    }

    @Test fun onlyStatesWaitingForThePersonStayOpen() {
        assertNull(AutoClose.delay(AssistantState.NeedsPermission, active = false))
        assertNull(AutoClose.delay(AssistantState.Unavailable(canDownload = true), active = false))
        assertNull(AutoClose.delay(AssistantState.Listening(), active = true))
        assertNull(AutoClose.delay(AssistantState.Permission("t", "Kalender lesen?"), active = true))
        assertEquals(AutoClose.AfterFollowUpSilence, AutoClose.delay(AssistantState.Closing(AssistantState.Idle), active = false))
    }

    // --- Erkennung „erwartet Antwort“ ---

    @Test fun questionMarkAtTheEndMeansAQuestion() {
        assertTrue(FollowUp.endsWithQuestion("Für wie lange?"))
        assertTrue(FollowUp.endsWithQuestion("Welcher Kalender?“ "))
        assertTrue(FollowUp.endsWithQuestion("Soll ich das machen? …"))
        assertFalse(FollowUp.endsWithQuestion("Was? Nein, das geht nicht."))
        assertFalse(FollowUp.endsWithQuestion("Erledigt."))
        assertFalse(FollowUp.endsWithQuestion(""))
    }

    @Test fun expectsReplyFromSignalOrQuestionMark() {
        val choose = AssistantState.Choose("Licht an", "In welchem Raum?", emptyList())
        assertTrue(FollowUp.expectsReply(choose, explicit = false, round = 0))
        assertTrue(FollowUp.expectsReply(AssistantState.Answer("t", "Für wie lange?", finished = true), explicit = false, round = 0))
        // Ausdrückliches Signal auch ohne Fragezeichen.
        assertTrue(FollowUp.expectsReply(AssistantState.Answer("t", "Nenn mir bitte den Kalender.", finished = true), explicit = true, round = 0))
        assertFalse(FollowUp.expectsReply(AssistantState.Answer("t", "Erledigt.", finished = true), explicit = false, round = 0))
        // Halbe Antworten, Fehler und Freigaben hören nicht zu.
        assertFalse(FollowUp.expectsReply(AssistantState.Answer("t", "Wie lange?", finished = false), explicit = true, round = 0))
        assertFalse(FollowUp.expectsReply(AssistantState.Failed("t", "Was meinst du?"), explicit = false, round = 0))
        assertFalse(FollowUp.expectsReply(AssistantState.Permission("t", "Darf ich?"), explicit = false, round = 0))
        assertTrue(FollowUp.expectsReply(AssistantState.Done("t", "Welche Zutat fehlt?", answer = true), explicit = false, round = 0))
    }

    @Test fun roundLimitStopsListening() {
        val choose = AssistantState.Choose("Licht an", "In welchem Raum?", emptyList())
        assertTrue(FollowUp.expectsReply(choose, explicit = false, round = FollowUp.MaxRounds - 1))
        assertFalse(FollowUp.expectsReply(choose, explicit = false, round = FollowUp.MaxRounds))
        assertFalse(FollowUp.expectsReply(choose, explicit = false, round = 0, limit = 0))
    }

    @Test fun spokenReplyPicksAnOption() {
        val office = Interpretation.Option("Büro", Command.SetPower(listOf("l6"), true))
        val kitchen = Interpretation.Option("Küche", Command.SetPower(listOf("l3"), true))
        assertEquals(FollowUp.Reply.Pick(office), FollowUp.match("im Büro bitte", listOf(office, kitchen)))
        assertEquals(FollowUp.Reply.Pick(kitchen), FollowUp.match("Küche", listOf(office, kitchen)))
        val yes = Interpretation.Option("Ja", Command.StartTimer(java.time.Duration.ofMinutes(10), replace = true))
        assertEquals(FollowUp.Reply.Pick(yes), FollowUp.match("Ja, mach das", listOf(yes)))
        assertEquals(FollowUp.Reply.Decline, FollowUp.match("Nein, lass mal", listOf(yes)))
        assertEquals(FollowUp.Reply.Other, FollowUp.match("im Flur", listOf(office, kitchen)))
    }

    // --- Zustandsübergänge im Ablauf ---

    /** Pro Aufnahme die nächste Äußerung; danach Stille. Merkt sich, wann das Mikrofon offen war. */
    private class Turns(vararg said: String, private val log: MutableList<String> = mutableListOf()) : SpeechToText {
        private val queue = ArrayDeque(said.toList())
        val events get() = log
        var listens = 0
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen(): Flow<Hearing> = flow {
            listens++
            log += "mic"
            emit(Hearing.Ready)
            val next = queue.removeFirstOrNull() ?: awaitCancellation()
            delay(10)
            emit(Hearing.Final(next))
        }
    }

    private class Recorder(val log: MutableList<String>) : VoiceOutput {
        override suspend fun beginListening() { log += "tone" }
        override suspend fun respond(cue: Cue, text: String) { delay(30); log += "say:$text" }
        override suspend fun continueAnswer(text: String) { log += "say:$text" }
        override fun end() = Unit
    }

    /** Spielt pro Zug eine vorbereitete Runde ab; danach immer die letzte. */
    private class Scripted(private val rounds: List<List<AiEvent>>) : AiProvider {
        val requests = mutableListOf<AiRequest>()
        override fun turn(request: AiRequest): Flow<AiEvent> = flow {
            requests += request
            delay(5)
            rounds[minOf(requests.size - 1, rounds.lastIndex)].forEach { emit(it) }
        }
    }

    private fun done(reply: String) = AiEvent.Finished(AiStop.Done, AiUsage(), reply)

    private fun converse(speech: Turns, ai: AiAssistant? = null, here: String? = null, log: MutableList<String> = speech.events): AssistantCoordinator =
        runBlocking {
            val c = AssistantCoordinator(
                HomeState(), speech, this, hereRoomId = { here }, output = Recorder(log),
                silenceLimit = 300, listenLimit = 800, firstAnswerLimit = 500, followUpSilence = 200,
                ai = { ai },
            )
            c.start(micAllowed = true)
            withTimeout(5_000) {
                delay(20)
                while (c.active) delay(10)
            }
            c
        }

    @Test fun localQuestionIsAnsweredByVoiceWithoutWakeword() {
        val speech = Turns("Licht an", "im Büro")
        val c = converse(speech)
        assertEquals(AssistantState.Done("Licht an", "Schreibtisch an"), c.state)
        assertEquals(2, speech.listens)
        // Erst nach der gesprochenen Rückfrage wieder zuhören, damit die eigene Stimme nicht erkannt wird.
        val question = speech.events.indexOf("say:In welchem Raum?")
        val reopened = speech.events.lastIndexOf("mic")
        assertTrue(question in 0..<reopened)
        // Der Startton zeigt hörbar, dass das Mikrofon wieder offen ist.
        assertTrue("tone" in speech.events.subList(question, reopened))
    }

    // --- Anzeige: hört zu, denkt, spricht, wartet auf Antwort ---

    @Test fun activityTellsListeningThinkingSpeakingAndWaitingApart() {
        assertEquals(VoiceActivity.Phase.Listening, VoiceActivity.of(AssistantState.Listening(), true, false, false).phase)
        assertEquals(VoiceActivity(VoiceActivity.Phase.Listening, followUp = true), VoiceActivity.of(AssistantState.Listening(prompt = "Welcher Raum?"), true, false, false))
        assertEquals(VoiceActivity.Phase.Thinking, VoiceActivity.of(AssistantState.Working("Licht an"), true, false, false).phase)
        val done = AssistantState.Done("Licht aus", "Küche aus")
        assertEquals(VoiceActivity(VoiceActivity.Phase.Speaking), VoiceActivity.of(done, true, speaking = true, replyExpected = false))
        assertEquals(VoiceActivity.Phase.Finished, VoiceActivity.of(done, true, speaking = false, replyExpected = false).phase)
        assertEquals(VoiceActivity.Phase.Finished, VoiceActivity.of(done, false, speaking = false, replyExpected = false).phase)
        val choose = AssistantState.Choose("Licht an", "In welchem Raum?", emptyList())
        assertEquals(VoiceActivity(VoiceActivity.Phase.Speaking, followUp = true), VoiceActivity.of(choose, true, speaking = true, replyExpected = true))
        // Zwischen Ende der Rückfrage und offenem Mikrofon: klar „gleich wieder zuhören“, nicht „fertig“.
        assertEquals(VoiceActivity(VoiceActivity.Phase.AwaitingReply, followUp = true), VoiceActivity.of(choose, true, speaking = false, replyExpected = true))
        // Eine wachsende KI-Antwort zwischen zwei Sätzen denkt noch.
        assertEquals(VoiceActivity.Phase.Thinking, VoiceActivity.of(AssistantState.Answer("t", "Moment."), true, false, false).phase)
        assertEquals(VoiceActivity.Phase.Finished, VoiceActivity.of(AssistantState.Closing(choose), false, false, false).phase)
        assertEquals(VoiceActivity.Phase.Idle, VoiceActivity.of(AssistantState.NeedsPermission, false, false, false).phase)
    }

    @Test fun questionIsMarkedAsFollowUpWhileItIsSpoken() {
        val seen = mutableListOf<VoiceActivity>()
        lateinit var c: AssistantCoordinator
        val output = object : VoiceOutput {
            override suspend fun beginListening() { seen += c.activity }
            override suspend fun respond(cue: Cue, text: String) { seen += c.activity; delay(20) }
            override fun speaks(cue: Cue) = true
            override fun end() = Unit
        }
        runBlocking {
            c = AssistantCoordinator(
                HomeState(), Turns("Licht an", "im Büro"), this, output = output,
                silenceLimit = 300, listenLimit = 800, firstAnswerLimit = 500, followUpSilence = 200,
            )
            c.start(micAllowed = true)
            withTimeout(5_000) {
                delay(20)
                while (c.active) delay(10)
            }
        }
        // Startton, Rückfrage (spricht, Folgerunde), Startton (wartet auf Antwort), Startton…, Ergebnis (spricht, Ende).
        assertTrue(VoiceActivity(VoiceActivity.Phase.Speaking, followUp = true) in seen)
        assertTrue(VoiceActivity(VoiceActivity.Phase.AwaitingReply, followUp = true) in seen)
        assertEquals(VoiceActivity(VoiceActivity.Phase.Speaking), seen.last())
        assertFalse(c.speaking)
        assertFalse(c.replyExpected)
    }

    @Test fun silenceAfterAQuestionClosesQuietly() {
        val speech = Turns("Licht an")
        val c = converse(speech)
        val closing = c.state as AssistantState.Closing
        assertEquals("In welchem Raum?", (closing.shown as AssistantState.Choose).question)
        assertEquals(2, speech.listens)
        assertFalse(c.active)
    }

    @Test fun aiFollowUpContinuesTheSameHistory() {
        val provider = Scripted(
            listOf(
                listOf(AiEvent.Text("Weich oder hart?"), done("r1")),
                listOf(AiEvent.Text("Dann sechs Minuten."), done("r2")),
            ),
        )
        val speech = Turns("wie lange koche ich Eier", "weich")
        val c = converse(speech, AiAssistant(provider))
        assertEquals("Dann sechs Minuten.", (c.state as AssistantState.Answer).text)
        assertEquals(2, provider.requests.size)
        val history = provider.requests[1].history
        assertEquals(3, history.size)
        assertEquals(AiTurn.Reply("r1"), history[1])
        assertEquals(AiTurn.User("weich"), history[2])
    }

    @Test fun explicitSignalWithoutQuestionMarkAlsoListens() {
        val ask = AiEvent.ToolCall("t1", ExpectsReplyTool.Name, JSONObject())
        val provider = Scripted(
            listOf(
                listOf(AiEvent.Text("Sag mir bitte den Kalender."), ask, AiEvent.Finished(AiStop.ToolUse, AiUsage(), "r1")),
                listOf(AiEvent.Text("Eingetragen."), done("r2")),
            ),
        )
        val speech = Turns("trag morgen Zahnarzt ein", "Familie")
        val c = converse(speech, AiAssistant(provider, AiToolbox(HomeState())))
        assertEquals("Eingetragen.", (c.state as AssistantState.Answer).text)
        assertTrue(provider.requests[0].tools.any { it.name == ExpectsReplyTool.Name })
        // Keine Zwischenrunde: Das Tool-Ergebnis geht zusammen mit der Antwort der Person zurück.
        assertEquals(2, provider.requests.size)
        val history = provider.requests[1].history
        val results = history[2] as AiTurn.ToolResults
        assertEquals("t1", results.results.single().id)
        assertEquals(AiTurn.User("Familie"), history[3])
    }

    @Test fun atMostThreeFollowUpsInARow() {
        val provider = Scripted(listOf(listOf(AiEvent.Text("Und dann?"), done("r"))))
        val speech = Turns("erzähl was", "a", "b", "c", "d", "e")
        val c = converse(speech, AiAssistant(provider))
        assertEquals(1 + FollowUp.MaxRounds, provider.requests.size)
        assertEquals(1 + FollowUp.MaxRounds, speech.listens)
        assertTrue((c.state as AssistantState.Answer).finished)
        assertFalse(c.active)
    }

    @Test fun plainAnswersDoNotListenAgain() {
        val provider = Scripted(listOf(listOf(AiEvent.Text("Der Everest ist 8849 Meter hoch."), done("r"))))
        val speech = Turns("wie hoch ist der everest", "noch was")
        converse(speech, AiAssistant(provider))
        assertEquals(1, speech.listens)
    }
}
