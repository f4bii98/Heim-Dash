package de.heimdash.ui.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.TimerOrange
import de.heimdash.ui.live.LiveCornerRows

private val BubbleSize = 76.dp
private val BubbleFill = Color.Black
private const val MaxBubbles = 3

/**
 * Laufende Timer und, beim Bedienen, die Live-Aktivitäten (Müllabfuhr, Heimfahrt) wachsen gemeinsam aus der linken
 * oberen Ecke; abgelaufene Timer erscheinen zentral über jeder App. [live]: Live-Aktivitäten in der Ecke zeigen.
 */
@Composable
fun TimerOverlay(timers: Timers, appOpen: Boolean, chrome: Boolean, live: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val clock = rememberTimerClock()
    val reduced = LocalReducedMotion.current
    val ringing = timers.entries.firstOrNull { it.phase == TimerPhase.Ringing }
    val active = timers.entries.filter { it.phase != TimerPhase.Ringing }
    val top = if (chrome) 84.dp else 0.dp
    val (activities, liveNow) = de.heimdash.ui.live.rememberCornerActivities(live && !appOpen)

    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        AnimatedVisibility(
            visible = !appOpen && (active.isNotEmpty() || activities.isNotEmpty()) && ringing == null,
            modifier = Modifier.align(Alignment.TopStart).padding(top = top),
            enter = if (reduced) fadeIn(tween(100)) else fadeIn(tween(180)) +
                slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { -it } +
                slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { -it } +
                scaleIn(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f, transformOrigin = TransformOrigin(0f, 0f)),
            exit = if (reduced) fadeOut(tween(100)) else fadeOut(tween(180)) +
                slideOutHorizontally(tween(220)) { -it } + slideOutVertically(tween(220)) { -it },
        ) {
            // Beim Ausblenden bleibt die letzte Liste stehen.
            var shown by remember { mutableStateOf(active) }
            var shownLive by remember { mutableStateOf(activities) }
            if (active.isNotEmpty() || activities.isNotEmpty()) {
                shown = active
                shownLive = activities
            }
            Column(
                Modifier.clip(RoundedCornerShape(bottomEnd = 32.dp)).background(Color.Black)
                    .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
                    .padding(start = 4.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                shown.take(MaxBubbles).forEach { entry ->
                    TimerCornerRow(entry, clock, Modifier.pressable(pressedScale = 0.95f, onClick = onOpen))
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
                if (shownLive.isNotEmpty()) {
                    if (shown.isNotEmpty()) Box(Modifier.padding(start = 6.dp).width(BubbleSize * 4).height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                    LiveCornerRows(shownLive, liveNow)
                }
            }
        }

        // Abgelaufen: die Bubble wächst aus der Ecke zur großen Meldung.
        AnimatedVisibility(
            visible = !appOpen && ringing != null,
            modifier = Modifier.align(Alignment.Center),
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

/**
 * Ein Timer in der Ecke: Zifferblatt, daneben Symbol und Name („Kartoffeln“ mit Topf, „Ofen“ mit Ofen) und wann er
 * klingelt. So sieht man bei mehreren Timern auf einen Blick, welcher welcher ist.
 */
@Composable
private fun TimerCornerRow(entry: TimerEntry, clock: State<Long>, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TimerBubble(entry, clock)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.widthIn(max = 200.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val emoji = if (entry.kind == de.heimdash.data.TimerKind.Timer) de.heimdash.data.TimerEmoji.of(entry.name) else null
                if (emoji != null) {
                    Text(emoji, fontSize = 18.sp)
                } else {
                    Icon(
                        painterResource(if (entry.kind == de.heimdash.data.TimerKind.Timer) de.heimdash.ui.recipes.timerIcon(entry.name) else R.drawable.ic_schedule),
                        null, tint = TimerOrange, modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    entry.name ?: if (entry.kind == de.heimdash.data.TimerKind.Timer) "Timer" else entry.title,
                    fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                when (entry.phase) {
                    TimerPhase.Paused -> "pausiert"
                    else -> "um " + entry.endsAt.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                },
                fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1,
            )
        }
    }
}

/** Dieselbe Strichskala wie im Vollbild, in der Ecke ohne zusätzliche kleine Beschriftung. */
@Composable
private fun TimerBubble(entry: TimerEntry, clock: State<Long>, modifier: Modifier = Modifier, size: Dp = BubbleSize) {
    de.heimdash.ui.faces.TimerDial(entry, clock, modifier.size(size), compact = true)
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
                Text(if (entry.kind == de.heimdash.data.TimerKind.Timer) entry.name?.let(de.heimdash.data.TimerEmoji::label) ?: "Timer" else entry.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (entry.kind) {
                        de.heimdash.data.TimerKind.Alarm -> "Weckzeit erreicht"
                        de.heimdash.data.TimerKind.Reminder -> "Jetzt erinnern"
                        de.heimdash.data.TimerKind.Timer -> "Timer abgelaufen"
                    } + if (extra > 0) " · $extra weitere" else "",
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
