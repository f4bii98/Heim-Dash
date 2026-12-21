package de.heimdash.ui.recipes

import androidx.compose.ui.res.pluralStringResource
import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import de.heimdash.ui.components.SquircleShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.AiRecipeReader
import de.heimdash.data.recipes.Attention
import de.heimdash.data.recipes.Ingredient
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.Resource
import de.heimdash.data.recipes.Step
import de.heimdash.data.recipes.StepProgress
import de.heimdash.data.recipes.StepTimer
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.ui.components.SelectionChip
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable

/**
 * Rezept ändern, vor und während des Kochens: Mengen, Zutaten, Schritte, Zeiten und Timer. Im Kochmodus bleibt der
 * Fortschritt erhalten; erledigte Schritte sind markiert. Unten lässt sich die Änderung auch HeimDash sagen.
 */
@Composable
fun RecipeEditor(recipe: Recipe, progress: Map<String, StepProgress> = emptyMap(), onClose: () -> Unit) {
    val hub = RecipeHub
    var draft by remember(recipe.id) { mutableStateOf(recipe) }
    var keep by remember(recipe.id) { mutableStateOf(recipe.saved) }
    // Mengen als Text, damit „1,5“ beim Tippen nicht sofort umspringt.
    val amounts = remember(recipe.id) { mutableStateMapOf<String, String>() }
    fun amountText(i: Ingredient) = amounts[i.id] ?: i.amount?.let { a -> if (a % 1.0 == 0.0) a.toInt().toString() else a.toString().replace('.', ',') } ?: ""
    fun setIngredient(i: Ingredient) { draft = draft.copy(ingredients = draft.ingredients.map { if (it.id == i.id) i else it }) }
    fun setStep(s: Step) { draft = draft.copy(steps = draft.steps.map { if (it.id == s.id) s else it }) }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pressable(pressedScale = 1f) {}, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 1160.dp).fillMaxWidth(0.94f).fillMaxHeight(0.92f).glass(SquircleShape(32.dp)).padding(26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rec_edit_recipe), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (recipe.saved) {
                    Row(Modifier.clip(SquircleShape(16.dp)).pressable(pressedScale = 0.97f) { keep = !keep }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        de.heimdash.ui.components.SelectionCheck(keep)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.rec_edit_also_saved), fontSize = 16.sp, color = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                }
                PillButton(stringResource(R.string.rec_cancel), filled = false, color = Color.White, onClick = onClose)
                Spacer(Modifier.width(10.dp))
                PillButton(stringResource(R.string.rec_apply), icon = R.drawable.ic_check, color = CookGreen) {
                    hub.edit(draft, keep)
                    hub.notice = AppText.get(R.string.rec_changed)
                    onClose()
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                LazyColumn(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { SectionHeading(stringResource(R.string.rec_ingredients_for, draft.servings, pluralStringResource(R.plurals.rec_serving, draft.servings))) }
                    itemsIndexed(draft.ingredients, key = { _, i -> i.id }) { _, i ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FieldBox(amountText(i), { t ->
                                amounts[i.id] = t.filter { it.isDigit() || it == ',' || it == '.' }.take(7)
                                setIngredient(i.copy(amount = amounts[i.id]?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 }))
                            }, stringResource(R.string.rec_amount), Modifier.width(84.dp), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            FieldBox(i.unit.orEmpty(), { setIngredient(i.copy(unit = it.take(12).ifBlank { null })) }, stringResource(R.string.rec_unit), Modifier.width(84.dp))
                            FieldBox(i.name, { setIngredient(i.copy(name = it.take(60))) }, stringResource(R.string.rec_ingredient), Modifier.weight(1f))
                            RoundIcon(R.drawable.ic_delete, stringResource(R.string.rec_remove_ingredient), size = 40.dp, tint = Color.White.copy(alpha = 0.7f)) { draft = draft.withoutIngredient(i.id) }
                        }
                    }
                    item {
                        PillButton(stringResource(R.string.rec_add_ingredient), icon = R.drawable.ic_add, filled = false, color = Color.White) {
                            draft = draft.copy(ingredients = draft.ingredients + Ingredient(draft.nextIngredientId(), ""))
                        }
                    }
                }
                LazyColumn(Modifier.weight(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { SectionHeading(stringResource(R.string.rec_steps)) }
                    itemsIndexed(draft.steps, key = { _, s -> s.id }) { n, s -> StepEditRow(n + 1, s, progress[s.id], ::setStep) { draft = draft.withoutStep(s.id) } }
                    item {
                        PillButton(stringResource(R.string.rec_add_step), icon = R.drawable.ic_add, filled = false, color = Color.White) {
                            val last = draft.steps.lastOrNull()
                            draft = draft.copy(steps = draft.steps + Step(draft.nextStepId(), "", 5, after = listOfNotNull(last?.id)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rec_edit_voice_hint), Modifier.weight(1f), fontSize = 16.sp, color = SoftWhite)
                Spacer(Modifier.width(10.dp))
                PillButton(stringResource(R.string.rec_edit_by_voice), icon = R.drawable.ic_mic) {
                    onClose()
                    hub.askByVoice()
                }
            }
        }
    }
}

@Composable
private fun StepEditRow(number: Int, s: Step, progress: StepProgress?, onChange: (Step) -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(SquircleShape(20.dp)).background(Color.White.copy(alpha = 0.05f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$number", Modifier.width(26.dp).padding(top = 10.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
            FieldBox(s.text, { onChange(s.copy(text = it.take(400))) }, stringResource(R.string.rec_what_to_do), Modifier.weight(1f), singleLine = false)
            RoundIcon(R.drawable.ic_delete, stringResource(R.string.rec_remove_step, number), size = 40.dp, tint = Color.White.copy(alpha = 0.7f), onClick = onDelete)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(start = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun minutes(m: Int) = s.copy(
                minutes = m,
                // Bei Schritten, die allein laufen, ist der Timer die Garzeit und zieht mit.
                timer = if (s.attention == Attention.Passive) s.timer?.copy(seconds = m.coerceAtLeast(1) * 60) else s.timer,
            )
            MiniStepper(minutesLabel(s.minutes), { onChange(minutes((s.minutes - 1).coerceAtLeast(0))) }) { onChange(minutes(s.minutes + 1)) }
            SelectionChip(stringResource(R.string.rec_runs_alone), s.attention == Attention.Passive) {
                onChange(s.copy(attention = if (s.attention == Attention.Passive) Attention.Active else Attention.Passive))
            }
            SelectionChip(stringResource(R.string.rec_stove), s.resource == Resource.Stove, R.drawable.ic_flame) { onChange(s.copy(resource = if (s.resource == Resource.Stove) null else Resource.Stove)) }
            SelectionChip(stringResource(R.string.rec_oven), s.resource == Resource.Oven, R.drawable.ic_oven) { onChange(s.copy(resource = if (s.resource == Resource.Oven) null else Resource.Oven)) }
            val t = s.timer
            if (t == null) SelectionChip(stringResource(R.string.rec_timer), false, R.drawable.ic_timer) { onChange(s.copy(timer = StepTimer(AiRecipeReader.shortName(s.text), s.minutes.coerceAtLeast(1) * 60))) }
            else SelectionChip(stringResource(R.string.rec_timer_chip, minutesLabel(t.seconds / 60)), true, R.drawable.ic_timer) { onChange(s.copy(timer = null)) }
            when (progress) {
                is StepProgress.Done -> Text(stringResource(R.string.rec_done_lc), fontSize = 14.sp, color = CookGreen, fontWeight = FontWeight.SemiBold)
                is StepProgress.Running -> Text(stringResource(R.string.rec_running_lc), fontSize = 14.sp, color = StoveBlue, fontWeight = FontWeight.SemiBold)
                null -> Unit
            }
        }
        s.timer?.let { t ->
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(start = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rec_timer_name), fontSize = 14.sp, color = SoftWhite)
                FieldBox(t.name, { onChange(s.copy(timer = t.copy(name = it.take(24)))) }, stringResource(R.string.rec_timer_name_hint), Modifier.width(200.dp), size = 15)
                MiniStepper(minutesLabel(t.seconds / 60), { onChange(s.copy(timer = t.copy(seconds = (t.seconds - 60).coerceAtLeast(60)))) }) {
                    onChange(s.copy(timer = t.copy(seconds = t.seconds + 60)))
                }
            }
        }
    }
}

@Composable
private fun MiniStepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    // Die Kreise bleiben klein (34 dp), die Tippflächen haben 48 dp.
    Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(R.drawable.ic_remove, stringResource(R.string.rec_stepper_less, label), size = 34.dp, onClick = onMinus)
        Text(label, Modifier.padding(horizontal = 2.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        RoundIcon(R.drawable.ic_add, stringResource(R.string.rec_stepper_more, label), size = 34.dp, onClick = onPlus)
    }
}
