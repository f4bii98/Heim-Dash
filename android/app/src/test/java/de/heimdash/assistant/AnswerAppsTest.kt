package de.heimdash.assistant

import de.heimdash.assistant.ai.AiEvent
import de.heimdash.assistant.ai.AiToolbox
import de.heimdash.assistant.ai.AnswerCard
import de.heimdash.assistant.ai.AnswerCardActions
import de.heimdash.assistant.ai.AssistantCalendar
import de.heimdash.assistant.ai.AssistantExtensions
import de.heimdash.assistant.ai.ToolOutcome
import de.heimdash.assistant.ai.open
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.MediaAction
import de.heimdash.data.AiCalendarAccess
import de.heimdash.data.AiCalendarGate
import de.heimdash.data.CalEvent
import de.heimdash.data.CalendarSource
import de.heimdash.data.HomeState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Welche App zu einer Antwort hinter der Sprachblase aufgeht. */
class AnswerAppsTest {
    @Test fun localCommands() {
        assertEquals(AnswerApp.Timer, AnswerApps.forCommand(Command.StartTimer(Duration.ofMinutes(5))))
        assertEquals(AnswerApp.Timer, AnswerApps.forCommand(Command.QueryTimer()))
        assertEquals(AnswerApp.Weather, AnswerApps.forCommand(Command.QueryWeather(1)))
        // Reine Schaltbefehle: nichts öffnen, die Blase geht schnell zu.
        listOf(
            Command.SetPower(listOf("light.kitchen"), true),
            Command.SetLevel(listOf("light.kitchen"), 40),
            Command.Cover(listOf("cover.living"), "close"),
            Command.Climate(listOf("climate.bath"), temperature = 21f),
            Command.Media(MediaAction.Pause),
            Command.Media(MediaAction.Louder),
            Command.CancelTimer(all = true),
            Command.PauseTimer(),
            Command.QueryTime(),
        ).forEach { assertNull(it.toString(), AnswerApps.forCommand(it)) }
    }

    @Test fun aiTools() {
        fun app(name: String, input: String = "{}") = AnswerApps.forTool(name, JSONObject(input))
        assertEquals(AnswerApp.Weather, app("get_weather"))
        assertEquals(AnswerApp.Weather, app("get_weather", """{"place":"Paris"}"""))
        assertEquals(AnswerApp.Timer, app("timer", """{"action":"start"}"""))
        assertEquals(AnswerApp.Timer, app("timer", """{"action":"status"}"""))
        assertNull(app("timer", """{"action":"cancel"}"""))
        assertEquals(AnswerApp.Timer, app("schedule", """{"action":"create"}"""))
        assertNull(app("schedule", """{"action":"cancel"}"""))
        assertEquals(AnswerApp.Music, app("music", """{"action":"play"}"""))
        assertNull(app("music", """{"action":"pause"}"""))
        assertNull(app("music", """{"action":"volume"}"""))
        assertEquals(AnswerApp.Calendar, app("calendar", """{"action":"read"}"""))
        assertEquals(AnswerApp.Shopping, app("shopping_list", """{"action":"add"}"""))
        assertEquals(AnswerApp.Shopping, app("shopping_list", """{"action":"list"}"""))
        listOf("set_lights", "set_covers", "set_climate", "activate_scene", "get_home", "control_vacuum", "recipe_show")
            .forEach { assertNull(it, app(it)) }
    }

    @Test fun toolboxShowsTheAppAndAddsACard() = runBlocking {
        val shown = mutableListOf<String>()
        val toolbox = AiToolbox(HomeState(), weather = { null }, showApp = { shown += it })
        // Ohne Wetterdaten: Fehler, keine App.
        val failed = toolbox.execute(AiEvent.ToolCall("w", "get_weather", JSONObject("{}"))) { error("kein Befehl") } as ToolOutcome.Result
        assertTrue(failed.isError)
        assertTrue(shown.isEmpty())
        assertNull(failed.card)

        val timer = toolbox.execute(AiEvent.ToolCall("t", "timer", JSONObject("""{"action":"start","seconds":300}"""))) {
            Outcome.Done("Timer 5 Minuten")
        } as ToolOutcome.Result
        assertTrue(timer.content, !timer.isError)
        assertEquals(listOf("timer"), shown)
        assertEquals(AnswerCard.App(AnswerApp.Timer), timer.card)
    }

    private class Calendar : AssistantCalendar {
        override val access = AiCalendarAccess.AlwaysAsk
        val source = CalendarSource("Familie", androidx.compose.ui.graphics.Color.White, "android:1")
        override fun sources() = listOf(source)
        override suspend fun events(from: LocalDate, to: LocalDate) = listOf(CalEvent("Zahnarzt", from, source))
        override fun gate(events: List<CalEvent>) = AiCalendarGate.Ask
        override fun approved(events: List<CalEvent>) = Unit
        override suspend fun create(source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime) = Unit
    }

    @Test fun calendarOpensOnlyAfterConsent() = runBlocking {
        val shown = mutableListOf<String>()
        val home = HomeState()
        val toolbox = AiToolbox(home, showApp = { shown += it }, extra = AssistantExtensions(home, Calendar()))
        val consent = toolbox.execute(AiEvent.ToolCall("c", "calendar", JSONObject("""{"action":"read"}"""))) { error("kein Befehl") } as ToolOutcome.Consent
        assertTrue("Vor der Freigabe nichts öffnen", shown.isEmpty())
        val result = consent.proceed()
        assertEquals(listOf("calendar"), shown)
        assertEquals(AnswerCard.App(AnswerApp.Calendar), result.card)
    }

    @Test fun tappingTheAppCardBringsItToTheFront() {
        val opened = mutableListOf<AnswerApp>()
        AnswerCardActions.openApp = { opened += it }
        try {
            assertTrue(AnswerCard.App(AnswerApp.Weather).open())
            assertEquals(listOf(AnswerApp.Weather), opened)
        } finally {
            AnswerCardActions.openApp = {}
        }
    }

    @Test fun switchCommandsKeepTheQuickClose() {
        val switched = AssistantState.Done("Küche aus", "Küche aus")
        assertEquals(AutoClose.QuickLinger, AutoClose.delay(switched, active = false))
        assertNull(switched.app)
    }
}
