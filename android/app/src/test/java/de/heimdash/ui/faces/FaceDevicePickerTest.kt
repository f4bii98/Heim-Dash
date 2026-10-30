package de.heimdash.ui.faces

import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.Room
import de.heimdash.data.Scene
import org.junit.Assert.assertEquals
import org.junit.Test

class FaceDevicePickerTest {
    private val rooms = listOf(Room("living", "Wohnzimmer"), Room("kitchen", "Küche"))
    private val devices = listOf(
        Device("light.decke", "Deckenlicht", "living", DeviceKind.Light, isOn = true),
        Device("climate.wohnzimmer", "Heizung", "living", DeviceKind.Climate, isOn = true),
        Device("cover.rollladen", "Rollladen", "living", DeviceKind.Blinds, isOn = false),
        Device("switch.kaffee", "Kaffeemaschine", "kitchen", DeviceKind.Plug, isOn = false),
        Device("light.geheim", "Geheim", "kitchen", DeviceKind.Light, isOn = false),
        Device("fan.irgendwo", "Lüfter", "anderswo", DeviceKind.Fan, isOn = false),
    )
    private val scenes = listOf(Scene("scene.film", "Film", 0))
    private val allowed = { id: String -> id != "light.geheim" }

    private fun entries(filter: PickFilter, query: String = "") =
        pickerGroups(devices, rooms, scenes, filter, query, allowed).map { g -> g.title to g.entries.map { it.entry } }

    @Test fun allGroupsByRoomWithRoomSwitchFirst() {
        assertEquals(
            listOf(
                "Wohnzimmer" to listOf("room:living", "light.decke", "climate.wohnzimmer", "cover.rollladen"),
                // Küche: das einzige Licht ist nicht freigegeben, also kein Hauptschalter.
                "Küche" to listOf("switch.kaffee"),
                "Ohne Raum" to listOf("fan.irgendwo"),
                "Szenen" to listOf("scene.film"),
            ),
            entries(PickFilter.All),
        )
    }

    @Test fun chipsFilterByType() {
        assertEquals(listOf("Wohnzimmer" to listOf("room:living")), entries(PickFilter.Rooms))
        assertEquals(listOf("Wohnzimmer" to listOf("room:living", "light.decke")), entries(PickFilter.Lights))
        assertEquals(listOf("Küche" to listOf("switch.kaffee")), entries(PickFilter.Switches))
        assertEquals(listOf("Szenen" to listOf("scene.film")), entries(PickFilter.Scenes))
        assertEquals(emptyList<Pair<String, List<String>>>(), entries(PickFilter.Media))
    }

    @Test fun searchMatchesDeviceAndRoomNames() {
        assertEquals(listOf("Küche" to listOf("switch.kaffee")), entries(PickFilter.All, "kaffee"))
        assertEquals(listOf("Wohnzimmer" to listOf("room:living", "light.decke", "climate.wohnzimmer", "cover.rollladen")), entries(PickFilter.All, "wohn"))
    }

    @Test fun roomEntryNamesTheRoomAndItsLights() {
        val room = pickerGroups(devices, rooms, scenes, PickFilter.Rooms, "", allowed).single().entries.single()
        assertEquals("Raum: Wohnzimmer", room.title)
        assertEquals("1 Licht", room.subtitle)
        assertEquals("Alle 5 Lichter", roomPick("kitchen", "Küche", 5).subtitle)
    }

    @Test fun selectAllFollowsFilterAndSearch() {
        val lights = visibleEntries(pickerGroups(devices, rooms, scenes, PickFilter.Lights, "", allowed))
        assertEquals(listOf("room:living", "light.decke"), lights)
        // Bestehende Auswahl und Reihenfolge bleiben, Neues kommt in Listenreihenfolge ans Ende.
        assertEquals(listOf("switch.kaffee", "light.decke", "room:living"), toggleAllVisible(listOf("switch.kaffee", "light.decke"), lights))
        val rooms = visibleEntries(pickerGroups(devices, this.rooms, scenes, PickFilter.Rooms, "", allowed))
        assertEquals(listOf("cover.rollladen", "room:living"), toggleAllVisible(listOf("cover.rollladen"), rooms))
        val hits = visibleEntries(pickerGroups(devices, this.rooms, scenes, PickFilter.All, "kaffee", allowed))
        assertEquals(listOf("switch.kaffee"), toggleAllVisible(emptyList(), hits))
    }

    @Test fun selectAllTurnsIntoDeselectAll() {
        val lights = listOf("room:living", "light.decke")
        assertEquals(listOf("switch.kaffee"), toggleAllVisible(listOf("light.decke", "switch.kaffee", "room:living"), lights))
        assertEquals(listOf("a"), toggleAllVisible(listOf("a"), emptyList()))
    }
}
