package de.heimdash.ui.island

import de.heimdash.tr
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import de.heimdash.data.LiveActivities
import de.heimdash.data.LiveLinks
import de.heimdash.data.LiveSnoozes
import de.heimdash.data.WasteReminders
import de.heimdash.data.WasteSchedule
import de.heimdash.data.VacuumCommand
import de.heimdash.data.VacuumLive
import de.heimdash.ui.live.ExpandedSpec
import de.heimdash.ui.live.SlideToConfirm
import de.heimdash.ui.live.LiveTabBrush
import de.heimdash.ui.live.LiveTabShape
import de.heimdash.ui.live.RestSpec
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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

/** Was die Insel gerade zeigt. Jede Form hat ihren eigenen Inhalt, die Lasche ändert dazwischen nur ihre Größe. */
private sealed interface IslandMode {
    /** Stabiler Schlüssel je Form und Eintrag; die Überblendung hängt nur daran, nicht an den sich ändernden Daten. */
    val key: String

    data class Compact(val item: IslandItem) : IslandMode {
        override val key get() = "c-" + item.key
    }

    data class Expanded(val item: IslandItem) : IslandMode {
        override val key get() = "e-" + item.key
    }

    /** Ruhezustand: bis zu zwei Live-Aktivitäten groß, von weitem lesbar. */
    data class Rest(val activities: List<LiveActivity>) : IslandMode {
        override val key get() = "rest"
    }

    data class Ringing(val entry: TimerEntry, val extra: Int) : IslandMode {
        override val key get() = "r-" + entry.id
    }
}

private val CompactHeight = 84.dp
/** Abstand des Symbols zum Rand der kompakten Lasche, rundum gleich. */
private val CompactInset = 14.dp
/** Symbol in der kompakten Lasche; mit dem Rand ergibt das genau die Laschenhöhe. */
private val CompactIcon = CompactHeight - CompactInset * 2
private val ExpandedWidth = 640.dp
private val LiveWideWidth = 1000.dp
private val Secondary = Color.White.copy(alpha = 0.55f)
private val clock24 = DateTimeFormatter.ofPattern("HH:mm")

/** Größe der Lasche: eine Feder für Breite und Höhe, damit Ruhe, kompakt und aufgeklappt ineinander wachsen. */
private val Morph = spring<IntSize>(dampingRatio = 0.82f, stiffness = 380f)

/**
 * Lasche am oberen Displayrand (Dynamic Island wie bei iPhone und HomeView) für laufende Timer und Live-Aktivitäten,
 * egal wo man gerade ist. Sie hängt am Rand: unten Squircle-Ecken, oben gehen die Seiten mit konkaven Rundungen in
 * den Rand über ([LiveTabShape]). In einer App ([attached] = false) schwebt sie rundum abgerundet unter der Kopfzeile.
 *
 * - **Ruhe** ([resting]): Live-Aktivitäten groß, von weitem lesbar (bei der Müllabfuhr wackelnde Tonnen).
 * - **Kompakt** (beim Bedienen): links Symbol bzw. Zifferblatt, daneben der Name, rechts der wichtigste Wert. Eine
 *   zweite Aktivität sitzt als runde Blase daneben, ab drei mit „+n“.
 * - **Aufgeklappt** (Antippen, auch in Ruhe): groß, die Details in einer dezenten Zeile; bei der Müllabfuhr dazu
 *   „Zum Erledigen schieben“; bei Timern Pause, +1 Min, Stopp. Antippen des
 *   Kopfes, Antippen außerhalb der Lasche oder 20 Sekunden ohne Berührung klappt zu.
 * - **Klingeln:** Ein abgelaufener Timer klappt die Lasche von selbst zur Meldung auf.
 *
 * Zwischen den Formen bleibt die Lasche am selben Ort und ändert nur ihre Größe; der Inhalt blendet über. Die Fläche
 * ist immer deckend: Hintergrund und Zuschnitt sitzen auf einer Box mit `animateContentSize`, nicht auf dem
 * überblendenden Inhalt (siehe `docs/live-activities.md`, „Fehler beim Aufklappen“).
 */
@Composable
fun DynamicIsland(
    timers: Timers,
    activities: List<LiveActivity>,
    liveNow: Instant,
    hidden: Boolean,
    resting: Boolean,
    dimmed: Boolean,
    attached: Boolean,
    top: Dp,
    onOpenTimers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    val clock = rememberTimerClock()
    val ringing = timers.ringing
    // Geschlummerte und erledigte sofort weglassen, nicht erst beim nächsten Takt der Liste.
    val doneDay = WasteReminders.doneFor
    val shownActivities = activities.filter { a ->
        !LiveSnoozes.isHidden(a.id, liveNow) &&
            !(a.id == WasteSchedule.Id && doneDay != null && LiveActivities.wasteDay(liveNow) == doneDay)
    }
    val items: List<IslandItem> = timers.active.map { IslandItem.Timer(it) } + shownActivities.map { IslandItem.Live(it) }

    var primaryKey by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    // Jede Berührung im aufgeklappten Zustand zählt hoch und hält die Lasche offen.
    var touches by remember { mutableIntStateOf(0) }
    val primary = items.firstOrNull { it.key == primaryKey } ?: items.firstOrNull()
    val secondary = items.firstOrNull { it.key != primary?.key }
    val extra = (items.size - 2).coerceAtLeast(0)
    if (primary == null) expanded = false

    // Nach „In 30 Min.“ ist die Zeit um: die Aktivität aufklappen.
    val remind = LiveSnoozes.remind
    LaunchedEffect(remind, items.size) {
        val id = remind ?: return@LaunchedEffect
        if (items.any { it.key == "live-$id" }) {
            primaryKey = "live-$id"
            expanded = true
            LiveSnoozes.remind = null
        }
    }

    LaunchedEffect(expanded, primary?.key, touches) {
        if (expanded) {
            delay(20_000)
            expanded = false
        }
    }

    val restItems = shownActivities.take(2)
    val mode: IslandMode? = when {
        ringing.isNotEmpty() -> IslandMode.Ringing(ringing.first(), ringing.size - 1)
        primary == null -> null
        expanded -> IslandMode.Expanded(primary)
        resting && restItems.isNotEmpty() -> IslandMode.Rest(restItems)
        else -> IslandMode.Compact(primary)
    }

    // Unterkante der Ruhe-Lasche melden, damit oben stehende Uhren ausweichen ([LiveTabInsets]). Auch beim Aufklappen
    // aus der Ruhe bleibt der Abstand, damit die Uhr nicht hin und her springt.
    var restBottom by remember { mutableFloatStateOf(0f) }
    val clearing = !hidden && resting && restItems.isNotEmpty() && (mode is IslandMode.Rest || mode is IslandMode.Expanded)
    // Freigeben erst, wenn die Ruhe-Lasche ein paar Sekunden weg ist: Ein kurzes Flackern (Anwesenheit, Wechsel in die
    // kompakte Form) ließ die Uhr sonst ständig hoch- und wieder herunterspringen.
    LaunchedEffect(clearing, restBottom) {
        if (clearing && restBottom > 0f) LiveTabInsets.restBottomPx = restBottom
        else {
            delay(4_000)
            LiveTabInsets.restBottomPx = 0f
        }
    }
    DisposableEffect(Unit) { onDispose { LiveTabInsets.restBottomPx = 0f } }

    // Gegen Einbrennen driftet die Lasche in Ruhe langsam ein paar Punkte zur Seite; beim Bedienen steht sie mittig.
    val slot = liveNow.epochSecond / 120
    val drift by animateFloatAsState(
        if (reduced || mode !is IslandMode.Rest) 0f else 12f * kotlin.math.sin(slot * 0.9).toFloat(),
        if (mode is IslandMode.Rest) tween(30_000, easing = LinearEasing) else tween(400),
        label = "tabDrift",
    )
    // Abgedunkelt wird nur der Inhalt zurückgenommen, nie die Fläche: Sie bleibt deckend, sonst scheint die Uhr durch.
    val contentAlpha by animateFloatAsState(if (dimmed && mode is IslandMode.Rest) 0.8f else 1f, tween(2_000), label = "tabDim")

    val insets = if (attached) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal) else WindowInsets.safeDrawing
    Box(
        modifier.fillMaxSize().windowInsetsPadding(insets).padding(top = top),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Aufgeklappt: Antippen irgendwo außerhalb der Lasche klappt sie wieder zu (der Tipp geht nicht durch).
        if (!hidden && mode is IslandMode.Expanded) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { expanded = false } })
        }
        AnimatedVisibility(
            visible = !hidden && mode != null,
            // Fährt aus dem Rand heraus und wieder hinein.
            enter = if (reduced) fadeIn(tween(100)) else fadeIn(tween(160)) +
                expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top),
            exit = if (reduced) fadeOut(tween(100)) else fadeOut(tween(220)) +
                shrinkVertically(tween(260), shrinkTowards = Alignment.Top),
        ) {
            // Beim Ausblenden bleibt die letzte Form stehen.
            var shown by remember { mutableStateOf(mode) }
            if (mode != null) shown = mode
            val current = shown ?: return@AnimatedVisibility
            // Daten je Schlüssel, damit der ausblendende Inhalt seine letzte Form behält.
            val byKey = remember { mutableStateMapOf<String, IslandMode>() }
            byKey[current.key] = current
            val compact = current is IslandMode.Compact
            val tabSpring = spring<Dp>(dampingRatio = 0.82f, stiffness = 380f)
            val radius by animateDpAsState(
                when (current) {
                    is IslandMode.Compact -> CompactHeight / 2
                    is IslandMode.Rest -> 40.dp
                    else -> 36.dp
                },
                tabSpring, label = "tabRadius",
            )
            val flare by animateDpAsState(
                when {
                    !attached -> 0.dp
                    current is IslandMode.Compact -> 26.dp
                    current is IslandMode.Rest -> 44.dp
                    else -> 38.dp
                },
                tabSpring, label = "tabFlare",
            )
            val shape = LiveTabShape(radius, flare)
            Row(
                Modifier.graphicsLayer { translationX = drift.dp.toPx() },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .clip(shape)
                        .background(LiveTabBrush)
                        .then(if (current is IslandMode.Ringing) Modifier.border(1.dp, TimerOrange.copy(alpha = 0.45f), shape) else Modifier)
                        .animateContentSize(if (reduced) spring(stiffness = Spring.StiffnessHigh) else Morph)
                        .padding(horizontal = flare.coerceAtLeast(0.dp)),
                ) {
                    Crossfade(
                        targetState = current.key,
                        modifier = Modifier.graphicsLayer { alpha = contentAlpha },
                        animationSpec = if (reduced) tween(100) else tween(220),
                        label = "island",
                    ) { key ->
                        when (val m = byKey[key] ?: return@Crossfade) {
                            is IslandMode.Compact -> CompactContent(m.item, clock, liveNow) {
                                val live = (m.item as? IslandItem.Live)?.activity
                                if (live == null || !LiveLinks.open(live.id)) {
                                    primaryKey = m.item.key
                                    expanded = true
                                }
                            }
                            is IslandMode.Rest -> RestContent(
                                m.activities, liveNow,
                                Modifier.onGloballyPositioned { restBottom = it.positionInWindow().y + it.size.height },
                            ) { a ->
                                // Aktivitäten mit eigener App (etwa „Paket kommt“) öffnen diese statt aufzuklappen.
                                if (!LiveLinks.open(a.id)) {
                                    primaryKey = "live-" + a.id
                                    expanded = true
                                }
                            }
                            is IslandMode.Expanded -> ExpandedContent(
                                m.item, timers, clock, liveNow, onOpenTimers,
                                onInteract = { touches++ },
                                onCollapse = { expanded = false },
                            )
                            is IslandMode.Ringing -> RingingContent(m.entry, timers, m.extra, onOpenTimers)
                        }
                    }
                }
                // Zweite Aktivität als runde Blase neben der kompakten Lasche.
                AnimatedVisibility(
                    visible = compact && secondary != null,
                    enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), initialScale = 0.2f, transformOrigin = TransformOrigin(0f, 0.5f)),
                    exit = fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.2f, transformOrigin = TransformOrigin(0f, 0.5f)),
                ) {
                    var bubble by remember { mutableStateOf(secondary) }
                    if (secondary != null) bubble = secondary
                    bubble?.let { item ->
                        SecondaryBubble(item, clock, extra, Modifier.padding(top = if (attached) 8.dp else 0.dp)) {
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
// Ruhe
// ----------------------------------------------------------------------------------------------------------------

/** Ruhezustand: eine oder zwei Aktivitäten groß, durch eine Linie getrennt. Antippen klappt die jeweilige auf. */
@Composable
private fun RestContent(activities: List<LiveActivity>, now: Instant, modifier: Modifier = Modifier, onTap: (LiveActivity) -> Unit) {
    Column(modifier.width(LiveWideWidth)) {
        activities.forEachIndexed { i, a ->
            if (i > 0) Box(Modifier.padding(horizontal = 44.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            LiveActivityContent(
                a, now, expanded = false,
                spec = if (activities.size > 1) RestSpec.scaled(0.72f) else RestSpec,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(a.id) { detectTapGestures { onTap(a) } }
                    .padding(start = 44.dp, end = 44.dp, top = if (i == 0) 26.dp else 20.dp, bottom = 26.dp),
            )
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Kompakt
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun CompactContent(item: IslandItem, clock: State<Long>, now: Instant, onTap: () -> Unit) {
    // Ohne Wert rechts (etwa die Müllabfuhr) so schmal wie Symbol und Text, damit nichts nach links verrutscht; mit
    // Wert mindestens 400 dp, dann steht er ganz rechts.
    val hasTrailing = item is IslandItem.Timer || (item as IslandItem.Live).let { shortCountdown(it.activity.eta, now) != null || it.activity.fraction != null }
    Row(
        Modifier
            .height(CompactHeight)
            .widthIn(min = if (hasTrailing) 400.dp else 0.dp, max = 680.dp)
            .pressable(pressedScale = 0.97f, onClick = onTap)
            // Das Symbol sitzt rundum gleich weit vom Rand; rechts etwas mehr Luft, weil dort die Rundung beginnt.
            .padding(start = CompactInset, end = CompactInset + 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Leading(item, clock, CompactIcon)
            Spacer(Modifier.width(16.dp))
            Text(
                item.name, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 420.dp),
            )
        }
        Spacer(Modifier.width(20.dp))
        Trailing(item, clock, now)
    }
}

/**
 * Symbol links: das Zifferblatt eines Timers bzw. die Symbolkachel einer Aktivität. Die Kachel ist konzentrisch zur
 * Kapsel der kompakten Lasche (Radius = halbe Laschenhöhe − Abstand), also rund, damit ihr Rand parallel zur
 * Rundung der Lasche läuft.
 */
@Composable
private fun Leading(item: IslandItem, clock: State<Long>, size: Dp) {
    when (item) {
        is IslandItem.Timer -> TimerDial(item.entry, clock, Modifier.size(size), compact = true)
        is IslandItem.Live -> LiveIconTile(item.activity, size, animate = false, corner = size / 2)
    }
}

/** Wichtigster Wert rechts: Restzeit des Timers, sonst Ankunft bzw. Countdown oder Fortschritt der Aktivität. */
@Composable
private fun Trailing(item: IslandItem, clock: State<Long>, now: Instant) {
    when (item) {
        is IslandItem.Timer -> if (item.entry.phase == TimerPhase.Paused) {
            Text(tr(R.string.island_paused), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Secondary)
        } else {
            LiveTime(item.entry, clock, TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TimerOrange, fontFeatureSettings = "tnum"))
        }
        is IslandItem.Live -> {
            val a = item.activity
            val value = if (VacuumLive.isVacuum(a.id)) VacuumLive.trailing(a)
            else shortCountdown(a.eta, now) ?: a.fraction?.let { "${(it * 100).toInt()} %" }
            if (value != null) {
                Text(value, style = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.Bold, color = a.readableAccent, fontFeatureSettings = "tnum"), maxLines = 1)
            }
        }
    }
}

@Composable
private fun SecondaryBubble(item: IslandItem, clock: State<Long>, extra: Int, modifier: Modifier = Modifier, onTap: () -> Unit) {
    Box(
        modifier
            .size(CompactHeight)
            .pressable(pressedScale = 0.9f, onClick = onTap)
            .clip(CircleShape)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Leading(item, clock, CompactIcon)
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
    get() = if (kind == TimerKind.Timer) name?.let(TimerEmoji::label) ?: tr(R.string.island_timer) else title

// ----------------------------------------------------------------------------------------------------------------
// Aufgeklappt
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun ExpandedContent(
    item: IslandItem,
    timers: Timers,
    clock: State<Long>,
    now: Instant,
    onOpenTimers: () -> Unit,
    onInteract: () -> Unit,
    onCollapse: () -> Unit,
) {
    when (item) {
        is IslandItem.Live -> LiveExpanded(item.activity, now, onInteract, onCollapse)
        is IslandItem.Timer -> TimerExpanded(item.entry, timers, clock, onOpenTimers, onCollapse)
    }
}

/**
 * Live-Aktivität aufgeklappt: groß mit Timeline und einer dezenten Detailzeile, bei der Müllabfuhr darunter über die
 * volle Breite „Zum Erledigen schieben“. Antippen des Inhalts klappt zu; der Schieberegler fängt seine Berührungen selbst.
 */
@Composable
private fun LiveExpanded(activity: LiveActivity, now: Instant, onInteract: () -> Unit, onCollapse: () -> Unit) {
    val isWaste = activity.id == WasteSchedule.Id
    Column(Modifier.width(LiveWideWidth).padding(start = 40.dp, end = 40.dp, top = 28.dp, bottom = 34.dp)) {
        LiveActivityContent(
            activity, now, expanded = true, spec = ExpandedSpec,
            modifier = Modifier.fillMaxWidth().pointerInput(activity.id) { detectTapGestures { onCollapse() } },
        )
        if (VacuumLive.isVacuum(activity.id)) {
            // Saugroboter: Pause bzw. Fortsetzen und zurück zur Station.
            val entity = VacuumLive.entityId(activity.id)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (activity.state) {
                    VacuumLive.Cleaning -> Pill(tr(R.string.island_pause), Color(0xFF3A3A3C), Modifier.weight(1f)) {
                        onInteract()
                        VacuumLive.command(entity, VacuumCommand.Pause)
                    }
                    VacuumLive.Paused -> Pill(tr(R.string.island_resume), Color(0xFF3A3A3C), Modifier.weight(1f)) {
                        onInteract()
                        VacuumLive.command(entity, VacuumCommand.Start)
                    }
                }
                if (activity.state != VacuumLive.Returning) {
                    Pill(tr(R.string.island_to_dock), Color(0xFF3A3A3C), Modifier.weight(1f)) {
                        VacuumLive.command(entity, VacuumCommand.Return)
                        onCollapse()
                    }
                }
            }
        }
        if (activity.id == de.heimdash.data.WasherLive.Id && activity.state == de.heimdash.data.WasherLive.Done) {
            Spacer(Modifier.height(28.dp))
            SlideToConfirm(
                tr(R.string.island_swipe_done), activity.readableAccent,
                onConfirm = {
                    de.heimdash.data.WasherLive.dismiss()
                    onCollapse()
                },
                modifier = Modifier.fillMaxWidth(),
                onInteract = onInteract,
            )
        }
        if (isWaste) {
            Spacer(Modifier.height(28.dp))
            SlideToConfirm(
                tr(R.string.island_swipe_done), activity.readableAccent,
                onConfirm = {
                    LiveActivities.wasteDay(Instant.now())?.let { WasteReminders.done(it) }
                    onCollapse()
                },
                modifier = Modifier.fillMaxWidth(),
                onInteract = onInteract,
            )
        }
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
                    if (entry.phase == TimerPhase.Paused) tr(R.string.island_paused) else tr(R.string.island_rings_at) + entry.endsAt.atZone(zone).format(clock24),
                    fontSize = 18.sp, color = Secondary, maxLines = 1,
                )
            }
            LiveTime(entry, clock, TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Bold, color = TimerOrange, fontFeatureSettings = "tnum"))
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val paused = entry.phase == TimerPhase.Paused
            Pill(if (paused) tr(R.string.island_resume) else tr(R.string.island_pause), Color(0xFF3A3A3C), Modifier.weight(1f)) {
                if (paused) timers.resume(entry.id) else timers.pause(entry.id)
            }
            Pill(tr(R.string.island_plus_min), Color(0xFF3A3A3C), Modifier.weight(1f)) { timers.addMinute(entry.id) }
            Pill(tr(R.string.island_stop), TimerOrange, Modifier.weight(1f)) { timers.cancel(entry.id) }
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
                        TimerKind.Alarm -> tr(R.string.island_alarm_reached)
                        TimerKind.Reminder -> tr(R.string.island_remind_now)
                        TimerKind.Timer -> tr(R.string.island_timer_done)
                    } + if (extra > 0) tr(R.string.island_n_more, extra) else "",
                    fontSize = 19.sp, color = TimerOrange,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(tr(R.string.island_stop), TimerOrange, Modifier.weight(1f)) { timers.cancel(entry.id) }
            Pill(tr(R.string.island_plus_min), Color(0xFF3A3A3C), Modifier.weight(1f)) { timers.addMinute(entry.id) }
            Pill(tr(R.string.island_repeat), Color(0xFF3A3A3C), Modifier.weight(1.3f)) { timers.repeat(entry.id) }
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
