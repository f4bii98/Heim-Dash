package de.heimdash.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CarTest {
    private val vin = "wba00000000000000"
    private val now = Instant.parse("2026-12-19T14:00:00Z")

    private fun s(id: String, state: String, name: String, attrs: JSONObject.() -> Unit = {}) =
        JSONObject().put("entity_id", id).put("state", state).put("attributes", JSONObject().put("friendly_name", "M240i xDrive $name").apply(attrs))

    private fun base(extra: List<JSONObject> = emptyList()) = listOf(
        JSONObject().put("entity_id", "device_tracker.$vin").put("state", "home").put("attributes", JSONObject().put("friendly_name", "M240i xDrive")),
        s("sensor.${vin}_tankfullstand_in", "93", "Tankfüllstand in %") { put("descriptor", "vehicle.drivetrain.fuelSystem.level"); put("timestamp", "2026-12-19T12:56:57.000Z") },
        s("sensor.${vin}_zuletzt_gesendete_restreichweite", "427", "Restreichweite") { put("descriptor", "vehicle.drivetrain.lastRemainingRange") },
        s("sensor.${vin}_kilometerstand", "18046", "Kilometerstand"),
        s("sensor.${vin}_status_der_turen", "secured", "Status der Türen"),
        s("sensor.${vin}_check_control_meldungen", "0", "Check Control Meldungen") { put("items", org.json.JSONArray()) },
        s("binary_sensor.${vin}_status_der_tur_fahrerseite_vorn", "off", "Status der Tür Fahrerseite vorn"),
        s("sensor.${vin}_status_des_fensters_fahrerseite_vorn", "closed", "Status des Fensters Fahrerseite vorn"),
        s("sensor.${vin}_gemessener_reifendruck_vorne_links", "280", "Gemessener Reifendruck vorne links"),
        s("sensor.${vin}_reifensolldruck_vorne_links", "260", "Reifensolldruck vorne links"),
    ) + extra

    @Test fun readsTheHealthyCar() {
        val car = parseCar(base(), now)!!
        assertEquals(93, car.fuelPercent)
        assertEquals(427, car.rangeKm)
        assertEquals(18046, car.odometerKm)
        assertEquals(true, car.locked)
        assertTrue(car.atHome)
        assertTrue(car.allClear)
        assertEquals("Verriegelt · Zuhause", car.statusLine)
        assertEquals(1, car.tyres.size)
        assertFalse(car.electric)
    }

    @Test fun noTrackerNoCar() {
        assertNull(parseCar(base().drop(1), now))
    }

    @Test fun reportsWhatIsWrong() {
        val states = base(
            listOf(
                s("binary_sensor.${vin}_status_der_motorhaube", "on", "Status der Motorhaube"),
                s("sensor.${vin}_gemessener_reifendruck_hinten_rechts", "190", "Gemessener Reifendruck hinten rechts"),
                s("sensor.${vin}_reifensolldruck_hinten_rechts", "260", "Reifensolldruck hinten rechts"),
            ),
        ).map { if (it.getString("entity_id").endsWith("_tankfullstand_in")) it.put("state", "8") else it }
        val car = parseCar(states, now)!!
        val titles = car.warnings.map { it.title }
        assertTrue("Motorhaube offen" in titles)
        assertTrue("Reifendruck hinten rechts niedrig" in titles)
        assertTrue("Tank fast leer" in titles)
        assertEquals(listOf("Motorhaube"), car.open)
    }

    @Test fun checkControlItemsAndOverdueService() {
        val cc = s("sensor.${vin}_check_control_meldungen", "1", "Check Control Meldungen") {
            put("items", org.json.JSONArray().put(JSONObject().put("title", "Kühlmittelstand niedrig").put("text", "Nachfüllen")))
        }
        val cbs = s("sensor.${vin}_condition_based_service", "2", "Condition Based Service") {
            put(
                "items",
                org.json.JSONArray()
                    .put(JSONObject().put("title", "Engine oil").put("status", "OVERDUE").put("date", "2026-11").put("unitOfLengthRemaining", "-"))
                    .put(JSONObject().put("title", "Brake fluid").put("status", "OK").put("date", "2027-11")),
            )
        }
        val car = parseCar(base(listOf(cc, cbs)).filterNot { it.getString("entity_id").endsWith("_check_control_meldungen") && it.getString("state") == "0" }, now)!!
        assertEquals("Kühlmittelstand niedrig", car.warnings.first().title)
        assertTrue(car.warnings.any { it.title == "Service fällig: Motoröl" && it.detail == "bis 11/2026" })
        assertEquals("Motoröl", car.services.first().title)
        assertEquals("11/2026", car.services.first().due)
    }

    @Test fun ageText() {
        assertEquals("vor 5 Min", carAge(now.minusSeconds(300), now))
        assertEquals("vor 3 Std", carAge(now.minusSeconds(3 * 3600 + 5), now))
        assertNotNull(carAge(now, now))
    }
}
