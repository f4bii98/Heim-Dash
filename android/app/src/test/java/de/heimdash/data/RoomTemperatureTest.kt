package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoomTemperatureTest {
    private val thermostat = Device("climate.wz", "Heizung", "wohnzimmer", DeviceKind.Climate, isOn = true, current = 20.5f)

    @Test
    fun prefersPairedSensorThenThermostatThenOtherSensor() {
        val paired = ClimateSensor("sensor.wz_aqara", "Aqara", "wohnzimmer", 21.4f, 48f)
        val loose = ClimateSensor("sensor.wz_tv", "TV", "wohnzimmer", 23f, null)
        assertEquals(21.4f, roomTemperature("wohnzimmer", listOf(loose, paired), listOf(thermostat)) { true })
        assertEquals(20.5f, roomTemperature("wohnzimmer", listOf(loose), listOf(thermostat)) { true })
        assertEquals(23f, roomTemperature("wohnzimmer", listOf(loose), emptyList()) { true })
    }

    @Test
    fun skipsImplausibleValuesForeignRoomsAndBlockedEntities() {
        val fridge = ClimateSensor("sensor.kuehlschrank", "Kühlschrank", "kueche", 4f, null)
        val nozzle = ClimateSensor("sensor.druckerduese", "Düse", "kueche", 210f, null)
        assertNull(roomTemperature("kueche", listOf(fridge, nozzle), emptyList()) { true })
        val bedroom = ClimateSensor("sensor.sz", "Schlafzimmer", "schlafzimmer", 19f, 55f)
        assertNull(roomTemperature("kueche", listOf(bedroom), emptyList()) { true })
        assertNull(roomTemperature("wohnzimmer", emptyList(), listOf(thermostat)) { it != "climate.wz" })
        assertNull(roomTemperature(HomeAssistant.NO_ROOM, listOf(bedroom.copy(roomId = HomeAssistant.NO_ROOM)), emptyList()) { true })
    }
}
