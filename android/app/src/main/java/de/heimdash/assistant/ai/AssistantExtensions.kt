package de.heimdash.assistant.ai

import de.heimdash.R
import de.heimdash.assistant.pick
import de.heimdash.assistant.tx

import de.heimdash.data.AiCalendarAccess
import de.heimdash.data.AiCalendarGate
import de.heimdash.data.CalEvent
import de.heimdash.data.CalendarSource
import de.heimdash.data.HomeState
import de.heimdash.data.TimerKind
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Kalenderzugriff getrennt vom KI-Anbieter, immer mit den Freigaben der erkannten Person. */
interface AssistantCalendar {
    val access: AiCalendarAccess
    fun sources(): List<CalendarSource>
    suspend fun events(from: LocalDate, to: LocalDate): List<CalEvent>
    fun gate(events: List<CalEvent>): AiCalendarGate
    fun approved(events: List<CalEvent>)
    suspend fun create(source: CalendarSource, title: String, start: LocalDateTime, end: LocalDateTime)
}

/** Zusätzliche Aktionen, die beide KI-Anbieter über dieselben Werkzeuge ausführen. */
class AssistantExtensions(
    private val home: HomeState,
    private val calendar: AssistantCalendar? = null,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    val tools = buildList {
        add(AiTool("schedule", pick(
            "Einmaligen Wecker oder Erinnerung auf diesem Tablet stellen, auflisten oder löschen. at als ISO-Datum mit Uhrzeit in der lokalen Zeitzone (z. B. 2026-11-02T07:00). Für relative Erinnerungen alternativ seconds. Klingelt wie ein Timer und bleibt nach App-Neustart erhalten. Keine Wiederholungsregeln verfügbar.",
            "One-off alarm or reminder on this tablet: create, list or delete. at as an ISO date with time in the local time zone (e.g. 2026-11-02T07:00). For relative reminders use seconds instead. Rings like a timer and survives an app restart. No repeat rules available.",
        ), mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("create", "list", "cancel")),
            "kind" to mapOf("type" to "string", "enum" to listOf("alarm", "reminder")),
            "at" to mapOf("type" to "string"),
            "seconds" to mapOf("type" to "integer", "minimum" to 1),
            "title" to mapOf("type" to "string"),
            "id" to mapOf("type" to "integer", "description" to "ID aus list, nur zum Löschen"),
        ), listOf("action")))
        if (calendar != null) add(AiTool("calendar", pick(
            "Freigegebene echte Kalender lesen oder Termin erstellen. read: from/to als YYYY-MM-DD, Ende einschließlich, höchstens 31 Tage. create: calendar_id aus dem Katalog, title, start/end als lokale ISO-Datumszeiten. Bei mehreren Kalendern ohne eindeutigen Wunsch nachfragen. Freigaben werden von HeimDash geprüft.",
            "Read approved real calendars or create an event. read: from/to as YYYY-MM-DD, end inclusive, at most 31 days. create: calendar_id from the catalog, title, start/end as local ISO date-times. With several calendars and no clear wish, ask. Approvals are checked by HeimDash.",
        ), mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("read", "create")),
            "from" to mapOf("type" to "string"), "to" to mapOf("type" to "string"),
            "calendar_id" to mapOf("type" to "string"), "title" to mapOf("type" to "string"),
            "start" to mapOf("type" to "string"), "end" to mapOf("type" to "string"),
        ), listOf("action")))
    }

    fun catalog(): String = if (calendar == null || calendar.access == AiCalendarAccess.Off) pick("Kalenderzugriff ist ausgeschaltet.", "Calendar access is switched off.") else
        pick("Freigegebene Kalender:\n", "Approved calendars:\n") + calendar.sources().joinToString("\n") { "- ${it.label} [${it.id}]" }

    suspend fun execute(call: AiEvent.ToolCall): ToolOutcome = try {
        when (call.name) {
            "schedule" -> schedule(call.input)
            "calendar" -> calendar(call.input)
            else -> error(pick("Unbekanntes Werkzeug", "Unknown tool"))
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) { error(pick("Aktion nicht ausgeführt. Angaben, Verbindung oder Berechtigungen prüfen.", "Action not executed. Check the details, connection or permissions.")) }

    private fun schedule(input: JSONObject): ToolOutcome.Result {
        val items = home.timers.entries.filter { it.kind != TimerKind.Timer }
        return when (input.optString("action")) {
            "list" -> ToolOutcome.Result(items.joinToString("\n") { "ID ${it.id}: ${it.title}, ${it.endsAt.atZone(now().zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}, ${it.phase}" }.ifEmpty { "Keine Wecker oder Erinnerungen geplant." })
            "cancel" -> {
                val id = input.optLong("id", -1)
                val item = items.firstOrNull { it.id == id } ?: return error(pick("Keine passende ID. Erst schedule mit list aufrufen.", "No matching ID. Call schedule with list first."))
                home.timers.cancel(id)
                ToolOutcome.Result(pick("${item.title} gelöscht.", "${item.title} deleted."), shown = tx(R.string.assistant_ai_deleted, item.title))
            }
            "create" -> {
                val kind = when (input.optString("kind")) { "alarm" -> TimerKind.Alarm; "reminder" -> TimerKind.Reminder; else -> return error(pick("kind muss alarm oder reminder sein", "kind must be alarm or reminder")) }
                val title = input.optString("title").trim().take(160)
                if (kind == TimerKind.Reminder && title.isBlank()) return error(pick("Woran soll erinnert werden?", "What should the reminder be about?"))
                if (input.has("at") == input.has("seconds")) return error(pick("Genau einen Zeitpunkt at oder eine Dauer seconds angeben.", "Give exactly one time (at) or one duration (seconds)."))
                val current = now()
                val target = if (input.has("at")) parseLocalTime(input.getString("at"), current.zone) else current.plusSeconds(input.getLong("seconds"))
                val duration = Duration.between(current, target)
                if (duration.isNegative || duration.isZero || duration > Duration.ofDays(366)) return error(pick("Zeitpunkt muss in der Zukunft und innerhalb eines Jahres liegen.", "The time must be in the future and within one year."))
                val item = home.timers.start(duration, title.ifBlank { null }, kind)
                val whenText = target.format(DateTimeFormatter.ofPattern("dd.MM.yyyy 'um' HH:mm"))
                ToolOutcome.Result(pick("${item.title} für $whenText gestellt. ID ${item.id}. Einmalig.", "${item.title} set for $whenText. ID ${item.id}. One-off."), shown = "${item.title} · $whenText")
            }
            else -> error(pick("Unbekannte Weckeraktion", "Unknown alarm action"))
        }
    }

    private suspend fun calendar(input: JSONObject): ToolOutcome {
        val cal = calendar ?: return error(pick("Kalender nicht verfügbar", "Calendar not available"))
        if (cal.access == AiCalendarAccess.Off) return error(pick("Kalenderzugriff ist aus. Unter Einstellungen → Kalender → Sprachassistent freigeben.", "Calendar access is off. Approve it under Settings → Calendar → Voice assistant."))
        val sources = cal.sources()
        if (sources.isEmpty()) return error(pick("Kein Kalender freigegeben. Persönliche Kalender benötigen eine erkannte Person.", "No calendar approved. Personal calendars need a recognized person."))
        return when (input.optString("action")) {
            "read" -> {
                val from = LocalDate.parse(input.optString("from", now().toLocalDate().toString()))
                val to = LocalDate.parse(input.optString("to", from.toString()))
                if (to < from || java.time.temporal.ChronoUnit.DAYS.between(from, to) > 30) return error(pick("Zeitraum muss 1 bis 31 Tage umfassen.", "The range must cover 1 to 31 days."))
                val events = cal.events(from, to).filter { e -> sources.any { it.id == e.calendar.id } }
                suspend fun result(): ToolOutcome.Result {
                    // Freigaben können sich während der Rückfrage geändert haben.
                    if (cal.access == AiCalendarAccess.Off || events.any { e -> cal.sources().none { it.id == e.calendar.id } }) return error(pick("Kalenderfreigabe hat sich geändert. Bitte erneut fragen.", "Calendar approval has changed. Please ask again."))
                    cal.approved(events)
                    return ToolOutcome.Result(events.joinToString("\n") { "${it.date} ${it.start ?: "ganztägig"}${it.end?.let { end -> " bis $end" }.orEmpty()}: ${it.title} (${it.calendar.label})" }.ifBlank { "Keine Termine im angefragten Zeitraum." })
                }
                when (cal.gate(events)) {
                    AiCalendarGate.Denied -> error(pick("Kalenderzugriff ist nicht freigegeben.", "Calendar access is not approved."))
                    AiCalendarGate.Ask -> ToolOutcome.Consent(tx(R.string.assistant_ai_consent_read, from, to), ::result)
                    AiCalendarGate.Allowed -> result()
                }
            }
            "create" -> {
                val id = input.optString("calendar_id")
                val source = sources.firstOrNull { it.id == id } ?: if (id.isBlank()) sources.singleOrNull() else null
                if (source == null) return error(pick("Kalender eindeutig wählen: ", "Choose the calendar unambiguously: ") + sources.joinToString { "${it.label} [${it.id}]" })
                val title = input.optString("title").trim().take(250)
                if (title.isBlank()) return error(pick("Termintitel fehlt", "Event title missing"))
                val zone = now().zone
                val start = parseLocalTime(input.getString("start"), zone).toLocalDateTime()
                val end = parseLocalTime(input.getString("end"), zone).toLocalDateTime()
                if (end <= start) return error(pick("Terminende muss nach dem Beginn liegen", "The event end must be after its start"))
                ToolOutcome.Consent(tx(R.string.assistant_ai_consent_create, title, start.toLocalDate(), start.toLocalTime(), end.toLocalDate(), end.toLocalTime(), source.label)) {
                    if (cal.access == AiCalendarAccess.Off || cal.sources().none { it.id == source.id }) error(pick("Kalender nicht mehr freigegeben", "Calendar no longer approved"))
                    else try {
                        cal.create(source, title, start, end)
                        ToolOutcome.Result(pick("Termin „$title“ gespeichert.", "Event “$title” saved."), shown = tx(R.string.assistant_ai_event_saved, title))
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { error(pick("Termin konnte nicht bestätigt werden. Kalenderverbindung und Schreibberechtigung prüfen; vor erneutem Erstellen Kalender abfragen.", "The event could not be confirmed. Check the calendar connection and write permission; query the calendar before creating it again.")) }
                }
            }
            else -> error(pick("Unbekannte Kalenderaktion", "Unknown calendar action"))
        }
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)
}

/** Keine stillschweigende Verschiebung bei einer nicht existierenden Sommerzeit-Uhrzeit. */
internal fun parseLocalTime(value: String, zone: ZoneId): ZonedDateTime {
    val local = LocalDateTime.parse(value)
    require(zone.rules.getValidOffsets(local).size == 1) { "Uhrzeit ist durch die Zeitumstellung nicht eindeutig" }
    return local.atZone(zone)
}
