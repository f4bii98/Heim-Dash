package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientLightTest {
    @Test fun nightStaysAtTheMinimum() {
        assertEquals(0.03f, AmbientLight.luxLevel(0f), 0.001f)
        assertEquals(0.03f, AmbientLight.luxLevel(1f), 0.001f)
    }

    @Test fun ordinaryDaylightInTheRoomIsClearlyBright() {
        // So misst der Sensor des Tablets tagsüber im Wohnzimmer.
        assertTrue(AmbientLight.luxLevel(18f) > 0.5f)
    }

    @Test fun brightDaylightIsFull() {
        assertEquals(1f, AmbientLight.luxLevel(200f), 0.001f)
    }
}
