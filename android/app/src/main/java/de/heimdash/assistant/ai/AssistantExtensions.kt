package de.heimdash.assistant.ai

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
        add(AiTool("schedule", "Einmaligen Wecker oder Erinnerung auf diesem Tablet stellen, auflisten oder löschen. at als ISO-Datum mit Uhrzeit in der lokalen Zeitzone (z. B. 2026-11-02T07:00). Für relative Erinnerungen alternativ seconds. Klingelt wie ein Timer und bleibt nach App-Neustart erhalten. Keine Wiederholungsregeln verfügbar.", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("create", "list", "cancel")),
            "kind" to mapOf("type" to "string", "enum" to listOf("alarm", "reminder")),
            "at" to mapOf("type" to "string"),
            "seconds" to mapOf("type" to "integer", "minimum" to 1),
            "title" to mapOf("type" to "string"),
            "id" to mapOf("type" to "integer", "description" to "ID aus list, nur zum Löschen"),
        ), listOf("action")))
        if (calendar != null) add(AiTool("calendar", "Freigegebene echte Kalender lesen oder Termin erstellen. read: from/to als YYYY-MM-DD, Ende einschließlich, höchstens 31 Tage. create: calendar_id aus dem Katalog, title, start/end als lokale ISO-Datumszeiten. Bei mehreren Kalendern ohne eindeutigen Wunsch nachfragen. Freigaben werden von HeimDash geprüft.", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("read", "create")),
            "from" to mapOf("type" to "string"), "to" to mapOf("type" to "string"),
            "calendar_id" to mapOf("type" to "string"), "title" to mapOf("type" to "string"),
            "start" to mapOf("type" to "string"), "end" to mapOf("type" to "string"),
        ), listOf("action")))
    }

    fun catalog(): String = if (calendar == null || calendar.access == AiCalendarAccess.Off) "Kalenderzugriff ist ausgeschaltet." else
        "Freigegebene Kalender:\n" + calendar.sources().joinToString("\n") { "- ${it.label} [${it.id}]" }

    suspend fun execute(call: AiEvent.ToolCall): ToolOutcome = try {
        when (call.name) {
            "schedule" -> schedule(call.input)
            "calendar" -> calendar(call.input)
            else -> error("Unbekanntes Werkzeug")
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) { error("Aktion nicht ausgeführt. Angaben, Verbindung oder Berechtigungen prüfen.") }

    private fun schedule(input: JSONObject): ToolOutcome.Result {
        val items = home.timers.entries.filter { it.kind != TimerKind.Timer }
        return when (input.optString("action")) {
            "list" -> ToolOutcome.Result(items.joinToString("\n") { "ID ${it.id}: ${it.title}, ${it.endsAt.atZone(now().zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}, ${it.phase}" }.ifEmpty { "Keine Wecker oder Erinnerungen geplant." })
            "cancel" -> {
                val id = input.optLong("id", -1)
                val item = items.firstOrNull { it.id == id } ?: return error("Keine passende ID. Erst schedule mit list aufrufen.")
                home.timers.cancel(id)
                ToolOutcome.Result("${item.title} gelöscht.", shown = "${item.title} gelöscht")
            }
            "create" -> {
                val kind = when (input.optString("kind")) { "alarm" -> TimerKind.Alarm; "reminder" -> TimerKind.Reminder; else -> return error("kind muss alarm oder reminder sein") }
                val title = input.optString("title").trim().take(160)
                if (kind == TimerKind.Reminder && title.isBlank()) return error("Woran soll erinnert werden?")
                if (input.has("at") == input.has("seconds")) return error("Genau einen Zeitpunkt at oder eine Dauer seconds angeben.")
                val current = now()
                val target = if (input.has("at")) parseLocalTime(input.getString("at"), current.zone) else current.plusSeconds(input.getLong("seconds"))
                val duration = Duration.between(current, target)
                if (duration.isNegative || duration.isZero || duration > Duration.ofDays(366)) return error("Zeitpunkt muss in der Zukunft und innerhalb eines Jahres liegen.")
                val item = home.timers.start(duration, title.ifBlank { null }, kind)
                val whenText = target.format(DateTimeFormatter.ofPattern("dd.MM.yyyy 'um' HH:mm"))
                ToolOutcome.Result("${item.title} für $whenText gestellt. ID ${item.id}. Einmalig.", shown = "${item.title} · $whenText")
            }
            else -> error("Unbekannte Weckeraktion")
        }
    }

    private suspend fun calendar(input: JSONObject): ToolOutcome {
        val cal = calendar ?: return error("Kalender nicht verfügbar")
        if (cal.access == AiCalendarAccess.Off) return error("Kalenderzugriff ist aus. Unter Einstellungen → Kalender → Sprachassistent freigeben.")
        val sources = cal.sources()
        if (sources.isEmpty()) return error("Kein Kalender freigegeben. Persönliche Kalender benötigen eine erkannte Person.")
        return when (input.optString("action")) {
            "read" -> {
                val from = LocalDate.parse(input.optString("from", now().toLocalDate().toString()))
                val to = LocalDate.parse(input.optString("to", from.toString()))
                if (to < from || java.time.temporal.ChronoUnit.DAYS.between(from, to) > 30) return error("Zeitraum muss 1 bis 31 Tage umfassen.")
                val events = cal.events(from, to).filter { e -> sources.any { it.id == e.calendar.id } }
                suspend fun result(): ToolOutcome.Result {
                    // Freigaben können sich während der Rückfrage geändert haben.
                    if (cal.access == AiCalendarAccess.Off || events.any { e -> cal.sources().none { it.id == e.calendar.id } }) return error("Kalenderfreigabe hat sich geändert. Bitte erneut fragen.")
                    cal.approved(events)
                    return ToolOutcome.Result(events.joinToString("\n") { "${it.date} ${it.start ?: "ganztägig"}${it.end?.let { end -> " bis $end" }.orEmpty()}: ${it.title} (${it.calendar.label})" }.ifBlank { "Keine Termine im angefragten Zeitraum." })
                }
                when (cal.gate(events)) {
                    AiCalendarGate.Denied -> error("Kalenderzugriff ist nicht freigegeben.")
                    AiCalendarGate.Ask -> ToolOutcome.Consent("Termine vom $from bis $to für diese Antwort an den KI-Anbieter weitergeben?", ::result)
                    AiCalendarGate.Allowed -> result()
                }
            }
            "create" -> {
                val id = input.optString("calendar_id")
                val source = sources.firstOrNull { it.id == id } ?: if (id.isBlank()) sources.singleOrNull() else null
                if (source == null) return error("Kalender eindeutig wählen: " + sources.joinToString { "${it.label} [${it.id}]" })
                val title = input.optString("title").trim().take(250)
                if (title.isBlank()) return error("Termintitel fehlt")
                val zone = now().zone
                val start = parseLocalTime(input.getString("start"), zone).toLocalDateTime()
                val end = parseLocalTime(input.getString("end"), zone).toLocalDateTime()
                if (end <= start) return error("Terminende muss nach dem Beginn liegen")
                ToolOutcome.Consent("„$title“ am ${start.toLocalDate()} um ${start.toLocalTime()} bis ${end.toLocalDate()} um ${end.toLocalTime()} in „${source.label}“ eintragen?") {
                    if (cal.access == AiCalendarAccess.Off || cal.sources().none { it.id == source.id }) error("Kalender nicht mehr freigegeben")
                    else try {
                        cal.create(source, title, start, end)
                        ToolOutcome.Result("Termin „$title“ gespeichert.", shown = "Termin gespeichert · $title")
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { error("Termin konnte nicht bestätigt werden. Kalenderverbindung und Schreibberechtigung prüfen; vor erneutem Erstellen Kalender abfragen.") }
                }
            }
            else -> error("Unbekannte Kalenderaktion")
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
