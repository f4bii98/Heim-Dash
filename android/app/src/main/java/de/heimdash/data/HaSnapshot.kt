package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Rohdaten der Register von Home Assistant, wie sie über die WebSocket-API kommen. */
internal class HaRegistryData(
    val floors: JSONArray,
    val areas: JSONArray,
    val devices: JSONArray,
    val entities: JSONArray,
    val labels: JSONArray,
    val details: JSONObject,
)

/**
 * Der zuletzt bekannte Stand des Zuhauses (Register und Zustände), damit die App nach einem Kaltstart ohne
 * erreichbares Home Assistant die echten Räume und Geräte zeigt statt der Demo. Bewusst kompakt: nur freigegebene
 * Entitäten, die eine Kachel, Szene oder Klimaanzeige ergeben, dazu die Register-Einträge ihrer Geräte.
 */
internal class HaSnapshot(
    val savedAtMs: Long,
    val registry: HaRegistryData,
    val states: List<JSONObject>,
) {
    fun toJson(): String = JSONObject()
        .put("version", VERSION)
        .put("saved_at", savedAtMs)
        .put("floors", registry.floors)
        .put("areas", registry.areas)
        .put("devices", registry.devices)
        .put("entities", registry.entities)
        .put("labels", registry.labels)
        .put("details", registry.details)
        .put("states", JSONArray(states))
        .toString()

    companion object {
        const val VERSION = 1

        /** Null bei fremder Version oder kaputter Datei. */
        fun parse(text: String): HaSnapshot? = runCatching {
            val o = JSONObject(text)
            if (o.optInt("version") != VERSION) return null
            val states = o.optJSONArray("states") ?: JSONArray()
            HaSnapshot(
                savedAtMs = o.optLong("saved_at"),
                registry = HaRegistryData(
                    floors = o.optJSONArray("floors") ?: JSONArray(),
                    areas = o.optJSONArray("areas") ?: JSONArray(),
                    devices = o.optJSONArray("devices") ?: JSONArray(),
                    entities = o.optJSONArray("entities") ?: JSONArray(),
                    labels = o.optJSONArray("labels") ?: JSONArray(),
                    details = o.optJSONObject("details") ?: JSONObject(),
                ),
                states = List(states.length()) { states.getJSONObject(it) }.filter { it.optString("entity_id").isNotEmpty() },
            )
        }.getOrNull()

        /**
         * Kompakter Stand aus den vollen Daten. [allowed] ist die Geräte-Freigabe: Nicht freigegebene Entitäten
         * landen gar nicht erst in der Datei.
         */
        fun compact(registry: HaRegistryData, states: Collection<JSONObject>, allowed: (String) -> Boolean, savedAtMs: Long): HaSnapshot {
            val kept = states.filter { s -> s.optString("entity_id").let { it.isNotEmpty() && allowed(it) } && snapshotRelevant(s) }
            val keptIds = kept.mapTo(HashSet()) { it.getString("entity_id") }
            // Geschwister am selben Gerät (Akkusensor, Modus-Select, Kartenkamera des Saugers) behalten ihren Eintrag.
            val keptDevices = HashSet<String>()
            registry.entities.forEachObj { e -> if (e.optString("entity_id") in keptIds) e.optStr("device_id")?.let(keptDevices::add) }
            val entities = JSONArray()
            registry.entities.forEachObj { e ->
                if (e.optString("entity_id") in keptIds || e.optStr("device_id") in keptDevices) entities.put(e.pick(EntityFields))
            }
            val devices = JSONArray()
            registry.devices.forEachObj { d -> if (d.optString("id") in keptDevices) devices.put(d.pick(DeviceFields)) }
            val areas = JSONArray()
            registry.areas.forEachObj { areas.put(it.pick(AreaFields)) }
            val details = JSONObject()
            keptIds.forEach { id -> registry.details.optJSONObject(id)?.let { details.put(id, it.pick(setOf("aliases"))) } }
            return HaSnapshot(savedAtMs, HaRegistryData(registry.floors, areas, devices, entities, registry.labels, details), kept)
        }

        private val EntityFields = setOf(
            "entity_id", "device_id", "area_id", "platform", "labels", "disabled_by", "hidden_by", "entity_category",
            "name", "original_name", "has_entity_name", "device_class", "original_device_class",
        )
        private val DeviceFields = setOf("id", "area_id", "name", "name_by_user", "manufacturer", "model")
        private val AreaFields = setOf("area_id", "name", "aliases", "icon", "floor_id")
    }
}

/** Domänen, aus denen Kacheln oder Szenen werden. */
private val TileDomains = setOf(
    "light", "climate", "lock", "cover", "fan", "switch", "input_boolean", "media_player", "vacuum", "alarm_control_panel", "scene",
)

/**
 * Gehört diese Entität in den gesicherten Stand? Kacheln und Szenen, Temperatur-/Feuchte-/Akkusensoren und der
 * Reinigungsmodus von Saugrobotern; alles andere (Tausende Diagnosesensoren) nicht.
 */
internal fun snapshotRelevant(state: JSONObject): Boolean {
    val id = state.optString("entity_id")
    val domain = id.substringBefore('.')
    if (domain in TileDomains) return true
    if (domain == "sensor") {
        return state.optJSONObject("attributes")?.optString("device_class") in setOf("temperature", "humidity", "battery")
    }
    return domain == "select" && id.endsWith("_cleaning_mode")
}

/** Datei im App-Speicher; wird atomar ersetzt, damit ein Absturz beim Schreiben keinen halben Stand hinterlässt. */
internal class HaSnapshotStore(dir: File) {
    private val file = File(dir, "ha_snapshot.json")
    private val temp = File(dir, "ha_snapshot.json.tmp")

    @Synchronized
    fun read(): HaSnapshot? = runCatching { if (file.exists()) HaSnapshot.parse(file.readText()) else null }.getOrNull()

    @Synchronized
    fun write(snapshot: HaSnapshot) {
        temp.writeText(snapshot.toJson())
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    @Synchronized
    fun delete() {
        file.delete()
        temp.delete()
    }
}

private inline fun JSONArray.forEachObj(action: (JSONObject) -> Unit) {
    for (i in 0 until length()) optJSONObject(i)?.let(action)
}

private fun JSONObject.optStr(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private fun JSONObject.pick(keys: Set<String>): JSONObject {
    val out = JSONObject()
    keys.forEach { k -> if (has(k)) out.put(k, get(k)) }
    return out
}
