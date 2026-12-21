package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Welche Entitäten aus Home Assistant das Tablet sehen und steuern darf.
 *
 * Gespeichert werden einzelne Entity-IDs ([entities]) und optional ganze Räume ([areas]): Ein Raum in [areas]
 * gibt alles frei, was diesem Bereich zugeordnet ist, auch Geräte, die später in Home Assistant dazukommen.
 * Alles andere, was neu dazukommt, bleibt gesperrt, bis es jemand abhakt.
 *
 * Solange [configured] falsch ist (Installation von vor der Freigabe, Einrichtung übersprungen), gilt wie bisher
 * alles als freigegeben, damit das Zuhause nach einem Update nicht plötzlich leer ist.
 */
data class AccessRules(
    val entities: Set<String> = emptySet(),
    val areas: Set<String> = emptySet(),
    val configured: Boolean = false,
) {
    /** [areaId]: der Raum der Entität, wie Home Assistant ihn auflöst (Entität vor Gerät). */
    fun allows(entityId: String, areaId: String?): Boolean =
        !configured || entityId in entities || (areaId != null && areaId in areas)
}

/**
 * Die Freigabe als eigene Schicht zwischen Home Assistant und dem Rest der App. [HomeAssistant] fragt hier
 * vor jeder Anzeige und vor jedem Befehl nach ([isAllowed], [permits]); die Oberfläche ändert nur [rules].
 */
object EntityAccess {
    private const val TAG = "EntityAccess"

    private var prefs: SharedPreferences? = null

    private val _rules = MutableStateFlow(AccessRules())
    val rules: StateFlow<AccessRules> = _rules.asStateFlow()

    /** Raum und Gerät je Entität aus der Registry; aktualisiert von [HomeAssistant] nach jedem Laden. */
    private var index = AccessIndex()

    private val _allowedIds = MutableStateFlow<Set<String>>(emptySet())

    /** Alle bekannten Entitäten, die gerade freigegeben sind. Ändert sich mit [rules] und mit der Registry. */
    val allowedIds: StateFlow<Set<String>> = _allowedIds.asStateFlow()

    /** Ohne gespeicherte Auswahl ist (wie früher) alles erlaubt. */
    val configured get() = _rules.value.configured

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("entity_access", Context.MODE_PRIVATE)
        prefs = p
        _rules.value = AccessRules(
            entities = p.getStringSet(KEY_ENTITIES, null).orEmpty().toSet(),
            areas = p.getStringSet(KEY_AREAS, null).orEmpty().toSet(),
            configured = p.getBoolean(KEY_CONFIGURED, false),
        )
        refreshAllowed()
    }

    fun isAllowed(entityId: String): Boolean = _rules.value.allows(entityId, index.areaOf[entityId])

    /** Neue Auswahl übernehmen und speichern; gilt sofort für Anzeige, Befehle und Sprachsteuerung. */
    fun update(rules: AccessRules) {
        val next = rules.copy(configured = true)
        if (next == _rules.value) return
        _rules.value = next
        prefs?.edit()
            ?.putStringSet(KEY_ENTITIES, next.entities)
            ?.putStringSet(KEY_AREAS, next.areas)
            ?.putBoolean(KEY_CONFIGURED, true)
            ?.apply()
        refreshAllowed()
    }

    internal fun onRegistry(index: AccessIndex) {
        this.index = index
        refreshAllowed()
    }

    private fun refreshAllowed() {
        val rules = _rules.value
        _allowedIds.value = index.areaOf.keys.filterTo(HashSet()) { rules.allows(it, index.areaOf[it]) }
    }

    /**
     * Darf diese Nachricht an Home Assistant raus? Prüft jedes Ziel eines `call_service` und jede Entität in
     * anderen Anfragen (z. B. `media_player/browse_media`). Ziele über Bereiche, Etagen oder Labels würden die
     * Auswahl umgehen und sind gesperrt, sobald eine Auswahl gespeichert ist; Geräte nur, wenn mindestens eine
     * ihrer Entitäten freigegeben ist.
     */
    fun permits(message: JSONObject): Boolean =
        permits(message, _rules.value, index).also { if (!it) Log.w(TAG, "Nicht freigegeben: ${redacted(message)}") }

    /** Kopie fürs Log ohne Codes und Geheimnisse (Alarm-/Schloss-Code, PIN, Passwort, Token). */
    internal fun redacted(value: Any?): Any? = when (value) {
        is JSONObject -> JSONObject().also { copy ->
            value.keys().forEach { key ->
                copy.put(key, if (key.lowercase() in SecretKeys) "***" else redacted(value.opt(key)))
            }
        }
        is org.json.JSONArray -> org.json.JSONArray().also { copy -> for (i in 0 until value.length()) copy.put(redacted(value.opt(i))) }
        else -> value
    }

    private val SecretKeys = setOf("code", "pin", "password", "passcode", "token", "access_token", "refresh_token", "api_key")

    internal fun permits(message: JSONObject, rules: AccessRules, index: AccessIndex): Boolean {
        if (!rules.configured) return true
        val type = message.optString("type")
        val entityIds = buildList {
            addAll(message.ids("entity_id"))
            message.optJSONObject("target")?.let { addAll(it.ids("entity_id")) }
            message.optJSONObject("service_data")?.let { addAll(it.ids("entity_id")) }
        }
        val deviceIds = buildList {
            message.optJSONObject("target")?.let { addAll(it.ids("device_id")) }
            message.optJSONObject("service_data")?.let { addAll(it.ids("device_id")) }
        }
        val broad = listOfNotNull(message.optJSONObject("target"), message.optJSONObject("service_data"))
            .any { t -> BroadTargets.any { t.has(it) } }
        return when {
            broad -> false
            // Ein Dienst ohne Ziel wirkt oft auf alles („light.turn_off“); das Tablet braucht so etwas nicht.
            type == "call_service" && entityIds.isEmpty() && deviceIds.isEmpty() -> false
            else -> entityIds.all { rules.allows(it, index.areaOf[it]) } &&
                deviceIds.all { d -> index.entitiesOf(d).any { rules.allows(it, index.areaOf[it]) } }
        }
    }

    private val BroadTargets = listOf("area_id", "floor_id", "label_id")
    private const val KEY_ENTITIES = "entities"
    private const val KEY_AREAS = "areas"
    private const val KEY_CONFIGURED = "configured"
}

/** Raum (Entität vor Gerät) und Gerät je Entity-ID, für Prüfungen ohne die ganze Registry. */
internal class AccessIndex(
    val areaOf: Map<String, String?> = emptyMap(),
    val deviceOf: Map<String, String?> = emptyMap(),
) {
    private val byDevice: Map<String, List<String>> by lazy {
        buildMap<String, MutableList<String>> { deviceOf.forEach { (e, d) -> if (d != null) getOrPut(d) { mutableListOf() }.add(e) } }
    }

    fun entitiesOf(deviceId: String): List<String> = byDevice[deviceId].orEmpty()
}

private fun JSONObject.ids(key: String): List<String> = when (val v = opt(key)) {
    is String -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    is JSONArray -> List(v.length()) { v.optString(it) }
    else -> emptyList()
}

// region Katalog für die Auswahl

/**
 * Typen für die Filter-Chips, nach Domain und device_class. [listed]: ohne „Alle anzeigen“ sichtbar; das sind die
 * steuerbaren Geräte und dazu Raumtemperatur und Bewegungsmelder, die auf Kacheln und Faces erscheinen.
 * [keywords] findet die Suche zusätzlich zum Namen, etwa „Klima“ bei Temperatursensoren.
 */
enum class AccessType(@StringRes val labelRes: Int, val controllable: Boolean = true, val listed: Boolean = controllable, val keywords: String = "") {
    Light(R.string.et_light),
    Switch(R.string.et_switch),
    Outlet(R.string.et_outlet),
    Cover(R.string.et_cover),
    Climate(R.string.et_climate),
    Camera(R.string.et_camera),
    Media(R.string.et_media),
    Lock(R.string.et_lock),
    Vacuum(R.string.et_vacuum),
    Alarm(R.string.et_alarm),
    Scene(R.string.et_scene),
    RoomClimate(R.string.et_temperature, controllable = false, listed = true, keywords = "klima temperatur luftfeuchtigkeit raumklima"),
    Motion(R.string.et_motion, controllable = false, listed = true, keywords = "bewegung präsenz anwesenheit motion"),
    Sensor(R.string.et_sensor, controllable = false),
    Info(R.string.et_info, controllable = false),
    Other(R.string.et_other, controllable = false);
    val label: String get() = tr(labelRes)

    companion object {
        fun of(domain: String, deviceClass: String?): AccessType = when (domain) {
            "light" -> Light
            "switch" -> if (deviceClass == "outlet") Outlet else Switch
            "input_boolean" -> Switch
            "cover" -> Cover
            "climate", "fan", "humidifier", "water_heater" -> Climate
            "camera" -> Camera
            "media_player" -> Media
            "lock" -> Lock
            "vacuum" -> Vacuum
            "alarm_control_panel" -> Alarm
            "scene", "script" -> Scene
            "sensor" -> if (deviceClass == "temperature" || deviceClass == "humidity") RoomClimate else Sensor
            "binary_sensor" -> if (deviceClass in MotionClasses) Motion else Sensor
            "weather", "calendar" -> Info
            else -> Other
        }

        private val MotionClasses = setOf("motion", "occupancy", "presence")
    }
}

/** Ein Bereich aus der Area-Registry; [floorId] aus der Floor-Registry, sofern vorhanden. */
data class AccessArea(val id: String, val name: String, val floorId: String? = null)
data class AccessFloor(val id: String, val name: String, val level: Int? = null)
data class AccessDevice(val id: String, val name: String, val areaId: String? = null)

/** Eine Entität aus Registry und Zustand, roh. [areaId] ist die eigene Zuordnung der Entität, nicht die des Geräts. */
data class AccessEntitySource(
    val id: String,
    val name: String,
    val areaId: String? = null,
    val deviceId: String? = null,
    val deviceClass: String? = null,
    val hidden: Boolean = false,
    val disabled: Boolean = false,
    val category: String? = null,
)

/** Eine Zeile der Auswahl. [roomId] ist schon aufgelöst; [NoRoom] für Entitäten ohne Bereich. */
data class AccessEntry(
    val id: String,
    val name: String,
    val roomId: String,
    val type: AccessType,
    val deviceName: String?,
    /** Versteckt, deaktiviert oder Diagnose/Konfiguration – standardmäßig ausgeblendet. */
    val secondary: Boolean,
) {
    val domain get() = id.substringBefore('.')

    /** Ohne „Alle anzeigen“ nur Steuerbares, nichts Verstecktes oder Diagnostisches. */
    val shownByDefault get() = !secondary && type.listed
    internal val searchKey = "${name.lowercase(Locale.GERMAN)} ${id.lowercase(Locale.ROOT)} ${deviceName.orEmpty().lowercase(Locale.GERMAN)} " +
        "${type.label.lowercase(Locale.GERMAN)} ${type.keywords}"
}

data class AccessRoom(val id: String, val name: String, val floor: String? = null)

/** Ein Raum mit den Zeilen, die nach Filter und Suche übrig sind. */
data class AccessGroup(val room: AccessRoom, val entries: List<AccessEntry>)

/**
 * Alles, was die Auswahl braucht, aus Area-, Floor-, Device- und Entity-Registry. Räume nach Etage
 * (Ebene, dann Name) und Name sortiert, „Ohne Raum“ am Ende.
 */
class AccessCatalog(
    floors: List<AccessFloor>,
    areas: List<AccessArea>,
    devices: List<AccessDevice>,
    entities: List<AccessEntitySource>,
) {
    private val floorById = floors.associateBy { it.id }
    private val deviceById = devices.associateBy { it.id }
    private val areaIds = areas.mapTo(HashSet()) { it.id }

    val rooms: List<AccessRoom> = areas
        .sortedWith(
            compareBy<AccessArea>(
                { it.floorId == null },
                { floorById[it.floorId]?.level ?: Int.MAX_VALUE },
                { floorById[it.floorId]?.name.orEmpty() },
            ).thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
        .map { AccessRoom(it.id, it.name, floorById[it.floorId]?.name) } + AccessRoom(NoRoom, tr(R.string.ea_no_room))

    private val perDevice = entities.groupingBy { it.deviceId }.eachCount()

    val entries: List<AccessEntry> = entities.map { e ->
        val device = e.deviceId?.let(deviceById::get)
        // Wie in Home Assistant: die Zuordnung der Entität hat Vorrang vor der ihres Geräts.
        val area = (e.areaId ?: device?.areaId)?.takeIf { it in areaIds } ?: NoRoom
        AccessEntry(
            id = e.id,
            name = readableName(e.name, e.id, device?.name),
            roomId = area,
            type = AccessType.of(e.id.substringBefore('.'), e.deviceClass),
            // Gerätename nur als Kontext, wenn das Gerät mehrere Entitäten hat und der Name ihn nicht schon nennt.
            deviceName = device?.name?.takeIf { d ->
                d.isNotBlank() && (perDevice[device.id] ?: 0) > 1 && !e.name.contains(d, ignoreCase = true)
            },
            secondary = e.hidden || e.disabled || e.category != null,
        )
    }.sortedWith(compareBy<AccessEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.deviceName ?: it.name }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    private val byRoom: Map<String, List<AccessEntry>> = entries.groupBy { it.roomId }

    internal val index = AccessIndex(
        areaOf = entries.associate { it.id to it.roomId.takeIf { r -> r != NoRoom } },
        deviceOf = entities.associate { it.id to it.deviceId },
    )

    fun entriesIn(roomId: String): List<AccessEntry> = byRoom[roomId].orEmpty()

    fun areaOf(entityId: String): String? = index.areaOf[entityId]

    /**
     * Was nach Typ-Chips ([types], leer = alle), Suche ([query], über Name, Entity-ID und Gerät) und
     * [showAll] (auch versteckte, deaktivierte und Diagnose-Entitäten) übrig bleibt, nach Raum gruppiert.
     * Leere Räume fallen weg.
     */
    fun filter(query: String, types: Set<AccessType>, showAll: Boolean): List<AccessGroup> {
        val words = query.trim().lowercase(Locale.GERMAN).split(' ').filter { it.isNotEmpty() }
        return rooms.mapNotNull { room ->
            val shown = entriesIn(room.id).filter { e ->
                (showAll || e.shownByDefault) && (types.isEmpty() || e.type in types) && words.all { it in e.searchKey }
            }
            shown.takeIf { it.isNotEmpty() }?.let { AccessGroup(room, it) }
        }
    }

    /**
     * Der Vorschlag „Empfohlen“: steuerbare Geräte und Temperatursensoren in Räumen, dazu Szenen, Wetter, Kalender und To-do-Listen auch ohne Raum.
     * Nichts Verstecktes, Deaktiviertes oder Diagnostisches.
     */
    fun recommended(): AccessRules = AccessRules(
        entities = entries.filterTo(HashSet()) { e ->
            !e.secondary && (
                (e.roomId != NoRoom && (e.domain in ControllableDomains || e.type == AccessType.RoomClimate)) || e.domain in RoomlessDomains
            )
        }.mapTo(HashSet()) { it.id },
        configured = true,
    )

    companion object {
        const val NoRoom = "_none"

        /** Leere oder technische Namen („kueche_licht_2“) lesbar machen, notfalls mit dem Gerätenamen. */
        fun readableName(name: String, entityId: String, deviceName: String?): String {
            val objectId = entityId.substringAfter('.')
            if (name.isNotBlank() && name != objectId && name != entityId) return name
            if (!deviceName.isNullOrBlank()) return deviceName
            return objectId.replace('_', ' ').trim().replaceFirstChar { it.titlecase(Locale.GERMAN) }.ifEmpty { entityId }
        }
        val ControllableDomains = setOf(
            "light", "switch", "input_boolean", "cover", "climate", "fan", "humidifier", "water_heater",
            "lock", "media_player", "camera", "vacuum", "valve", "scene", "script", "alarm_control_panel",
        )
        private val RoomlessDomains = setOf("scene", "weather", "calendar", "todo")
    }
}

/** Änderungen an der Auswahl, wie die Oberfläche sie auslöst. Rein funktional, damit sie testbar sind. */
object AccessEdits {
    /** Eine Entität an- oder abhaken. Abhaken in einem „ganzen Raum“ löst die Raum-Regel in einzelne IDs auf. */
    fun setEntity(rules: AccessRules, catalog: AccessCatalog, entityId: String, on: Boolean): AccessRules {
        val base = materialize(rules, catalog)
        if (on) return base.copy(entities = base.entities + entityId)
        val area = catalog.areaOf(entityId)
        if (area != null && area in base.areas) {
            return base.copy(
                entities = base.entities + catalog.entriesIn(area).map { it.id } - entityId,
                areas = base.areas - area,
            )
        }
        return base.copy(entities = base.entities - entityId)
    }

    /** Mehrere Entitäten auf einmal, z. B. der Schalter eines Raums oder „Alle“/„Keine“ für das Gefilterte. */
    fun setAll(rules: AccessRules, catalog: AccessCatalog, entries: Collection<AccessEntry>, on: Boolean): AccessRules {
        val base = materialize(rules, catalog)
        val ids = entries.map { it.id }
        if (on) return base.copy(entities = base.entities + ids)
        // Abwählen in einem „ganzen Raum“: der Raum gilt dann nicht mehr komplett, der Rest bleibt einzeln stehen.
        val touched = entries.mapNotNullTo(HashSet()) { e -> e.roomId.takeIf { it in base.areas } }
        val kept = touched.flatMap { catalog.entriesIn(it) }.map { it.id }
        return base.copy(entities = base.entities + kept - ids.toSet(), areas = base.areas - touched)
    }

    /** „Raum komplett, auch künftige Geräte“. Ausschalten behält die heute freigegebenen Entitäten einzeln. */
    fun setWholeRoom(rules: AccessRules, catalog: AccessCatalog, areaId: String, on: Boolean): AccessRules {
        val base = materialize(rules, catalog)
        val ids = catalog.entriesIn(areaId).map { it.id }
        return if (on) base.copy(entities = base.entities - ids.toSet(), areas = base.areas + areaId)
        else base.copy(entities = base.entities + ids, areas = base.areas - areaId)
    }

    /**
     * Ohne gespeicherte Auswahl ist alles erlaubt; die erste Änderung beginnt deshalb mit allen bekannten
     * Entitäten als einzelnen IDs, damit ein Häkchen weg nicht alles andere mitsperrt.
     */
    private fun materialize(rules: AccessRules, catalog: AccessCatalog): AccessRules =
        if (rules.configured) rules else AccessRules(entities = catalog.entries.mapTo(HashSet()) { it.id }, configured = true)
}

// endregion
