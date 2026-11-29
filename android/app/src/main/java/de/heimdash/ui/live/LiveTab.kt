package de.heimdash.ui.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.LiveSnoozeState
import de.heimdash.data.snoozeLabel
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.squirclePath
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Umriss der Lasche, die am oberen Displayrand hängt: unten zwei Squircle-Ecken mit [radius], oben gehen die Seiten
 * mit nach außen gewölbten (konkaven) Rundungen der Breite [flare] in den Rand über, so wie bei Apples Insel, die aus
 * dem Rand wächst. Die Fläche ist also oben um 2 · [flare] breiter als der Körper; der Inhalt sitzt um [flare]
 * eingerückt. Mit [flare] = 0 ist es ein rundum abgerundetes Squircle (frei schwebend, etwa unter der Kopfzeile einer App).
 */
data class LiveTabShape(val radius: Dp, val flare: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val f = with(density) { flare.toPx() }.coerceIn(0f, w / 4f)
        val r = with(density) { radius.toPx() }
        if (f <= 0.5f) return Outline.Generic(squirclePath(size, r, r, r, r))
        val body = squirclePath(Size(w - 2 * f, h), 0f, 0f, r, r).apply { translate(Offset(f, 0f)) }
        // Die Flanken reichen so tief wie breit, bei einer sehr flachen Lasche höchstens bis zur halben Höhe.
        val fh = min(f, h / 2f)
        val wings = Path().apply {
            // Links: von der Kante oben nach innen, dann die konkave Rundung zurück zum Rand. 1 px Überlappung mit
            // dem Körper, damit an der Naht keine helle Linie durchscheint.
            moveTo(0f, 0f)
            lineTo(f + 1f, 0f)
            lineTo(f + 1f, fh)
            lineTo(f, fh)
            cubicTo(f, fh * (1f - FlareK), f * FlareK, 0f, 0f, 0f)
            close()
            moveTo(w, 0f)
            lineTo(w - f - 1f, 0f)
            lineTo(w - f - 1f, fh)
            lineTo(w - f, fh)
            cubicTo(w - f, fh * (1f - FlareK), w - f * FlareK, 0f, w, 0f)
            close()
        }
        val outline = Path()
        outline.op(body, wings, PathOperation.Union)
        return Outline.Generic(outline)
    }
}

/** Steuerpunkt der Flanken; etwas mehr als ein Kreisbogen (0,55), damit die Rundung weich in den Rand ausläuft. */
private const val FlareK = 0.64f

/** Fläche der Lasche: immer deckend, oben schwarz wie der Displayrand, nach unten minimal heller. */
val LiveTabBrush = Brush.verticalGradient(listOf(Color.Black, Color(0xFF141416)))

/**
 * „Zum Erledigen schieben“ wie Slide-to-unlock: Den runden Knopf nach rechts ziehen. Ab 80 % des Weges rastet er
 * am Ende ein und [onConfirm] läuft, sonst federt er zurück. [onInteract] meldet jede Berührung (hält die
 * aufgeklappte Lasche offen).
 */
@Composable
fun SlideToConfirm(
    label: String,
    accent: Color,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 84.dp,
    onInteract: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val offset = remember { Animatable(0f) }
    var confirmed by remember { mutableStateOf(false) }
    val inset = 7.dp
    BoxWithConstraints(modifier.height(height).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
        val knob = height - inset * 2
        val density = LocalDensity.current
        val maxPx = with(density) { (maxWidth - knob - inset * 2).toPx() }.coerceAtLeast(1f)
        val progress = (offset.value / maxPx).coerceIn(0f, 1f)
        // Gefüllte Spur hinter dem Knopf.
        Box(
            Modifier
                .padding(inset)
                .width(knob + with(density) { offset.value.toDp() })
                .fillMaxHeight()
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f + 0.3f * progress)),
        )
        ShimmerLabel(
            label, reduced,
            Modifier.align(Alignment.Center).padding(start = knob * 0.8f).graphicsLayer { alpha = (1f - progress * 1.6f).coerceIn(0f, 1f) },
        )
        val onAccent = if (accent.luminance() > 0.5f) Color.Black.copy(alpha = 0.8f) else Color.White
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .padding(inset)
                .size(knob)
                .clip(CircleShape)
                .background(accent)
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { onInteract() },
                        onDragEnd = {
                            scope.launch {
                                if (offset.value >= maxPx * 0.8f && !confirmed) {
                                    confirmed = true
                                    offset.animateTo(maxPx, tween(120))
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onConfirm()
                                } else {
                                    offset.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.6f)) } },
                    ) { change, delta ->
                        change.consume()
                        if (!confirmed) scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, maxPx)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (progress >= 0.8f) R.drawable.ic_check else R.drawable.ic_chevron_right), null,
                tint = onAccent, modifier = Modifier.size(knob * 0.5f),
            )
        }
    }
}

/** Beschriftung mit einem langsam darüber laufenden Glanz, wie beim alten „Entsperren“. */
@Composable
private fun ShimmerLabel(text: String, reduced: Boolean, modifier: Modifier) {
    val base = Color.White.copy(alpha = 0.55f)
    val brush = if (reduced) {
        androidx.compose.ui.graphics.SolidColor(base)
    } else {
        val shift by rememberInfiniteTransition(label = "shimmer").animateFloat(
            -1f, 2f, infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart), label = "shimmerShift",
        )
        val px = with(LocalDensity.current) { 420.dp.toPx() }
        Brush.linearGradient(
            listOf(base, Color.White, base),
            start = Offset(px * shift - px * 0.35f, 0f),
            end = Offset(px * shift + px * 0.35f, 0f),
        )
    }
    Text(text, modifier, style = TextStyle(brush = brush, fontSize = 24.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
}

/** Schlummer-Knopf: Uhr-Symbol und „In 30 Min.“. */
@Composable
fun SnoozeButton(minutes: Int, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 64.dp) {
    Row(
        modifier
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .height(height)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(R.drawable.ic_schedule), null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Text(snoozeLabel(minutes), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
    }
}

/** „In 30 Min.“ und „In 1 Std.“ untereinander, gleich breit; sitzt rechts neben Titel und Details. */
@Composable
fun SnoozeColumn(onSnooze: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Erneut erinnern", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        LiveSnoozeState.Choices.forEach { m -> SnoozeButton(m, { onSnooze(m) }, Modifier.fillMaxWidth()) }
    }
}
