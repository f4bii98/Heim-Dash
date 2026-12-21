package de.heimdash.ui.recipes

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Aisle
import de.heimdash.data.ShoppingAisles
import de.heimdash.data.ShoppingList
import de.heimdash.data.TodoEntry
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.HomeAssistant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Die Einkaufsliste aus Home Assistant zum Ansehen und Abhaken: offene Einträge nach Laden-Bereich in Karten, damit
 * man im Laden der Reihe nach gehen kann; erledigte eingeklappt am Ende. Große Zeilen, damit es auch mit nassen Händen
 * klappt. Änderungen vom iPhone kommen über [ShoppingSync] an.
 */
@Composable
fun ShoppingPage(padding: PaddingValues) {
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf("") }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val entries = ShoppingList.entries
    val groups = remember(entries) {
        entries.filter { !it.done }
            .groupBy { ShoppingAisles.of(it.summary) }
            .toSortedMap(compareBy { it.ordinal })
            .map { (aisle, items) -> aisle to items.sortedBy { ShoppingList.plain(it.summary).lowercase(Locale.getDefault()) } }
    }
    val done = entries.filter { it.done }
    fun submit() {
        val items = adding.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            .map { it.replaceFirstChar { c -> c.titlecase(Locale.getDefault()) } }
        if (items.isEmpty()) return
        adding = ""
        scope.launch {
            runCatching { ShoppingList.add(items) }.onFailure {
                RecipeHub.notice = (it as? de.heimdash.data.ShoppingUnavailable)?.message
                    ?: de.heimdash.ui.components.userMessage(it, AppText.get(R.string.rec_list_no_answer))
            }
        }
    }

    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Adaptive(340.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 30.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalItemSpacing = 22.dp,
    ) {
        item(span = StaggeredGridItemSpan.FullLine, key = "top") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FieldBox(adding, { adding = it }, stringResource(R.string.rec_add_hint), Modifier.width(420.dp), size = 18, onDone = ::submit)
                    PillButton(stringResource(R.string.rec_add), icon = R.drawable.ic_add, enabled = adding.isNotBlank(), onClick = ::submit)
                    Spacer(Modifier.weight(1f))
                    ShoppingList.shownName?.let { Text(stringResource(R.string.rec_list_named, it), fontSize = 15.sp, color = SoftWhite, maxLines = 1) }
                    RoundIcon(R.drawable.ic_sync, stringResource(R.string.rec_list_refresh)) { scope.launch { ShoppingList.refresh() } }
                }
                rememberWakePhrase()?.let { Text(stringResource(R.string.rec_or_say_butter, it), fontSize = 15.sp, color = SoftWhite) }
                ShoppingList.problem?.let { ProblemBox(it) }
            }
        }
        if (groups.isEmpty() && ShoppingList.problem == null) item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
            Text(
                if (ShoppingList.loading && ShoppingList.shownName == null) stringResource(R.string.rec_loading) else stringResource(R.string.rec_all_bought),
                Modifier.padding(top = 50.dp), fontSize = 22.sp, color = SoftWhite,
            )
        }
        items(groups, key = { it.first.name }) { (aisle, items) ->
            AisleCard(aisle.label, aisleColor(aisle), items, Modifier.animateItem()) { entry -> scope.launch { ShoppingList.setDone(entry, true) } }
        }
        if (done.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine, key = "done") {
            Column(Modifier.fillMaxWidth().animateItem()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(
                        stringResource(R.string.rec_done_count, done.size), icon = if (showDone) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
                        filled = false, color = Color.White,
                    ) { showDone = !showDone }
                    PillButton(stringResource(R.string.rec_clear_done), icon = R.drawable.ic_delete, filled = false, color = Color.White) { scope.launch { ShoppingList.clearDone() } }
                }
                if (showDone) {
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.fillMaxWidth().glass(CardShape).padding(vertical = 6.dp)) {
                        done.sortedBy { it.summary.lowercase(Locale.getDefault()) }.forEach { entry ->
                            EntryRow(entry) { scope.launch { ShoppingList.setDone(entry, false) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AisleCard(label: String, color: Color, items: List<TodoEntry>, modifier: Modifier, onDone: (TodoEntry) -> Unit) {
    Column(modifier.glass(CardShape).padding(vertical = 8.dp)) {
        Row(Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text(label, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("${items.size}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = SoftWhite)
        }
        items.forEach { entry -> EntryRow(entry) { onDone(entry) } }
    }
}

/** Ganze Zeile antippen hakt ab bzw. öffnet wieder. */
@Composable
private fun EntryRow(entry: TodoEntry, onToggle: () -> Unit) {
    val tint by animateColorAsState(if (entry.done) Color.White.copy(alpha = 0.45f) else Color.White, label = "entry")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).pressable(pressedScale = 0.98f, onClick = onToggle).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fill by animateColorAsState(if (entry.done) Color.White else Color.Transparent, label = "check")
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(fill).border(2.dp, Color.White.copy(alpha = if (entry.done) 1f else 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (entry.done) Icon(painterResource(R.drawable.ic_check), null, tint = Color(0xFF1C1C1E), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                ShoppingList.plain(entry.summary), fontSize = 20.sp, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textDecoration = if (entry.done) TextDecoration.LineThrough else null,
            )
            ShoppingList.note(entry.summary)?.let { Text(stringResource(R.string.rec_for, it), fontSize = 14.sp, color = SoftWhite, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun ProblemBox(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(20.dp)).background(RecipeAccentDark.copy(alpha = 0.28f)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_shopping_cart), null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 17.sp, color = Color.White)
    }
}

private fun aisleColor(aisle: Aisle): Color = when (aisle) {
    Aisle.Produce -> CookGreen
    Aisle.Bakery -> Color(0xFFD9A066)
    Aisle.Dairy -> StoveBlue
    Aisle.MeatFish -> RecipeAccent
    Aisle.Pantry -> OvenOrange
    Aisle.Breakfast -> Color(0xFFBF8AFF)
    Aisle.Drinks -> Color(0xFF5E9BFF)
    Aisle.Frozen -> Color(0xFFA8E6FF)
    Aisle.Household -> Color(0xFFFF8AC6)
    Aisle.Other -> SoftWhite
}

/**
 * Hält [ShoppingList.entries] aktuell, solange die Rezepte-App offen ist: einmal beim Öffnen (auch für die Zahl am
 * Reiter) und immer, wenn Home Assistant meldet, dass sich die Liste geändert hat.
 */
@Composable
fun ShoppingSync() {
    LaunchedEffect(Unit) {
        ShoppingList.refresh()
        HomeAssistant.todoChanges.filter { ShoppingList.concerns(it) }.collect {
            delay(300)
            ShoppingList.refresh()
        }
    }
}
