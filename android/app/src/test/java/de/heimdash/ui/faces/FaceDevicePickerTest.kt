package de.heimdash.ui.faces

import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import org.junit.Assert.assertEquals
import org.junit.Test

class FaceDevicePickerTest {
    private val devices = listOf(
        Device("light.decke", "Deckenlicht", "living", DeviceKind.Light, isOn = true, favorite = true),
        Device("climate.wohnzimmer", "Heizung", "living", DeviceKind.Climate, isOn = true, favorite = true),
        Device("cover.rollladen", "Rollladen", "living", DeviceKind.Blinds, isOn = false),
    )

    @Test fun firstToggleStartsFromAutomaticSelection() {
        assertEquals(listOf("climate.wohnzimmer", "light.decke"), automaticSelection(devices))
        assertEquals(listOf("climate.wohnzimmer", "light.decke", "cover.rollladen"), toggleDevice(emptyList(), "cover.rollladen", devices))
        assertEquals(listOf("climate.wohnzimmer"), toggleDevice(emptyList(), "light.decke", devices))
    }

    @Test fun togglingTheLastDeviceOffMeansAutomatic() {
        assertEquals(emptyList<String>(), toggleDevice(listOf("light.decke"), "light.decke", devices))
    }

    @Test fun moveStaysInBounds() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), moveDevice(list, "b", -1))
        assertEquals(listOf("a", "c", "b"), moveDevice(list, "b", 1))
        assertEquals(list, moveDevice(list, "a", -1))
        assertEquals(list, moveDevice(list, "c", 1))
        assertEquals(list, moveDevice(list, "x", 1))
    }
}
