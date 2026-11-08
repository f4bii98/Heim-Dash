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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import de.heimdash.ui.components.SelectableEntityRow
import de.heimdash.ui.components.SelectionCheck
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.icon
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Welche Geräte aus Home Assistant dieses Tablet sehen und steuern darf – dieselbe Liste in der Einrichtung
 * und unter Einstellungen → Home Assistant. Räume mit Schalter (ganz, teilweise, nicht), aufklappbar bis zur
 * einzelnen Entität; darüber Suche, Typ-Chips und Schnellaktionen. Jede Änderung gilt sofort (siehe [EntityAccess]).
 *
 * Alles ist eine einzige durchgehende Liste (Suche, Chips, Räume, Geräte), damit auch ein aufgeklappter Raum
 * die volle Höhe zum Scrollen hat. Braucht eine begrenzte Höhe, also nicht in einem `verticalScroll` verwenden.
 * [contentPadding] lässt z. B. oben Platz für einen Kopfbereich, unter dem die Liste durchläuft.
 */
@Composable
fun EntityAccessEditor(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 12.dp),
) {
    val catalog = HomeAssistant.accessCatalog
    if (catalog == null) {
        Box(modifier.fillMaxWidth().padding(contentPadding).padding(24.dp), contentAlignment = Alignment.Center) {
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
    val presentTypes = remember(catalog, showAll) { AccessType.entries.filter { t -> (showAll || t.listed) && catalog.entries.any { it.type == t } } }
    val counted = remember(catalog, showAll) { catalog.entries.filter { showAll || it.shownByDefault } }
    val allowedCount = remember(counted, rules) { counted.count { rules.allows(it.id, catalog.areaOf(it.id)) } }

    // Änderungen lesen die Regeln erst beim Antippen, damit gemerkte Rückrufe nie mit altem Stand arbeiten.
    val edit = remember { { change: (AccessRules) -> AccessRules -> EntityAccess.update(change(EntityAccess.rules.value)) } }
    val onEntity = remember(catalog) { { id: String, on: Boolean -> edit { AccessEdits.setEntity(it, catalog, id, on) } } }
    val onEntries = remember(catalog) { { entries: List<AccessEntry>, on: Boolean -> edit { AccessEdits.setAll(it, catalog, entries, on) } } }
    val onWholeRoom = remember(catalog) { { area: String, on: Boolean -> edit { AccessEdits.setWholeRoom(it, catalog, area, on) } } }

    // Jeder Raum ist eine eigene Karte: Kopf oben gerundet, Einträge darunter, der letzte unten gerundet.
    LazyColumn(modifier, state = state, contentPadding = contentPadding) {
        item(key = "_search", contentType = "search") {
            Box(Modifier.padding(bottom = 14.dp)) {
                Field(query, { query = it.take(80) }, "Suchen nach Name oder Entity-ID", KeyboardType.Text, onDone = {})
            }
        }
        item(key = "_chips", contentType = "chips") {
            LazyRow(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "_all") { SelectionChip("Alle Typen", types.isEmpty()) { types = emptySet() } }
                items(presentTypes, key = { it.name }) { t ->
                    SelectionChip(t.label, t in types, icon = t.icon()) { types = if (t in types) types - t else types + t }
                }
                item(key = "_hidden") { SelectionChip("Alle anzeigen", showAll, icon = R.drawable.ic_visibility) { showAll = !showAll } }
            }
        }
        item(key = "_summary", contentType = "summary") {
            Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$allowedCount von ${counted.size} ausgewählt", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (!rules.configured) "Noch keine Auswahl – das Tablet sieht alles." else if (showAll) "Alle Typen, auch Sensoren und Verstecktes" else "Geräte, Temperatur und Bewegungsmelder",
                        fontSize = 14.sp,
                        color = HdColors.TextSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val shown = groups.flatMap { it.entries }
                    SelectionChip("Alle", false) { onEntries(shown, true) }
                    SelectionChip("Keine", false) { onEntries(shown, false) }
                    SelectionChip("Empfohlen", false) { EntityAccess.update(catalog.recommended()) }
                }
            }
        }
        if (groups.isEmpty()) {
            item(key = "_empty", contentType = "empty") {
                Text("Nichts gefunden.", fontSize = 17.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(8.dp))
            }
        }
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
                        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp),
                    )
                }
            }
            floor = room.floor
            val isArea = room.id != AccessCatalog.NoRoom
            val whole = isArea && room.id in rules.areas
            val selected = group.entries.count { rules.allows(it.id, catalog.areaOf(it.id)) }
            val all = selected == group.entries.size
            val open = query.isNotBlank() || expanded[room.id] == true
            item(key = "room:${room.id}", contentType = "room") {
                RoomHeader(
                    name = room.name,
                    count = "$selected von ${group.entries.size} ausgewählt" + if (whole) " · ganzer Raum" else "",
                    checked = all,
                    open = open,
                    onOpen = { expanded[room.id] = !open },
                    // Antippen wählt alle an; sind schon alle gewählt, alle ab.
                    onToggle = { onEntries(group.entries, !all) },
                )
            }
            if (open) {
                if (isArea) {
                    item(key = "whole:${room.id}", contentType = "whole") {
                        Box(Modifier.background(CardFill)) {
                            SelectableEntityRow(R.drawable.ic_home, "Auch künftige Geräte in diesem Raum", "Neue Geräte aus Home Assistant automatisch freigeben", whole, { onWholeRoom(room.id, !whole) })
                        }
                    }
                }
                items(group.entries, key = { it.id }, contentType = { "entry" }) { e ->
                    EntryRow(e, rules.allows(e.id, catalog.areaOf(e.id)), last = e === group.entries.last(), onToggle = onEntity)
                }
            }
            item(key = "gap:${room.id}", contentType = "gap") { Spacer(Modifier.height(10.dp)) }
        }
    }
}

private val CardFill = Color.White.copy(alpha = 0.08f)

@Composable
private fun RoomHeader(name: String, count: String, checked: Boolean, open: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val shape = if (open) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp) else RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CardFill).pressable(pressedScale = 0.99f, onClick = onOpen).padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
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
            Text(name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count, fontSize = 14.sp, color = HdColors.TextSecondary)
        }
        Box(Modifier.clip(CircleShape).pressable(onClick = onToggle).padding(10.dp)) { SelectionCheck(checked, 30.dp) }
    }
}

@Composable
private fun EntryRow(entry: AccessEntry, checked: Boolean, last: Boolean, onToggle: (String, Boolean) -> Unit) {
    val shape = if (last) RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp) else RoundedCornerShape(0.dp)
    Box(Modifier.clip(shape).background(CardFill).padding(bottom = if (last) 6.dp else 0.dp)) {
        SelectableEntityRow(
            icon = entry.type.icon(),
            name = entry.name,
            detail = listOfNotNull(entry.deviceName, entry.id).joinToString(" · "),
            checked = checked,
            onClick = { onToggle(entry.id, !checked) },
            dimmed = entry.secondary,
        )
    }
}

/** Kurzfassung für die Einstellungen, z. B. „42 von 1.380 freigegeben“. */
internal fun accessSummary(): String {
    val catalog = HomeAssistant.accessCatalog
    if (!EntityAccess.configured) return "Noch keine Auswahl – alle Geräte sichtbar"
    if (catalog == null) return "${EntityAccess.rules.value.entities.size} Entitäten freigegeben"
    val visible = catalog.entries.filter { it.shownByDefault }
    val allowed = visible.count { EntityAccess.isAllowed(it.id) }
    return "$allowed von ${visible.size} freigegeben"
}
