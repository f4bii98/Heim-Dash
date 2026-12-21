package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Ein abonnierter Kalender im iCalendar-Format, z. B. ein öffentlich freigegebener iCloud-Kalender. */
class IcsFeed(val name: String?, val colorArgb: Int?, val events: List<IcsEvent>) {
    /** Alle Vorkommen, die [from] bis [to] berühren, in der Zone [local]. */
    fun occurrences(from: LocalDate, to: LocalDate, local: ZoneId): List<IcsOccurrence> {
        // Geänderte Einzeltermine ersetzen das ursprüngliche Vorkommen ihrer Serie.
        val overridden = events.filter { it.recurrenceId != null }.groupBy({ it.uid }, { it.recurrenceId!!.toInstant() })
        return events.filter { !it.cancelled }.flatMap { event ->
            val skip = if (event.rule != null) overridden[event.uid].orEmpty().toSet() else emptySet()
            event.starts(from.minusDays(event.spanDays + 1), to)
                .filter { it.toInstant() !in skip }
                .map { event.occurrence(it, local) }
                .filter { !it.begin.toLocalDate().isAfter(to) && (it.end.isAfter(from.atStartOfDay()) || it.begin.toLocalDate() == from) }
        }
    }
}

class IcsOccurrence(val title: String, val begin: LocalDateTime, val end: LocalDateTime, val allDay: Boolean)

class IcsEvent(
    val uid: String,
    val title: String,
    val start: ZonedDateTime,
    val allDay: Boolean,
    /** Bei ganztägigen Terminen ganze Tage, sonst die genaue Dauer. */
    val length: Duration,
    val rule: IcsRule?,
    val exdates: Set<Instant>,
    val recurrenceId: ZonedDateTime?,
    val cancelled: Boolean,
) {
    internal val spanDays get() = length.toDays()

    /** Beginn jedes Vorkommens bis [to]; Vorkommen vor [from] werden gezählt, aber nicht geliefert. */
    internal fun starts(from: LocalDate, to: LocalDate): Sequence<ZonedDateTime> {
        val all = rule?.expand(start, to) ?: sequenceOf(start)
        return all.filter { !it.toLocalDate().isBefore(from) && it.toInstant() !in exdates }
    }

    internal fun occurrence(begin: ZonedDateTime, local: ZoneId): IcsOccurrence = if (allDay) {
        IcsOccurrence(title, begin.toLocalDate().atStartOfDay(), begin.toLocalDate().plusDays(maxOf(1, length.toDays())).atStartOfDay(), true)
    } else {
        val b = begin.withZoneSameInstant(local)
        IcsOccurrence(title, b.toLocalDateTime(), b.plus(length).toLocalDateTime(), false)
    }
}

/** Eine Wiederholungsregel (RRULE) mit den Teilen, die Kalender-Apps beim Anlegen erzeugen. */
class IcsRule(
    val freq: ChronoUnit,
    val interval: Int = 1,
    val count: Int? = null,
    val until: Instant? = null,
    val untilDate: LocalDate? = null,
    /** Wochentag mit optionaler Position im Monat oder Jahr, z. B. 2MO oder -1FR; 0 heißt jeder. */
    val byDay: List<Pair<Int, DayOfWeek>> = emptyList(),
    val byMonthDay: List<Int> = emptyList(),
    val byMonth: List<Int> = emptyList(),
    val bySetPos: List<Int> = emptyList(),
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
) {
    fun expand(start: ZonedDateTime, to: LocalDate): Sequence<ZonedDateTime> = sequence {
        var emitted = 0
        var period = 0L
        // Obergrenze gegen kaputte Regeln; tägliche Termine reichen damit über hundert Jahre.
        while (period < 40_000) {
            val days = candidates(start.toLocalDate(), period * interval)
            period++
            if (days.isEmpty()) continue
            if (days.first().isAfter(to)) return@sequence
            for (day in days) {
                if (day.isBefore(start.toLocalDate())) continue
                val at = ZonedDateTime.of(day, start.toLocalTime(), start.zone)
                if (untilDate != null && day.isAfter(untilDate)) return@sequence
                if (until != null && at.toInstant().isAfter(until)) return@sequence
                if (count != null && emitted >= count) return@sequence
                if (day.isAfter(to)) return@sequence
                emitted++
                yield(at)
            }
        }
    }

    private fun candidates(first: LocalDate, step: Long): List<LocalDate> {
        val days = when (freq) {
            ChronoUnit.DAYS -> listOf(first.plusDays(step)).filter { d ->
                (byDay.isEmpty() || byDay.any { it.second == d.dayOfWeek }) && monthMatches(d) &&
                    (byMonthDay.isEmpty() || monthDays(YearMonth.from(d)).contains(d))
            }
            ChronoUnit.WEEKS -> {
                val weekBegin = first.with(TemporalAdjusters.previousOrSame(weekStart)).plusWeeks(step)
                val weekdays = byDay.map { it.second }.ifEmpty { listOf(first.dayOfWeek) }
                (0L until 7L).map { weekBegin.plusDays(it) }.filter { it.dayOfWeek in weekdays && monthMatches(it) }
            }
            ChronoUnit.MONTHS -> inMonth(YearMonth.from(first).plusMonths(step), first).filter(::monthMatches)
            else -> {
                val year = first.year + step.toInt()
                val months = byMonth.filter { it in 1..12 }.ifEmpty { listOf(first.monthValue) }
                months.flatMap { inMonth(YearMonth.of(year, it), first) }
            }
        }.sorted()
        if (bySetPos.isEmpty()) return days
        return bySetPos.mapNotNull { pos -> days.getOrNull(if (pos > 0) pos - 1 else days.size + pos) }.sorted()
    }

    private fun monthMatches(d: LocalDate) = byMonth.isEmpty() || d.monthValue in byMonth

    private fun monthDays(month: YearMonth): List<LocalDate> = byMonthDay.mapNotNull { n ->
        val day = if (n > 0) n else month.lengthOfMonth() + n + 1
        if (day in 1..month.lengthOfMonth()) month.atDay(day) else null
    }

    private fun inMonth(month: YearMonth, first: LocalDate): List<LocalDate> {
        val weekdays = byDay.flatMap { (n, dow) ->
            val all = (1..month.lengthOfMonth()).map(month::atDay).filter { it.dayOfWeek == dow }
            when {
                n == 0 -> all
                n > 0 -> listOfNotNull(all.getOrNull(n - 1))
                else -> listOfNotNull(all.getOrNull(all.size + n))
            }
        }
        return when {
            byMonthDay.isNotEmpty() && byDay.isNotEmpty() -> monthDays(month).filter { d -> byDay.any { it.second == d.dayOfWeek } }
            byMonthDay.isNotEmpty() -> monthDays(month)
            byDay.isNotEmpty() -> weekdays
            // Ohne Angabe gilt der Tag des ersten Termins; Monate ohne diesen Tag (31.) fallen aus.
            first.dayOfMonth <= month.lengthOfMonth() -> listOf(month.atDay(first.dayOfMonth))
            else -> emptyList()
        }
    }
}

/** Liest iCalendar-Text (RFC 5545) so weit, wie es zum Anzeigen von Terminen nötig ist. */
object Ics {
    private val dayNames = mapOf(
        "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY,
        "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY,
    )
    private val dateFormat = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val dateTimeFormat = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    private class Property(val name: String, val params: Map<String, String>, val value: String)

    /** Für `webcal://`-Links, wie Apple sie beim Freigeben eines Kalenders anzeigt. */
    fun httpUrl(link: String): String {
        val trimmed = link.trim()
        return when {
            trimmed.startsWith("webcal://", ignoreCase = true) -> "https://" + trimmed.substring(9)
            trimmed.startsWith("webcals://", ignoreCase = true) -> "https://" + trimmed.substring(10)
            "://" !in trimmed -> "https://$trimmed"
            else -> trimmed
        }
    }

    fun parse(text: String, local: ZoneId = ZoneId.systemDefault()): IcsFeed {
        val props = unfold(text).mapNotNull(::property)
        if (props.none { it.name == "BEGIN" && it.value.equals("VCALENDAR", true) }) error(tr(R.string.ics_no_calendar))
        var name: String? = null
        var color: Int? = null
        var calendarZone = local
        val events = mutableListOf<IcsEvent>()
        var current: MutableList<Property>? = null
        var depth = 0
        for (p in props) {
            when {
                p.name == "BEGIN" && p.value.equals("VEVENT", true) && current == null -> current = mutableListOf()
                p.name == "BEGIN" && current != null -> depth++
                p.name == "END" && current != null && depth > 0 -> depth--
                p.name == "END" && p.value.equals("VEVENT", true) && current != null -> {
                    runCatching { event(current, calendarZone) }.getOrNull()?.let(events::add)
                    current = null
                }
                current != null -> if (depth == 0) current += p
                p.name == "X-WR-CALNAME" -> name = p.value.takeIf { it.isNotBlank() }
                p.name == "X-APPLE-CALENDAR-COLOR" -> color = parseColor(p.value)
                p.name == "X-WR-TIMEZONE" -> calendarZone = zone(p.value) ?: local
            }
        }
        return IcsFeed(name, color, events)
    }

    private fun unfold(text: String): List<String> {
        val lines = mutableListOf<StringBuilder>()
        for (raw in text.split("\r\n", "\n", "\r")) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) lines.last().append(raw, 1, raw.length)
            else lines += StringBuilder(raw)
        }
        return lines.map { it.toString() }.filter { it.isNotBlank() }
    }

    private fun property(line: String): Property? {
        // Der Doppelpunkt in Anführungszeichen gehört noch zu den Parametern.
        var quoted = false
        val colon = line.indices.firstOrNull { i ->
            if (line[i] == '"') quoted = !quoted
            !quoted && line[i] == ':'
        } ?: return null
        val head = line.substring(0, colon).split(';')
        val params = head.drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=').trim('"') }
        return Property(head[0].uppercase(), params, line.substring(colon + 1))
    }

    private fun event(props: List<Property>, calendarZone: ZoneId): IcsEvent? {
        fun first(name: String) = props.firstOrNull { it.name == name }
        val startProp = first("DTSTART") ?: return null
        val allDay = startProp.params["VALUE"].equals("DATE", true) || startProp.value.length == 8
        val start = time(startProp, calendarZone) ?: return null
        val endProp = first("DTEND")
        val length = when {
            endProp != null -> time(endProp, calendarZone)?.let { end ->
                if (allDay) Duration.ofDays(ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()))
                else Duration.between(start, end)
            }
            else -> first("DURATION")?.value?.let(::duration)
        }?.takeIf { !it.isNegative } ?: if (allDay) Duration.ofDays(1) else Duration.ZERO
        val exdates = props.filter { it.name == "EXDATE" }.flatMap { p ->
            p.value.split(',').mapNotNull { v -> time(Property(p.name, p.params, v), start.zone)?.toInstant() }
        }.toSet()
        return IcsEvent(
            uid = first("UID")?.value.orEmpty(),
            title = first("SUMMARY")?.value?.let(::unescape)?.takeIf { it.isNotBlank() } ?: tr(R.string.ics_untitled),
            start = start,
            allDay = allDay,
            length = length,
            rule = first("RRULE")?.value?.let { runCatching { rule(it, start.zone) }.getOrNull() },
            exdates = exdates,
            recurrenceId = first("RECURRENCE-ID")?.let { time(it, start.zone) },
            cancelled = first("STATUS")?.value.equals("CANCELLED", true),
        )
    }

    /** Datum, UTC-Zeit mit „Z“, Zeit mit TZID oder „schwebende“ Zeit in der Kalenderzone. */
    private fun time(p: Property, fallback: ZoneId): ZonedDateTime? = runCatching {
        val v = p.value.trim()
        when {
            v.length == 8 -> LocalDate.parse(v, dateFormat).atStartOfDay(fallback)
            v.endsWith("Z") -> LocalDateTime.parse(v.dropLast(1), dateTimeFormat).atZone(ZoneOffset.UTC)
            else -> LocalDateTime.parse(v, dateTimeFormat).atZone(p.params["TZID"]?.let(::zone) ?: fallback)
        }
    }.getOrNull()

    private fun zone(id: String): ZoneId? = runCatching { ZoneId.of(id.trim().removePrefix("/")) }.getOrNull()

    private fun duration(text: String): Duration? = runCatching {
        val negative = text.startsWith("-")
        val t = text.trimStart('+', '-')
        val weeks = Regex("P(\\d+)W").matchEntire(t)?.groupValues?.get(1)?.toLong()
        val d = if (weeks != null) Duration.ofDays(weeks * 7) else Duration.parse(t)
        if (negative) d.negated() else d
    }.getOrNull()

    private fun rule(text: String, zone: ZoneId): IcsRule? {
        val parts = text.split(';').associate { it.substringBefore('=').uppercase() to it.substringAfter('=') }
        val freq = when (parts["FREQ"]?.uppercase()) {
            "DAILY" -> ChronoUnit.DAYS
            "WEEKLY" -> ChronoUnit.WEEKS
            "MONTHLY" -> ChronoUnit.MONTHS
            "YEARLY" -> ChronoUnit.YEARS
            else -> return null
        }
        fun ints(key: String) = parts[key]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
        val until = parts["UNTIL"]?.let { time(Property("UNTIL", emptyMap(), it), zone) }
        return IcsRule(
            freq = freq,
            interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            count = parts["COUNT"]?.toIntOrNull(),
            until = until?.takeIf { parts["UNTIL"]!!.length > 8 }?.toInstant(),
            untilDate = until?.takeIf { parts["UNTIL"]!!.length == 8 }?.toLocalDate(),
            byDay = parts["BYDAY"]?.split(',')?.mapNotNull { d ->
                val day = dayNames[d.takeLast(2).uppercase()] ?: return@mapNotNull null
                (d.dropLast(2).toIntOrNull() ?: 0) to day
            }.orEmpty(),
            byMonthDay = ints("BYMONTHDAY"),
            byMonth = ints("BYMONTH"),
            bySetPos = ints("BYSETPOS"),
            weekStart = parts["WKST"]?.let { dayNames[it.uppercase()] } ?: DayOfWeek.MONDAY,
        )
    }

    private fun unescape(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                val n = text[i + 1]
                append(if (n == 'n' || n == 'N') '\n' else n)
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }

    /** Apple schreibt Farben als #RRGGBB oder #RRGGBBAA. */
    private fun parseColor(text: String): Int? {
        val hex = text.trim().removePrefix("#")
        val rgb = when (hex.length) {
            6, 8 -> hex.take(6).toLongOrNull(16) ?: return null
            else -> return null
        }
        return (0xFF000000 or rgb).toInt()
    }
}
