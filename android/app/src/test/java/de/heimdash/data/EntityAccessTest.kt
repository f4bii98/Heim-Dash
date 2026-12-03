package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntityAccessTest {
    private val catalog = AccessCatalog(
        floors = listOf(AccessFloor("og", "Obergeschoss", 1), AccessFloor("eg", "Erdgeschoss", 0)),
        areas = listOf(
            AccessArea("bad", "Bad", "og"),
            AccessArea("wohnzimmer", "Wohnzimmer", "eg"),
            AccessArea("kueche", "Küche", "eg"),
            AccessArea("garage", "Garage"),
        ),
        devices = listOf(
            AccessDevice("d_tv", "Fernseher", "wohnzimmer"),
            AccessDevice("d_plug", "Kaffeemaschine", "kueche"),
            AccessDevice("d_hub", "Zigbee-Hub", null),
        ),
        entities = listOf(
            AccessEntitySource("light.decke", "Deckenlicht", areaId = "wohnzimmer"),
            AccessEntitySource("media_player.tv", "Fernseher", deviceId = "d_tv"),
            // Eigene Zuordnung schlägt die des Geräts.
            AccessEntitySource("sensor.tv_temperatur", "TV Temperatur", areaId = "bad", deviceId = "d_tv"),
            AccessEntitySource("switch.kaffee", "Kaffeemaschine", deviceId = "d_plug", deviceClass = "outlet"),
            AccessEntitySource("switch.kaffee_led", "LED", deviceId = "d_plug", category = "config"),
            AccessEntitySource("light.hub", "Hub-Licht", deviceId = "d_hub"),
            AccessEntitySource("scene.abend", "Abend"),
            AccessEntitySource("weather.home", "Zuhause"),
            AccessEntitySource("sensor.alt", "Alt", areaId = "geloescht"),
            AccessEntitySource("light.versteckt", "Versteckt", areaId = "kueche", hidden = true),
        ),
    )

    private fun roomOf(id: String) = catalog.entries.single { it.id == id }.roomId

    @Test
    fun `Raum kommt vom Gerät, wenn die Entität keinen eigenen hat`() {
        assertEquals("wohnzimmer", roomOf("media_player.tv"))
        assertEquals("kueche", roomOf("switch.kaffee"))
    }

    @Test
    fun `Zuordnung der Entität hat Vorrang vor der des Geräts`() {
        assertEquals("bad", roomOf("sensor.tv_temperatur"))
    }

    @Test
    fun `Ohne Bereich, Gerät ohne Bereich oder unbekannter Bereich landen in Ohne Raum`() {
        assertEquals(AccessCatalog.NoRoom, roomOf("scene.abend"))
        assertEquals(AccessCatalog.NoRoom, roomOf("light.hub"))
        assertEquals(AccessCatalog.NoRoom, roomOf("sensor.alt"))
    }

    @Test
    fun `Räume nach Etage sortiert, ohne Etage danach, Ohne Raum zuletzt`() {
        assertEquals(listOf("kueche", "wohnzimmer", "bad", "garage", AccessCatalog.NoRoom), catalog.rooms.map { it.id })
        assertEquals("Erdgeschoss", catalog.rooms.first().floor)
    }

    @Test
    fun `Filter blendet Versteckte und Diagnose aus, außer mit Alle anzeigen`() {
        val ids = catalog.filter("", emptySet(), showAll = false).flatMap { it.entries }.map { it.id }
        assertFalse("switch.kaffee_led" in ids)
        assertFalse("light.versteckt" in ids)
        val all = catalog.filter("", emptySet(), showAll = true).flatMap { it.entries }.map { it.id }
        assertTrue("switch.kaffee_led" in all && "light.versteckt" in all)
    }

    @Test
    fun `Typ-Chips nach Domain und device_class, leere Räume fallen weg`() {
        val outlets = catalog.filter("", setOf(AccessType.Outlet), showAll = false)
        assertEquals(listOf("kueche"), outlets.map { it.room.id })
        assertEquals(listOf("switch.kaffee"), outlets.single().entries.map { it.id })
        val lights = catalog.filter("", setOf(AccessType.Light), showAll = false).flatMap { it.entries }.map { it.id }
        assertEquals(setOf("light.decke", "light.hub"), lights.toSet())
    }

    @Test
    fun `Suche über Name, Entity-ID und Gerät`() {
        assertEquals(listOf("light.decke"), catalog.filter("decken", emptySet(), false).flatMap { it.entries }.map { it.id })
        assertEquals(listOf("weather.home"), catalog.filter("weather.", emptySet(), true).flatMap { it.entries }.map { it.id })
        assertEquals(setOf("media_player.tv", "sensor.tv_temperatur"), catalog.filter("fernseher", emptySet(), true).flatMap { it.entries }.map { it.id }.toSet())
    }

    @Test
    fun `Standardmäßig nur steuerbare Typen, Sensoren und Wetter erst mit Alle anzeigen`() {
        val ids = catalog.filter("", emptySet(), showAll = false).flatMap { it.entries }.map { it.id }
        assertFalse("sensor.tv_temperatur" in ids || "weather.home" in ids)
        assertTrue("light.decke" in ids && "scene.abend" in ids)
    }

    @Test
    fun `Technische Namen werden lesbar, Gerätename nur bei mehreren Entitäten`() {
        assertEquals("Kueche licht 2", AccessCatalog.readableName("", "light.kueche_licht_2", null))
        assertEquals("Stehlampe", AccessCatalog.readableName("light.x", "light.x", "Stehlampe"))
        assertEquals("Deckenlicht", AccessCatalog.readableName("Deckenlicht", "light.decke", null))
        assertEquals("Fernseher", catalog.entries.single { it.id == "sensor.tv_temperatur" }.deviceName)
        assertEquals(null, catalog.entries.single { it.id == "light.hub" }.deviceName)
    }

    @Test
    fun `Ohne Auswahl ist alles erlaubt, danach nur das Gewählte`() {
        assertTrue(AccessRules().allows("light.neu", null))
        val rules = AccessRules(entities = setOf("light.decke"), configured = true)
        assertTrue(rules.allows("light.decke", "wohnzimmer"))
        assertFalse(rules.allows("light.neu", "wohnzimmer"))
    }

    @Test
    fun `Ganzer Raum gibt auch künftige Geräte frei`() {
        val rules = AccessEdits.setWholeRoom(AccessRules(configured = true), catalog, "kueche", true)
        assertTrue(rules.allows("light.neu_in_kueche", "kueche"))
        assertFalse(rules.allows("light.neu_im_bad", "bad"))
    }

    @Test
    fun `Abhaken im ganzen Raum löst die Raum-Regel in einzelne IDs auf`() {
        val whole = AccessEdits.setWholeRoom(AccessRules(configured = true), catalog, "kueche", true)
        val rules = AccessEdits.setEntity(whole, catalog, "switch.kaffee", false)
        assertFalse("kueche" in rules.areas)
        assertFalse(rules.allows("switch.kaffee", "kueche"))
        assertTrue(rules.allows("switch.kaffee_led", "kueche"))
        assertTrue(rules.allows("light.versteckt", "kueche"))
    }

    @Test
    fun `Erste Änderung ohne Auswahl sperrt nur das Abgehakte`() {
        val rules = AccessEdits.setEntity(AccessRules(), catalog, "light.decke", false)
        assertTrue(rules.configured)
        assertFalse(rules.allows("light.decke", "wohnzimmer"))
        assertTrue(rules.allows("media_player.tv", "wohnzimmer"))
        // Was erst später dazukommt, ist nicht freigegeben.
        assertFalse(rules.allows("light.neu", "wohnzimmer"))
    }

    @Test
    fun `Empfohlen nimmt steuerbare Geräte in Räumen und Szenen und Wetter ohne Raum`() {
        val rules = catalog.recommended()
        assertEquals(setOf("light.decke", "media_player.tv", "switch.kaffee", "scene.abend", "weather.home"), rules.entities)
    }

    @Test
    fun `Befehle nur für freigegebene Entitäten`() {
        val rules = AccessRules(entities = setOf("light.decke", "media_player.tv"), configured = true)
        val index = catalog.index
        fun call(target: JSONObject) = JSONObject().put("type", "call_service").put("domain", "light").put("service", "turn_on").put("target", target)
        assertTrue(EntityAccess.permits(call(JSONObject().put("entity_id", "light.decke")), rules, index))
        assertFalse(EntityAccess.permits(call(JSONObject().put("entity_id", "light.hub")), rules, index))
        assertFalse(EntityAccess.permits(call(JSONObject().put("entity_id", JSONArray(listOf("light.decke", "light.hub")))), rules, index))
        // Bereiche und Dienste ohne Ziel würden die Auswahl umgehen.
        assertFalse(EntityAccess.permits(call(JSONObject().put("area_id", "wohnzimmer")), rules, index))
        assertFalse(EntityAccess.permits(JSONObject().put("type", "call_service").put("domain", "light").put("service", "turn_off"), rules, index))
        assertFalse(EntityAccess.permits(call(JSONObject()).put("service_data", JSONObject().put("entity_id", "all")), rules, index))
        // Geräte zählen, wenn eine ihrer Entitäten freigegeben ist.
        assertTrue(EntityAccess.permits(call(JSONObject().put("device_id", "d_tv")), rules, index))
        assertFalse(EntityAccess.permits(call(JSONObject().put("device_id", "d_plug")), rules, index))
        // Andere Anfragen mit Entität werden ebenso geprüft, Listen ohne Entität nicht.
        assertFalse(EntityAccess.permits(JSONObject().put("type", "media_player/browse_media").put("entity_id", "media_player.radio"), rules, index))
        assertTrue(EntityAccess.permits(JSONObject().put("type", "get_states"), rules, index))
        // Ohne gespeicherte Auswahl wie bisher alles.
        assertTrue(EntityAccess.permits(call(JSONObject().put("area_id", "wohnzimmer")), AccessRules(), index))
    }

    @Test
    fun `codes are redacted for the log`() {
        val message = JSONObject().put("type", "call_service").put("service", "alarm_disarm")
            .put("service_data", JSONObject().put("entity_id", "alarm_control_panel.haus").put("code", "1234"))
            .put("list", JSONArray().put(JSONObject().put("PIN", "9999")))
        val text = EntityAccess.redacted(message).toString()
        assertFalse(text.contains("1234"))
        assertFalse(text.contains("9999"))
        assertTrue(text.contains("alarm_control_panel.haus"))
        assertEquals("1234", message.getJSONObject("service_data").getString("code"))
    }
}
