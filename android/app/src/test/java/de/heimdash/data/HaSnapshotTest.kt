package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class HaSnapshotTest {
    private fun state(id: String, value: String = "on", deviceClass: String? = null) = JSONObject()
        .put("entity_id", id).put("state", value)
        .put("attributes", JSONObject().put("friendly_name", id).apply { if (deviceClass != null) put("device_class", deviceClass) })

    private fun entity(id: String, device: String?) = JSONObject()
        .put("entity_id", id).put("device_id", device ?: JSONObject.NULL).put("platform", "demo")
        .put("disabled_by", JSONObject.NULL).put("hidden_by", JSONObject.NULL).put("entity_category", JSONObject.NULL)
        .put("unique_id", "viel-text").put("options", JSONObject().put("x", 1))

    private val registry = HaRegistryData(
        floors = JSONArray(),
        areas = JSONArray().put(JSONObject().put("area_id", "wz").put("name", "Wohnzimmer").put("picture", "gross")),
        devices = JSONArray()
            .put(JSONObject().put("id", "d_sauger").put("area_id", "wz").put("name", "Sauger").put("connections", JSONArray()))
            .put(JSONObject().put("id", "d_router").put("name", "Router")),
        entities = JSONArray()
            .put(entity("light.decke", null))
            .put(entity("vacuum.sauger", "d_sauger"))
            .put(entity("camera.sauger_map", "d_sauger"))
            .put(entity("sensor.router_traffic", "d_router"))
            .put(entity("light.geheim", null)),
        labels = JSONArray(),
        details = JSONObject().put("light.decke", JSONObject().put("aliases", JSONArray().put("Deckenlampe")).put("options", JSONObject())),
    )

    private val states = listOf(
        state("light.decke"),
        state("vacuum.sauger", "docked"),
        state("camera.sauger_map", "idle"),
        state("sensor.router_traffic", "12"),
        state("sensor.wz_temperatur", "21.5", "temperature"),
        state("light.geheim"),
    )

    @Test
    fun `nur freigegebene und anzeigerelevante Zustände`() {
        val snap = HaSnapshot.compact(registry, states, { it != "light.geheim" }, 42)
        val ids = snap.states.map { it.getString("entity_id") }.toSet()
        assertEquals(setOf("light.decke", "vacuum.sauger", "sensor.wz_temperatur"), ids)
    }

    @Test
    fun `Geschwister am Gerät behalten ihren Registereintrag, Fremdes fällt weg`() {
        val snap = HaSnapshot.compact(registry, states, { it != "light.geheim" }, 42)
        val entityIds = List(snap.registry.entities.length()) { snap.registry.entities.getJSONObject(it).getString("entity_id") }.toSet()
        assertEquals(setOf("light.decke", "vacuum.sauger", "camera.sauger_map"), entityIds)
        assertEquals(1, snap.registry.devices.length())
        assertEquals("d_sauger", snap.registry.devices.getJSONObject(0).getString("id"))
        // Unnötige Felder werden weggelassen, wichtige bleiben (auch als null).
        val e = snap.registry.entities.getJSONObject(0)
        assertFalse(e.has("unique_id"))
        assertFalse(e.has("options"))
        assertTrue(e.has("hidden_by") && e.isNull("hidden_by"))
        assertFalse(snap.registry.devices.getJSONObject(0).has("connections"))
        assertFalse(snap.registry.areas.getJSONObject(0).has("picture"))
        assertEquals("Deckenlampe", snap.registry.details.getJSONObject("light.decke").getJSONArray("aliases").getString(0))
    }

    @Test
    fun `hin und zurück über JSON`() {
        val snap = HaSnapshot.compact(registry, states, { true }, 1234)
        val back = HaSnapshot.parse(snap.toJson())
        assertNotNull(back)
        assertEquals(1234L, back!!.savedAtMs)
        assertEquals(snap.states.size, back.states.size)
        assertEquals(snap.registry.entities.length(), back.registry.entities.length())
    }

    @Test
    fun `kaputte oder fremde Datei ergibt null`() {
        assertNull(HaSnapshot.parse("kein json"))
        assertNull(HaSnapshot.parse(JSONObject().put("version", 99).toString()))
    }

    @Test
    fun `relevante Entitäten`() {
        assertTrue(snapshotRelevant(state("cover.rollo")))
        assertTrue(snapshotRelevant(state("scene.abend")))
        assertTrue(snapshotRelevant(state("sensor.akku", "50", "battery")))
        assertTrue(snapshotRelevant(state("select.sauger_cleaning_mode")))
        assertFalse(snapshotRelevant(state("sensor.strom", "5", "power")))
        assertFalse(snapshotRelevant(state("update.firmware")))
    }

    @Test
    fun `Datei schreiben, lesen und löschen`() {
        val dir = Files.createTempDirectory("snap").toFile()
        val store = HaSnapshotStore(dir)
        assertNull(store.read())
        store.write(HaSnapshot.compact(registry, states, { true }, 7))
        assertEquals(7L, store.read()?.savedAtMs)
        store.write(HaSnapshot.compact(registry, states, { true }, 8))
        assertEquals(8L, store.read()?.savedAtMs)
        store.delete()
        assertNull(store.read())
        dir.deleteRecursively()
    }
}
