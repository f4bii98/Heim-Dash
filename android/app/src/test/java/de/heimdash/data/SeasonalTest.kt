package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SeasonalTest {
    @Test
    fun firstAdventIsFourSundaysBeforeChristmas() {
        assertEquals(LocalDate.of(2026, 11, 29), firstAdvent(2026))
        assertEquals(LocalDate.of(2025, 11, 30), firstAdvent(2025))
        assertEquals(LocalDate.of(2024, 12, 1), firstAdvent(2024))
        // Heiligabend auf einem Sonntag ist selbst der vierte Advent.
        assertEquals(LocalDate.of(2023, 12, 3), firstAdvent(2023))
    }

    @Test
    fun seasonRunsFromFirstAdventToEpiphany() {
        assertFalse(isChristmasSeason(LocalDate.of(2026, 11, 28)))
        assertTrue(isChristmasSeason(LocalDate.of(2026, 11, 29)))
        assertTrue(isChristmasSeason(LocalDate.of(2026, 12, 31)))
        assertTrue(isChristmasSeason(LocalDate.of(2027, 1, 6)))
        assertFalse(isChristmasSeason(LocalDate.of(2027, 1, 7)))
        assertFalse(isChristmasSeason(LocalDate.of(2027, 7, 1)))
    }

    @Test
    fun modeOverridesTheSeason() {
        val summer = LocalDate.of(2027, 7, 1)
        assertTrue(SeasonalSettings(christmas = ChristmasMode.Always).christmasActive(summer))
        assertFalse(SeasonalSettings(christmas = ChristmasMode.Off).christmasActive(LocalDate.of(2026, 12, 24)))
    }
}
