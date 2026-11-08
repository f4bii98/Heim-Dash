package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClimateSensorsTest {
    private val readings = listOf(
        SensorReading("sensor.wz_temp", "Aqara Temperatur", "temperature", 24.7f, "aqara_wz", "wohnzimmer"),
        SensorReading("sensor.wz_hum", "Aqara Luftfeuchtigkeit", "humidity", 49.8f, "aqara_wz", "wohnzimmer"),
        SensorReading("sensor.duese", "Drucker Düse", "temperature", null, "drucker", "wohnzimmer"),
        SensorReading("sensor.sz_temp", "Schlafzimmer Temperatur", "temperature", 22.9f, "aqara_sz", "schlafzimmer"),
        SensorReading("sensor.sz_hum", "Schlafzimmer Feuchte", "humidity", 52.5f, "andere", "schlafzimmer"),
        SensorReading("sensor.ams", "AMS Temperatur", "temperature", 30f, "ams", null),
    )

    @Test
    fun pairsHumidityFromSameDeviceThenSingleInRoom() {
        val sensors = climateSensors(readings, listOf("schlafzimmer", "wohnzimmer"))
        assertEquals(listOf("sensor.sz_temp", "sensor.wz_temp", "sensor.duese"), sensors.map { it.id })
        val wz = sensors.first { it.id == "sensor.wz_temp" }
        assertEquals(49.8f, wz.humidity)
        assertTrue(wz.paired)
        // Anderes Gerät, aber einziger Feuchtigkeitssensor im Raum: wird angezeigt, zählt aber nicht als Raumklimasensor.
        val sz = sensors.first { it.id == "sensor.sz_temp" }
        assertEquals(52.5f, sz.humidity)
        assertFalse(sz.paired)
    }

    @Test
    fun automaticTakesPairedSensorsOnly() {
        val sensors = climateSensors(readings, listOf("schlafzimmer", "wohnzimmer"))
        assertEquals(listOf("sensor.wz_temp"), automaticClimate(sensors) { true })
        assertEquals(emptyList<String>(), automaticClimate(sensors) { it != "sensor.wz_temp" })
    }

    @Test
    fun faceLayoutPutsClimateFirstInAutomaticAndKeepsCustomOrder() {
        val climate = listOf(ClimateSensor("sensor.wz_temp", "Temp", "wohnzimmer", 21f, 50f))
        val auto = faceLayout(emptyList(), emptyList(), emptyList(), custom = false, selection = emptyList(), allowed = { true }, climate = climate)
        assertEquals(listOf<FaceItem>(FaceItem.Climate("sensor.wz_temp")), auto.items)
        val custom = faceLayout(emptyList(), emptyList(), emptyList(), custom = true, selection = listOf("sensor.wz_temp", "sensor.weg"), allowed = { true }, climate = climate)
        assertEquals(listOf<FaceItem>(FaceItem.Climate("sensor.wz_temp")), custom.items)
    }

    @Test
    fun formatsLikeApple() {
        assertEquals("22,9°", formatRoomTemp(22.89f))
        assertEquals("21,0°", formatRoomTemp(21f))
        assertEquals("–", formatRoomTemp(null))
        assertEquals("53 %", formatHumidity(52.54f))
        assertNull(climateSensors(emptyList(), emptyList()).firstOrNull())
    }
}
