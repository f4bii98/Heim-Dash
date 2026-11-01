package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class IcsTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun feed(vararg events: String) = Ics.parse(
        listOf("BEGIN:VCALENDAR", "VERSION:2.0", "X-WR-CALNAME:Familie", "X-APPLE-CALENDAR-COLOR:#FF2968FF", "X-WR-TIMEZONE:Europe/Berlin")
            .plus(events.flatMap { listOf("BEGIN:VEVENT") + it.trimIndent().lines() + "END:VEVENT" })
            .plus("END:VCALENDAR").joinToString("\r\n"),
        berlin,
    )

    private fun IcsFeed.on(from: String, to: String = from) =
        occurrences(LocalDate.parse(from), LocalDate.parse(to), berlin).map { "${it.begin}|${it.title}" }.sorted()

    @Test fun readsNameColorAndEscapedFoldedTitle() {
        val f = feed(
            """
            UID:1
            DTSTART;TZID=Europe/Berlin:20261103T183000
            DTEND;TZID=Europe/Berlin:20261103T193000
            SUMMARY:Essen\, Kino
              und mehr
            """,
        )
        assertEquals("Familie", f.name)
        assertEquals(0xFFFF2968.toInt(), f.colorArgb)
        val o = f.occurrences(LocalDate.parse("2026-11-03"), LocalDate.parse("2026-11-03"), berlin).single()
        assertEquals("Essen, Kino und mehr", o.title)
        assertEquals(LocalDateTime.parse("2026-11-03T19:30"), o.end)
    }

    @Test fun utcTimesBecomeLocal() {
        val f = feed("UID:1\nDTSTART:20260701T080000Z\nDTEND:20260701T090000Z\nSUMMARY:Call")
        assertEquals(listOf("2026-07-01T10:00|Call"), f.on("2026-07-01"))
    }

    @Test fun allDayEventSpansDays() {
        val f = feed("UID:1\nDTSTART;VALUE=DATE:20261230\nDTEND;VALUE=DATE:20270102\nSUMMARY:Urlaub")
        val o = f.occurrences(LocalDate.parse("2027-01-01"), LocalDate.parse("2027-01-31"), berlin).single()
        assertTrue(o.allDay)
        assertEquals(LocalDateTime.parse("2027-01-02T00:00"), o.end)
    }

    @Test fun weeklyRuleWithExdateAndOverride() {
        val f = feed(
            """
            UID:yoga
            DTSTART;TZID=Europe/Berlin:20261005T180000
            DTEND;TZID=Europe/Berlin:20261005T190000
            RRULE:FREQ=WEEKLY;BYDAY=MO,TH
            EXDATE;TZID=Europe/Berlin:20261012T180000
            SUMMARY:Yoga
            """,
            """
            UID:yoga
            RECURRENCE-ID;TZID=Europe/Berlin:20261015T180000
            DTSTART;TZID=Europe/Berlin:20261016T200000
            DTEND;TZID=Europe/Berlin:20261016T210000
            SUMMARY:Yoga verschoben
            """,
        )
        assertEquals(
            listOf("2026-10-05T18:00|Yoga", "2026-10-08T18:00|Yoga", "2026-10-16T20:00|Yoga verschoben"),
            f.on("2026-10-05", "2026-10-18"),
        )
    }

    @Test fun recurringTimeStaysLocalAcrossDaylightSaving() {
        val f = feed("UID:1\nDTSTART;TZID=Europe/Berlin:20261020T090000\nDTEND;TZID=Europe/Berlin:20261020T100000\nRRULE:FREQ=WEEKLY\nSUMMARY:Team")
        assertEquals(listOf("2026-10-27T09:00|Team"), f.on("2026-10-27"))
    }

    @Test fun monthlyByPositionCountAndUntil() {
        val lastFriday = feed("UID:1\nDTSTART:20260130T170000\nRRULE:FREQ=MONTHLY;BYDAY=-1FR;COUNT=3\nSUMMARY:Abrechnung")
        assertEquals(listOf("2026-01-30T17:00|Abrechnung", "2026-02-27T17:00|Abrechnung", "2026-03-27T17:00|Abrechnung"), lastFriday.on("2026-01-01", "2026-12-31"))
        val daily = feed("UID:1\nDTSTART:20261101T070000\nRRULE:FREQ=DAILY;INTERVAL=2;UNTIL=20261105T235959Z\nSUMMARY:Gießen")
        assertEquals(3, daily.on("2026-11-01", "2026-11-30").size)
    }

    @Test fun yearlyBirthdaySkipsCancelled() {
        val f = feed(
            "UID:1\nDTSTART;VALUE=DATE:19900312\nRRULE:FREQ=YEARLY\nSUMMARY:Geburtstag Tom",
            "UID:2\nDTSTART;VALUE=DATE:20270312\nSTATUS:CANCELLED\nSUMMARY:Abgesagt",
        )
        assertEquals(listOf("2027-03-12T00:00|Geburtstag Tom"), f.on("2027-03-12"))
    }

    @Test fun webcalBecomesHttps() {
        assertEquals("https://p42-caldav.icloud.com/published/2/abc", Ics.httpUrl(" webcal://p42-caldav.icloud.com/published/2/abc "))
    }
}
