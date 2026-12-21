package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import de.heimdash.ui.components.SquircleShape
import de.heimdash.data.RoomIcon
import de.heimdash.data.RoomIcons
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.FaceConfig
import de.heimdash.data.FaceTile
import de.heimdash.data.FaceGridRows
import de.heimdash.data.FaceRows
import de.heimdash.data.CalendarPrivacy
import de.heimdash.data.shows
import de.heimdash.data.withTile
import de.heimdash.data.HomeState
import de.heimdash.data.Room
import de.heimdash.data.RoomEntryPrefix
import de.heimdash.data.ClimateSensor
import de.heimdash.data.formatHumidity
import de.heimdash.data.formatRoomTemp
import de.heimdash.data.Scene
import de.heimdash.data.automaticSelection
import de.heimdash.data.lightRooms
import de.heimdash.data.moveEntry
import de.heimdash.data.roomEntry
import de.heimdash.data.roomLights
import de.heimdash.data.toggleEntry
import de.heimdash.ui.components.pressable
import de.heimdash.ui.settings.Field
import de.heimdash.ui.settings.Segmented
import de.heimdash.ui.theme.HdColors
import java.util.Locale

internal val DeviceKind.label get() = when (this) {
    DeviceKind.Light -> AppText.get(R.string.face_kind_light)
    DeviceKind.Climate -> AppText.get(R.string.face_kind_climate)
    DeviceKind.Lock -> AppText.get(R.string.face_kind_lock)
    DeviceKind.Blinds -> AppText.get(R.string.face_kind_blinds)
    DeviceKind.Fan -> AppText.get(R.string.face_kind_fan)
    DeviceKind.Plug -> AppText.get(R.string.face_kind_plug)
    DeviceKind.Tv -> AppText.get(R.string.face_kind_tv)
    DeviceKind.Speaker -> AppText.get(R.string.face_kind_speaker)
    DeviceKind.Vacuum -> AppText.get(R.string.face_kind_vacuum)
    DeviceKind.Alarm -> AppText.get(R.string.face_kind_alarm)
}

/** Filter-Chips über der Auswahl. Sensoren und Diagnose-Entitäten kennt [HomeState] nicht; sie bekommen keine Kachel. */
internal enum class PickFilter(@androidx.annotation.StringRes val labelRes: Int, val kinds: Set<DeviceKind> = emptySet()) {
    All(R.string.face_pf_all),
    Rooms(R.string.face_pf_rooms),
    Lights(R.string.face_pf_lights, setOf(DeviceKind.Light)),
    Switches(R.string.face_pf_switches, setOf(DeviceKind.Plug)),
    Blinds(R.string.face_pf_blinds, setOf(DeviceKind.Blinds)),
    Climate(R.string.face_pf_climate, setOf(DeviceKind.Climate, DeviceKind.Fan)),
    Locks(R.string.face_pf_locks, setOf(DeviceKind.Lock)),
    Media(R.string.face_pf_media, setOf(DeviceKind.Tv, DeviceKind.Speaker)),
    Vacuum(R.string.face_pf_vacuum, setOf(DeviceKind.Vacuum)),
    Alarm(R.string.face_pf_alarm, setOf(DeviceKind.Alarm)),
    Scenes(R.string.face_pf_scenes),
    ;

    val label: String get() = de.heimdash.ui.AppText.get(labelRes)
}

/** Eine wählbare Zeile: Gerät, Raum-Hauptschalter oder Szene. [entry] ist der Eintrag in [FaceConfig.devices]. */
internal data class PickEntry(
    val entry: String,
    val title: String,
    val subtitle: String,
    val kind: DeviceKind?,
    @DrawableRes val icon: Int? = null,
)

internal data class PickGroup(val key: String, val title: String, val entries: List<PickEntry>)

/**
 * Was die Auswahl nach Filter und Suche zeigt: je Raum (Reihenfolge aus Home Assistant) zuerst der
 * Hauptschalter, dann die Geräte; Szenen am Ende. Nur freigegebene Entitäten.
 */
internal fun pickerGroups(
    devices: List<Device>,
    rooms: List<Room>,
    scenes: List<Scene>,
    filter: PickFilter,
    query: String,
    allowed: (String) -> Boolean = EntityAccess::isAllowed,
    climate: List<ClimateSensor> = emptyList(),
): List<PickGroup> {
    val q = query.trim().lowercase(Locale.getDefault())
    fun matches(vararg texts: String) = q.isEmpty() || texts.any { it.lowercase(Locale.getDefault()).contains(q) }
    val lit = lightRooms(rooms, devices, allowed).mapTo(HashSet()) { it.id }
    val known = rooms.mapTo(HashSet()) { it.id }
    val roomGroups = (rooms + Room("", AppText.get(R.string.face_no_room))).mapNotNull { room ->
        val inRoom = devices.filter { allowed(it.id) && if (room.id.isEmpty()) it.roomId !in known else it.roomId == room.id }
        val entries = buildList {
            if (room.id in lit && filter in setOf(PickFilter.All, PickFilter.Rooms, PickFilter.Lights) && matches(room.name, AppText.get(R.string.face_pf_lights), AppText.get(R.string.face_room))) {
                val count = roomLights(devices, room.id, allowed).size
                add(roomPick(room.id, room.name, count, RoomIcons.of(room).icon))
            }
            if (filter == PickFilter.All || filter == PickFilter.Climate) climate
                .filter { it.roomId == room.id && allowed(it.id) && matches(it.name, room.name, AppText.get(R.string.face_temperature), AppText.get(R.string.face_pf_climate)) }
                .forEach { add(climatePick(it)) }
            if (filter != PickFilter.Rooms && filter != PickFilter.Scenes) inRoom
                .filter { filter == PickFilter.All || it.kind in filter.kinds }
                .filter { matches(it.name, room.name, it.kind.label) }
                .forEach { add(PickEntry(it.id, it.name, it.kind.label, it.kind)) }
        }
        entries.takeIf { it.isNotEmpty() }?.let { PickGroup("room:${room.id}", room.name, it) }
    }
    val sceneGroup = if (filter == PickFilter.All || filter == PickFilter.Scenes) {
        scenes.filter { allowed(it.id) && matches(it.name, AppText.get(R.string.face_scene)) }
            .map { PickEntry(it.id, it.name, AppText.get(R.string.face_scene), null, it.icon) }
            .takeIf { it.isNotEmpty() }?.let { PickGroup("scenes", AppText.get(R.string.face_pf_scenes), it) }
    } else null
    return roomGroups + listOfNotNull(sceneGroup)
}

/** Einträge, die Filter und Suche gerade zeigen, in Listenreihenfolge. */
internal fun visibleEntries(groups: List<PickGroup>): List<String> = groups.flatMap { g -> g.entries.map { it.entry } }.distinct()

/**
 * „Alle auswählen“ für das, was gerade zu sehen ist: fehlende Einträge kommen in Listenreihenfolge ans Ende,
 * Bestehendes bleibt, wie es ist. Sind schon alle gewählt, wählt derselbe Knopf sie ab.
 */
internal fun toggleAllVisible(selection: List<String>, visible: List<String>): List<String> {
    if (visible.isEmpty()) return selection
    val chosen = selection.toSet()
    return if (visible.all { it in chosen }) selection - visible.toSet() else selection + visible.filter { it !in chosen }
}

/** Raum-Hauptschalter wie auf der Face-Kachel: Raumsymbol, „Raum: Küche“ und „Alle 5 Lichter“. */
internal fun roomPick(roomId: String, name: String, lights: Int, icon: Int = R.drawable.ic_home) = PickEntry(
    roomEntry(roomId), AppText.get(R.string.face_room_named, name), if (lights == 1) AppText.get(R.string.face_one_light) else AppText.get(R.string.face_all_n_lights, lights), DeviceKind.Light, icon,
)

/** Raumklima-Kachel: Sensorname und aktueller Messwert. */
internal fun climatePick(sensor: ClimateSensor) = PickEntry(
    sensor.id, sensor.name,
    AppText.get(R.string.face_temperature_dot) + formatRoomTemp(sensor.temperature) + (sensor.humidity?.let { " · " + formatHumidity(it) } ?: ""),
    DeviceKind.Climate, R.drawable.ic_device_thermostat,
)

/** Name und Untertitel eines gewählten Eintrags für die Liste „Auf dem Face“. */
private fun HomeState.describe(entry: String): PickEntry {
    if (entry.startsWith(RoomEntryPrefix)) {
        val roomId = entry.removePrefix(RoomEntryPrefix)
        val room = rooms.firstOrNull { it.id == roomId }
            ?: return PickEntry(entry, AppText.get(R.string.face_room), AppText.get(R.string.face_unavailable), DeviceKind.Light, R.drawable.ic_home)
        return roomPick(roomId, room.name, roomLights(devices, roomId).size, RoomIcons.of(room).icon)
    }
    device(entry)?.let { return PickEntry(entry, it.name, "${roomName(it.roomId)} · ${it.kind.label}", it.kind) }
    climate(entry)?.let { return climatePick(it).copy(title = AppText.get(R.string.face_climate_colon) + roomName(it.roomId)) }
    scenes.firstOrNull { it.id == entry }?.let { return PickEntry(entry, it.name, AppText.get(R.string.face_scene), null, it.icon) }
    return PickEntry(entry, entry, AppText.get(R.string.face_unavailable), null)
}

/**
 * Geräteauswahl des Home-Faces im Anpassen-Editor: feste Kacheln, Automatisch oder eigene Auswahl, darunter die
 * gewählten Einträge zum Umsortieren und alle Geräte nach Raum mit Filter und Suche. Eine leere eigene Auswahl bleibt leer.
 */
@Composable
fun FaceDevicePicker(
    home: HomeState,
    config: FaceConfig,
    onChange: (FaceConfig) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
) {
    val allowed = remember(home) { { id: String -> home.remote == null || EntityAccess.isAllowed(id) } }
    var filter by remember { mutableStateOf(PickFilter.All) }
    var query by remember { mutableStateOf("") }
    val groups by remember(home, allowed) {
        derivedStateOf { pickerGroups(home.devices, home.rooms, home.scenes, filter, query, allowed, home.climateSensors) }
    }
    // Nur Chips mit Inhalt; „Alle“ immer.
    val filters by remember(home, allowed) {
        derivedStateOf { PickFilter.entries.filter { it == PickFilter.All || pickerGroups(home.devices, home.rooms, home.scenes, it, "", allowed, home.climateSensors).isNotEmpty() } }
    }
    val custom = config.customDevices
    val selection = config.devices
    val chosen = selection.toSet()

    LazyColumn(modifier, state = state, contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item(key = "tiles", contentType = "tiles") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GroupTitle(stringResource(R.string.face_fixed_tiles))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FaceTile.entries.forEach { t ->
                        val shown = config.shows(t)
                        Chip(t.label, shown) { onChange(config.withTile(t, show = !shown)) }
                    }
                }
                Hint(stringResource(R.string.face_fixed_hint))
                Spacer(Modifier.size(6.dp))
                GroupTitle(stringResource(R.string.face_tile_size))
                Segmented(listOf(stringResource(R.string.face_size_large), stringResource(R.string.face_size_compact)), FaceGridRows.indexOf(config.gridRows).coerceAtLeast(0)) { i ->
                    onChange(config.copy(gridRows = FaceGridRows[i]))
                }
                Spacer(Modifier.size(6.dp))
                GroupTitle(stringResource(R.string.face_room_cameras))
                Segmented(listOf(stringResource(R.string.face_on), stringResource(R.string.face_off)), if (config.roomCameras) 0 else 1) { i -> onChange(config.copy(roomCameras = i == 0)) }
                Hint(stringResource(R.string.face_room_camera_hint))
                Hint(if (config.gridRows > FaceRows) stringResource(R.string.face_size_hint_compact) else stringResource(R.string.face_size_hint_large))
                if (config.shows(FaceTile.Calendar)) {
                    Spacer(Modifier.size(6.dp))
                    GroupTitle(stringResource(R.string.face_calendar_nofaces))
                    Segmented(CalendarPrivacy.entries.map { it.label }, config.calendarPrivacy.ordinal) { i ->
                        onChange(config.copy(calendarPrivacy = CalendarPrivacy.entries[i]))
                    }
                    Hint(
                        stringResource(R.string.face_calendar_hint1) +
                            if (config.calendarPrivacy == CalendarPrivacy.Count) stringResource(R.string.face_calendar_count) else stringResource(R.string.face_calendar_lock),
                    )
                }
                Spacer(Modifier.size(6.dp))
                Segmented(listOf(stringResource(R.string.face_automatic), stringResource(R.string.face_custom)), if (custom) 1 else 0) { i -> onChange(config.copy(customDevices = i == 1)) }
                Hint(
                    if (custom) stringResource(R.string.face_custom_hint)
                    else stringResource(R.string.face_auto_hint),
                )
            }
        }
        item(key = "room-icons", contentType = "room-icons") { RoomIconChooser(home, allowed) }
        if (!custom) return@LazyColumn

        item(key = "chosen-title", contentType = "title") { GroupTitle(stringResource(R.string.face_on_face, selection.size)) }
        if (selection.isEmpty()) {
            item(key = "chosen-empty", contentType = "hint") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Hint(stringResource(R.string.face_none_chosen))
                    Chip(stringResource(R.string.face_copy_auto), false) { onChange(config.copy(devices = automaticSelection(home.devices, home.rooms, allowed, home.climateSensors))) }
                }
            }
        }
        itemsIndexed(selection, key = { _, e -> "sel:$e" }, contentType = { _, _ -> "chosen" }) { i, entry ->
            val pick = home.describe(entry)
            PickRow(pick, groupShape(i, selection.lastIndex)) {
                OrderButton(up = true, enabled = i > 0) { onChange(config.copy(devices = moveEntry(selection, entry, -1))) }
                OrderButton(up = false, enabled = i < selection.lastIndex) { onChange(config.copy(devices = moveEntry(selection, entry, 1))) }
                Spacer(Modifier.width(6.dp))
                Toggle(on = true) { onChange(config.copy(devices = selection - entry)) }
            }
        }

        item(key = "filters", contentType = "filters") {
            Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GroupTitle(stringResource(R.string.face_add))
                Field(query, { query = it.take(80) }, stringResource(R.string.face_search_hint), KeyboardType.Text, onDone = {})
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters, key = { it.name }) { f -> Chip(f.label, f == filter) { filter = f } }
                }
                val visible = visibleEntries(groups)
                if (visible.isNotEmpty()) {
                    val all = visible.all { it in chosen }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Chip(if (all) stringResource(R.string.face_deselect_all, visible.size) else stringResource(R.string.face_select_all, visible.count { it !in chosen }), false) {
                            onChange(config.copy(devices = toggleAllVisible(selection, visible)))
                        }
                    }
                }
            }
        }
        if (groups.isEmpty()) {
            item(key = "nothing", contentType = "hint") { Hint(if (query.isBlank()) "Nichts gefunden" else "Nichts gefunden – anderen Suchbegriff versuchen") }
        }
        groups.forEach { group ->
            item(key = "title:${group.key}", contentType = "title") { GroupTitle(group.title) }
            itemsIndexed(group.entries, key = { _, e -> "pick:${group.key}:${e.entry}" }, contentType = { _, _ -> "pick" }) { i, e ->
                PickRow(e, groupShape(i, group.entries.lastIndex)) {
                    Toggle(on = e.entry in chosen) { onChange(config.copy(devices = toggleEntry(selection, e.entry))) }
                }
            }
        }
    }
}

/**
 * Raumsymbole: Jeder Raum mit Lichtern zeigt sein Symbol (Bad, Küche, Flur …). Antippen klappt die Auswahl auf;
 * „Automatisch“ nimmt wieder das Symbol aus Home Assistant oder rät es aus dem Namen. Gilt auf allen Faces.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomIconChooser(home: HomeState, allowed: (String) -> Boolean) {
    val rooms by remember(home, allowed) { derivedStateOf { lightRooms(home.rooms, home.devices, allowed) } }
    if (rooms.isEmpty()) return
    var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupTitle(stringResource(R.string.face_room_icons))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rooms.forEach { room ->
                val icon = RoomIcons.of(room)
                IconChip(icon.icon, room.name, active = open == room.id) { open = if (open == room.id) null else room.id }
            }
        }
        val room = rooms.firstOrNull { it.id == open }
        if (room != null) {
            val chosen = RoomIcons.chosen[room.id]
            val automatic = RoomIcon.resolve(room.name, room.icon, null)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "auto") { IconChip(automatic.icon, stringResource(R.string.face_automatic), active = chosen == null) { RoomIcons.choose(room.id, null) } }
                items(RoomIcon.entries, key = { it.name }) { option ->
                    IconChip(option.icon, option.label, active = chosen == option) { RoomIcons.choose(room.id, option) }
                }
            }
            Hint(stringResource(R.string.face_room_icon_hint, room.name))
        }
    }
}

@Composable
private fun IconChip(@DrawableRes icon: Int, label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (active) HdColors.TileOn else Color.White.copy(alpha = 0.12f))
            .pressable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (active) HdColors.TextOnLight else Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (active) HdColors.TextOnLight else Color.White, maxLines = 1)
    }
}

/** Abgerundete Ecken nur oben am ersten und unten am letzten Eintrag, damit Zeilen wie eine Gruppe aussehen. */
private fun groupShape(index: Int, last: Int): Shape {
    val r = 24.dp
    return SquircleShape(
        topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
        bottomStart = if (index == last) r else 0.dp, bottomEnd = if (index == last) r else 0.dp,
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 6.dp), fontSize = 15.sp, color = HdColors.TextSecondary)
}

@Composable
private fun GroupTitle(title: String) {
    Text(title.uppercase(), Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier
            .clip(CircleShape)
            .background(if (active) HdColors.TileOn else Color.White.copy(alpha = 0.12f))
            .pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (active) HdColors.TextOnLight else Color.White,
    )
}

@Composable
private fun PickRow(entry: PickEntry, shape: Shape, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = 0.09f)).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(SquircleShape(11.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            val icon = entry.icon ?: entry.kind?.icon
            if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = entry.kind?.color ?: Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.subtitle, fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Pfeil zum Umsortieren; am Anfang und Ende der Liste ausgegraut. */
@Composable
private fun OrderButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).then(if (enabled) Modifier.pressable(pressedScale = 0.85f, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = if (up) stringResource(R.string.face_move_forward) else stringResource(R.string.face_move_back),
            tint = Color.White.copy(alpha = if (enabled) 0.9f else 0.25f),
            modifier = Modifier.size(22.dp).rotate(if (up) -90f else 90f),
        )
    }
}

/** Schalter wie in den iOS-Einstellungen. */
@Composable
private fun Toggle(on: Boolean, onClick: () -> Unit) {
    val track by animateColorAsState(if (on) HdColors.Lock else Color.White.copy(alpha = 0.18f), tween(180), label = "toggle")
    val thumb by animateDpAsState(if (on) 22.dp else 2.dp, spring(dampingRatio = 0.7f), label = "thumb")
    Box(
        Modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(track)
            .pressable(pressedScale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = thumb).size(28.dp).clip(CircleShape).background(Color.White))
    }
}
