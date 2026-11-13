package de.heimdash.ui.recipes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import de.heimdash.R
import de.heimdash.data.recipes.StepTimes
import de.heimdash.data.recipes.TimeMention

private const val TimerIcon = "timer"

/**
 * Schritttext, in dem Zeitangaben („10 Minuten“) wie bei Apple als orange Marke mit Uhr erscheinen. Mit [onTimer]
 * startet ein Tipp darauf einen Timer, ohne bleibt es eine Markierung. Weiß auf kräftigem Orange, damit es auf jedem
 * Hintergrund lesbar bleibt.
 */
@Composable
fun TimedText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    color: Color = Color.White,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    onTimer: ((TimeMention) -> Unit)? = null,
) {
    val mentions = remember(text) { StepTimes.find(text) }
    val chip = SpanStyle(color = Color.White, background = OvenOrange, fontWeight = FontWeight.SemiBold)
    val annotated = buildAnnotatedString {
        var at = 0
        mentions.forEachIndexed { i, m ->
            append(text.substring(at, m.start))
            val label: () -> Unit = {
                append(" ")
                appendInlineContent(TimerIcon, "⏱")
                append(" " + text.substring(m.start, m.end) + " ")
            }
            if (onTimer != null) {
                withLink(LinkAnnotation.Clickable("timer$i", TextLinkStyles(chip)) { onTimer(m) }) { label() }
            } else {
                withStyle(chip) { label() }
            }
            at = m.end
        }
        append(text.substring(at))
    }
    val inline = mapOf(
        TimerIcon to InlineTextContent(Placeholder(0.85.em, 0.85.em, PlaceholderVerticalAlign.TextCenter)) {
            Icon(painterResource(R.drawable.ic_timer), null, tint = Color.White, modifier = Modifier.fillMaxSize())
        },
    )
    Text(annotated, modifier, color = color, fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight, textAlign = textAlign, inlineContent = inline)
}
