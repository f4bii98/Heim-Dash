package de.heimdash.ui.recipes

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import de.heimdash.ui.components.SquircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeQa
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable

/**
 * Zwischenfragen zum Rezept: „Frage stellen“ öffnet die Spracheingabe, Vorschläge lassen sich antippen, darüber
 * stehen die letzten Antworten. Auch Fragen per Wakeword („Okay Nabu, kann ich statt Butter Öl nehmen?“) landen hier,
 * solange das Rezept offen ist. HeimDash weiß dabei, welches Rezept, welcher Schritt und welche Timer gerade laufen.
 */
@Composable
fun AskPanel(suggestions: List<String>, modifier: Modifier = Modifier, show: Int = 2) {
    val hub = RecipeHub
    Column(modifier.glass(SquircleShape(24.dp)).padding(16.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_question_answer), null, tint = RecipeAccent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.rec_recipe_question), Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            PillButton(stringResource(R.string.rec_ask_question), icon = R.drawable.ic_mic) { hub.askByVoice() }
        }
        val recent = hub.qa.takeLast(show)
        recent.forEach { qa ->
            Spacer(Modifier.height(10.dp))
            QaBubble(qa)
        }
        val wake = rememberWakePhrase()
        if (recent.isEmpty() && wake != null) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.rec_or_just_say, wake), fontSize = 14.sp, color = SoftWhite)
        }
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s ->
                    Text(
                        s, Modifier.clip(SquircleShape(14.dp)).background(Color.White.copy(alpha = 0.08f))
                            .pressable(pressedScale = 0.95f) { hub.askAbout(s) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun QaBubble(qa: RecipeQa) {
    var open by rememberSaveable(qa.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(SquircleShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).pressable(pressedScale = 0.99f) { open = !open }.padding(12.dp)) {
        Text(qa.question, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SoftWhite, maxLines = if (open) 6 else 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                qa.answer.isNotEmpty() -> qa.answer
                qa.finished -> stringResource(R.string.rec_no_answer)
                else -> stringResource(R.string.rec_thinking)
            },
            fontSize = 16.sp, lineHeight = 22.sp,
            color = when {
                qa.failed -> Color(0xFFFF9F0A)
                qa.answer.isEmpty() -> SoftWhite
                else -> Color.White
            },
            maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
        )
    }
}
