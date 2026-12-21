package de.heimdash.ui.recipes

import de.heimdash.ui.AppText
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.components.userMessage
import de.heimdash.data.ShoppingUnavailable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.Checklist
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.launch

/**
 * Prüfliste: Kreis antippen heißt „hab ich“. Was fehlt, steht hell mit dem Hinweis „fehlt“, was da ist, tritt zurück.
 * Grundzutaten sind anfangs schon abgehakt und tragen einen kleinen Vermerk. Gleiche Liste auf der Rezeptseite und
 * im Kochmodus.
 */
@Composable
fun IngredientChecklist(recipe: Recipe, factor: Double, modifier: Modifier = Modifier) {
    val hub = RecipeHub
    val checked = hub.checkedIngredients(recipe)
    Column(modifier) {
        var group: String? = null
        recipe.ingredients.forEach { i ->
            if (i.group != group) {
                group = i.group
                i.group?.let {
                    Text(it.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SoftWhite, letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp))
                }
            }
            val done = i.id in checked
            val tint by animateColorAsState(if (done) Color.White.copy(alpha = 0.55f) else Color.White, label = "ingredient")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).pressable(pressedScale = 0.98f) { hub.toggleIngredient(recipe, i.id) }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckCircle(done)
                Spacer(Modifier.width(16.dp))
                Text(i.amountLabel(factor) ?: "", Modifier.width(96.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = tint)
                Text(i.name + (i.note?.let { ", $it" } ?: ""), Modifier.weight(1f), fontSize = 18.sp, color = tint)
                when {
                    !done -> Text(
                        "fehlt", Modifier.clip(CircleShape).background(OvenOrange.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 4.dp),
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = OvenOrange,
                    )
                    Checklist.isStaple(i.name) -> Text(stringResource(R.string.rec_staple), fontSize = 13.sp, color = SoftWhite)
                }
            }
        }
    }
}

@Composable
private fun CheckCircle(on: Boolean) {
    val fill by animateColorAsState(if (on) Color.White else Color.Transparent, label = "check")
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(fill).border(2.dp, Color.White.copy(alpha = if (on) 1f else 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(painterResource(R.drawable.ic_check), null, tint = Color(0xFF1C1C1E), modifier = Modifier.size(18.dp))
    }
}

/** Zutaten als eigene Ebene über Rezeptseite oder Kochmodus: Portionen, Abhakliste, fehlende auf die Einkaufsliste. */
@Composable
fun IngredientSheet(recipe: Recipe, servings: Int, onServings: (Int) -> Unit, onClose: () -> Unit) {
    val hub = RecipeHub
    val scope = rememberCoroutineScope()
    val factor = servings.toDouble() / recipe.servings.coerceAtLeast(1)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.width(760.dp).fillMaxHeight(0.88f).glass(SquircleShape(32.dp)).pressable(pressedScale = 1f) {}.padding(vertical = 22.dp)) {
            // Schließen oben links wie in allen Apps.
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassCloseButton(onClose, useBackdrop = false)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.rec_ingredients), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    Text(recipe.title, fontSize = 16.sp, color = SoftWhite, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                ServingsStepper(servings, onServings)
            }
            Spacer(Modifier.height(10.dp))
            val scroll = rememberScrollState()
            IngredientChecklist(recipe, factor, Modifier.weight(1f).scrollFade(scroll).verticalScroll(scroll))
            Spacer(Modifier.height(12.dp))
            CheckActions(recipe, servings, Modifier.padding(horizontal = 24.dp))
        }
    }
}

/**
 * Unter der Prüfliste: fehlt etwas, „N Fehlende auf die Einkaufsliste“ und „Hab ich alles“; sonst „Alles da“.
 * Dasselbe geht per Sprache („Rest auf die Liste“, „Hab ich alles“).
 */
@Composable
fun CheckActions(recipe: Recipe, servings: Int, modifier: Modifier = Modifier) {
    val hub = RecipeHub
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val missing = hub.missing(recipe)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (missing.isEmpty()) {
            Icon(painterResource(R.drawable.ic_check), null, tint = CookGreen, modifier = Modifier.size(22.dp))
            Text(stringResource(R.string.rec_all_there), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = CookGreen)
        } else {
            PillButton(
                if (busy) stringResource(R.string.rec_adding) else pluralStringResource(R.plurals.rec_missing_to_list, missing.size, missing.size),
                icon = R.drawable.ic_shopping_cart, enabled = !busy,
            ) {
                busy = true
                scope.launch {
                    hub.notice = try {
                        hub.addMissing(recipe, servings).message
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: ShoppingUnavailable) {
                        // Eigene, deutsche Hinweise (nicht verbunden, keine Liste gewählt) dürfen so stehen bleiben.
                        e.message
                    } catch (e: Exception) {
                        userMessage(e, AppText.get(R.string.rec_list_no_answer))
                    }
                    busy = false
                }
            }
            PillButton(stringResource(R.string.rec_have_all), filled = false, color = Color.White) { hub.haveAll(recipe) }
        }
    }
}
