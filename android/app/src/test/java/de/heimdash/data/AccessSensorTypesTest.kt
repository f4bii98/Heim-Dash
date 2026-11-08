package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Temperatursensoren und Bewegungsmelder (etwa von Hue) stehen ohne „Alle anzeigen“ in der Freigabe. */
class AccessSensorTypesTest {
    private val catalog = AccessCatalog(
        floors = emptyList(),
        areas = listOf(AccessArea("kueche", "Küche")),
        devices = listOf(AccessDevice("hue_k", "Küche Hue motion sensor", "kueche")),
        entities = listOf(
            AccessEntitySource("sensor.kuche_hue_motion_sensor_temperatur", "Küche Hue motion sensor Temperatur", deviceId = "hue_k", deviceClass = "temperature"),
            AccessEntitySource("binary_sensor.kuche_hue_motion_sensor_bewegung", "Küche Hue motion sensor Bewegung", deviceId = "hue_k", deviceClass = "motion"),
            AccessEntitySource("sensor.kuche_hue_motion_sensor_beleuchtungsstarke", "Beleuchtungsstärke", deviceId = "hue_k", deviceClass = "illuminance"),
            AccessEntitySource("sensor.kuche_hue_motion_sensor_batterie", "Batterie", deviceId = "hue_k", deviceClass = "battery", category = "diagnostic"),
        ),
    )

    private fun shown(query: String = "", types: Set<AccessType> = emptySet()) =
        catalog.filter(query, types, showAll = false).flatMap { it.entries }.map { it.id }

    @Test
    fun temperatureAndMotionAreListedByDefault() {
        assertEquals(AccessType.RoomClimate, AccessType.of("sensor", "temperature"))
        assertEquals(AccessType.Motion, AccessType.of("binary_sensor", "occupancy"))
        assertEquals(AccessType.Sensor, AccessType.of("binary_sensor", "door"))
        val ids = shown()
        assertTrue("sensor.kuche_hue_motion_sensor_temperatur" in ids)
        assertTrue("binary_sensor.kuche_hue_motion_sensor_bewegung" in ids)
        assertFalse("sensor.kuche_hue_motion_sensor_beleuchtungsstarke" in ids)
        assertFalse("sensor.kuche_hue_motion_sensor_batterie" in ids)
    }

    @Test
    fun searchFindsThemByTypeWords() {
        assertEquals(listOf("sensor.kuche_hue_motion_sensor_temperatur"), shown("klima"))
        assertEquals(listOf("binary_sensor.kuche_hue_motion_sensor_bewegung"), shown("bewegungsmelder"))
    }

    @Test
    fun recommendedIncludesRoomTemperature() {
        val rules = catalog.recommended()
        assertTrue("sensor.kuche_hue_motion_sensor_temperatur" in rules.entities)
        assertFalse("sensor.kuche_hue_motion_sensor_batterie" in rules.entities)
    }
}
