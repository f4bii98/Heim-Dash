package de.heimdash.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AccessCatalog
import de.heimdash.data.AccessEdits
import de.heimdash.data.AccessEntry
import de.heimdash.data.AccessGroup
import de.heimdash.data.AccessRules
import de.heimdash.data.AccessType
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeAssistant
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Welche Geräte aus Home Assistant dieses Tablet sehen und steuern darf – dieselbe Liste in der Einrichtung
 * und unter Einstellungen → Home Assistant. Räume mit Schalter (ganz, teilweise, nicht), aufklappbar bis zur
 * einzelnen Entität; darüber Suche, Typ-Chips und Schnellaktionen. Jede Änderung gilt sofort (siehe [EntityAccess]).
 *
 * Braucht eine begrenzte Höhe (die Liste scrollt selbst), also nicht in einem `verticalScroll` verwenden.
 */
@Composable
fun EntityAccessEditor(modifier: Modifier = Modifier) {
    val catalog = HomeAssistant.accessCatalog
    if (catalog == null) {
        Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                if (HomeAssistant.configured) "Geräte werden aus Home Assistant geladen …" else "Verbinde zuerst Home Assistant.",
                fontSize = 18.sp,
                color = HdColors.TextSecondary,
            )
        }
        return
    }
    val rules by EntityAccess.rules.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var types by remember { mutableStateOf(emptySet<AccessType>()) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }

    // Filtern im Hintergrund; Häkchen ändern nur die Regeln, nicht die gefilterte Liste.
    val groups by produceState(emptyList<AccessGroup>(), catalog, query, types, showAll) {
        value = withContext(Dispatchers.Default) { catalog.filter(query, types, showAll) }
    }
    val presentTypes = remember(catalog) { AccessType.entries.filter { t -> catalog.entries.any { it.type == t } } }
    val counted = remember(catalog, showAll) { catalog.entries.filter { showAll || !it.secondary } }
    val allowedCount = remember(counted, rules) { counted.count { rules.allows(it.id, catalog.areaOf(it.id)) } }

    // Änderungen lesen die Regeln erst beim Antippen, damit gemerkte Rückrufe nie mit altem Stand arbeiten.
    val edit = remember { { change: (AccessRules) -> AccessRules -> EntityAccess.update(change(EntityAccess.rules.value)) } }
    val onEntity = remember(catalog) { { id: String, on: Boolean -> edit { AccessEdits.setEntity(it, catalog, id, on) } } }
    val onEntries = remember(catalog) { { entries: List<AccessEntry>, on: Boolean -> edit { AccessEdits.setAll(it, catalog, entries, on) } } }
    val onWholeRoom = remember(catalog) { { area: String, on: Boolean -> edit { AccessEdits.setWholeRoom(it, catalog, area, on) } } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$allowedCount von ${counted.size} freigegeben", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                if (!rules.configured) Text("Noch keine Auswahl – das Tablet sieht alles.", fontSize = 15.sp, color = HdColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shown = groups.flatMap { it.entries }
                AccessChip("Alle", false) { onEntries(shown, true) }
                AccessChip("Keine", false) { onEntries(shown, false) }
                AccessChip("Empfohlen", false) { EntityAccess.update(catalog.recommended()) }
            }
        }
        Field(query, { query = it.take(80) }, "Suchen nach Name oder Entity-ID", KeyboardType.Text, onDone = {})
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "_all") { AccessChip("Alle Typen", types.isEmpty()) { types = emptySet() } }
            items(presentTypes, key = { it.name }) { t ->
                AccessChip(t.label, t in types) { types = if (t in types) types - t else types + t }
            }
            item(key = "_hidden") { AccessChip("Alle anzeigen", showAll, icon = R.drawable.ic_visibility) { showAll = !showAll } }
        }
        if (groups.isEmpty()) {
            Text("Nichts gefunden.", fontSize = 17.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.06f)),
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            var floor: String? = null
            groups.forEach { group ->
                val room = group.room
                if (room.floor != null && room.floor != floor) {
                    val label = room.floor
                    item(key = "floor:$label", contentType = "floor") {
                        Text(
                            label.uppercase(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = HdColors.TextSecondary,
                            modifier = Modifier.padding(start = 22.dp, top = 14.dp, bottom = 4.dp),
                        )
                    }
                }
                floor = room.floor
                val isArea = room.id != AccessCatalog.NoRoom
                val whole = isArea && room.id in rules.areas
                val selected = group.entries.count { rules.allows(it.id, catalog.areaOf(it.id)) }
                val open = query.isNotBlank() || expanded[room.id] == true
                item(key = "room:${room.id}", contentType = "room") {
                    RoomRow(
                        name = room.name,
                        subtitle = "$selected von ${group.entries.size}" + if (whole) " · ganzer Raum" else "",
                        state = when (selected) {
                            0 -> ToggleableState.Off
                            group.entries.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        },
                        open = open,
                        onOpen = { expanded[room.id] = !open },
                        onToggle = { onEntries(group.entries, selected < group.entries.size) },
                    )
                }
                if (open) {
                    if (isArea) {
                        item(key = "whole:${room.id}", contentType = "whole") {
                            WholeRoomRow(whole) { onWholeRoom(room.id, !whole) }
                        }
                    }
                    items(group.entries, key = { it.id }, contentType = { "entry" }) { e ->
                        EntryRow(e, rules.allows(e.id, catalog.areaOf(e.id)), onEntity)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomRow(name: String, subtitle: String, state: ToggleableState, open: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.99f, onClick = onOpen).padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
            contentDescription = if (open) "Zuklappen" else "Aufklappen",
            tint = HdColors.TextSecondary,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 14.sp, color = HdColors.TextSecondary)
        }
        Box(Modifier.clip(CircleShape).pressable(onClick = onToggle).padding(10.dp)) { AccessCheck(state) }
    }
}

@Composable
private fun WholeRoomRow(on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.99f, onClick = onToggle).padding(start = 56.dp, end = 22.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Raum komplett freigeben", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text("Auch Geräte, die später in Home Assistant dazukommen", fontSize = 14.sp, color = HdColors.TextSecondary)
        }
        AccessCheck(if (on) ToggleableState.On else ToggleableState.Off, size = 24)
    }
}

@Composable
private fun EntryRow(entry: AccessEntry, checked: Boolean, onToggle: (String, Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.99f, onClick = { onToggle(entry.id, !checked) }).padding(start = 56.dp, end = 22.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (entry.secondary) HdColors.TextSecondary else Color.White,
            )
            Text(
                listOfNotNull(entry.deviceName, entry.id).joinToString(" · "),
                fontSize = 13.sp,
                color = HdColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        AccessCheck(if (checked) ToggleableState.On else ToggleableState.Off, size = 24)
    }
}

/** Rundes Häkchen wie bei iOS; [ToggleableState.Indeterminate] als Strich für „teilweise“. */
@Composable
private fun AccessCheck(state: ToggleableState, size: Int = 28) {
    val on = state != ToggleableState.Off
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (on) SetupBlue else Color.White.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            ToggleableState.On -> Icon(painterResource(R.drawable.ic_check), contentDescription = "Freigegeben", tint = Color.White, modifier = Modifier.size((size * 0.7f).dp))
            ToggleableState.Indeterminate -> Box(Modifier.width((size * 0.45f).dp).height(3.dp).clip(CircleShape).background(Color.White))
            ToggleableState.Off -> Unit
        }
    }
}

@Composable
private fun AccessChip(label: String, active: Boolean, icon: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (active) HdColors.TileOn else Color.White.copy(alpha = 0.12f))
            .pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (active) HdColors.TextOnLight else Color.White
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Kurzfassung für die Einstellungen, z. B. „42 von 1.380 freigegeben“. */
internal fun accessSummary(): String {
    val catalog = HomeAssistant.accessCatalog
    if (!EntityAccess.configured) return "Noch keine Auswahl – alle Geräte sichtbar"
    if (catalog == null) return "${EntityAccess.rules.value.entities.size} Entitäten freigegeben"
    val visible = catalog.entries.filter { !it.secondary }
    val allowed = visible.count { EntityAccess.isAllowed(it.id) }
    return "$allowed von ${visible.size} freigegeben"
}
