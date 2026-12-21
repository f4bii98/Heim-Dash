package de.heimdash.assistant.ai

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import androidx.compose.ui.graphics.Color
import de.heimdash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class AssistantExtensionsTest {
    @get:Rule val language = AssistantLanguageRule()

    private val now = ZonedDateTime.parse("2026-11-01T12:00:00+01:00[Europe/Berlin]")
    private fun call(name: String, json: String) = AiEvent.ToolCall("call", name, JSONObject(json))
    private class Calendar : AssistantCalendar {
        override var access = AiCalendarAccess.AlwaysAsk
        val source = CalendarSource("Familie", Color.White, "android:1")
        var visible = true
        var reads = 0
        var approvals = 0
        var writes = 0
        override fun sources() = if (visible) listOf(source) else emptyList()
        override suspend fun events(from: LocalDate, to: LocalDate): List<CalEvent> {
            reads++
            return listOf(CalEvent("Privater Titel", from, source, LocalTime.of(15, 0)))
        }
        override fun gate(events: List<CalEvent>) = when (access) {
            AiCalendarAccess.Off -> AiCalendarGate.Denied
            AiCalendarAccess.NeverAsk -> AiCalendarGate.Allowed
            else -> AiCalendarGate.Ask
        }
        override fun approved(events: List<CalEvent>) { approvals++ }
        override suspend fun create(source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime) { writes++ }
    }

    @Test fun alarmAndReminderHaveAbsoluteDeadlinesAndDistinctKinds() = runBlocking {
        val home = HomeState()
        val extra = AssistantExtensions(home, now = { now })
        val alarm = extra.execute(call("schedule", """{"action":"create","kind":"alarm","at":"2026-11-02T07:00"}""")) as ToolOutcome.Result
        assertFalse(alarm.isError)
        assertEquals(TimerKind.Alarm, home.timers.entries.single().kind)
        // The timer clock runs in real time; compare the requested remaining duration.
        assertEquals(19 * 3600, home.timers.entries.single().duration.seconds)
        extra.execute(call("schedule", """{"action":"create","kind":"reminder","seconds":600,"title":"Wäsche"}"""))
        assertEquals(TimerKind.Reminder, home.timers.entries.last().kind)
        assertTrue(home.timers.recents.isEmpty())
        val listing = extra.execute(call("schedule", """{"action":"list"}""")) as ToolOutcome.Result
        assertTrue(listing.content.contains("Wecker"))
        assertTrue(listing.content.contains("Wäsche"))
        extra.execute(call("schedule", """{"action":"cancel","id":1}"""))
        assertEquals(listOf(TimerKind.Reminder), home.timers.entries.map { it.kind })
    }

    @Test fun invalidDatesAndAmbiguousDstNeverCreateAnAlarm() = runBlocking {
        val home = HomeState()
        val extra = AssistantExtensions(home, now = { now })
        for (at in listOf("2026-01-01T07:00", "invalid", "2027-10-31T02:30")) {
            val result = extra.execute(call("schedule", """{"action":"create","kind":"alarm","at":"$at"}""")) as ToolOutcome.Result
            assertTrue(at, result.isError)
        }
        assertTrue(home.timers.entries.isEmpty())
    }

    @Test fun scheduleCancellationCannotDeleteAKitchenTimer() = runBlocking {
        val home = HomeState()
        val timer = home.timers.start(Duration.ofMinutes(5))
        val result = AssistantExtensions(home).execute(call("schedule", """{"action":"cancel","id":${timer.id}}""")) as ToolOutcome.Result
        assertTrue(result.isError)
        assertEquals(timer, home.timers.get(timer.id))
    }

    @Test fun calendarOffDoesNotReadOrExposeNames() = runBlocking {
        val calendar = Calendar().apply { access = AiCalendarAccess.Off }
        val extra = AssistantExtensions(HomeState(), calendar)
        val result = extra.execute(call("calendar", """{"action":"read"}""")) as ToolOutcome.Result
        assertTrue(result.isError)
        assertEquals(0, calendar.reads)
        assertFalse(extra.catalog().contains("Familie"))
    }

    @Test fun calendarDataWaitsForApprovalAndRevocationIsRechecked() = runBlocking {
        val calendar = Calendar()
        val extra = AssistantExtensions(HomeState(), calendar)
        val consent = extra.execute(call("calendar", """{"action":"read","from":"2026-11-01"}""")) as ToolOutcome.Consent
        assertFalse(consent.question.contains("Privater Titel"))
        assertEquals(0, calendar.approvals)
        calendar.visible = false
        assertTrue(consent.proceed().isError)
        assertEquals(0, calendar.approvals)
        calendar.visible = true
        val approved = extra.execute(call("calendar", """{"action":"read","from":"2026-11-01"}""")) as ToolOutcome.Consent
        assertTrue(approved.proceed().content.contains("Privater Titel"))
        assertEquals(1, calendar.approvals)
    }

    @Test fun nonexistentCalendarTimeIsRejectedBeforeConfirmation() = runBlocking {
        val calendar = Calendar()
        val extra = AssistantExtensions(HomeState(), calendar, now = { now })
        val result = extra.execute(call("calendar", """{"action":"create","title":"Termin","start":"2027-03-28T02:30","end":"2027-03-28T04:00"}""")) as ToolOutcome.Result
        assertTrue(result.isError)
        assertEquals(0, calendar.writes)
    }

    @Test fun creatingAnEventRequiresReviewAndDoesNotWriteBeforeApproval() = runBlocking {
        val calendar = Calendar()
        val extra = AssistantExtensions(HomeState(), calendar)
        val consent = extra.execute(call("calendar", """{"action":"create","title":"Zahnarzt","start":"2026-11-02T09:00","end":"2026-11-02T10:00"}""")) as ToolOutcome.Consent
        assertTrue(consent.question.contains("Zahnarzt"))
        assertEquals(0, calendar.writes)
        assertFalse(consent.proceed().isError)
        assertEquals(1, calendar.writes)
    }
}
