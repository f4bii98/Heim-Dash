package de.heimdash.data

import de.heimdash.AppLanguage

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.ui.graphics.Color
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.temporal.TemporalAdjusters

/** Ein Kalender; [id] bleibt gleich, auch wenn Name oder Farbe wechseln, [account] gruppiert in den Einstellungen. */
data class CalendarSource(val name: String, val color: Color, val id: String = "demo:$name", val account: String = ""){
    /**
     * Lesbarer Name: Google nennt den Hauptkalender eines Kontos wie die E-Mail-Adresse, dann „Persönlich“;
     * abonnierte Kalender mit Adresse als Namen zeigen den Teil vor dem @.
     */
    val label: String
        get() = when {
            '@' !in name -> name
            name.equals(account, ignoreCase = true) -> tr(R.string.cal_personal)
            else -> name.substringBefore('@').replace('.', ' ').replaceFirstChar { it.uppercase() }
        }
}

/** Ein Termin; ohne [start] ist er ganztägig. */
data class CalEvent(
    val title: String,
    val date: LocalDate,
    val calendar: CalendarSource,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
) {
    val allDay get() = start == null
}

/**
 * Demo-Kalender, solange weder Android-Kalender noch `calendar.*`-Entitäten aus Home Assistant da sind.
 * Die Termine entstehen aus Regeln und sind für jedes Datum gleich, damit Blättern nichts verändert.
 */
object DemoCalendar {
    lateinit var family: CalendarSource; private set
    lateinit var work: CalendarSource; private set
    lateinit var sport: CalendarSource; private set
    lateinit var home: CalendarSource; private set
    lateinit var birthdays: CalendarSource; private set
    lateinit var holidays: CalendarSource; private set
    lateinit var waste: CalendarSource; private set
    private lateinit var srcList: List<CalendarSource>
    private lateinit var extras: List<Triple<String, CalendarSource, LocalTime>>
    private val cache = HashMap<LocalDate, List<CalEvent>>()
    private var lang = ""

    /** Quellen in der gewählten Sprache; nach einem Sprachwechsel werden Namen und Termine neu aufgebaut. */
    val sources: List<CalendarSource> get() { sync(); return srcList }

    @Synchronized private fun sync() {
        if (lang == AppLanguage.current()) return
        lang = AppLanguage.current()
        cache.clear()
        load()
    }

    private fun load() {
        family = CalendarSource(tr(R.string.cal_family), Color(0xFF34C759))
        work = CalendarSource(tr(R.string.cal_work), Color(0xFF0A84FF))
        sport = CalendarSource(tr(R.string.cal_sport), Color(0xFFFF9F0A))
        home = CalendarSource(tr(R.string.cal_household), Color(0xFF5AC8C8))
        birthdays = CalendarSource(tr(R.string.cal_birthdays), Color(0xFFFFCC00))
        holidays = CalendarSource(tr(R.string.cal_holidays), Color(0xFFBF5AF2))
        waste = CalendarSource(tr(R.string.cal_waste), Color(0xFF8E8E93))
        srcList = listOf(family, work, sport, home, birthdays, holidays, waste)


        extras = listOf(
            Triple(tr(R.string.ce_d_shopping), family, LocalTime.of(17, 30)),
            Triple(tr(R.string.ce_d_parcel), home, LocalTime.of(12, 0)),
            Triple(tr(R.string.ce_d_dinner), family, LocalTime.of(19, 30)),
            Triple(tr(R.string.ce_d_yoga), sport, LocalTime.of(7, 0)),
            Triple(tr(R.string.ce_d_review), work, LocalTime.of(14, 0)),
            Triple(tr(R.string.ce_d_hair), family, LocalTime.of(10, 30)),
            Triple(tr(R.string.ce_d_cinema), family, LocalTime.of(20, 15)),
            Triple(tr(R.string.ce_d_parents), family, LocalTime.of(19, 0)),
            Triple(tr(R.string.ce_d_workshop), work, LocalTime.of(11, 0)),
            Triple(tr(R.string.ce_d_windows), home, LocalTime.of(16, 0)),
        )
    }

    private val birthdayList = mapOf(
        MonthDay.of(1, 14) to "Lena", MonthDay.of(3, 2) to "Opa Kurt", MonthDay.of(5, 21) to "Jonas",
        MonthDay.of(7, 8) to "Emily", MonthDay.of(9, 30) to "Mama", MonthDay.of(10, 28) to "Emily",
        MonthDay.of(11, 12) to "Tom", MonthDay.of(12, 3) to "Papa",
    )

    fun eventsOn(date: LocalDate): List<CalEvent> { sync(); return cache.getOrPut(date) { build(date) } }

    /** Die nächsten Termine ab jetzt, höchstens [count], gesucht über die nächsten zwei Wochen. */
    fun upcoming(now: LocalDateTime, count: Int): List<CalEvent> =
        (0L until 14L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { eventsOn(it).asSequence() }
            .filter { e -> e.date != now.toLocalDate() || e.allDay || (e.end ?: e.start!!) > now.toLocalTime() }
            .take(count)
            .toList()

    private fun build(date: LocalDate): List<CalEvent> {
        val list = mutableListOf<CalEvent>()
        holiday(date)?.let { list += CalEvent(it, date, holidays) }
        birthdayList[MonthDay.from(date)]?.let { list += CalEvent(tr(R.string.cal_birthday_of, it), date, birthdays) }
        val week = date.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> {
                list += timed(tr(R.string.ce_d_weekly_plan), date, work, 9, 0, 9, 30)
                list += timed(tr(R.string.ce_d_run), date, sport, 18, 30, 19, 15)
            }
            DayOfWeek.TUESDAY -> list += timed(tr(R.string.ce_d_team), date, work, 10, 0, 11, 0)
            DayOfWeek.WEDNESDAY -> {
                // Abwechselnd wie ein echter Abfuhrkalender: Restmüll, Gelber Sack, Papier, Bio.
                list += CalEvent(listOf(tr(R.string.waste_residual), tr(R.string.waste_yellow), tr(R.string.waste_paper), tr(R.string.waste_bio))[week % 4], date, waste)
                list += timed(tr(R.string.ce_d_marketing), date, work, 15, 0, 15, 45)
            }
            DayOfWeek.THURSDAY -> list += timed(tr(R.string.ce_d_run), date, sport, 18, 30, 19, 15)
            DayOfWeek.FRIDAY -> list += timed(tr(R.string.ce_d_weekly_review), date, work, 16, 0, 16, 30)
            DayOfWeek.SATURDAY -> {
                list += timed(tr(R.string.ce_d_market), date, family, 9, 30, 10, 30)
                if (week % 2 == 0) list += timed(tr(R.string.ce_d_brunch), date, family, 11, 30, 13, 0)
            }
            DayOfWeek.SUNDAY -> if (week % 2 == 1) list += timed(tr(R.string.ce_d_grandma), date, family, 15, 0, 17, 0)
        }
        if (date.dayOfMonth == 1) list += CalEvent(tr(R.string.ce_d_rent), date, home)
        // Zufällig wirkende, aber feste Einzeltermine
        val h = (date.toEpochDay() * 2654435761L).ushr(7).toInt() and 0x7fffffff
        if (h % 100 < 45) {
            val (title, source, time) = extras[h / 100 % extras.size]
            list += CalEvent(title, date, source, time, time.plusHours(1))
        }
        return list.sortedWith(compareBy({ !it.allDay }, { it.start }))
    }

    private fun timed(title: String, date: LocalDate, source: CalendarSource, h: Int, m: Int, eh: Int, em: Int) =
        CalEvent(title, date, source, LocalTime.of(h, m), LocalTime.of(eh, em))

    /** Bundesweite Feiertage und ein paar besondere Tage. */
    private fun holiday(date: LocalDate): String? {
        val easter = easterSunday(date.year)
        val fixed = when (MonthDay.from(date)) {
            MonthDay.of(1, 1) -> tr(R.string.hol_newyear)
            MonthDay.of(2, 14) -> tr(R.string.hol_valentine)
            MonthDay.of(5, 1) -> tr(R.string.hol_labour)
            MonthDay.of(10, 3) -> tr(R.string.hol_unity)
            MonthDay.of(10, 31) -> tr(R.string.hol_halloween)
            MonthDay.of(11, 1) -> tr(R.string.hol_allsaints)
            MonthDay.of(12, 24) -> tr(R.string.hol_xmas_eve)
            MonthDay.of(12, 25) -> tr(R.string.hol_xmas1)
            MonthDay.of(12, 26) -> tr(R.string.hol_xmas2)
            MonthDay.of(12, 31) -> tr(R.string.hol_nye)
            else -> null
        }
        if (fixed != null) return fixed
        val lastSundayOct = LocalDate.of(date.year, 10, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY))
        val lastSundayMar = LocalDate.of(date.year, 3, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY))
        return when (date) {
            easter.minusDays(2) -> tr(R.string.hol_goodfriday)
            easter -> tr(R.string.hol_easter)
            easter.plusDays(1) -> tr(R.string.hol_eastermon)
            easter.plusDays(39) -> tr(R.string.hol_ascension)
            easter.plusDays(50) -> tr(R.string.hol_whitmon)
            lastSundayMar -> tr(R.string.hol_dst_start)
            lastSundayOct -> tr(R.string.hol_dst_end)
            else -> null
        }
    }

    /** Ostersonntag nach der Gaußschen Osterformel (anonymer gregorianischer Algorithmus). */
    private fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}
