package de.heimdash.data

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileAccountsTest {
    private class MemorySlots : AccountSlots {
        val values = mutableMapOf<String, String>()
        override fun load(entry: String) = values[entry]
        override fun save(entry: String, value: String) { values[entry] = value }
        override fun remove(entry: String) { values.remove(entry) }
    }

    private val anna = Profile("anna", "Anna", Color.Red, admin = true)
    private val ben = Profile("ben", "Ben", Color.Blue)

    @Test fun activePersonOwnsTheAccount() {
        assertEquals("ben", ProfileAccounts.ownerFor(ben, listOf(anna, ben), current = "anna"))
    }

    @Test fun householdKeepsTheCurrentAccount() {
        assertEquals("ben", ProfileAccounts.ownerFor(HouseholdProfile, listOf(anna, ben), current = "ben"))
    }

    @Test fun householdFallsBackToTheAdmin() {
        assertEquals("anna", ProfileAccounts.ownerFor(HouseholdProfile, listOf(ben, anna), current = null))
        // Eine gelöschte Person gilt nicht mehr.
        assertEquals("anna", ProfileAccounts.ownerFor(HouseholdProfile, listOf(ben, anna), current = "weg"))
    }

    @Test fun nobodyMeansNoOwner() {
        assertNull(ProfileAccounts.ownerFor(HouseholdProfile, emptyList(), current = null))
    }

    @Test fun legacyAccountMovesToTheOwner() {
        val slots = MemorySlots().apply { values[ProfileAccounts.Legacy] = "alt" }
        ProfileAccounts.migrate(slots, "anna")
        assertEquals("alt", slots.load(ProfileAccounts.entry("anna")))
        assertNull(slots.load(ProfileAccounts.Legacy))
    }

    @Test fun migrationKeepsAnExistingPersonalAccount() {
        val slots = MemorySlots().apply {
            values[ProfileAccounts.Legacy] = "alt"
            values[ProfileAccounts.entry("anna")] = "eigenes"
        }
        ProfileAccounts.migrate(slots, "anna")
        assertEquals("eigenes", slots.load(ProfileAccounts.entry("anna")))
        assertNull(slots.load(ProfileAccounts.Legacy))
    }

    @Test fun withoutPersonTheLegacyAccountStays() {
        val slots = MemorySlots().apply { values[ProfileAccounts.Legacy] = "alt" }
        ProfileAccounts.migrate(slots, null)
        assertEquals("alt", slots.load(ProfileAccounts.Legacy))
    }

    @Test fun accountsAreSeparatePerPerson() {
        val slots = MemorySlots()
        slots.save(ProfileAccounts.entry("anna"), "a")
        slots.save(ProfileAccounts.entry("ben"), "b")
        ProfileAccounts.migrate(slots, "ben")
        assertEquals("a", slots.load(ProfileAccounts.entry("anna")))
        assertEquals("b", slots.load(ProfileAccounts.entry("ben")))
    }
}
