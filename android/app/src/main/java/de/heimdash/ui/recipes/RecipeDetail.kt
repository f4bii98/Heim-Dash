package de.heimdash.ui.recipes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.Attention
import de.heimdash.data.recipes.CookingPlanner
import de.heimdash.data.recipes.ImageMode
import de.heimdash.data.recipes.ImageRequest
import de.heimdash.data.recipes.Pantry
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.data.recipes.shortDate
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.glass
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Ein Rezept vor dem Kochen: Bild, Zutaten mit Vorrat, Schritte, „Wann essen wir?“ und Fragen an HeimDash. */
@Composable
fun RecipeDetailPage() {
    val hub = RecipeHub
    val recipe = hub.shown ?: return run { hub.screen = RecipeScreen.Library }
    var editing by remember { mutableStateOf(false) }
    var timeline by remember { mutableStateOf(false) }
    BackHandler { if (editing) editing = false else hub.closeDetail() }
    val scope = rememberCoroutineScope()
    val factor = hub.shownServings.toDouble() / recipe.servings.coerceAtLeast(1)
    val plan = remember(recipe) { CookingPlanner.plan(recipe.steps) }
    val cooked = hub.cooked(recipe.id)
    Box(Modifier.fillMaxSize()) {
        AppHeader(
            null,
            leading = { PillButton(if (hub.ideas.isNotEmpty() && !recipe.saved) "‹ Ideen" else "‹ Rezepte", filled = false, color = Color.White) { hub.closeDetail() } },
            actions = {
                HeartButton(recipe.favorite, color = Color.White.copy(alpha = 0.14f)) { hub.toggleFavorite(recipe) }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_bookmark, if (recipe.saved) "Gespeichert" else "Speichern", active = recipe.saved) {
                    if (recipe.saved) {
                        hub.delete(recipe.id)
                        hub.notice = "Aus „Meine Rezepte“ entfernt"
                    } else {
                        hub.save(recipe)
                        hub.notice = "In „Meine Rezepte“ gespeichert"
                    }
                }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_edit, "Ändern") { editing = true }
                Spacer(Modifier.width(10.dp))
                PillButton("Kochen starten", icon = R.drawable.ic_restaurant, color = CookGreen) { hub.startCooking(recipe, hub.shownServings) }
                Spacer(Modifier.width(8.dp))
            },
        )
        Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 92.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
                FoodPicture(
                    ImageRequest(recipe.title, recipe.imageFile, recipe.imageUrl, recipe.source.url, generate = hub.prefs.imageMode != ImageMode.Off),
                    Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(28.dp)),
                )
                Spacer(Modifier.height(18.dp))
                Text(recipe.source.label.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RecipeAccent, letterSpacing = 1.sp)
                Text(recipe.title, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 36.sp)
                recipe.summary?.let { Text(it, fontSize = 17.sp, color = SoftWhite, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Fact(R.drawable.ic_schedule, "${minutesLabel(plan.totalMinutes)} · ${recipe.activeMinutes} aktiv", Color.White, 16)
                    Difficulty(recipe.difficulty, Color.White)
                    recipe.resources.forEach { Fact(resourceIcon(it), it.label, resourceColor(it), 16) }
                }
                if (cooked.isNotEmpty() || recipe.rating != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        recipe.rating?.let { StarLine(it, 17.dp) }
                        if (cooked.isNotEmpty()) Fact(
                            R.drawable.ic_history,
                            "${cooked.size}× gekocht · zuletzt ${shortDate(cooked.first().date)}", SoftWhite, 15,
                        )
                    }
                }
                recipe.notes?.let {
                    Text("Notiz: $it", fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).padding(14.dp))
                }
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionHeading("Zutaten", Modifier.weight(1f))
                    ServingsStepper(hub.shownServings, { hub.shownServings = it })
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(vertical = 8.dp)) {
                    var group: String? = null
                    recipe.ingredients.forEach { i ->
                        if (i.group != group) {
                            group = i.group
                            i.group?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SoftWhite, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp)) }
                        }
                        val have = hub.pantry.any { Pantry.matches(it.name, i.name) }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(i.amountLabel(factor) ?: "", Modifier.width(110.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(i.name + (i.note?.let { ", $it" } ?: ""), Modifier.weight(1f), fontSize = 17.sp, color = Color.White)
                            if (have) Text("im Vorrat", fontSize = 13.sp, color = CookGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val missing = hub.missing(recipe)
                if (missing.isNotEmpty() && hub.pantry.isNotEmpty()) PillButton("${missing.size} fehlende auf die Einkaufsliste", icon = R.drawable.ic_shopping_cart, filled = false, color = Color.White) {
                    scope.launch { hub.notice = hub.addToShoppingList(missing.map { it.label(factor) }) }
                }
            }
            Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
                PlanAhead(recipe, plan.totalMinutes)
                Spacer(Modifier.height(14.dp))
                AskPanel(listOf("Kann ich das vorbereiten?", "Was passt als Beilage?", "Geht das auch vegetarisch?", "Welcher Wein passt?"))
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionHeading("Schritte", Modifier.weight(1f))
                    IconAction(R.drawable.ic_schedule, "Zeitplan", active = timeline) { timeline = !timeline }
                }
                if (timeline) {
                    Timeline(recipe, plan, nowMinute = null, progress = emptyMap(), Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp))
                    Spacer(Modifier.height(10.dp))
                }
                recipe.steps.forEachIndexed { n, s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Text("${n + 1}", Modifier.size(38.dp).clip(CircleShape).background(RecipeAccent.copy(alpha = 0.22f)).padding(top = 6.dp), fontSize = 18.sp,
                            fontWeight = FontWeight.Bold, color = RecipeAccent, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.text, fontSize = 18.sp, color = Color.White, lineHeight = 25.sp)
                            Spacer(Modifier.height(5.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Fact(R.drawable.ic_schedule, minutesLabel(s.minutes) + if (s.attention == Attention.Passive) " · läuft allein" else "", SoftWhite, 14)
                                s.resource?.let { Fact(resourceIcon(it), it.label, resourceColor(it), 14) }
                                s.timer?.let { Fact(timerIcon(it.name), "Timer „${it.name}“", OvenOrange, 14) }
                            }
                        }
                    }
                }
                if (cooked.size > 1) {
                    Spacer(Modifier.height(18.dp))
                    SectionHeading("Gekocht")
                    Text(cooked.take(8).joinToString("  ·  ") { shortDate(it.date) + (it.rating?.let { r -> " " + "★".repeat(r) } ?: "") }, fontSize = 15.sp, color = SoftWhite)
                }
            }
        }
        if (editing) RecipeEditor(recipe, onClose = { editing = false })
    }
}

/** „Jetzt anfangen → fertig um …“ oder umgekehrt: Wann essen wir, wann muss ich anfangen? Mit Erinnerung. */
@Composable
private fun PlanAhead(recipe: Recipe, total: Int) {
    var eatAt by remember(recipe.id) { mutableStateOf<LocalTime?>(null) }
    val now = LocalTime.now()
    val readyNow = now.plusMinutes(total.toLong())
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(20.dp)) {
        val target = eatAt
        if (target == null) {
            Text("Fertig um ${readyNow.format(RecipeHub.TimeFormat)}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("wenn du jetzt anfängst · ${minutesLabel(total)}", fontSize = 16.sp, color = SoftWhite)
            Spacer(Modifier.height(12.dp))
            PillButton("Später essen …", filled = false, color = Color.White) {
                // Auf die nächste Viertelstunde nach „jetzt fertig“ runden.
                val m = readyNow.truncatedTo(ChronoUnit.MINUTES)
                eatAt = m.plusMinutes(((15 - m.minute % 15) % 15).toLong() + 15)
            }
        } else {
            val start = target.minusMinutes(total.toLong())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Essen um ${target.format(RecipeHub.TimeFormat)}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (start.isBefore(now)) "Dafür ist es schon zu spät, ${minutesLabel(total)} brauchst du"
                        else "Anfangen um ${start.format(RecipeHub.TimeFormat)}",
                        fontSize = 17.sp, color = if (start.isBefore(now)) Color(0xFFFF9F0A) else SoftWhite,
                    )
                }
                RoundIcon(null, text = "−") { eatAt = target.minusMinutes(15).takeIf { !it.isBefore(readyNow.minusMinutes(1)) } ?: target }
                Spacer(Modifier.width(8.dp))
                RoundIcon(null, text = "+") { eatAt = target.plusMinutes(15) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!start.isBefore(now)) PillButton("Um ${start.format(RecipeHub.TimeFormat)} erinnern", icon = R.drawable.ic_timer) {
                    val wait = Duration.between(LocalDateTime.now(), LocalDateTime.now().with(start))
                    if (!wait.isNegative && !wait.isZero) {
                        RecipeHub.remind(wait, recipe.title)
                        RecipeHub.notice = "Erinnerung um ${start.format(RecipeHub.TimeFormat)} gestellt"
                    }
                }
                PillButton("Jetzt", filled = false, color = Color.White) { eatAt = null }
            }
        }
    }
}
