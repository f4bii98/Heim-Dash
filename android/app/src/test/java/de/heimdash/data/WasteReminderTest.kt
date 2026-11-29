package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WasteReminderTest {
    private val pickup = LocalDate.of(2026, 12, 3)
    private val pickups = listOf(WastePickup("Gelber Sack", pickup), WastePickup("Papier", pickup), WastePickup("Bio", pickup.plusDays(7)))
    private val eve = WasteReminderSettings()

    @Test
    fun eveRemindsTheDayBefore() {
        val due = wasteDue(pickups, LocalDateTime.of(2026, 12, 2, 15, 0), eve)!!
        assertEquals(listOf("Gelber Sack", "Papier"), due.kinds)
        assertEquals("Gelber Sack und Papier", due.title)
        assertNull(wasteDue(pickups, LocalDateTime.of(2026, 12, 3, 15, 0), eve))
    }

    @Test
    fun pickupDayRemindsOnTheDay() {
        val settings = eve.copy(day = WasteReminderDay.PickupDay)
        assertEquals(pickup, wasteDue(pickups, LocalDateTime.of(2026, 12, 3, 8, 0), settings)!!.pickupDate)
        assertNull(wasteDue(pickups, LocalDateTime.of(2026, 12, 2, 18, 0), settings))
    }

    @Test
    fun onlyInsideTheWindow() {
        val due = WasteDue(listOf("Papier"), pickup)
        assertFalse(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 14, 59), eve, null, null))
        assertTrue(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 15, 0), eve, null, null))
        assertFalse(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 22, 0), eve, null, null))
    }

    @Test
    fun atMostOncePerInterval() {
        val due = WasteDue(listOf("Papier"), pickup)
        val last = LocalDateTime.of(2026, 12, 2, 15, 10)
        assertFalse(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 16, 9), eve, last, null))
        assertTrue(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 16, 10), eve, last, null))
    }

    @Test
    fun doneStopsItForThatPickup() {
        val due = WasteDue(listOf("Papier"), pickup)
        assertFalse(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 18, 0), eve, null, pickup))
        assertTrue(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 18, 0), eve, null, pickup.minusDays(7)))
        assertFalse(wasteReminderDue(due, LocalDateTime.of(2026, 12, 2, 18, 0), eve.copy(enabled = false), null, null))
    }

    @Test
    fun speechNamesWhatGoesOut() {
        val due = WasteDue(listOf("Restmüll"), pickup)
        for (v in 0 until 6) assertTrue(wasteReminderSpeech(due, eve = true, variant = v).contains("Restmüll"))
    }
}
