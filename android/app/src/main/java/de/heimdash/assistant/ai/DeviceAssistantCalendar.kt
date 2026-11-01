package de.heimdash.assistant.ai

import android.content.Context
import de.heimdash.data.CalEvent
import de.heimdash.data.CalendarSource
import de.heimdash.data.Calendars
import java.time.LocalDate
import java.time.LocalDateTime

/** Die Identität bleibt für die gesamte Anfrage festgehalten. */
class DeviceAssistantCalendar(private val context: Context, private val profileId: String?) : AssistantCalendar {
    override val access get() = Calendars.aiAccess
    override fun sources() = Calendars.assistantSources(profileId)
    override suspend fun events(from: LocalDate, to: LocalDate) = Calendars.assistantEvents(from, to, profileId)
    override fun gate(events: List<CalEvent>) = Calendars.aiGate(events)
    override fun approved(events: List<CalEvent>) = Calendars.aiApproved(events)
    override suspend fun create(source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime) {
        require(sources().any { it.id == source.id })
        Calendars.assistantCreate(context, source, title, start, end)
    }
}
