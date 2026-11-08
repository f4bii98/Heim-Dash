package de.heimdash.data

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class PickupReminderTest {
    private val waste = CalendarSource("Müll", Color.Gray, id = "ha:calendar.mull")
    private val monday = LocalDate.of(2026, 11, 16)
    private fun event(title: String, date: LocalDate) = CalEvent(title, date, waste)
    private val events = listOf(event("Restmüll", monday), event("Gelber Sack", monday), event("Papier", monday.plusDays(14)))

    @Test
    fun remindsOnTheDayBeforeFromTheChosenHour() {
        val rule = PickupRule(leadDays = 1, fromHour = 16)
        val early = pickupNotice(events, LocalDateTime.of(2026, 11, 15, 15, 59), rule)!!
        assertFalse(early.due)
        assertEquals("Morgen", early.dayLabel)
        assertEquals("Restmüll + Gelber Sack", early.title)
        assertTrue(pickupNotice(events, LocalDateTime.of(2026, 11, 15, 16, 0), rule)!!.due)
    }

    @Test
    fun staysOnPickupMorningThenMovesToNext() {
        val rule = PickupRule(leadDays = 1, fromHour = 16, untilHour = 10)
        val morning = pickupNotice(events, LocalDateTime.of(2026, 11, 16, 9, 30), rule)!!
        assertTrue(morning.due)
        assertEquals("Heute", morning.dayLabel)
        val later = pickupNotice(events, LocalDateTime.of(2026, 11, 16, 10, 0), rule)!!
        assertEquals(listOf("Papier"), later.titles)
        assertFalse(later.due)
        assertEquals("Mo., 30. Nov.", later.dayLabel)
    }

    @Test
    fun longerLeadAndNothingAhead() {
        val rule = PickupRule(leadDays = 2, fromHour = 8)
        assertTrue(pickupNotice(events, LocalDateTime.of(2026, 11, 14, 8, 0), rule)!!.due)
        assertFalse(pickupNotice(events, LocalDateTime.of(2026, 11, 14, 7, 59), rule)!!.due)
        assertNull(pickupNotice(emptyList(), LocalDateTime.of(2026, 11, 14, 8, 0), rule))
    }

    @Test
    fun dayLabels() {
        val today = LocalDate.of(2026, 11, 8)
        assertEquals("Heute", pickupDayLabel(today, today))
        assertEquals("Morgen", pickupDayLabel(today.plusDays(1), today))
        assertEquals("Übermorgen", pickupDayLabel(today.plusDays(2), today))
    }

    @Test
    fun picksWasteCalendarsByDefault() {
        val family = CalendarSource("Familie", Color.Green, id = "android:1")
        val all = listOf(family, waste, CalendarSource("Abfallkalender Musterstadt", Color.Gray, id = "ics:x"))
        assertEquals(listOf("ha:calendar.mull", "ics:x"), PickupReminders.sources(all, PickupRule()).map { it.id })
        assertEquals(listOf("android:1"), PickupReminders.sources(all, PickupRule(calendarIds = setOf("android:1"))).map { it.id })
        assertTrue(looksLikeWaste("Müllabfuhr"))
        assertFalse(looksLikeWaste("Arbeit"))
    }
}
