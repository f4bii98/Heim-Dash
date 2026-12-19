package de.heimdash.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FuelPricesTest {
    private fun price(id: String, state: String, station: String, brand: String, fuel: String, lat: Double, lon: Double) =
        JSONObject().put("entity_id", id).put("state", state).put(
            "attributes",
            JSONObject().put("station_name", station).put("brand", brand).put("fuel_type", fuel).put("street", "Hauptstr.").put("house_number", "1")
                .put("city", "Gmünd").put("latitude", lat).put("longitude", lon),
        )

    private val states = listOf(
        price("sensor.aral_e10", "1.729", "Aral Gmünd", "ARAL", "e10", 48.80, 9.80),
        price("sensor.aral_diesel", "1.659", "Aral Gmünd", "ARAL", "diesel", 48.80, 9.80),
        price("sensor.shell_e10", "1.689", "Shell Gmünd", "SHELL", "e10", 48.85, 9.85),
        price("sensor.jet_e10", "unavailable", "Jet Gmünd", "JET", "e10", 48.81, 9.81),
        JSONObject().put("entity_id", "sensor.other").put("state", "5").put("attributes", JSONObject()),
    )

    @Test fun groupsSensorsIntoStations() {
        val st = parseFuelStations(states)
        assertEquals(3, st.size)
        val aral = st.first { it.brand == "ARAL" }
        assertEquals(1.729, aral.prices[FuelType.E10]!!, 0.0001)
        assertEquals(1.659, aral.prices[FuelType.Diesel]!!, 0.0001)
        assertEquals("Hauptstr. 1, Gmünd", aral.address)
        assertTrue(st.first { it.brand == "JET" }.prices.isEmpty())
    }

    @Test fun cheapestOpenFirstAndDistance() {
        val offers = nearestOffers(parseFuelStations(states), FuelType.E10, 48.80 to 9.80, limit = 5)
        assertEquals(listOf("SHELL", "ARAL"), offers.map { it.station.brand })
        assertEquals(0.0, offers.last().distanceKm!!, 0.01)
        assertTrue(offers.first().distanceKm!! > 5.0)
    }

    @Test fun fuelDefaultsByEngine() {
        assertEquals(FuelType.E10, defaultFuel("B58D"))
        assertEquals(FuelType.Diesel, defaultFuel("B47D20"))
        assertEquals(FuelType.E10, defaultFuel(null))
    }

    @Test fun formatting() {
        assertEquals("1,729", fuelPrice(1.729))
        assertEquals("2,1 km", fuelDistance(2.14))
        assertEquals("650 m", fuelDistance(0.65))
        assertNull(fuelDistance(null))
        assertFalse(isFuelSensor(states.last()))
    }

    @Test fun lowTankRaisesRefuelActivityWithPrices() {
        val now = Instant.parse("2026-12-19T14:00:00Z")
        val car = CarSnapshot(vin = "X", name = "M240i xDrive", fuelPercent = 18, rangeKm = 85)
        val offers = nearestOffers(parseFuelStations(states), FuelType.E10, 48.80 to 9.80, 2)
        val a = carLiveActivity(car, offers, now)!!
        assertEquals("Bald tanken", a.title)
        assertEquals("M240i bei 18 % · 85 km Reichweite", a.subtitle)
        assertEquals(2, a.details.size)
        assertTrue(a.details.first().startsWith("Super E10 · 1,689 €"))
        assertNull(carLiveActivity(car.copy(fuelPercent = 60), offers, now))
        assertNotNull(carLiveActivity(car.copy(fuelPercent = null, chargePercent = 12), emptyList(), now))
        assertNull(carLiveActivity(car.copy(fuelPercent = null, chargePercent = 12, charging = true), emptyList(), now))
    }
}
