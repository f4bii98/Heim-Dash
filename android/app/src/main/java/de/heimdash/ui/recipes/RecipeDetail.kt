package de.heimdash.ui.recipes

import androidx.compose.ui.res.pluralStringResource
import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.Attention
import de.heimdash.data.recipes.CookingPlanner
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.data.recipes.shortDate
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.AppChromeInsets
import de.heimdash.ui.components.softEdges
import androidx.compose.ui.platform.LocalDensity
import de.heimdash.ui.components.glass
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Ein Rezept vor dem Kochen, aufgebaut wie bei Apple: Zuerst nur das Foto im Vollbild mit Titel, Eckdaten und zwei
 * Knöpfen („Zutaten“, „Kochen starten“). Wer weiterscrollt, findet darunter Zutaten zum Abhaken, „Wann essen wir?“,
 * Fragen an HeimDash und die Schritte.
 */
@Composable
fun RecipeDetailPage() {
    val hub = RecipeHub
    val recipe = hub.shown ?: return run { hub.screen = RecipeScreen.Library }
    var editing by remember { mutableStateOf(false) }
    var timeline by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    BackHandler {
        when {
            editing -> editing = false
            sheet -> sheet = false
            else -> hub.closeDetail()
        }
    }
    val scope = rememberCoroutineScope()
    val factor = hub.shownServings.toDouble() / recipe.servings.coerceAtLeast(1)
    val plan = remember(recipe) { CookingPlanner.plan(recipe.steps) }
    val cooked = hub.cooked(recipe.id)
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = maxHeight
            val scroll = rememberScrollState()
            val density = LocalDensity.current
            val headerPx = with(density) { AppChromeInsets.Header.toPx() }
            val heroPx = with(density) { viewport.toPx() }
            val fadePx = with(density) { 36.dp.toPx() }
            Column(
                Modifier
                    .fillMaxSize()
                    // Sobald der Inhalt unter dem Foto den Kopf erreicht, läuft er weich hinter Knöpfe und Uhr aus.
                    .softEdges(
                        top = { headerPx },
                        bottom = 24.dp,
                        strength = { ((scroll.value - (heroPx - headerPx)) / fadePx).coerceIn(0f, 1f) },
                    )
                    .verticalScroll(scroll),
            ) {
                Hero(recipe, plan.totalMinutes, Modifier.fillMaxWidth().height(viewport), onIngredients = { sheet = true })
                Row(Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 32.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(0.42f)) {
                        if (cooked.isNotEmpty() || recipe.rating != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                recipe.rating?.let { StarLine(it, 17.dp) }
                                if (cooked.isNotEmpty()) Fact(
                                    R.drawable.ic_history,
                                    stringResource(R.string.rec_cooked_last, cooked.size, shortDate(cooked.first().date)), SoftWhite, 15,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        recipe.notes?.let {
                            Text(stringResource(R.string.rec_note, it), fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(bottom = 16.dp).clip(SquircleShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).padding(14.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionHeading(stringResource(R.string.rec_have_everything), Modifier.weight(1f))
                            ServingsStepper(hub.shownServings, { hub.shownServings = it })
                        }
                        Text(stringResource(R.string.rec_have_hint), fontSize = 15.sp, color = SoftWhite)
                        Spacer(Modifier.height(10.dp))
                        IngredientChecklist(recipe, factor, Modifier.fillMaxWidth().glass(SquircleShape(24.dp)).padding(vertical = 8.dp))
                        Spacer(Modifier.height(14.dp))
                        CheckActions(recipe, hub.shownServings)
                    }
                    Column(Modifier.weight(0.58f)) {
                        PlanAhead(recipe, plan.totalMinutes)
                        Spacer(Modifier.height(14.dp))
                        AskPanel(listOf(stringResource(R.string.rec_q_prepare), stringResource(R.string.rec_q_side), stringResource(R.string.rec_q_veg), stringResource(R.string.rec_q_wine)))
                        Spacer(Modifier.height(22.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionHeading(stringResource(R.string.rec_steps), Modifier.weight(1f))
                            IconAction(R.drawable.ic_schedule, stringResource(R.string.rec_schedule), active = timeline) { timeline = !timeline }
                        }
                        if (timeline) {
                            Timeline(recipe, plan, nowMinute = null, progress = emptyMap(), Modifier.fillMaxWidth().glass(SquircleShape(24.dp)).padding(16.dp))
                            Spacer(Modifier.height(10.dp))
                        }
                        recipe.steps.forEachIndexed { n, s ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                                Text("${n + 1}", Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(top = 6.dp), fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    TimedText(s.text, fontSize = 18.sp, lineHeight = 25.sp)
                                    Spacer(Modifier.height(5.dp))
                                    Fact(R.drawable.ic_schedule, minutesLabel(s.minutes), SoftWhite, 14)
                                }
                            }
                        }
                        if (cooked.size > 1) {
                            Spacer(Modifier.height(18.dp))
                            SectionHeading(stringResource(R.string.rec_cooked))
                            Text(cooked.take(8).joinToString("  ·  ") { shortDate(it.date) + (it.rating?.let { r -> " " + "★".repeat(r) } ?: "") }, fontSize = 15.sp, color = SoftWhite)
                        }
                    }
                }
            }
        }
        AppHeader(
            null,
            leading = {
                PillButton(
                    if (hub.ideas.isNotEmpty() && !recipe.saved) stringResource(R.string.rec_ideas) else stringResource(R.string.rec_title),
                    icon = R.drawable.ic_chevron_left, filled = false, color = Color.White,
                ) { hub.closeDetail() }
            },
            actions = {
                HeartButton(recipe.favorite, color = Color.Black.copy(alpha = 0.35f)) { hub.toggleFavorite(recipe) }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_bookmark, if (recipe.saved) stringResource(R.string.rec_saved) else stringResource(R.string.rec_save), active = recipe.saved) {
                    if (recipe.saved) {
                        hub.delete(recipe.id)
                        hub.notice = AppText.get(R.string.rec_removed_from_mine)
                    } else {
                        hub.save(recipe)
                        hub.notice = AppText.get(R.string.rec_saved_to_mine)
                    }
                }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_edit, stringResource(R.string.rec_edit)) { editing = true }
                Spacer(Modifier.width(8.dp))
            },
        )
        if (sheet) IngredientSheet(recipe, hub.shownServings, { hub.shownServings = it }, onClose = { sheet = false })
        if (editing) RecipeEditor(recipe, onClose = { editing = false })
    }
}

/** Foto im Vollbild, unten abgedunkelt; darauf Titel, Eckdaten und die zwei Knöpfe. */
@Composable
private fun Hero(recipe: Recipe, totalMinutes: Int, modifier: Modifier, onIngredients: () -> Unit) {
    val hub = RecipeHub
    Box(modifier) {
        FoodPicture(ImageRequest(recipe.title, recipe.imageFile, recipe.imageUrl, recipe.source.url), Modifier.fillMaxSize())
        // Oben für die Kopfleiste, unten für die Schrift: weiche Verläufe statt einer harten Kante.
        Box(Modifier.fillMaxWidth().height(160.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, end = 48.dp, bottom = 40.dp)) {
            Text(recipe.title, fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            val facts = listOfNotNull(
                recipe.source.label,
                minutesLabel(totalMinutes),
                pluralStringResource(R.plurals.rec_n_servings, hub.shownServings, hub.shownServings),
                when (recipe.difficulty) { 1 -> "einfach"; 2 -> "mittel"; else -> "aufwendig" },
            )
            Text(facts.joinToString("  ·  "), fontSize = 19.sp, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PillButton(stringResource(R.string.rec_ingredients), icon = R.drawable.ic_list, color = Color.White, filled = false, big = true, onClick = onIngredients)
                PillButton(stringResource(R.string.rec_start_cooking), icon = R.drawable.ic_restaurant, color = CookGreen, big = true) { hub.startCooking(recipe, hub.shownServings) }
            }
        }
    }
}

/** „Jetzt anfangen → fertig um …“ oder umgekehrt: Wann essen wir, wann muss ich anfangen? Mit Erinnerung. */
@Composable
private fun PlanAhead(recipe: Recipe, total: Int) {
    var eatAt by remember(recipe.id) { mutableStateOf<LocalTime?>(null) }
    val now = LocalTime.now()
    val readyNow = now.plusMinutes(total.toLong())
    Column(Modifier.fillMaxWidth().glass(SquircleShape(24.dp)).padding(20.dp)) {
        val target = eatAt
        if (target == null) {
            Text(stringResource(R.string.rec_done_at, readyNow.format(RecipeHub.TimeFormat)), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(stringResource(R.string.rec_if_start_now, minutesLabel(total)), fontSize = 16.sp, color = SoftWhite)
            Spacer(Modifier.height(12.dp))
            PillButton(stringResource(R.string.rec_eat_later), filled = false, color = Color.White) {
                // Auf die nächste Viertelstunde nach „jetzt fertig“ runden.
                val m = readyNow.truncatedTo(ChronoUnit.MINUTES)
                eatAt = m.plusMinutes(((15 - m.minute % 15) % 15).toLong() + 15)
            }
        } else {
            val start = target.minusMinutes(total.toLong())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.rec_eat_at, target.format(RecipeHub.TimeFormat)), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (start.isBefore(now)) stringResource(R.string.rec_too_late, minutesLabel(total))
                        else stringResource(R.string.rec_start_at, start.format(RecipeHub.TimeFormat)),
                        fontSize = 17.sp, color = if (start.isBefore(now)) OvenOrange else SoftWhite,
                    )
                }
                RoundIcon(null, stringResource(R.string.rec_15_earlier), text = "−") { eatAt = target.minusMinutes(15).takeIf { !it.isBefore(readyNow.minusMinutes(1)) } ?: target }
                Spacer(Modifier.width(8.dp))
                RoundIcon(null, stringResource(R.string.rec_15_later), text = "+") { eatAt = target.plusMinutes(15) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!start.isBefore(now)) PillButton("Um ${start.format(RecipeHub.TimeFormat)} erinnern", icon = R.drawable.ic_timer) {
                    val wait = Duration.between(LocalDateTime.now(), LocalDateTime.now().with(start))
                    if (!wait.isNegative && !wait.isZero) {
                        RecipeHub.remind(wait, recipe.title)
                        RecipeHub.notice = AppText.get(R.string.rec_reminder_set, start.format(RecipeHub.TimeFormat))
                    }
                }
                PillButton(stringResource(R.string.rec_now), filled = false, color = Color.White) { eatAt = null }
            }
        }
    }
}
