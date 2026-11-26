package de.heimdash.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.LiveActivity
import de.heimdash.data.TimerEmoji
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerKind
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.TimerDial
import de.heimdash.ui.faces.TimerOrange
import de.heimdash.ui.live.CornerSpec
import de.heimdash.ui.live.LiveActivityContent
import de.heimdash.ui.live.LiveIconTile
import de.heimdash.ui.live.readableAccent
import de.heimdash.ui.live.scaled
import de.heimdash.ui.live.shortCountdown
import de.heimdash.ui.timer.LiveTime
import de.heimdash.ui.timer.rememberTimerClock
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Ein Eintrag der Insel: ein laufender Timer oder eine Live-Aktivität. */
private sealed interface IslandItem {
    val key: String

    data class Timer(val entry: TimerEntry) : IslandItem {
        override val key get() = "timer-${entry.id}"
    }

    data class Live(val activity: LiveActivity) : IslandItem {
        override val key get() = "live-${activity.id}"
    }
}

/** Was die Insel gerade zeigt. Jede Form hat ihren eigenen Inhalt, die Insel morpht zwischen ihnen. */
private sealed interface IslandMode {
    data class Compact(val item: IslandItem) : IslandMode
    data class Expanded(val item: IslandItem) : IslandMode
    data class Ringing(val entry: TimerEntry, val extra: Int) : IslandMode
}

private val CompactHeight = 60.dp
private val ExpandedWidth = 640.dp
private val Black = Color.Black
private val Secondary = Color.White.copy(alpha = 0.55f)
private val Morph = spring<androidx.compose.ui.unit.IntSize>(dampingRatio = 0.78f, stiffness = 420f)
private val clock24 = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Dynamic Island wie bei iPhone und HomeView: eine schwarze Kapsel oben in der Mitte, die laufende Timer und
 * Live-Aktivitäten zeigt, egal wo man gerade ist.
 *
 * - **Kompakt:** links Symbol bzw. Zifferblatt, daneben der Name, rechts der wichtigste Wert (Restzeit, Ankunft).
 * - **Zwei oder mehr:** Die zweite Aktivität sitzt als runde Blase rechts neben der Kapsel, ab drei mit „+n“.
 *   Antippen der Blase holt sie in die Kapsel und klappt sie auf.
 * - **Aufgeklappt:** Antippen morpht die Kapsel zu einer großen Karte mit allen Angaben und Knöpfen. Nochmal
 *   Antippen oder 10 Sekunden warten klappt sie zu.
 * - **Klingeln:** Ein abgelaufener Timer klappt die Insel von selbst zur Meldung mit Stopp, +1 Min, Wiederholen auf.
 *
 * Form und Größe gleiten mit einer Feder, der Inhalt blendet beim Morphen über.
 */
@Composable
fun DynamicIsland(
    timers: Timers,
    activities: List<LiveActivity>,
    liveNow: Instant,
    hidden: Boolean,
    top: Dp,
    onOpenTimers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    val clock = rememberTimerClock()
    val ringing = timers.ringing
    val items: List<IslandItem> = timers.active.map { IslandItem.Timer(it) } + activities.map { IslandItem.Live(it) }

    var primaryKey by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val primary = items.firstOrNull { it.key == primaryKey } ?: items.firstOrNull()
    val secondary = items.firstOrNull { it.key != primary?.key }
    val extra = (items.size - 2).coerceAtLeast(0)
    if (primary == null) expanded = false

    // Aufgeklappt schließt sich die Insel nach einer Weile von selbst, wie bei Apple.
    LaunchedEffect(expanded, primary?.key) {
        if (expanded) {
            delay(10_000)
            expanded = false
        }
    }

    val mode: IslandMode? = when {
        ringing.isNotEmpty() -> IslandMode.Ringing(ringing.first(), ringing.size - 1)
        primary == null -> null
        expanded -> IslandMode.Expanded(primary)
        else -> IslandMode.Compact(primary)
    }

    Box(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = top),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = !hidden && mode != null,
            enter = if (reduced) fadeIn(tween(100)) else fadeIn(tween(160)) +
                scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.3f, transformOrigin = TransformOrigin(0.5f, 0f)),
            exit = if (reduced) fadeOut(tween(100)) else fadeOut(tween(160)) +
                scaleOut(tween(220), targetScale = 0.3f, transformOrigin = TransformOrigin(0.5f, 0f)),
        ) {
            // Beim Ausblenden bleibt die letzte Form stehen.
            var shown by remember { mutableStateOf(mode) }
            if (mode != null) shown = mode
            val current = shown ?: return@AnimatedVisibility
            val compact = current is IslandMode.Compact
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val radius by animateDpAsState(if (compact) CompactHeight / 2 else 44.dp, spring(dampingRatio = 0.8f, stiffness = 420f), label = "islandRadius")
                val shape = SquircleShape(radius)
                val ringBorder = current is IslandMode.Ringing
                AnimatedContent(
                    targetState = current,
                    contentKey = { m ->
                        when (m) {
                            is IslandMode.Compact -> "c-" + m.item.key
                            is IslandMode.Expanded -> "e-" + m.item.key
                            is IslandMode.Ringing -> "r-" + m.entry.id
                        }
                    },
                    transitionSpec = {
                        if (reduced) fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                        else (fadeIn(tween(200, delayMillis = 90)) + scaleIn(tween(260, delayMillis = 60), initialScale = 0.94f))
                            .togetherWith(fadeOut(tween(90)))
                            .using(SizeTransform(clip = true) { _, _ -> Morph })
                    },
                    modifier = Modifier
                        .clip(shape)
                        .background(Black)
                        .then(if (ringBorder) Modifier.border(1.dp, TimerOrange.copy(alpha = 0.45f), shape) else Modifier),
                    label = "island",
                ) { m ->
                    when (m) {
                        is IslandMode.Compact -> CompactContent(m.item, clock, liveNow) { expanded = true }
                        is IslandMode.Expanded -> ExpandedContent(m.item, timers, clock, liveNow, onOpenTimers) { expanded = false }
                        is IslandMode.Ringing -> RingingContent(m.entry, timers, m.extra, onOpenTimers)
                    }
                }
                // Zweite Aktivität als runde Blase neben der kompakten Kapsel.
                AnimatedVisibility(
                    visible = compact && secondary != null,
                    enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), initialScale = 0.2f, transformOrigin = TransformOrigin(0f, 0.5f)),
                    exit = fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.2f, transformOrigin = TransformOrigin(0f, 0.5f)),
                ) {
                    var bubble by remember { mutableStateOf(secondary) }
                    if (secondary != null) bubble = secondary
                    bubble?.let { item ->
                        SecondaryBubble(item, clock, extra) {
                            primaryKey = item.key
                            expanded = true
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Kompakt
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun CompactContent(item: IslandItem, clock: State<Long>, now: Instant, onTap: () -> Unit) {
    Row(
        Modifier
            .height(CompactHeight)
            .widthIn(min = 320.dp, max = 560.dp)
            .pressable(pressedScale = 0.97f, onClick = onTap)
            .padding(start = 10.dp, end = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        // So schmal wie der Inhalt, mindestens 320 dp; dann steht der Wert ganz rechts.
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Leading(item, clock, 42.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                item.name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp),
            )
        }
        Spacer(Modifier.width(20.dp))
        Trailing(item, clock, now)
    }
}

/** Symbol links: das Zifferblatt eines Timers bzw. die Symbolkachel einer Aktivität. */
@Composable
private fun Leading(item: IslandItem, clock: State<Long>, size: Dp) {
    when (item) {
        is IslandItem.Timer -> TimerDial(item.entry, clock, Modifier.size(size), compact = true)
        is IslandItem.Live -> LiveIconTile(item.activity, size, animate = false)
    }
}

/** Wichtigster Wert rechts: Restzeit des Timers, sonst Ankunft bzw. Countdown oder Fortschritt der Aktivität. */
@Composable
private fun Trailing(item: IslandItem, clock: State<Long>, now: Instant) {
    when (item) {
        is IslandItem.Timer -> if (item.entry.phase == TimerPhase.Paused) {
            Text("pausiert", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Secondary)
        } else {
            LiveTime(item.entry, clock, TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TimerOrange, fontFeatureSettings = "tnum"))
        }
        is IslandItem.Live -> {
            val a = item.activity
            val value = shortCountdown(a.eta, now)
                ?: a.fraction?.let { "${(it * 100).toInt()} %" }
            if (value != null) {
                Text(value, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = a.readableAccent, fontFeatureSettings = "tnum"), maxLines = 1)
            }
        }
    }
}

@Composable
private fun SecondaryBubble(item: IslandItem, clock: State<Long>, extra: Int, onTap: () -> Unit) {
    Box(
        Modifier
            .size(CompactHeight)
            .pressable(pressedScale = 0.9f, onClick = onTap)
            .clip(CircleShape)
            .background(Black),
        contentAlignment = Alignment.Center,
    ) {
        Leading(item, clock, 42.dp)
        if (extra > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(2.dp).clip(CircleShape).background(Color(0xFF3A3A3C)).padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text("+$extra", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

private val IslandItem.name: String
    get() = when (this) {
        is IslandItem.Timer -> entry.label
        is IslandItem.Live -> activity.title
    }

private val TimerEntry.label: String
    get() = if (kind == TimerKind.Timer) name?.let(TimerEmoji::label) ?: "Timer" else title

// ----------------------------------------------------------------------------------------------------------------
// Aufgeklappt
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun ExpandedContent(item: IslandItem, timers: Timers, clock: State<Long>, now: Instant, onOpenTimers: () -> Unit, onCollapse: () -> Unit) {
    when (item) {
        is IslandItem.Live -> LiveActivityContent(
            item.activity, now, expanded = true, spec = CornerSpec.scaled(1.2f),
            modifier = Modifier
                .width(ExpandedWidth)
                .pressable(pressedScale = 0.98f, onClick = onCollapse)
                .padding(horizontal = 30.dp, vertical = 26.dp),
        )
        is IslandItem.Timer -> TimerExpanded(item.entry, timers, clock, onOpenTimers, onCollapse)
    }
}

/** Timer aufgeklappt: großes Zifferblatt, Name, Restzeit und wann er klingelt; Pause, +1 Min, Stopp. */
@Composable
private fun TimerExpanded(entry: TimerEntry, timers: Timers, clock: State<Long>, onOpenTimers: () -> Unit, onCollapse: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    Column(
        Modifier
            .width(ExpandedWidth)
            .pressable(pressedScale = 0.98f, onClick = onCollapse)
            .padding(horizontal = 30.dp, vertical = 26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TimerDial(entry, clock, Modifier.size(108.dp).pressable(pressedScale = 0.94f, onClick = onOpenTimers), compact = true)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.label, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (entry.phase == TimerPhase.Paused) "pausiert" else "klingelt um " + entry.endsAt.atZone(zone).format(clock24),
                    fontSize = 18.sp, color = Secondary, maxLines = 1,
                )
            }
            LiveTime(entry, clock, TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Bold, color = TimerOrange, fontFeatureSettings = "tnum"))
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val paused = entry.phase == TimerPhase.Paused
            Pill(if (paused) "Fortsetzen" else "Pause", Color(0xFF3A3A3C), Modifier.weight(1f)) {
                if (paused) timers.resume(entry.id) else timers.pause(entry.id)
            }
            Pill("+1 Min", Color(0xFF3A3A3C), Modifier.weight(1f)) { timers.addMinute(entry.id) }
            Pill("Stopp", TimerOrange, Modifier.weight(1f)) { timers.cancel(entry.id) }
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Klingeln
// ----------------------------------------------------------------------------------------------------------------

/** Abgelaufener Timer: pulsierendes Symbol, Name, „Timer abgelaufen“, Stopp, +1 Min, Wiederholen. */
@Composable
private fun RingingContent(entry: TimerEntry, timers: Timers, extra: Int, onOpen: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        0.85f, 1.1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "pulse",
    )
    Column(
        Modifier
            .width(ExpandedWidth)
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .padding(horizontal = 30.dp, vertical = 26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                Modifier
                    .size(68.dp)
                    .graphicsLayer { scaleX = pulse; scaleY = pulse }
                    .clip(CircleShape)
                    .background(TimerOrange),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_timer), null, tint = Color.Black, modifier = Modifier.size(38.dp))
            }
            Column {
                Text(entry.label, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (entry.kind) {
                        TimerKind.Alarm -> "Weckzeit erreicht"
                        TimerKind.Reminder -> "Jetzt erinnern"
                        TimerKind.Timer -> "Timer abgelaufen"
                    } + if (extra > 0) " · $extra weitere" else "",
                    fontSize = 19.sp, color = TimerOrange,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Stopp", TimerOrange, Modifier.weight(1f)) { timers.cancel(entry.id) }
            Pill("+1 Min", Color(0xFF3A3A3C), Modifier.weight(1f)) { timers.addMinute(entry.id) }
            Pill("Wiederholen", Color(0xFF3A3A3C), Modifier.weight(1.3f)) { timers.repeat(entry.id) }
        }
    }
}

@Composable
private fun Pill(label: String, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .clip(RoundedCornerShape(28.dp))
            .background(fill)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = if (fill == TimerOrange) Color.Black else Color.White, maxLines = 1)
    }
}
