package de.heimdash.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupOrderTest {
    private val order = SetupPage.order

    @Test fun startsWithWelcomeAndEndsWithFinish() {
        assertEquals(SetupPage.Welcome, order.first())
        assertEquals(SetupPage.Finish, order.last())
    }

    @Test fun generalStepsComeBeforePeople() {
        val people = order.indexOf(SetupPage.People)
        assertEquals(order.lastIndex - 1, people)
        listOf(SetupPage.Language, SetupPage.HomeAssistant).forEach { assertTrue(order.indexOf(it) in 0 until people) }
        (0..3).forEach { assertTrue(order.indexOf(SetupPage.Permission(it)) in 0 until people) }
    }

    @Test fun homeAssistantBeforePermissions() {
        assertTrue(order.indexOf(SetupPage.HomeAssistant) < order.indexOf(SetupPage.Permission(0)))
    }

    @Test fun everyPageOnce() {
        assertEquals(order.size, order.toSet().size)
    }
}
