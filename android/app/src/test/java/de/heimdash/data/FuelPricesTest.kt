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
        assertEquals("Gmünd", aral.city)
        assertEquals("Hauptstr. 1", aral.street)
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
        assertTrue(a.details.first().contains("SHELL · Gmünd"))
        assertNull(carLiveActivity(car.copy(fuelPercent = 60), offers, now))
        assertNotNull(carLiveActivity(car.copy(fuelPercent = null, chargePercent = 12), emptyList(), now))
        assertNull(carLiveActivity(car.copy(fuelPercent = null, chargePercent = 12, charging = true), emptyList(), now))
    }

    @Test fun priceDistanceRadiusAndFavoritesAreIndependent() {
        val stations = parseFuelStations(states)
        fun results(near: Boolean = false, radius: Int? = null, favorites: Set<String>? = null) =
            findStations(stations, FuelType.E10, 48.80 to 9.80, near, radius, favorites)
        val aral = stations.first()
        assertEquals("sensor.aral_e10", aral.sensors[FuelType.E10])
        assertEquals("SHELL", results().first().station.brand)
        assertEquals("ARAL", results(true).first().station.brand)
        assertEquals("ARAL", results(radius = 1).single().station.brand)
        assertEquals(aral, results(favorites = setOf(aral.key)).single().station)
        assertTrue(results(favorites = emptySet()).isEmpty())
        assertNull(results().last().price)
        assertTrue(results(radius = 1, favorites = setOf(stations[1].key)).isEmpty())
    }

    @Test fun historyKeepsGapsAndClampsStart() {
        val rows = org.json.JSONArray("""[{"lc":4,"s":"1.789"},{"lu":12,"s":"1.789"},
            {"lc":15,"s":"unavailable"},{"lc":18,"s":"1.699"},{"lc":32,"s":"1.599"}]""")
        assertEquals(listOf(FuelSample(10, 1.789), FuelSample(15, null), FuelSample(18, 1.699)),
            fuelSamples(rows, 10, 30))
    }

    @Test fun mapFitsStationsAndKeepsZoomFocus() {
        val points = listOf(project(48.84, 9.70), project(48.80, 9.78))
        val view = fitStations(points, 520.0, 330.0)
        points.forEach {
            assertTrue(kotlin.math.abs(it.x - view.center.x) * view.scale <= 200)
            assertTrue(kotlin.math.abs(it.y - view.center.y) * view.scale <= 105)
        }
        val zoom = view.move(0.0, 0.0, 2.0, 70.0, 40.0)
        assertEquals(view.center.x + 70 / view.scale, zoom.center.x + 70 / zoom.scale, 1e-10)
        assertEquals(15.0, fitStations(points.take(1), 200.0, 120.0).zoom, 0.001)
    }

    @Test fun nearbyPricesHaveSeparateLabelsOnTheTile() {
        val first = placePriceLabel(100.0, 60.0, 90, 280.0, 140.0, emptyList())
        val second = placePriceLabel(110.0, 62.0, 90, 280.0, 140.0, listOf(first))
        assertTrue(second.y - first.y >= 45)
        assertTrue(second.y + 43 < 140 - 14)
    }
}
