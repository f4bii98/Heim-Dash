package de.heimdash.ui.recipes

import androidx.compose.ui.res.pluralStringResource
import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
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
import de.heimdash.ui.components.SquircleShape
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
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeParse
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.SegmentedControl
import de.heimdash.ui.components.userMessage
import de.heimdash.data.recipes.VisionReader
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import de.heimdash.ui.theme.Inter

/**
 * Rezepte: Sammlung, Ideen mit HeimDash und Einkaufsliste; dazu Vergleich, Detailseite, Kochmodus und Abschluss. Den Stand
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
                Page.Detail -> RecipeDetailPage()
                Page.Cooking -> CookingPage()
                Page.Finish -> FinishPage()
                Page.Browser -> RecipeBrowserPage()
            }
        }
        Notice(Modifier.align(Alignment.BottomCenter))
        if (settings) RecipeSettings(onClose = { settings = false })
    }
}

private enum class Page { Home, Detail, Cooking, Finish, Browser }

private fun RecipeScreen.page() = when (this) {
    RecipeScreen.Library, RecipeScreen.Shopping -> Page.Home
    RecipeScreen.Detail -> Page.Detail
    RecipeScreen.Cooking -> Page.Cooking
    RecipeScreen.Finish -> Page.Finish
    RecipeScreen.Browser -> Page.Browser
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
    AppScaffold(
        // Mit „Weiterkochen“ wird es oben eng; die Reiter sagen dann genug.
        if (hub.session == null) stringResource(R.string.rec_title) else null,
        leading = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectionChip(stringResource(R.string.rec_cook), hub.screen == RecipeScreen.Library, R.drawable.ic_restaurant) { hub.screen = RecipeScreen.Library }
                val open = de.heimdash.data.ShoppingList.openCount
                SelectionChip(if (open > 0) stringResource(R.string.rec_shopping_open, open) else stringResource(R.string.rec_shopping), hub.screen == RecipeScreen.Shopping, R.drawable.ic_shopping_cart) { hub.screen = RecipeScreen.Shopping }
            }
        },
        actions = {
            hub.session?.let { s ->
                PillButton(stringResource(R.string.rec_keep_cooking), icon = R.drawable.ic_restaurant, color = CookGreen) { hub.screen = RecipeScreen.Cooking }
                Spacer(Modifier.width(10.dp))
            }
            RoundIcon(R.drawable.ic_settings, stringResource(R.string.rec_settings), onClick = onSettings)
            Spacer(Modifier.width(8.dp))
        },
    ) { padding ->
        when (hub.screen) {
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
    // Filter erst ab einer sinnvollen Sammlung, und nur solche, die etwas eingrenzen (nicht jedes Rezept treffen).
    val tags = remember(hub.saved.toList()) {
        val all = hub.saved.size
        if (all < MinRecipesForTags) emptyList()
        else hub.saved.flatMap { it.tags.distinct() }.groupingBy { it }.eachCount().entries
            .filter { it.value in 1 until all }
            .sortedByDescending { it.value }.take(8).map { it.key }
    }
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
        hub.todayPlan()?.let { plan -> item(span = { GridItemSpan(maxLineSpan) }, key = "today") { TodayCard(plan, Modifier.animateItem()) } }
        item(span = { GridItemSpan(maxLineSpan) }, key = "ask") { AskBlock() }
        if (hub.ideas.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "ideas") { IdeasHeader() }
            items(hub.ideas, key = { it.id }) { card -> IdeaTile(card, Modifier.animateItem()) }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "library") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.rec_my_recipes), Modifier.padding(top = 10.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SearchField(query, { query = it }, Modifier.width(320.dp))
                    SegmentedControl(
                        LibrarySection.entries.map { sct ->
                            when (sct) {
                                LibrarySection.All -> stringResource(R.string.rec_all_count, hub.saved.size)
                                LibrarySection.Favorites -> stringResource(R.string.rec_favorites)
                                LibrarySection.History -> stringResource(R.string.rec_cooked)
                            }
                        },
                        selected = section.ordinal,
                        onSelect = { section = LibrarySection.entries[it] },
                    )
                    Spacer(Modifier.weight(1f))
                    PillButton(if (reading) stringResource(R.string.rec_reading) else stringResource(R.string.rec_from_photo), icon = R.drawable.ic_photo_camera, filled = false, color = Color.White, enabled = !reading) { camera = true }
                }
                if (section != LibrarySection.History && tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { t -> SelectionChip(t.replaceFirstChar { it.uppercase() }, tag == t) { tag = if (tag == t) null else t } }
                }
            }
        }
        if (section == LibrarySection.History) {
            if (logs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.rec_none_cooked), Modifier.padding(top = 60.dp), fontSize = 20.sp, color = SoftWhite)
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
                        hub.saved.isEmpty() -> stringResource(R.string.rec_none_saved)
                        section == LibrarySection.Favorites -> stringResource(R.string.rec_none_fav)
                        else -> stringResource(R.string.rec_nothing_found)
                    },
                    Modifier.padding(top = 60.dp), fontSize = 20.sp, color = SoftWhite,
                )
            }
            items(shown, key = { it.id }) { r -> RecipeTile(r, Modifier.animateItem()) { hub.showRecipe(r) } }
        }
    }
    if (camera) CameraCapture(
        stringResource(R.string.rec_photo_title), stringResource(R.string.rec_photo_hint),
        onPhoto = { photo ->
            camera = false
            reading = true
            scope.launch {
                val result = runCatching { hub.readRecipePhoto(photo) }
                reading = false
                result.onSuccess { parsed ->
                    when (parsed) {
                        is RecipeParse.Ok -> hub.showRecipe(parsed.recipe)
                        is RecipeParse.Bad -> hub.notice = AppText.get(R.string.rec_photo_bad)
                    }
                }.onFailure { hub.notice = (it as? VisionReader.Unavailable)?.message ?: userMessage(it, AppText.get(R.string.rec_photo_failed)) }
            }
        },
        onCancel = { camera = false },
    )
}

/** Unter so vielen gespeicherten Rezepten gibt es keine Filter-Chips; dann reicht der Blick auf alle. */
private const val MinRecipesForTags = 6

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
            Modifier.size(96.dp).clip(SquircleShape(20.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(log.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Fact(R.drawable.ic_history, shortDate(log.date) + " · " + pluralStringResource(R.plurals.rec_n_servings, log.servings, log.servings))
            log.rating?.let {
                Spacer(Modifier.height(4.dp))
                StarLine(it)
            }
            if (recipe == null) Text(stringResource(R.string.rec_no_longer_saved), fontSize = 13.sp, color = SoftWhite)
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    Row(modifier.glass(CircleShape).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_search), null, tint = SoftWhite, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(stringResource(R.string.rec_search_hint), fontSize = 17.sp, color = Color.White.copy(alpha = 0.45f))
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
                Modifier.fillMaxWidth().aspectRatio(1.5f).clip(SquircleShape(28.dp, 28.dp, 0.dp, 0.dp)),
            )
            HeartButton(r.favorite, Modifier.align(Alignment.TopEnd).padding(7.dp), size = 42.dp) { RecipeHub.toggleFavorite(r) }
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
                if (cooked != null) Fact(R.drawable.ic_history, stringResource(R.string.rec_cooked_count_last, r.cookedCount, shortDate(cooked)), SoftWhite, 14)
                else if (r.rating == null) Text(r.source.label, fontSize = 14.sp, color = SoftWhite, maxLines = 1)
            }
        }
    }
}

// endregion

// region Start und Vorschläge

private val Refine get() = listOf(
    AppText.get(R.string.rec_ref_faster) to AppText.get(R.string.rec_ref_faster_ask),
    AppText.get(R.string.rec_ref_easier) to AppText.get(R.string.rec_ref_easier_ask),
    AppText.get(R.string.rec_ref_veg) to AppText.get(R.string.rec_ref_veg_ask),
    AppText.get(R.string.rec_ref_mine) to AppText.get(R.string.rec_ref_mine_ask),
    AppText.get(R.string.rec_ref_other) to AppText.get(R.string.rec_ref_other_ask),
)

/** „Heute: Ofen-Lachs“: das vorgemerkte Rezept mit Kochen, Rezept ansehen und Verwerfen. */
@Composable
private fun TodayCard(plan: de.heimdash.data.recipes.TodayPlan, modifier: Modifier) {
    val hub = RecipeHub
    val r = plan.recipe
    val ready = java.time.LocalTime.now().plusMinutes(r.totalMinutes.toLong()).format(RecipeHub.TimeFormat)
    Row(modifier.fillMaxWidth().glass(CardShape).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        FoodPicture(ImageRequest(r.title, r.imageFile, r.imageUrl, r.source.url), Modifier.size(132.dp, 100.dp).clip(SquircleShape(20.dp)))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.rec_today_caps), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = CookGreen, letterSpacing = 1.sp)
            Text(r.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.rec_today_info, minutesLabel(r.totalMinutes), ready, plan.servings), fontSize = 15.sp, color = SoftWhite, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        PillButton(stringResource(R.string.rec_recipe), filled = false, color = Color.White) { hub.showRecipe(r, plan.servings) }
        Spacer(Modifier.width(10.dp))
        PillButton(stringResource(R.string.rec_cook), icon = R.drawable.ic_restaurant, color = CookGreen, big = true) { hub.startCooking(r, plan.servings) }
        Spacer(Modifier.width(10.dp))
        RoundIcon(R.drawable.ic_close, stringResource(R.string.rec_remove_plan), size = 40.dp) { hub.clearToday() }
    }
}

/**
 * „Was koche ich?“ mit zwei Wegen: mit dem, was da ist (Zutaten eintippen, dann Vorschläge mit „fehlt …“), oder
 * einkaufen gehen (Vorschläge ohne Rücksicht auf Vorhandenes). Per Sprache führt HeimDash dasselbe als Gespräch.
 */
@Composable
private fun AskBlock() {
    val hub = RecipeHub
    var withHave by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    fun submit() {
        val items = text.split(',', '\n').flatMap { it.split(Regex("\\bund\\b")) }.map { it.trim() }.filter { it.isNotEmpty() }
        if (items.isEmpty()) return
        hub.setHave(items)
        hub.ask(AppText.get(R.string.rec_ask_have, items.joinToString(", ")))
        withHave = false
    }
    var search by rememberSaveable { mutableStateOf("") }
    fun find() {
        if (search.isBlank()) return
        hub.searchRecipes(search)
        search = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(stringResource(R.string.rec_what_to_cook), Modifier.weight(1f), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
            rememberWakePhrase()?.let { Text(stringResource(R.string.rec_or_say_cook, it), fontSize = 15.sp, color = SoftWhite, maxLines = 1) }
        }
        // Weiß man schon, was es geben soll: echte Rezepte im Netz suchen, die Seite öffnen und als Rezept übernehmen.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FieldBox(search, { search = it }, stringResource(R.string.rec_web_search_hint), Modifier.weight(1f), size = 19, onDone = ::find)
            PillButton(stringResource(R.string.rec_search), icon = R.drawable.ic_search, enabled = search.isNotBlank(), onClick = ::find)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            WayTile(stringResource(R.string.rec_way_have), stringResource(R.string.rec_way_have_sub), R.drawable.ic_eco, withHave, Modifier.weight(1f)) { withHave = !withHave }
            WayTile(stringResource(R.string.rec_way_shop), stringResource(R.string.rec_way_shop_sub), R.drawable.ic_shopping_cart, false, Modifier.weight(1f)) {
                hub.setHave(emptyList())
                hub.ask(AppText.get(R.string.rec_ask_shop))
            }
        }
        if (withHave) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FieldBox(text, { text = it }, stringResource(R.string.rec_have_hint_example), Modifier.weight(1f), size = 19, onDone = ::submit)
            PillButton(stringResource(R.string.rec_suggestions), icon = R.drawable.ic_sparkle, enabled = text.isNotBlank(), onClick = ::submit)
        }
        val have = hub.activeHave()
        if (have.isNotEmpty() && !withHave) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.rec_have_list, have.joinToString(", ")), Modifier.weight(1f, fill = false), fontSize = 16.sp, color = SoftWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
            PillButton(stringResource(R.string.rec_forget), filled = false, color = Color.White) { hub.setHave(emptyList()) }
        }
    }
}

@Composable
private fun WayTile(title: String, hint: String, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(104.dp).clip(SquircleShape(26.dp))
            .background(Brush.linearGradient(listOf(RecipeAccent.copy(alpha = if (active) 0.75f else 0.5f), RecipeAccentDark.copy(alpha = 0.35f))))
            .border(if (active) 2.dp else 1.dp, Color.White.copy(alpha = if (active) 0.7f else 0.18f), SquircleShape(26.dp))
            .pressable(pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(18.dp))
        Column {
            Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(hint, fontSize = 15.sp, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun IdeasHeader() {
    val hub = RecipeHub
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rec_suggestions), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            PillButton(stringResource(R.string.rec_hide), filled = false, color = Color.White) { hub.showIdeas(emptyList(), null) }
        }
        hub.ideaQuestion?.let { q ->
            Row(
                Modifier.fillMaxWidth().clip(SquircleShape(22.dp)).background(RecipeAccent.copy(alpha = 0.18f)).padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_sparkle), null, tint = RecipeAccent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(q, fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Medium)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Refine.forEach { (label, prompt) -> SelectionChip(label, false) { hub.ask(prompt) } }
        }
    }
}

/** Vorschlagskarte: Bild, Herkunft, Titel, Zeit; mit genannten Zutaten „Alles da“ oder was fehlt. */
@Composable
private fun IdeaTile(card: IdeaCard, modifier: Modifier) {
    val hub = RecipeHub
    val loading = hub.loadingIdea == card.id
    val number = hub.ideas.indexOf(card) + 1
    val missing = hub.missingFor(card)
    Column(
        modifier.glass(CardShape)
            .pressable(pressedScale = 0.97f) { hub.choose(card) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.5f)) {
            FoodPicture(
                ImageRequest(card.title, card.imageFile, card.imageUrl, card.sourceUrl),
                Modifier.fillMaxSize().clip(SquircleShape(28.dp, 28.dp, 0.dp, 0.dp)),
            )
            Text(
                "$number", Modifier.align(Alignment.TopStart).padding(12.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(top = 5.dp),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            RoundIcon(R.drawable.ic_close, stringResource(R.string.rec_dismiss_idea), Modifier.align(Alignment.TopEnd).padding(6.dp), size = 42.dp, color = Color.Black.copy(alpha = 0.45f)) { hub.dismiss(card) }
            if (missing != null) Text(
                when {
                    missing.isEmpty() -> stringResource(R.string.rec_all_there)
                    missing.size <= 2 -> stringResource(R.string.rec_missing_list, missing.joinToString(", "))
                    else -> stringResource(R.string.rec_missing_count, missing.size)
                },
                Modifier.align(Alignment.BottomStart).padding(12.dp).clip(CircleShape)
                    .background(if (missing.isEmpty()) CookGreen else Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp),
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (missing.isEmpty()) Color(0xFF0B2A12) else OvenOrange, maxLines = 1,
            )
            if (loading) Box(Modifier.fillMaxSize().clip(SquircleShape(28.dp, 28.dp, 0.dp, 0.dp)).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.rec_writing), fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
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
                card.minutes?.let { Fact(R.drawable.ic_schedule, minutesLabel(it) + (card.activeMinutes?.let { a -> AppText.get(R.string.rec_active_minutes, a) } ?: "")) }
                Difficulty(card.difficulty)
            }
        }
    }
}

// endregion

