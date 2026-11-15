package de.heimdash.ui.recipes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.CookLog
import de.heimdash.data.recipes.IdeaCard
import de.heimdash.data.recipes.historyGroups
import de.heimdash.data.recipes.shortDate
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.Pantry
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeParse
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.Urgency
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import de.heimdash.ui.theme.Inter

/**
 * Rezepte: Sammlung, Ideen mit HeimDash, Vorrat; dazu Vergleich, Detailseite, Kochmodus und Abschluss. Den Stand
 * teilt sie mit Sprache und KI über [RecipeHub].
 */
@Composable
fun RecipesApp(modifier: Modifier = Modifier) {
    val hub = RecipeHub
    var settings by remember { mutableStateOf(false) }
    // Nur solange die App zu sehen ist, landen KI-Antworten als Zwischenfragen im Rezept.
    androidx.compose.runtime.DisposableEffect(Unit) {
        hub.visible = true
        onDispose { hub.visible = false }
    }
    ShoppingSync()
    Box(modifier.fillMaxSize()) {
        AnimatedContent(
            hub.screen.page(),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) },
            label = "recipes",
        ) { page ->
            when (page) {
                Page.Home -> HomeTabs(onSettings = { settings = true })
                Page.Compare -> ComparePage()
                Page.Detail -> RecipeDetailPage()
                Page.Cooking -> CookingPage()
                Page.Finish -> FinishPage()
            }
        }
        Notice(Modifier.align(Alignment.BottomCenter))
        if (settings) RecipeSettings(onClose = { settings = false })
    }
}

private enum class Page { Home, Compare, Detail, Cooking, Finish }

private fun RecipeScreen.page() = when (this) {
    RecipeScreen.Library, RecipeScreen.Ideas, RecipeScreen.Pantry, RecipeScreen.Shopping -> Page.Home
    RecipeScreen.Compare -> Page.Compare
    RecipeScreen.Detail -> Page.Detail
    RecipeScreen.Cooking -> Page.Cooking
    RecipeScreen.Finish -> Page.Finish
}

/** Kurzer Hinweis unten, verschwindet nach ein paar Sekunden. */
@Composable
private fun Notice(modifier: Modifier) {
    val text = RecipeHub.notice
    LaunchedEffect(text) {
        if (text != null) {
            delay(3500)
            RecipeHub.notice = null
        }
    }
    AnimatedVisibility(text != null, modifier.padding(bottom = 36.dp), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
        Text(
            text.orEmpty(), Modifier.clip(CircleShape).background(Color(0xEE2C2C2E)).padding(horizontal = 24.dp, vertical = 14.dp),
            fontSize = 17.sp, color = Color.White,
        )
    }
}

@Composable
private fun HomeTabs(onSettings: () -> Unit) {
    val hub = RecipeHub
    val urgent = hub.pantry.count { Pantry.urgency(it, LocalDate.now()) == Urgency.Today }
    AppScaffold(
        // Mit „Weiterkochen“ wird es oben eng; die Reiter sagen dann genug.
        if (hub.session == null) "Rezepte" else null,
        leading = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectionChip("Meine Rezepte", hub.screen == RecipeScreen.Library, R.drawable.ic_bookmark) { hub.screen = RecipeScreen.Library }
                SelectionChip(if (hub.ideas.isEmpty()) "Ideen" else "Ideen · ${hub.ideas.size}", hub.screen == RecipeScreen.Ideas, R.drawable.ic_sparkle) { hub.screen = RecipeScreen.Ideas }
                SelectionChip(if (urgent > 0) "Vorrat · $urgent bald weg" else "Vorrat", hub.screen == RecipeScreen.Pantry, R.drawable.ic_receipt) { hub.screen = RecipeScreen.Pantry }
                val open = de.heimdash.data.ShoppingList.openCount
                SelectionChip(if (open > 0) "Einkaufsliste · $open" else "Einkaufsliste", hub.screen == RecipeScreen.Shopping, R.drawable.ic_shopping_cart) { hub.screen = RecipeScreen.Shopping }
            }
        },
        actions = {
            hub.session?.let { s ->
                PillButton("Weiterkochen", icon = R.drawable.ic_restaurant, color = CookGreen) { hub.screen = RecipeScreen.Cooking }
                Spacer(Modifier.width(10.dp))
            }
            PillButton("Was koche ich heute?", icon = R.drawable.ic_sparkle) {
                hub.screen = RecipeScreen.Ideas
                hub.ask("Was koche ich heute? Zeig mir passende Ideen.")
            }
            Spacer(Modifier.width(10.dp))
            RoundIcon(R.drawable.ic_settings, onClick = onSettings)
            Spacer(Modifier.width(8.dp))
        },
    ) { padding ->
        when (hub.screen) {
            RecipeScreen.Ideas -> IdeasPage(padding)
            RecipeScreen.Pantry -> PantryPage(padding)
            RecipeScreen.Shopping -> ShoppingPage(padding)
            else -> LibraryPage(padding)
        }
    }
}

// region Meine Rezepte

@Composable
private fun LibraryPage(padding: PaddingValues) {
    val hub = RecipeHub
    var query by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var section by rememberSaveable { mutableStateOf(LibrarySection.All) }
    var camera by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tags = remember(hub.saved.toList()) { hub.saved.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key } }
    val shown = hub.saved.filter { r ->
        (query.isBlank() || r.title.contains(query, true) || r.ingredients.any { it.name.contains(query, true) } || r.tags.any { it.contains(query, true) }) &&
            (tag == null || tag in r.tags) && (section != LibrarySection.Favorites || r.favorite)
    }.sortedByDescending { it.favorite }
    val logs = hub.history.filter { query.isBlank() || it.title.contains(query, true) }
    LazyVerticalGrid(
        GridCells.Adaptive(300.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SearchField(query, { query = it }, Modifier.width(320.dp))
                    LibrarySection.entries.forEach { sct ->
                        SelectionChip(
                            when (sct) {
                                LibrarySection.All -> "Alle · ${hub.saved.size}"
                                LibrarySection.Favorites -> "Favoriten"
                                LibrarySection.History -> "Gekocht"
                            },
                            section == sct, sct.icon,
                        ) { section = sct }
                    }
                    Spacer(Modifier.weight(1f))
                    PillButton(if (reading) "Wird gelesen …" else "Vom Foto", icon = R.drawable.ic_photo_camera, filled = false, color = Color.White, enabled = !reading) { camera = true }
                }
                if (section != LibrarySection.History && tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { t -> SelectionChip(t.replaceFirstChar { it.uppercase() }, tag == t) { tag = if (tag == t) null else t } }
                }
            }
        }
        if (section == LibrarySection.History) {
            if (logs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Noch nichts gekocht. Nach dem Kochen steht hier, was es wann gab.", Modifier.padding(top = 60.dp), fontSize = 20.sp, color = SoftWhite)
            }
            historyGroups(logs).forEach { (label, group) ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "h_$label") {
                    Text(label, Modifier.padding(top = 6.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                items(group, key = { it.id }) { log -> HistoryTile(log, Modifier.animateItem()) { hub.openLog(log) } }
            }
        } else {
            if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    when {
                        hub.saved.isEmpty() -> "Noch keine Rezepte. Frag HeimDash nach Ideen oder sag: „Speichere mein Rezept …“ und erzähl es in einem Stück."
                        section == LibrarySection.Favorites -> "Noch keine Favoriten. Tipp auf das Herz eines Rezepts."
                        else -> "Nichts gefunden"
                    },
                    Modifier.padding(top = 60.dp), fontSize = 20.sp, color = SoftWhite,
                )
            }
            items(shown, key = { it.id }) { r -> RecipeTile(r, Modifier.animateItem()) { hub.showRecipe(r) } }
        }
    }
    if (camera) CameraCapture(
        "Rezept fotografieren", "Kochbuchseite oder Zettel gut lesbar ins Bild halten",
        onPhoto = { photo ->
            camera = false
            reading = true
            scope.launch {
                val result = runCatching { hub.readRecipePhoto(photo) }
                reading = false
                result.onSuccess { parsed ->
                    when (parsed) {
                        is RecipeParse.Ok -> hub.showRecipe(parsed.recipe)
                        is RecipeParse.Bad -> hub.notice = "Auf dem Foto war kein vollständiges Rezept zu erkennen"
                    }
                }.onFailure { hub.notice = it.message ?: "Das Foto ließ sich nicht lesen" }
            }
        },
        onCancel = { camera = false },
    )
}

private enum class LibrarySection(val icon: Int) {
    All(R.drawable.ic_bookmark),
    Favorites(R.drawable.ic_favorite),
    History(R.drawable.ic_history),
}

/** Ein Kochtag im Verlauf: Bild, Titel, Datum, Bewertung. */
@Composable
private fun HistoryTile(log: CookLog, modifier: Modifier, onClick: () -> Unit) {
    val hub = RecipeHub
    val recipe = hub.recipe(log.recipeId) ?: log.recipe
    Row(modifier.glass(CardShape).pressable(pressedScale = 0.97f, onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FoodPicture(
            ImageRequest(log.title, log.imageFile ?: recipe?.imageFile, recipe?.imageUrl, recipe?.source?.url),
            Modifier.size(96.dp).clip(RoundedCornerShape(20.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(log.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Fact(R.drawable.ic_history, "${shortDate(log.date)} · ${log.servings} ${if (log.servings == 1) "Portion" else "Portionen"}")
            log.rating?.let {
                Spacer(Modifier.height(4.dp))
                StarLine(it)
            }
            if (recipe == null) Text("nicht mehr gespeichert", fontSize = 13.sp, color = SoftWhite)
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    Row(modifier.glass(CircleShape).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_search), null, tint = SoftWhite, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Suchen: Titel, Zutat …", fontSize = 17.sp, color = Color.White.copy(alpha = 0.45f))
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = Inter, fontSize = 17.sp, color = Color.White), cursorBrush = SolidColor(RecipeAccent), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RecipeTile(r: Recipe, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.glass(CardShape).pressable(pressedScale = 0.97f, onClick = onClick)) {
        Box {
            FoodPicture(
                ImageRequest(r.title, r.imageFile, r.imageUrl, r.source.url),
                Modifier.fillMaxWidth().aspectRatio(1.5f).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
            )
            HeartButton(r.favorite, Modifier.align(Alignment.TopEnd).padding(10.dp), size = 42.dp) { RecipeHub.toggleFavorite(r) }
        }
        Column(Modifier.padding(18.dp)) {
            Text(r.title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Fact(R.drawable.ic_schedule, minutesLabel(r.totalMinutes))
                Difficulty(r.difficulty)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                r.rating?.let { StarLine(it, 14.dp) }
                val cooked = r.lastCooked
                if (cooked != null) Fact(R.drawable.ic_history, "${r.cookedCount}× · zuletzt ${shortDate(cooked)}", SoftWhite, 14)
                else if (r.rating == null) Text(r.source.label, fontSize = 14.sp, color = SoftWhite, maxLines = 1)
            }
        }
    }
}

// endregion

// region Ideen

private val Moods = listOf(
    "Schnell & einfach" to "Zeig mir schnelle, einfache Ideen unter 30 Minuten.",
    "Etwas Deftiges" to "Ich hab Lust auf etwas Deftiges. Zeig mir Ideen.",
    "Leicht & frisch" to "Ich hab Lust auf etwas Leichtes und Frisches.",
    "Vegetarisch" to "Zeig mir vegetarische Ideen.",
    "Aus dem Vorrat" to "Was kann ich mit meinem Vorrat kochen? Bevorzuge, was bald weg muss.",
    "Aus meinen Rezepten" to "Schlag mir etwas aus meinen gespeicherten Rezepten vor, am liebsten was ich länger nicht gekocht habe.",
    "Was Neues" to "Überrasch mich mit etwas Neuem, das ich noch nie gekocht habe. Such im Netz nach echten Rezepten mit Bild.",
    "Für Gäste" to "Ich bekomme Gäste. Zeig mir Ideen, die gut ankommen und sich vorbereiten lassen.",
)

private val MoodIcons = listOf(
    R.drawable.ic_bolt, R.drawable.ic_flame, R.drawable.ic_wb_sunny, R.drawable.ic_eco,
    R.drawable.ic_receipt, R.drawable.ic_bookmark, R.drawable.ic_sparkle, R.drawable.ic_person,
)

private val Refine = listOf(
    "Schneller" to "Andere Ideen, aber schneller.",
    "Weniger Aufwand" to "Andere Ideen mit weniger Aufwand und weniger Zutaten.",
    "Mehr Gemüse" to "Andere Ideen mit mehr Gemüse.",
    "Ganz andere" to "Zeig mir ganz andere Ideen.",
)

@Composable
private fun IdeasPage(padding: PaddingValues) {
    val hub = RecipeHub
    val today = LocalDate.now()
    Box(Modifier.fillMaxSize()) {
        if (hub.ideas.isEmpty()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text("Worauf hast du Lust?", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(10.dp))
                Text("Tipp eine Stimmung an oder sag einfach: „Hey Jarvis, was koche ich heute?“", fontSize = 19.sp, color = SoftWhite)
                Spacer(Modifier.height(36.dp))
                MoodGrid { hub.ask(it) }
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(270.dp),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 90.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        hub.ideaQuestion?.let { q ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(RecipeAccent.copy(alpha = 0.18f)).padding(horizontal = 22.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painterResource(R.drawable.ic_sparkle), null, tint = RecipeAccent, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(q, fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Medium)
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Refine.forEach { (label, prompt) -> SelectionChip(label, false) { hub.ask(prompt) } }
                            Moods.take(5).forEach { (label, prompt) -> SelectionChip(label, false) { hub.ask(prompt) } }
                        }
                    }
                }
                items(hub.ideas, key = { it.id }) { card ->
                    IdeaTile(card, today, Modifier.animateItem())
                }
            }
            AnimatedVisibility(
                hub.picked.size >= 2, Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp),
                enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
            ) {
                PillButton("${hub.picked.size} Ideen vergleichen", icon = R.drawable.ic_favorite, big = true) {
                    hub.compareIdeas(hub.ideas.filter { it.id in hub.picked })
                }
            }
        }
    }
}

@Composable
private fun MoodGrid(onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Moods.zip(MoodIcons).chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { (mood, icon) ->
                    val (label, prompt) = mood
                    Box(
                        Modifier.size(210.dp, 120.dp).clip(RoundedCornerShape(26.dp))
                            .background(Brush.linearGradient(listOf(RecipeAccent.copy(alpha = 0.55f), RecipeAccentDark.copy(alpha = 0.35f))))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(26.dp))
                            .pressable(pressedScale = 0.94f) { onPick(prompt) }
                            .padding(18.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        Icon(painterResource(icon), null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.TopStart).size(30.dp))
                        Text(label, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun IdeaTile(card: IdeaCard, today: LocalDate, modifier: Modifier) {
    val hub = RecipeHub
    val picked = card.id in hub.picked
    val loading = hub.loadingIdea == card.id
    val number = hub.ideas.indexOf(card) + 1
    Column(
        modifier.glass(CardShape)
            .then(if (picked) Modifier.border(3.dp, RecipeAccent, CardShape) else Modifier)
            .pressable(pressedScale = 0.97f) { hub.choose(card) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f)) {
            FoodPicture(
                ImageRequest(card.title, card.imageFile, card.imageUrl, card.sourceUrl),
                Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
            )
            Text(
                "$number", Modifier.align(Alignment.TopStart).padding(12.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(top = 5.dp),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Row(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundIcon(R.drawable.ic_favorite, size = 42.dp, color = if (picked) RecipeAccent else Color.Black.copy(alpha = 0.45f), tint = Color.White) { hub.togglePick(card) }
                RoundIcon(R.drawable.ic_close, size = 42.dp, color = Color.Black.copy(alpha = 0.45f)) { hub.dismiss(card) }
            }
            if (loading) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Text("Rezept wird geschrieben …", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.padding(16.dp)) {
            Text(card.origin.label.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RecipeAccent, letterSpacing = 1.sp)
            Spacer(Modifier.height(4.dp))
            Text(card.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            card.summary?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 15.sp, color = SoftWhite, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                card.minutes?.let { Fact(R.drawable.ic_schedule, minutesLabel(it) + (card.activeMinutes?.let { a -> " · $a aktiv" } ?: "")) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Difficulty(card.difficulty)
                card.ingredientCount?.let { Text("$it Zutaten", fontSize = 15.sp, color = SoftWhite, fontWeight = FontWeight.Medium) }
            }
            if (card.mainIngredients.isNotEmpty() && hub.pantry.isNotEmpty()) {
                val have = Pantry.available(card.mainIngredients, hub.pantry)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (have.size == card.mainIngredients.size) "Alles Wichtige da" else "${have.size} von ${card.mainIngredients.size} im Vorrat",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (have.size == card.mainIngredients.size) CookGreen else SoftWhite,
                )
            }
        }
    }
}

// endregion

// region Vergleich

@Composable
private fun ComparePage() {
    val hub = RecipeHub
    BackHandler { hub.screen = RecipeScreen.Ideas }
    val now = java.time.LocalTime.now()
    Box(Modifier.fillMaxSize()) {
        AppHeader("Vergleich", leading = { PillButton("‹ Ideen", filled = false, color = Color.White) { hub.screen = RecipeScreen.Ideas } })
        Row(
            Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 96.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            hub.compare.forEach { card ->
                Column(Modifier.weight(1f).fillMaxHeight().glass(CardShape)) {
                    FoodPicture(
                        ImageRequest(card.title, card.imageFile, card.imageUrl, card.sourceUrl),
                        Modifier.fillMaxWidth().aspectRatio(1.45f).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    )
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
                        Text(card.origin.label.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RecipeAccent, letterSpacing = 1.sp)
                        Text(card.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        card.summary?.let { Text(it, fontSize = 16.sp, color = SoftWhite, modifier = Modifier.padding(top = 4.dp)) }
                        Spacer(Modifier.height(14.dp))
                        card.minutes?.let { m ->
                            Fact(R.drawable.ic_schedule, minutesLabel(m), Color.White, 17)
                            Text("fertig um ${now.plusMinutes(m.toLong()).format(RecipeHub.TimeFormat)}, wenn du jetzt anfängst", fontSize = 15.sp, color = SoftWhite)
                            Spacer(Modifier.height(10.dp))
                        }
                        Difficulty(card.difficulty, Color.White)
                        card.ingredientCount?.let { Text("$it Zutaten", fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(top = 8.dp)) }
                        if (card.mainIngredients.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            card.mainIngredients.forEach { name ->
                                val have = hub.pantry.any { Pantry.matches(it.name, name) }
                                Text((if (have) "✓ " else "· ") + name, fontSize = 16.sp, color = if (have) CookGreen else SoftWhite)
                            }
                        }
                    }
                    PillButton(
                        if (hub.loadingIdea == card.id) "Wird geschrieben …" else "Das nehme ich", Modifier.fillMaxWidth().padding(16.dp),
                        icon = R.drawable.ic_check, big = true,
                    ) { hub.choose(card) }
                }
            }
        }
    }
}

// endregion
