package de.heimdash.data

import de.heimdash.tr
import de.heimdash.AppLanguage
import de.heimdash.R
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Einstellung des Widgets „Abholung“: welche Kalender ([CalendarSource.id]) es liest und wann es erinnert.
 * Die Vorgabe entspricht der Live-Aktivität Müllabfuhr ([WasteSchedule]): ab 15 Uhr am Vortag bis 10 Uhr.
 * [leadDays] 1 heißt am Vortag, ab [fromHour] Uhr; am Abholtag selbst bleibt die Erinnerung bis [untilHour] Uhr stehen
 * (die Tonne steht dann meist schon draußen). Leere [calendarIds] heißt: Kalender mit Müll im Namen.
 */
data class PickupRule(
    val calendarIds: Set<String> = emptySet(),
    val leadDays: Int = 1,
    val fromHour: Int = 15,
    val untilHour: Int = 10,
)

/**
 * Nächste Abholung für das Widget. [titles] sind alle Abholungen an [date] („Restmüll“, „Gelber Sack“);
 * [due] heißt: jetzt erinnern, groß und farbig anzeigen.
 */
data class PickupNotice(val date: LocalDate, val titles: List<String>, val due: Boolean, val dayLabel: String) {
    val title get() = titles.joinToString(" + ")
}

/** Wie weit das Widget vorausschaut; Müllkalender haben oft vierwöchige Abstände. */
const val PickupLookaheadDays = 35L

private val shortDate get() = AppLanguage.formatter("EEE, d. MMM", "EEE, MMM d")

/** „Heute“, „Morgen“, „Übermorgen“, sonst „Mo., 16. Nov.“ ohne doppelte Punkte. */
fun pickupDayLabel(date: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, date)) {
    0L -> tr(R.string.day_today)
    1L -> tr(R.string.day_tomorrow)
    2L -> tr(R.string.day_after)
    else -> date.format(shortDate).replace("..", ".")
}

/**
 * Nächste Abholung aus [events] (beliebige Reihenfolge, aus den gewählten Kalendern) ab [now]. Ein Termin am
 * heutigen Tag zählt bis [PickupRule.untilHour] Uhr, danach die nächste. Erinnert wird ab [PickupRule.leadDays]
 * Tagen vorher um [PickupRule.fromHour] Uhr bis zum Ende der Frist am Abholtag. Null, wenn nichts ansteht.
 */
fun pickupNotice(events: List<CalEvent>, now: LocalDateTime, rule: PickupRule): PickupNotice? {
    val today = now.toLocalDate()
    val pastToday = now.hour >= rule.untilHour
    val next = events
        .filter { it.date > today || it.date == today && !pastToday }
        .minByOrNull { it.date } ?: return null
    val titles = events.filter { it.date == next.date }.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct()
    val remindFrom = next.date.minusDays(rule.leadDays.toLong().coerceAtLeast(0)).atTime(rule.fromHour.coerceIn(0, 23), 0)
    val due = !now.isBefore(remindFrom) || next.date == today
    return PickupNotice(next.date, titles.ifEmpty { listOf(tr(R.string.pickup_title)) }, due, pickupDayLabel(next.date, today))
}

/** Kalender, die nach Müll klingen; die Vorgabe, solange keine gewählt sind. */
fun looksLikeWaste(name: String): Boolean {
    val n = name.lowercase(Locale.GERMAN)
    return WasteWords.any { it in n }
}

private val WasteWords = listOf("müll", "mull", "abfall", "abfuhr", "tonne", "wertstoff", "entsorgung", "waste", "trash", "garbage", "recycling")

/** Farbe der Tonne wie bei der Live-Aktivität Müllabfuhr ([WasteSchedule.accentFor]). */
fun wasteColor(titles: List<String>): Color = Color(WasteSchedule.accentFor(titles))

/** Gespeicherte Einstellung des Widgets „Abholung“; gilt für alle Faces. */
object PickupReminders {
    private var prefs: SharedPreferences? = null

    var rule by mutableStateOf(PickupRule())
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("pickup", Context.MODE_PRIVATE)
        prefs = p
        rule = PickupRule(
            calendarIds = p.getStringSet("calendars", null).orEmpty(),
            leadDays = p.getInt("lead_days", 1),
            fromHour = p.getInt("from_hour", 15),
            untilHour = p.getInt("until_hour", 10),
        )
    }

    fun update(next: PickupRule) {
        rule = next
        prefs?.edit()
            ?.putStringSet("calendars", next.calendarIds)
            ?.putInt("lead_days", next.leadDays)
            ?.putInt("from_hour", next.fromHour)
            ?.putInt("until_hour", next.untilHour)
            ?.apply()
    }

    /** Kalender, die das Widget liest: die gewählten, sonst alle mit Müll im Namen. */
    fun sources(all: List<CalendarSource>, rule: PickupRule = this.rule): List<CalendarSource> =
        if (rule.calendarIds.isNotEmpty()) all.filter { it.id in rule.calendarIds } else all.filter { looksLikeWaste(it.name) }

    /** Abholungen aus den Kalendern des Widgets ab [today] für die nächsten Wochen; leer ohne passende Kalender. */
    fun pickups(today: LocalDate): List<WastePickup> {
        val sources = sources(Calendars.pickupCandidates)
        if (sources.isEmpty()) return emptyList()
        val ids = sources.mapTo(HashSet()) { it.id }
        return (0L..PickupLookaheadDays).flatMap { Calendars.eventsIn(ids, today.plusDays(it)) }
            .filter { it.title.isNotBlank() }
            .map { WastePickup(it.title.trim(), it.date) }
    }

    /** Nächste Abholung jetzt; liest auch ausgeblendete Kalender, damit der Müllkalender den Kalender nicht füllen muss. */
    fun notice(now: LocalDateTime): PickupNotice? {
        val sources = sources(Calendars.pickupCandidates)
        if (sources.isEmpty()) return null
        val ids = sources.mapTo(HashSet()) { it.id }
        val events = (0L..PickupLookaheadDays).flatMap { Calendars.eventsIn(ids, now.toLocalDate().plusDays(it)) }
        return pickupNotice(events, now, rule)
    }
}
