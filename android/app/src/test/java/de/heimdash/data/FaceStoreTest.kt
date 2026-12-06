package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceStoreTest {
    private fun ids(): () -> Long {
        var next = 1L
        return { next++ }
    }

    private val devices = listOf(
        Device("light.decke", "Deckenlicht", "living", DeviceKind.Light, isOn = true, favorite = true),
        Device("climate.wohnzimmer", "Heizung", "living", DeviceKind.Climate, isOn = true, favorite = true),
        Device("cover.rollladen", "Rollladen", "living", DeviceKind.Blinds, isOn = false),
        Device("climate.bad", "Bad", "bath", DeviceKind.Climate, isOn = false),
        Device("lock.haustuer", "Haustür", "hall", DeviceKind.Lock, isOn = true, favorite = true),
    )

    @Test fun roundTripKeepsDeviceSelectionAndOrder() {
        val faces = listOf(
            FaceConfig(1, FaceKind.Home, devices = listOf("lock.haustuer", "climate.bad", "light.decke")),
            FaceConfig(2, FaceKind.Analog, style = 2, color = 4),
            FaceConfig(3, FaceKind.Widgets, color = ColorAuto, widgets = listOf(WidgetKind.Clock, null, null, WidgetKind.Home, null, null)),
        )
        val decoded = decodeFaces(encodeFaces(faces), ids())!!
        assertEquals(faces, decoded)
    }

    @Test fun roundTripKeepsDevicesAndCamerasTogether() {
        val faces = listOf(
            FaceConfig(1, FaceKind.Home, devices = listOf("light.decke"), cameras = listOf("camera.garten")),
            FaceConfig(2, FaceKind.Home, cameras = emptyList()),
        )
        assertEquals(faces, decodeFaces(encodeFaces(faces), ids()))
    }

    @Test fun keepsCompactGrid() {
        val decoded = decodeFaces(encodeFaces(listOf(FaceConfig(1, FaceKind.Home, gridRows = 4), FaceConfig(2, FaceKind.Home))), ids())!!
        assertEquals(listOf(4, 3), decoded.map { it.gridRows })
        // Unbekannte Werte fallen auf drei Reihen zurück.
        assertEquals(3, decodeFaces("Home|0|-1|Standard|-,-,-,-,-,-|rows=9", ids())!!.single().gridRows)
    }

    @Test fun emptySelectionStaysAutomatic() {
        val decoded = decodeFaces(encodeFaces(listOf(FaceConfig(1, FaceKind.Home))), ids())!!
        assertEquals(emptyList<String>(), decoded.single().devices)
    }

    @Test fun readsEntriesFromBeforeDeviceSelection() {
        // Gespeichert vor der Geräteauswahl: fünf Felder, beim Widgets-Face noch vier Plätze.
        val decoded = decodeFaces("Home|0|-1|Standard|Date,-,Clock,Music,-,Weather;Widgets|0|3|Standard|Date,Clock,Music,Weather", ids())!!
        assertEquals(FaceKind.Home, decoded[0].kind)
        assertEquals(emptyList<String>(), decoded[0].devices)
        assertEquals(listOf(WidgetKind.Date, null, WidgetKind.Clock, WidgetKind.Music, null, WidgetKind.Weather), decoded[1].widgets)
        assertEquals(3, decoded[1].color)
    }

    @Test fun skipsUnknownFacesAndRejectsGarbage() {
        assertEquals(listOf(FaceKind.Music), decodeFaces("Gibtsnicht|0;Music|0|-1|Standard|-,-,-,-,-,-|", ids())!!.map { it.kind })
        assertNull(decodeFaces("", ids()))
    }

    @Test fun legacyDeviceListMeansCustom() {
        // Vor der Trennung von Modus und Liste: Geräte ohne Namen an sechster Stelle, Kameras benannt dahinter.
        val decoded = decodeFaces("Home|0|-1|Standard|Date,-,Clock,Music,-,Weather|light.decke,lock.haustuer|cameras=camera.garten", ids())!!.single()
        assertTrue(decoded.customDevices)
        assertEquals(listOf("light.decke", "lock.haustuer"), decoded.devices)
        assertEquals(listOf("camera.garten"), decoded.cameras)
    }

    @Test fun legacyEmptyListMeansAutomatic() {
        val decoded = decodeFaces("Home|0|-1|Standard|Date,-,Clock,Music,-,Weather||cameras=", ids())!!.single()
        assertFalse(decoded.customDevices)
        assertEquals(emptyList<String>(), decoded.devices)
        assertEquals(emptyList<String>(), decoded.cameras)
    }

    @Test fun emptyCustomSelectionStaysEmptyAndCustom() {
        val face = FaceConfig(1, FaceKind.Home, customDevices = true, devices = emptyList())
        val decoded = decodeFaces(encodeFaces(listOf(face)), ids())!!.single()
        assertEquals(face, decoded)
        val layout = faceLayout(devices, rooms, emptyList(), decoded.customDevices, decoded.devices, allowed = { true })
        assertNull(layout.thermostat)
        assertEquals(emptyList<FaceItem>(), layout.items)
    }

    @Test fun automaticModeKeepsTheCustomList() {
        val face = FaceConfig(1, FaceKind.Home, customDevices = false, devices = listOf("room:living", "light.decke"))
        assertEquals(face, decodeFaces(encodeFaces(listOf(face)), ids())!!.single())
    }

    @Test fun roundTripKeepsHiddenTiles() {
        val face = FaceConfig(1, FaceKind.Home, hiddenTiles = setOf(FaceTile.Weather, FaceTile.Clock), cameras = listOf("camera.a"))
        assertEquals(face, decodeFaces(encodeFaces(listOf(face)), ids())!!.single())
        assertEquals(emptySet<FaceTile>(), decodeFaces("Home|0|-1|Standard|-,-,-,-,-,-|hide=Gibtsnicht", ids())!!.single().hiddenTiles)
    }

    @Test fun roundTripKeepsCalendarTileAndPrivacy() {
        val face = FaceConfig(1, FaceKind.Home, shownTiles = setOf(FaceTile.Calendar), calendarPrivacy = CalendarPrivacy.Count)
        assertEquals(face, decodeFaces(encodeFaces(listOf(face)), ids())!!.single())
        // Standard bleibt ohne Zusatzfeld; nur Opt-in-Kacheln zählen als „gezeigt“.
        assertFalse("calpriv" in encodeFaces(listOf(FaceConfig(1, FaceKind.Home))))
        val decoded = decodeFaces("Home|0|-1|Standard|-,-,-,-,-,-|show=Weather,Calendar|calpriv=Kaputt", ids())!!.single()
        assertEquals(setOf(FaceTile.Calendar), decoded.shownTiles)
        assertEquals(CalendarPrivacy.Locked, decoded.calendarPrivacy)
    }

    private val rooms = listOf(Room("hall", "Flur"), Room("living", "Wohnzimmer"), Room("bath", "Bad"), Room(HomeAssistant.NO_ROOM, "Weitere Geräte"))

    @Test fun automaticShowsLightRoomsInHomeAssistantOrder() {
        val more = devices + listOf(
            Device("light.flur", "Flur", "hall", DeviceKind.Light, isOn = false),
            Device("light.lose", "Lose", HomeAssistant.NO_ROOM, DeviceKind.Light, isOn = true),
        )
        val result = faceLayout(more, rooms, emptyList(), custom = false, selection = emptyList(), allowed = { true })
        assertEquals("climate.wohnzimmer", result.thermostat)
        // Bad hat kein Licht, „Weitere Geräte“ ist kein Raum.
        assertEquals(listOf(FaceItem.RoomLights("hall"), FaceItem.RoomLights("living")), result.items)
    }

    @Test fun automaticSkipsRoomsWithoutAllowedLights() {
        val result = faceLayout(devices, rooms, emptyList(), custom = false, selection = emptyList(), allowed = { it != "light.decke" })
        assertEquals(emptyList<FaceItem>(), result.items)
    }

    @Test fun hiddenThermostatLeavesBigTileFree() {
        assertNull(faceLayout(devices, rooms, emptyList(), custom = false, selection = emptyList(), showThermostat = false, allowed = { true }).thermostat)
        val custom = faceLayout(devices, rooms, emptyList(), custom = true, selection = listOf("climate.bad"), showThermostat = false, allowed = { true })
        assertNull(custom.thermostat)
        assertEquals(listOf(FaceItem.Single("climate.bad")), custom.items)
    }

    @Test fun selectionDecidesOrderAndThermostat() {
        val scenes = listOf(Scene("scene.film", "Film", 0))
        val result = faceLayout(
            devices, rooms, scenes, custom = true,
            selection = listOf("cover.rollladen", "room:living", "climate.bad", "light.gone", "room:bath", "scene.film", "climate.wohnzimmer", "lock.haustuer"),
            allowed = { it != "lock.haustuer" },
        )
        assertEquals("climate.bad", result.thermostat)
        // Unbekannte und gesperrte Einträge und Räume ohne Licht fallen weg, ein zweites Thermostat wird eine normale Kachel.
        assertEquals(
            listOf(FaceItem.Single("cover.rollladen"), FaceItem.RoomLights("living"), FaceItem.SceneItem("scene.film"), FaceItem.Single("climate.wohnzimmer")),
            result.items,
        )
    }

    @Test fun roomSwitchTurnsOffWhenAnyLightIsOn() {
        val lights = listOf(
            Device("light.a", "A", "living", DeviceKind.Light, isOn = true),
            Device("light.b", "B", "living", DeviceKind.Light, isOn = false),
            Device("light.c", "C", "living", DeviceKind.Light, isOn = false),
            Device("light.gesperrt", "D", "living", DeviceKind.Light, isOn = true),
            Device("switch.x", "X", "living", DeviceKind.Plug, isOn = true),
            Device("light.k", "K", "kitchen", DeviceKind.Light, isOn = true),
        )
        val summary = roomLightSummary(lights, "living", allowed = { it != "light.gesperrt" })
        assertEquals(listOf("light.a", "light.b", "light.c"), summary.ids)
        assertEquals(1, summary.on)
        assertEquals("1 von 3 an", summary.label)
        assertEquals("1 an", summary.badge)
        assertFalse(summary.nextOn)

        val off = roomLightSummary(lights.map { it.copy(isOn = false) }, "living", allowed = { true })
        assertTrue(off.nextOn)
        assertEquals("Aus", off.label)
        assertEquals(null, off.badge)
        assertEquals("4 Lichter an", roomLightSummary(lights.map { it.copy(isOn = true) }, "living", allowed = { true }).label)
    }

    @Test fun automaticSelectionStartsCustomList() {
        assertEquals(listOf("climate.wohnzimmer", "room:living"), automaticSelection(devices, rooms, allowed = { true }))
    }

    @Test fun toggleAndMoveEntries() {
        assertEquals(emptyList<String>(), toggleEntry(listOf("light.decke"), "light.decke"))
        assertEquals(listOf("light.decke", "room:living"), toggleEntry(listOf("light.decke"), "room:living"))
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), moveEntry(list, "b", -1))
        assertEquals(listOf("a", "c", "b"), moveEntry(list, "b", 1))
        assertEquals(list, moveEntry(list, "a", -1))
        assertEquals(list, moveEntry(list, "c", 1))
        assertEquals(list, moveEntry(list, "x", 1))
    }
}
