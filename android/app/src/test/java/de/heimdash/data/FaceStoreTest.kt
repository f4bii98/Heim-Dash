package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun automaticUsesFavorites() {
        val result = faceDevices(devices, emptyList())
        assertEquals("climate.wohnzimmer", result.thermostat?.id)
        assertEquals(listOf("light.decke", "lock.haustuer"), result.tiles.map { it.id })
    }

    @Test fun selectionDecidesOrderAndThermostat() {
        val result = faceDevices(devices, listOf("cover.rollladen", "climate.bad", "light.gone", "climate.wohnzimmer", "light.decke"))
        assertEquals("climate.bad", result.thermostat?.id)
        // Unbekannte Geräte fallen weg, ein zweites Thermostat wird eine normale Kachel.
        assertEquals(listOf("cover.rollladen", "climate.wohnzimmer", "light.decke"), result.tiles.map { it.id })
    }

    @Test fun selectionWithoutThermostatLeavesBigTileFree() {
        val result = faceDevices(devices, listOf("light.decke"))
        assertNull(result.thermostat)
        assertEquals(listOf("light.decke"), result.tiles.map { it.id })
    }
}
