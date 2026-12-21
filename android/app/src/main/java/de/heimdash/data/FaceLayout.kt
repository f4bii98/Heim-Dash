package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R

/** Präfix für Raum-Hauptschalter in der Geräteauswahl eines Faces, z. B. „room:wohnzimmer“. */
const val RoomEntryPrefix = "room:"

fun roomEntry(roomId: String) = RoomEntryPrefix + roomId

/** Eine Kachel des Home-Faces neben Thermostat, Uhr, Wetter, Datum und Kameras. Nur IDs, damit Zustandswechsel das Layout nicht ändern. */
sealed interface FaceItem {
    val key: String

    /** Ein einzelnes Gerät aus [HomeState.devices]. */
    data class Single(val id: String) : FaceItem {
        override val key get() = id
    }

    /** Alle Lichter eines Raums als ein Hauptschalter. */
    data class RoomLights(val roomId: String) : FaceItem {
        override val key get() = roomEntry(roomId)
    }

    /** Raumklima: Temperatur (und Luftfeuchtigkeit) eines Sensors aus [HomeState.climateSensors]. */
    data class Climate(val id: String) : FaceItem {
        override val key get() = id
    }

    /** Eine Szene aus [HomeState.scenes]; Antippen aktiviert sie. */
    data class SceneItem(val id: String) : FaceItem {
        override val key get() = id
    }
}

/** Was das Home-Face zeigt: das große Thermostat (ID) und die übrigen Kacheln in Reihenfolge. */
data class FaceLayout(val thermostat: String?, val items: List<FaceItem>)

/** Lichter eines Raums, die das Tablet steuern darf. */
fun roomLights(devices: List<Device>, roomId: String, allowed: (String) -> Boolean = EntityAccess::isAllowed): List<Device> =
    devices.filter { it.roomId == roomId && it.kind == DeviceKind.Light && allowed(it.id) }

/** Räume mit mindestens einem freigegebenen Licht, in der Reihenfolge von Home Assistant; „Weitere Geräte“ bleibt draußen. */
fun lightRooms(rooms: List<Room>, devices: List<Device>, allowed: (String) -> Boolean = EntityAccess::isAllowed): List<Room> {
    val withLights = devices.filter { it.kind == DeviceKind.Light && allowed(it.id) }.mapTo(HashSet()) { it.roomId }
    return rooms.filter { it.id in withLights && it.id != HomeAssistant.NO_ROOM }
}

/** Zustand eines Raum-Hauptschalters: wie viele Lichter an sind und welche er schaltet. */
data class RoomLightSummary(val on: Int, val ids: List<String>) {
    val total get() = ids.size
    val anyOn get() = on > 0

    /** Antippen schaltet aus, sobald eines an ist, sonst alle an. */
    val nextOn get() = !anyOn

    /** Zusatz auf der breiten Raum-Kachel, z. B. „2 von 5 an“ oder „5 Lichter an“. */
    val label get() = when {
        total == 0 -> tr(R.string.fl_no_lights)
        on == 0 -> tr(R.string.dh_off)
        on == total -> if (total == 1) tr(R.string.launcher_one_light) else tr(R.string.launcher_n_lights, total)
        else -> tr(R.string.fl_n_of_m_on, on, total)
    }

    /** Zahl neben dem Lampensymbol oben rechts auf der kleinen Raum-Kachel („5“); null, solange alles aus ist. */
    val badge get() = if (on == 0) null else "$on"
}

fun roomLightSummary(devices: List<Device>, roomId: String, allowed: (String) -> Boolean = EntityAccess::isAllowed): RoomLightSummary {
    val lights = roomLights(devices, roomId, allowed)
    return RoomLightSummary(lights.count { it.isOn }, lights.map { it.id })
}

/**
 * Automatisch: das erste Favoriten-Thermostat, je Raum mit Lichtern ein Hauptschalter und die Saugroboter.
 * Eigene Auswahl: genau die gewählten Einträge in ihrer Reihenfolge, auch wenn das keine sind; das erste
 * gewählte Thermostat bekommt die große Kachel. Was Home Assistant gerade nicht kennt oder nicht freigibt, fällt weg.
 * Ist das Thermostat ausgeblendet, gibt es keine große Kachel; gewählte Thermostate werden normale Kacheln.
 */
fun faceLayout(
    devices: List<Device>,
    rooms: List<Room>,
    scenes: List<Scene>,
    custom: Boolean,
    selection: List<String>,
    showThermostat: Boolean = true,
    allowed: (String) -> Boolean = EntityAccess::isAllowed,
    climate: List<ClimateSensor> = emptyList(),
): FaceLayout {
    if (!custom) {
        val thermostat = devices.firstOrNull { it.kind == DeviceKind.Climate && it.favorite && allowed(it.id) }?.id
        val vacuums = devices.filter { it.kind == DeviceKind.Vacuum && allowed(it.id) }.map { FaceItem.Single(it.id) }
        val items = automaticClimate(climate, allowed).map { FaceItem.Climate(it) } + lightRooms(rooms, devices, allowed).map { FaceItem.RoomLights(it.id) } + vacuums
        return FaceLayout(thermostat.takeIf { showThermostat }, items)
    }
    val byId = devices.associateBy { it.id }
    val sceneIds = scenes.mapTo(HashSet()) { it.id }
    val sensorIds = climate.mapTo(HashSet()) { it.id }
    val lit = lightRooms(rooms, devices, allowed).mapTo(HashSet()) { it.id }
    val items = selection.distinct().mapNotNull { entry ->
        when {
            entry.startsWith(RoomEntryPrefix) -> entry.removePrefix(RoomEntryPrefix).takeIf { it in lit }?.let { FaceItem.RoomLights(it) }
            !allowed(entry) -> null
            entry in sceneIds -> FaceItem.SceneItem(entry)
            entry in sensorIds -> FaceItem.Climate(entry)
            entry in byId -> FaceItem.Single(entry)
            else -> null
        }
    }
    val thermostat = if (showThermostat) items.firstOrNull { it is FaceItem.Single && byId[it.id]?.kind == DeviceKind.Climate }?.key else null
    return FaceLayout(thermostat, items.filter { it.key != thermostat })
}

/** Was „Automatisch“ zeigt, als Startpunkt für die eigene Auswahl. */
fun automaticSelection(
    devices: List<Device>,
    rooms: List<Room>,
    allowed: (String) -> Boolean = EntityAccess::isAllowed,
    climate: List<ClimateSensor> = emptyList(),
): List<String> {
    val auto = faceLayout(devices, rooms, emptyList(), custom = false, selection = emptyList(), allowed = allowed, climate = climate)
    return listOfNotNull(auto.thermostat) + auto.items.map { it.key }
}

/** Eintrag an- oder abwählen; neue kommen ans Ende. */
fun toggleEntry(selection: List<String>, entry: String): List<String> =
    if (entry in selection) selection - entry else selection + entry

/** Verschiebt [entry] in der Auswahl um [by] Plätze, begrenzt auf den Anfang und das Ende. */
fun moveEntry(selection: List<String>, entry: String, by: Int): List<String> {
    val from = selection.indexOf(entry)
    if (from < 0) return selection
    val to = (from + by).coerceIn(0, selection.lastIndex)
    return selection.toMutableList().apply { add(to, removeAt(from)) }
}
