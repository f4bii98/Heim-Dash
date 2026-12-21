package de.heimdash.ui.launcher

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.ui.settings.PrimaryButton
import de.heimdash.ui.theme.HdColors

/** Ein Hinweis: Geste, was sie tut, und wohin der Finger zieht (null: lange tippen). */
private class CoachMark(val gesture: String, val effect: String, val direction: Offset?)

private val coachMarks = listOf(
    CoachMark(tr(R.string.coach_swipe_down), tr(R.string.coach_to_faces), Offset(0f, 1f)),
    CoachMark(tr(R.string.coach_swipe_right), tr(R.string.coach_next_face), Offset(1f, 0f)),
    CoachMark(tr(R.string.coach_long_press), tr(R.string.coach_customize_faces), null),
)

/** Drei kurze Hinweise direkt nach der Ersteinrichtung; Tippen blättert weiter, danach kommen keine mehr. */
@Composable
fun CoachMarks(onDone: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    fun next() = if (index < coachMarks.lastIndex) index++ else onDone()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { next() } },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(index, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "coach") { i ->
            val mark = coachMarks[i]
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Gesture(mark.direction)
                Spacer(Modifier.height(28.dp))
                Text(mark.gesture, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(mark.effect, fontSize = 20.sp, color = HdColors.TextSecondary)
                Spacer(Modifier.height(40.dp))
                PrimaryButton(if (i < coachMarks.lastIndex) tr(R.string.cmn_next) else tr(R.string.cmn_lets_go), { next() })
            }
        }
    }
}

/** Ein leuchtender Fingerpunkt mit Spur, der die Geste vormacht; beim langen Tippen pulsiert er. */
@Composable
private fun Gesture(direction: Offset?) {
    val t by rememberInfiniteTransition(label = "gesture").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "t",
    )
    Canvas(Modifier.size(220.dp)) {
        val travel = size.minDimension * 0.32f
        val dot = 22.dp.toPx()
        if (direction == null) {
            val pulse = FastOutSlowInEasing.transform((t * 1.25f).coerceAtMost(1f))
            drawCircle(Color.White.copy(alpha = 0.5f * (1f - pulse)), dot * (1f + 2.2f * pulse), center)
            drawCircle(Color.White, dot, center)
            return@Canvas
        }
        // Erst ziehen, dann kurz ausblenden und von vorn.
        val move = FastOutSlowInEasing.transform((t / 0.75f).coerceAtMost(1f))
        val alpha = if (t < 0.75f) 1f else 1f - (t - 0.75f) / 0.25f
        val start = center - direction * travel
        val at = start + direction * (2 * travel * move)
        drawLine(
            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f * alpha)), start, at),
            start, at, dot * 1.2f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(Color.White.copy(alpha = alpha), dot, at)
    }
}
