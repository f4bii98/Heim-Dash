package de.heimdash.assistant.ai

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import androidx.compose.ui.graphics.Color
import de.heimdash.assistant.*
import de.heimdash.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ExtendedCoordinatorTest {
    @get:Rule val language = AssistantLanguageRule()

    private class Calendar : AssistantCalendar {
        override val access = AiCalendarAccess.AlwaysAsk
        val source = CalendarSource("Familie", Color.White, "android:1")
        override fun sources() = listOf(source)
        override suspend fun events(from: LocalDate, to: LocalDate) = listOf(CalEvent("Geheim", from, source))
        override fun gate(events: List<CalEvent>) = AiCalendarGate.Ask
        override fun approved(events: List<CalEvent>) = Unit
        override suspend fun create(source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime) = Unit
    }
    private class Speech(private val text: String) : SpeechToText {
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen() = flowOf(Hearing.Final(text))
    }
    private suspend fun until(predicate: () -> Boolean) = withTimeout(2000) { while (!predicate()) delay(5) }

    @Test fun deniedCalendarApprovalResumesTheModelWithoutPrivateData() = runBlocking {
        val requests = mutableListOf<AiRequest>()
        val provider = object : AiProvider {
            override fun turn(request: AiRequest) = flow {
                requests += request
                if (requests.size == 1) {
                    emit(AiEvent.ToolCall("cal", "calendar", JSONObject("""{"action":"read"}""")))
                    emit(AiEvent.Finished(AiStop.ToolUse, AiUsage(), "raw"))
                } else {
                    emit(AiEvent.Text("Nicht freigegeben."))
                    emit(AiEvent.Finished(AiStop.Done, AiUsage()))
                }
            }
        }
        val home = HomeState()
        val c = AssistantCoordinator(home, Speech("Welche Termine habe ich heute?"), this,
            ai = { AiAssistant(provider, AiToolbox(home, extra = AssistantExtensions(home, Calendar()))) })
        c.start(true)
        until { c.state is AssistantState.Permission }
        assertEquals(1, requests.size)
        c.approveTool(false)
        until { !c.active }
        val result = (requests.last().history.last() as AiTurn.ToolResults).results.single()
        assertTrue(result.isError)
        assertFalse(result.content.contains("Geheim"))
        assertTrue((c.state as AssistantState.Answer).finished)
    }

    @Test fun duplicateToolIdsExecuteOnlyOnce() = runBlocking {
        var rounds = 0
        val provider = object : AiProvider {
            override fun turn(request: AiRequest) = flow {
                rounds++
                if (rounds == 1) {
                    val call = AiEvent.ToolCall("same", "schedule", JSONObject("""{"action":"create","kind":"reminder","seconds":600,"title":"Wäsche"}"""))
                    emit(call); emit(call)
                    emit(AiEvent.Finished(AiStop.ToolUse, AiUsage(), "raw"))
                } else {
                    emit(AiEvent.Text("Erinnerung gestellt."))
                    emit(AiEvent.Finished(AiStop.Done, AiUsage()))
                }
            }
        }
        val home = HomeState()
        val c = AssistantCoordinator(home, Speech("Erinnere mich an die Wäsche"), this,
            ai = { AiAssistant(provider, AiToolbox(home, extra = AssistantExtensions(home))) })
        c.start(true)
        until { !c.active }
        assertEquals(1, home.timers.entries.size)
        assertEquals(TimerKind.Reminder, home.timers.entries.single().kind)
    }

    @Test fun pausedServerSearchContinuesAndKeepsItsSource() = runBlocking {
        var rounds = 0
        val provider = object : AiProvider {
            override fun turn(request: AiRequest) = flow {
                rounds++
                if (rounds == 1) {
                    emit(AiEvent.Progress)
                    emit(AiEvent.Finished(AiStop.Continue, AiUsage(), "search"))
                } else {
                    emit(AiEvent.Text("Das ist die aktuelle Meldung."))
                    emit(AiEvent.Source(AiSource("Quelle", "https://example.org")))
                    emit(AiEvent.Finished(AiStop.Done, AiUsage()))
                }
            }
        }
        val home = HomeState()
        val c = AssistantCoordinator(home, Speech("Was gibt es Neues?"), this, ai = { AiAssistant(provider, AiToolbox(home)) })
        c.start(true)
        until { !c.active }
        assertEquals(2, rounds)
        assertEquals(1, (c.state as AssistantState.Answer).sources.size)
    }
}
