package de.heimdash.ui.panels

import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.Room
import de.heimdash.data.Scene
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlCenterDevicesTest {
    private val lamp = Device("l1", "Deckenlicht", "living", DeviceKind.Light, isOn = true, favorite = true)
    private val door = Device("k1", "Haustür", "hall", DeviceKind.Lock, isOn = true)
    private val loose = Device("p1", "Steckdose", "nirgends", DeviceKind.Plug, isOn = false)
    private val rooms = listOf(Room("living", "Wohnzimmer"), Room("hall", "Flur"), Room("empty", "Leer"))
    private val scene = Scene("night", "Gute Nacht", R.drawable.ic_bedtime)

    @Test
    fun `zeigt nur Lieblingsgeräte, wenn es welche gibt`() {
        assertEquals(listOf(lamp), favoriteDevices(listOf(lamp, door)))
    }

    @Test
    fun `ohne Favoriten erscheinen alle Geräte`() {
        val plain = listOf(lamp.copy(favorite = false), door)
        assertEquals(plain, favoriteDevices(plain))
    }

    @Test
    fun `alle zeigt erst Szenen, dann Räume mit Geräten, dann Geräte ohne Raum`() {
        val sections = allSections(listOf(lamp, door, loose), rooms, listOf(scene))
        assertEquals(listOf("Szenen", "Wohnzimmer", "Flur", "Weitere"), sections.map { it.title })
        assertEquals(listOf(PillItem.Action(scene)), sections[0].items)
        assertEquals(listOf(PillItem.Thing(door)), sections[2].items)
    }

    @Test
    fun `ohne Szenen fehlt deren Abschnitt`() {
        assertEquals(listOf("Wohnzimmer"), allSections(listOf(lamp), rooms, emptyList()).map { it.title })
    }
}
