package de.heimdash.ui.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.FoodCategory
import de.heimdash.data.recipes.ImageMode
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.Pantry
import de.heimdash.data.recipes.PantryItem
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeImages
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.Urgency
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.SelectionCheck
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.launch
import java.time.LocalDate

// region Abschluss

/** Nach dem Kochen: Wie war's? Foto, Notiz, speichern, Vorrat austragen. */
@Composable
fun FinishPage() {
    val hub = RecipeHub
    val session = hub.finished ?: return run { hub.screen = RecipeScreen.Library }
    val recipe = session.recipe
    val known = hub.recipe(recipe.id) != null
    var rating by remember { mutableStateOf(recipe.rating ?: 0) }
    var notes by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<String?>(null) }
    var keep by remember { mutableStateOf(true) }
    var usePantry by remember { mutableStateOf(hub.pantry.isNotEmpty()) }
    var camera by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        AppHeader("Guten Appetit!")
        Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 96.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(0.45f)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(28.dp))) {
                    FoodPicture(ImageRequest(recipe.title, photo ?: recipe.imageFile, recipe.imageUrl, recipe.source.url, generate = false), Modifier.fillMaxSize())
                    PillButton(if (photo == null) "Foto vom Essen" else "Neues Foto", Modifier.align(Alignment.BottomEnd).padding(14.dp), icon = R.drawable.ic_photo_camera) { camera = true }
                }
                Spacer(Modifier.height(14.dp))
                Text(recipe.title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Column(Modifier.weight(0.55f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionHeading("Wie war's?")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    (1..5).forEach { n ->
                        Icon(
                            painterResource(R.drawable.ic_star), "$n Sterne", tint = if (n <= rating) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.size(58.dp).pressable(pressedScale = 0.85f) { rating = n },
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                SectionHeading("Notiz fürs nächste Mal")
                Box(Modifier.fillMaxWidth().height(110.dp).glass(RoundedCornerShape(20.dp)).padding(16.dp)) {
                    if (notes.isEmpty()) Text("z. B. weniger Salz, 5 Minuten länger im Ofen", fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
                    BasicTextField(notes, { notes = it.take(300) }, textStyle = TextStyle(fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(18.dp))
                if (!known) ToggleRow("In „Meine Rezepte“ speichern", keep) { keep = it }
                if (hub.pantry.isNotEmpty()) ToggleRow("Verwendete Zutaten aus dem Vorrat austragen", usePantry) { usePantry = it }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton("Fertig", icon = R.drawable.ic_check, color = CookGreen, big = true) {
                        hub.completeFinish(rating.takeIf { it > 0 }, notes, photo, keep, usePantry)
                        hub.notice = if (keep || known) "Gespeichert" else "Erledigt"
                    }
                    PillButton("Überspringen", filled = false, color = Color.White, big = true) {
                        hub.completeFinish(null, null, null, keep = false, usePantry = false)
                    }
                }
            }
        }
        if (camera) CameraCapture("Foto vom Essen", "Das wird das Bild des Rezepts", onPhoto = { bitmap ->
            camera = false
            scope.launch { photo = RecipeImages.savePhoto(bitmap, recipe.title) }
        }, onCancel = { camera = false })
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).pressable(pressedScale = 0.99f) { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionCheck(checked)
        Spacer(Modifier.width(14.dp))
        Text(label, fontSize = 18.sp, color = Color.White)
    }
}

// endregion

// region Vorrat

/** Was da ist und was bald weg muss; Einkäufe per Kassenbon-Foto oder von Hand. */
@Composable
fun PantryPage(padding: PaddingValues) {
    val hub = RecipeHub
    val today = LocalDate.now()
    val scope = rememberCoroutineScope()
    var camera by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<PantryItem>?>(null) }
    var unchecked by remember { mutableStateOf(setOf<String>()) }
    var adding by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(FoodCategory.Vegetables) }
    val groups = Pantry.sorted(hub.pantry).groupBy { Pantry.urgency(it, today) }

    Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        LazyColumn(Modifier.weight(0.6f).fillMaxHeight(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hub.pantry.isEmpty()) item {
                Text("Der Vorrat ist leer. Scanne einen Kassenbon oder trag etwas ein, dann schlägt HeimDash Rezepte vor, die das Vorhandene verwerten.", fontSize = 19.sp, color = SoftWhite, modifier = Modifier.padding(top = 30.dp))
            }
            Urgency.entries.forEach { u ->
                val items = groups[u].orEmpty()
                if (items.isNotEmpty()) {
                    item(key = u.name) { Text(u.label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (u == Urgency.Today) OvenOrange else Color.White, modifier = Modifier.padding(top = 10.dp)) }
                    items(items, key = { it.id }) { item -> PantryRow(item, today, Modifier.animateItem()) }
                }
            }
        }
        Column(Modifier.weight(0.4f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = padding.calculateTopPadding(), bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(22.dp)) {
                Text("Einkauf eintragen", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Kassenbon fotografieren oder den digitalen Bon aus der Lidl-, REWE- oder Aldi-App auf einem zweiten Gerät zeigen.", fontSize = 15.sp, color = SoftWhite, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(14.dp))
                PillButton(if (reading) "Bon wird gelesen …" else "Kassenbon scannen", Modifier.fillMaxWidth(), icon = R.drawable.ic_receipt, big = true, enabled = !reading) { camera = true }
                if (hub.vision?.available == false) Text("Dafür braucht HeimDash einen OpenAI- oder Anthropic-Schlüssel in den KI-Einstellungen.", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(top = 8.dp))
            }
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(22.dp)) {
                Text("Von Hand", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                    if (adding.isEmpty()) Text("z. B. Zucchini", fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
                    BasicTextField(adding, { adding = it.take(40) }, singleLine = true, textStyle = TextStyle(fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FoodCategory.entries.forEach { c -> SelectionChip(c.label, c == category) { category = c } }
                }
                Spacer(Modifier.height(12.dp))
                PillButton("Hinzufügen", icon = R.drawable.ic_add, enabled = adding.isNotBlank()) {
                    hub.addPantry(listOf(PantryItem(hub.newId("p"), adding.trim(), null, category, today, today.plusDays(category.days.toLong()))))
                    adding = ""
                }
            }
            if (hub.pantry.isNotEmpty()) PillButton("Was koche ich damit?", Modifier.fillMaxWidth(), icon = R.drawable.ic_sparkle, big = true) {
                hub.screen = RecipeScreen.Ideas
                hub.ask("Was kann ich mit meinem Vorrat kochen? Bevorzuge, was bald weg muss.")
            }
        }
    }

    if (camera) CameraCapture("Kassenbon", "Den ganzen Bon gerade und gut beleuchtet ins Bild halten", onPhoto = { bitmap ->
        camera = false
        reading = true
        scope.launch {
            runCatching { hub.readReceipt(bitmap) }
                .onSuccess { items ->
                    if (items.isEmpty()) hub.notice = "Auf dem Bon waren keine Lebensmittel zu erkennen"
                    else { preview = items; unchecked = emptySet() }
                }
                .onFailure { hub.notice = it.message ?: "Der Bon ließ sich nicht lesen" }
            reading = false
        }
    }, onCancel = { camera = false })

    preview?.let { items ->
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(680.dp).fillMaxHeight(0.86f).glass(RoundedCornerShape(32.dp)).padding(26.dp)) {
                Text("${items.size} Artikel erkannt" + (items.firstOrNull()?.store?.let { " · $it" } ?: ""), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Haltbarkeit ist geschätzt; du kannst sie danach im Vorrat anpassen.", fontSize = 15.sp, color = SoftWhite)
                Spacer(Modifier.height(14.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(items, key = { it.id }) { item ->
                        val on = item.id !in unchecked
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable(pressedScale = 0.99f) { unchecked = if (on) unchecked + item.id else unchecked - item.id }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SelectionCheck(on, 26.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name + (item.quantity?.let { " · $it" } ?: ""), fontSize = 18.sp, color = Color.White)
                                Text("${item.category.label} · hält ca. ${item.daysLeft(today)} Tage", fontSize = 14.sp, color = SoftWhite)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton("${items.size - unchecked.size} übernehmen", icon = R.drawable.ic_check, color = CookGreen, big = true) {
                        hub.addPantry(items.filter { it.id !in unchecked })
                        hub.notice = "Vorrat aktualisiert"
                        preview = null
                    }
                    PillButton("Verwerfen", filled = false, color = Color.White, big = true) { preview = null }
                }
            }
        }
    }
}

@Composable
private fun PantryRow(item: PantryItem, today: LocalDate, modifier: Modifier) {
    val hub = RecipeHub
    val days = item.daysLeft(today)
    val color = when (Pantry.urgency(item, today)) { Urgency.Today -> OvenOrange; Urgency.Soon -> Color(0xFFFFD60A); Urgency.Later -> SoftWhite }
    Row(modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.name + (item.quantity?.let { " · $it" } ?: ""), fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.Medium)
            Text(listOfNotNull(item.category.label, item.store, "gekauft ${item.bought.dayOfMonth}.${item.bought.monthValue}.").joinToString(" · "), fontSize = 13.sp, color = SoftWhite)
        }
        Text(
            when { days < 0 -> "abgelaufen"; days == 0L -> "heute"; days == 1L -> "morgen"; else -> "noch $days Tage" },
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color,
        )
        Spacer(Modifier.width(12.dp))
        RoundIcon(null, text = "+", size = 38.dp) { hub.shiftPantry(item.id, 2) }
        Spacer(Modifier.width(8.dp))
        RoundIcon(R.drawable.ic_check, size = 38.dp, color = CookGreen.copy(alpha = 0.25f), tint = CookGreen) { hub.removePantry(item.id) }
    }
}

// endregion

// region Einstellungen

@Composable
fun RecipeSettings(onClose: () -> Unit) {
    val hub = RecipeHub
    var likes by remember { mutableStateOf(hub.prefs.likes) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f) { hub.updatePrefs(hub.prefs.copy(likes = likes)); onClose() }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(640.dp).glass(RoundedCornerShape(32.dp)).pressable(pressedScale = 1f) {}.padding(28.dp)) {
            Text("Rezepte einstellen", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(20.dp))
            Text("Standardportionen", fontSize = 18.sp, color = SoftWhite)
            Spacer(Modifier.height(8.dp))
            ServingsStepper(hub.prefs.servings, { hub.updatePrefs(hub.prefs.copy(servings = it)); hub.shownServings = it })
            Spacer(Modifier.height(20.dp))
            Text("Symbolbilder erzeugen (OpenAI, ca. 1 Cent pro Bild)", fontSize = 18.sp, color = SoftWhite)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageMode.entries.forEach { m -> SelectionChip(m.label, hub.prefs.imageMode == m) { hub.updatePrefs(hub.prefs.copy(imageMode = m)) } }
            }
            Spacer(Modifier.height(20.dp))
            Text("Vorlieben und Abneigungen für HeimDash", fontSize = 18.sp, color = SoftWhite)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f)).padding(16.dp)) {
                if (likes.isEmpty()) Text("z. B. keine Pilze, unter der Woche vegetarisch, gern scharf", fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
                BasicTextField(likes, { likes = it.take(300) }, textStyle = TextStyle(fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(20.dp))
            PillButton("Fertig", Modifier.align(Alignment.End), color = CookGreen) {
                hub.updatePrefs(hub.prefs.copy(likes = likes))
                onClose()
            }
        }
    }
}

// endregion
