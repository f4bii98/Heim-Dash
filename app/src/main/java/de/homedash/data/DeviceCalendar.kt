package de.homedash.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Termine für Kalender-App, Kalender-Face und Termine-Widget.
 * Mit Freigabe kommen sie aus den Kalendern, die Android synchronisiert (z. B. Google Kalender
 * über das Konto in den Android-Einstellungen) – Home-Dash braucht dafür keine eigene Anmeldung.
 * Ohne Freigabe oder ohne Kalender bleibt es beim Demo-Kalender.
 */
object Calendars {
    private var device: DeviceCalendar? = null

    /** Ändert sich bei jeder Kalender-Änderung, damit Anzeigen neu lesen. */
    private var version by mutableIntStateOf(0)

    /** Ob echte Termine angezeigt werden. */
    var live by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (device == null) device = DeviceCalendar(context.applicationContext) { version++ }
        refresh()
    }

    /** Nach einer neuen Freigabe oder bei Rückkehr zu Home-Dash. */
    fun refresh() {
        val d = device ?: return
        d.reload()
        live = d.hasCalendars()
        version++
    }

    val sources: List<CalendarSource>
        get() {
            version
            return if (live) device!!.sources() else DemoCalendar.sources
        }

    fun eventsOn(date: LocalDate): List<CalEvent> {
        version
        return if (live) device!!.eventsOn(date) else DemoCalendar.eventsOn(date)
    }

    /** Die nächsten Termine ab jetzt, höchstens [count], gesucht über die nächsten zwei Wochen. */
    fun upcoming(now: LocalDateTime, count: Int): List<CalEvent> {
        if (!live) {
            version
            return DemoCalendar.upcoming(now, count)
        }
        return (0L until 14L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { eventsOn(it).asSequence() }
            .filter { e -> e.date != now.toLocalDate() || e.allDay || (e.end ?: e.start!!) > now.toLocalTime() }
            .take(count)
            .toList()
    }
}

/** Liest Termine monatsweise über CalendarContract und hält sie, bis sich ein Kalender ändert. */
private class DeviceCalendar(private val context: Context, private val notifyChange: () -> Unit) {
    private val months = HashMap<YearMonth, Map<LocalDate, List<CalEvent>>>()
    private var calendars: List<CalendarSource> = emptyList()

    // Synchronisiert Android neue Termine, wird der Zwischenspeicher verworfen.
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            reload()
            notifyChange()
        }
    }
    private var observing = false

    private fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun reload() {
        months.clear()
        val granted = granted()
        // Beobachten geht erst mit Freigabe, sonst verweigert Android schon die Anmeldung.
        if (granted && !observing) {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
            observing = true
        }
        calendars = if (granted) loadCalendars() else emptyList()
    }

    fun hasCalendars() = calendars.isNotEmpty()

    fun sources() = calendars

    fun eventsOn(date: LocalDate): List<CalEvent> =
        months.getOrPut(YearMonth.from(date)) { loadMonth(YearMonth.from(date)) }[date].orEmpty()

    private fun loadCalendars(): List<CalendarSource> {
        val projection = arrayOf(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.CALENDAR_COLOR)
        return context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection,
            "${CalendarContract.Calendars.VISIBLE} = 1", null, null,
        )?.use { c ->
            buildList { while (c.moveToNext()) add(CalendarSource(c.getString(0).orEmpty(), Color(c.getInt(1) or 0xFF000000.toInt()))) }
        }.orEmpty()
    }

    private fun loadMonth(month: YearMonth): Map<LocalDate, List<CalEvent>> {
        if (!granted()) return emptyMap()
        val zone = ZoneId.systemDefault()
        // Einen Tag Rand, damit ganztägige Termine (in UTC gespeichert) an den Monatsgrenzen nicht fehlen.
        val from = month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .also {
                ContentUris.appendId(it, from)
                ContentUris.appendId(it, to)
            }
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
        )
        val byDay = HashMap<LocalDate, MutableList<CalEvent>>()
        context.contentResolver.query(
            uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "(Ohne Titel)"
                val allDay = c.getInt(3) == 1
                val source = CalendarSource(c.getString(5).orEmpty(), Color(c.getInt(4) or 0xFF000000.toInt()))
                // Ganztägige Termine liegen in UTC, zeitgebundene in der lokalen Zone.
                val eventZone = if (allDay) ZoneOffset.UTC else zone
                val begin = Instant.ofEpochMilli(c.getLong(1)).atZone(eventZone).toLocalDateTime()
                val end = Instant.ofEpochMilli(c.getLong(2)).atZone(eventZone).toLocalDateTime()
                // Mehrtägige Termine erscheinen an jedem Tag, den sie berühren; ein Ende um Mitternacht zählt zum Vortag.
                val firstDay = begin.toLocalDate()
                val endsAtMidnight = end.toLocalTime() == LocalTime.MIDNIGHT && end.isAfter(begin)
                val lastDay = maxOf(firstDay, if (endsAtMidnight) end.toLocalDate().minusDays(1) else end.toLocalDate())
                var day = firstDay
                while (!day.isAfter(lastDay)) {
                    if (YearMonth.from(day) == month) {
                        byDay.getOrPut(day) { mutableListOf() } += when {
                            allDay || (day != firstDay && day != lastDay) -> CalEvent(title, day, source)
                            else -> CalEvent(
                                title, day, source,
                                start = if (day == firstDay) begin.toLocalTime() else LocalTime.MIDNIGHT,
                                end = if (day == lastDay && !endsAtMidnight) end.toLocalTime() else LocalTime.of(23, 59),
                            )
                        }
                    }
                    day = day.plusDays(1)
                }
            }
        }
        return byDay.mapValues { (_, list) -> list.sortedWith(compareBy({ !it.allDay }, { it.start })) }
    }
}
