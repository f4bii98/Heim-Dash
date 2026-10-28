package de.heimdash.ui.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import de.heimdash.R
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import de.heimdash.data.clockText
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.TimerOrange
import de.heimdash.ui.theme.InterDisplay
import java.time.Instant

private val BubbleSize = 76.dp
private val BubbleFill = Color(0xF01C1C1E)
private const val MaxBubbles = 3

/**
 * Timer über allem, solange die Timer-App zu ist: oben links kleine runde Bubbles mit Ring und Restzeit,
 * beim Ablauf eine große Bubble mit Stopp, +1 Min und Wiederholen. Oben mittig bleibt frei für die
 * Sprach-Bubble. [chrome]: eine App ist offen, die Bubbles rücken unter ihren Schließen-Knopf.
 * Tippen auf eine kleine Bubble öffnet die Timer-App ([onOpen]).
 */
@Composable
fun TimerOverlay(timers: Timers, appOpen: Boolean, chrome: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val clock = rememberTimerClock()
    val reduced = LocalReducedMotion.current
    val ringing = timers.entries.firstOrNull { it.phase == TimerPhase.Ringing }
    val active = timers.entries.filter { it.phase != TimerPhase.Ringing }
    val top = if (chrome) 84.dp else 20.dp

    // Beim Verlassen der Timer-App zieht sie sich in die Ecke zusammen: die Bubbles kommen groß aus der Mitte.
    val collapse = remember { Animatable(1f) }
    var wasOpen by remember { mutableStateOf(appOpen) }
    LaunchedEffect(appOpen) {
        if (wasOpen && !appOpen && !reduced) {
            collapse.snapTo(0f)
            collapse.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow))
        }
        wasOpen = appOpen
    }

    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        AnimatedVisibility(
            visible = !appOpen && active.isNotEmpty() && ringing == null,
            modifier = Modifier.padding(start = 20.dp, top = top),
            enter = fadeIn(tween(200)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.8f),
        ) {
            // Beim Ausblenden bleibt die letzte Liste stehen.
            var shown by remember { mutableStateOf(active) }
            if (active.isNotEmpty()) shown = active
            Column(
                Modifier.graphicsLayer {
                    val p = collapse.value
                    val bubble = BubbleSize.toPx()
                    translationX = (width / 2f - (20.dp.toPx() + bubble / 2f)) * (1f - p)
                    translationY = (height / 2f - (top.toPx() + bubble / 2f)) * (1f - p)
                    scaleX = lerp(5f, 1f, p)
                    scaleY = lerp(5f, 1f, p)
                    alpha = (0.3f + p).coerceAtMost(1f)
                    transformOrigin = TransformOrigin(0.5f, 0.12f)
                },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                shown.take(MaxBubbles).forEach { entry ->
                    TimerBubble(entry, clock, Modifier.pressable(pressedScale = 0.9f, onClick = onOpen))
                }
                if (shown.size > MaxBubbles) {
                    Box(
                        Modifier
                            .size(BubbleSize)
                            .pressable(pressedScale = 0.9f, onClick = onOpen)
                            .clip(CircleShape)
                            .background(BubbleFill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+${shown.size - MaxBubbles}", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TimerOrange)
                    }
                }
            }
        }

        // Abgelaufen: die Bubble wächst aus der Ecke zur großen Meldung.
        AnimatedVisibility(
            visible = !appOpen && ringing != null,
            modifier = Modifier.padding(start = 20.dp, top = top),
            enter = fadeIn(tween(150)) + scaleIn(
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.2f,
                transformOrigin = TransformOrigin(0f, 0f),
            ),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.6f, transformOrigin = TransformOrigin(0f, 0f)),
        ) {
            var shown by remember { mutableStateOf(ringing) }
            if (ringing != null) shown = ringing
            shown?.let { RingingBubble(it, timers, extra = timers.ringing.size - 1, onOpen = onOpen) }
        }
    }
}

/** Kleine runde Bubble: Ring für die Restzeit, darin Zeit und Name, alles erst beim Zeichnen berechnet. */
@Composable
private fun TimerBubble(entry: TimerEntry, clock: State<Long>, modifier: Modifier = Modifier, size: Dp = BubbleSize) {
    val measurer = rememberTextMeasurer()
    val paused = entry.phase == TimerPhase.Paused
    Canvas(modifier.size(size)) {
        val now = Instant.ofEpochMilli(clock.value)
        drawCircle(BubbleFill)
        val stroke = 4.dp.toPx()
        val inset = stroke / 2f + 3.dp.toPx()
        val arcSize = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
        drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        drawArc(
            if (paused) TimerOrange.copy(alpha = 0.45f) else TimerOrange,
            -90f, -360f * entry.fraction(now), false, Offset(inset, inset), arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        val remaining = entry.remaining(now)
        val time = measurer.measure(
            remaining.clockText(),
            TextStyle(
                fontFamily = InterDisplay,
                fontSize = if (remaining.toHours() > 0) 13.sp else 17.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = if (paused) Color.White.copy(alpha = 0.6f) else Color.White,
            ),
        )
        val label = entry.name?.let {
            measurer.measure(
                it, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = TimerOrange),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = (this.size.width * 0.62f).toInt()),
            )
        }
        val total = time.size.height + (label?.size?.height ?: 0)
        val y = (this.size.height - total) / 2f
        drawText(time, topLeft = Offset((this.size.width - time.size.width) / 2f, y))
        label?.let { drawText(it, topLeft = Offset((this.size.width - it.size.width) / 2f, y + time.size.height)) }
    }
}

/** Große Ablauf-Bubble: Name, „Timer abgelaufen“, Stopp, +1 Min, Wiederholen. */
@Composable
private fun RingingBubble(entry: TimerEntry, timers: Timers, extra: Int, onOpen: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        0.85f, 1.1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "pulse",
    )
    Column(
        Modifier
            .width(380.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(BubbleFill)
            .border(1.dp, TimerOrange.copy(alpha = 0.4f), RoundedCornerShape(36.dp))
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .padding(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .size(56.dp)
                    .graphicsLayer { scaleX = pulse; scaleY = pulse }
                    .clip(CircleShape)
                    .background(TimerOrange),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_timer), null, tint = Color.Black, modifier = Modifier.size(32.dp))
            }
            Column {
                Text(entry.name ?: "Timer", fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (extra > 0) "Timer abgelaufen · $extra weitere" else "Timer abgelaufen",
                    fontSize = 17.sp,
                    color = TimerOrange,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallPill("Stopp", TimerOrange, Modifier.weight(1f)) { timers.cancel(entry.id) }
            SmallPill("+1 Min", Color(0xFF3A3A3C), Modifier.weight(1f)) { timers.addMinute(entry.id) }
            SmallPill("Wiederholen", Color(0xFF3A3A3C), Modifier.weight(1.3f)) { timers.repeat(entry.id) }
        }
    }
}

@Composable
private fun SmallPill(label: String, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .clip(RoundedCornerShape(24.dp))
            .background(fill)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (fill == TimerOrange) Color.Black else Color.White, maxLines = 1)
    }
}
