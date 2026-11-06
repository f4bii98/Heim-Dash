package de.heimdash.ui.live

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.LiveActivity
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Standardfarbe, wenn eine Aktivität keine eigene `accent` mitbringt: das Grün der Live-Aktivitäten unter iOS. */
val LiveDefaultAccent = Color(0xFF30D158)

private val Secondary = Color.White.copy(alpha = 0.62f)
private val Track = Color.White.copy(alpha = 0.18f)
private val clock = DateTimeFormatter.ofPattern("HH:mm")

/** Laufende Zeit für Countdown und Vorschau; alle zwei Sekunden reicht für Minutenanzeigen und einen ruhigen Balken. */
@Composable
fun rememberLiveNow(): State<Instant> = produceState(Instant.now()) {
    while (true) {
        value = Instant.now()
        delay(2_000)
    }
}

val LiveActivity.accentColor: Color get() = accent?.let { Color(it) } ?: LiveDefaultAccent

/** Symbol zu `mdi:…`; was nicht bekannt ist, bekommt ein neutrales Symbol. */
@DrawableRes
fun liveIcon(mdi: String?): Int {
    val n = mdi?.removePrefix("mdi:")?.lowercase().orEmpty()
    fun has(vararg words: String) = words.any { it in n }
    return when {
        n.isEmpty() -> R.drawable.ic_notifications_active
        has("trash", "delete", "recycle", "bin") -> R.drawable.ic_delete
        has("truck", "package", "parcel", "dolly") -> R.drawable.ic_local_shipping
        has("train", "tram", "subway", "bus") -> R.drawable.ic_train
        has("car", "taxi", "van", "jeep", "steering") -> R.drawable.ic_directions_car
        has("walk", "run", "bike", "bicycle", "navigation", "map-marker-path") -> R.drawable.ic_near_me
        has("map-marker", "crosshairs", "pin") -> R.drawable.ic_location_on
        has("home", "house") -> R.drawable.ic_home
        has("timer") -> R.drawable.ic_timer
        has("clock", "alarm") -> R.drawable.ic_schedule
        has("calendar") -> R.drawable.ic_calendar_month
        has("washing", "dishwasher", "water", "tumble") -> R.drawable.ic_water_drop
        has("flash", "lightning", "battery", "ev-", "power-plug", "solar") -> R.drawable.ic_bolt
        has("fire", "flame") -> R.drawable.ic_flame
        has("thermo", "radiator", "heat") -> R.drawable.ic_thermostat
        has("snow") -> R.drawable.ic_snow
        has("umbrella", "rain", "weather-pour") -> R.drawable.ic_umbrella
        has("sun", "weather") -> R.drawable.ic_wb_sunny
        has("oven", "stove") -> R.drawable.ic_oven
        has("pot", "food", "silverware", "chef") -> R.drawable.ic_pot
        has("cart", "shopping", "basket") -> R.drawable.ic_shopping_cart
        has("music", "spotify", "speaker") -> R.drawable.ic_music_note
        has("lock", "door", "key") -> R.drawable.ic_lock
        has("bell", "doorbell") -> R.drawable.ic_notifications_active
        has("account", "person", "human") -> R.drawable.ic_person
        has("lightbulb", "lamp") -> R.drawable.ic_lightbulb
        has("fan") -> R.drawable.ic_mode_fan
        has("camera", "cctv") -> R.drawable.ic_videocam
        has("heart") -> R.drawable.ic_favorite
        has("star") -> R.drawable.ic_star
        else -> R.drawable.ic_notifications_active
    }
}

/** „in 14 Min“, „in 1 Std 5 Min“, „jetzt“; null ohne `eta`. */
fun countdown(eta: Instant?, now: Instant): String? {
    eta ?: return null
    val minutes = Duration.between(now, eta).seconds.let { (it + 59) / 60 }
    return when {
        minutes <= 0 -> "jetzt"
        minutes < 60 -> "in $minutes Min"
        else -> "in ${minutes / 60} Std" + if (minutes % 60 != 0L) " ${minutes % 60} Min" else ""
    }
}

private fun shortCountdown(eta: Instant?, now: Instant): String? {
    eta ?: return null
    val minutes = Duration.between(now, eta).seconds.let { (it + 59) / 60 }
    return when {
        minutes <= 0 -> "jetzt"
        minutes < 60 -> "$minutes Min"
        else -> "${minutes / 60}:%02d".format(minutes % 60)
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Timeline
// ----------------------------------------------------------------------------------------------------------------

/**
 * Horizontaler Pfad mit einem Punkt je Schritt, gefülltem Fortschritt und einem Marker an der aktuellen Stelle.
 * Ohne Schritte ein schlichter Fortschrittsbalken. Änderungen gleiten mit einer Feder nach.
 */
@Composable
fun LiveTimeline(activity: LiveActivity, modifier: Modifier = Modifier, large: Boolean = true) {
    val fraction = activity.fraction ?: return
    val accent = activity.accentColor
    val reduced = LocalReducedMotion.current
    val animated by animateFloatAsState(
        fraction,
        if (reduced) tween(0) else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessVeryLow),
        label = "liveProgress",
    )
    val steps = activity.steps
    val reached = activity.currentStep ?: -1
    val lineHeight = if (large) 6.dp else 4.dp
    val dot = if (large) 12.dp else 8.dp
    val marker = if (large) 24.dp else 16.dp
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(marker)) {
            val inset = marker.toPx() / 2
            val w = size.width - 2 * inset
            val cy = size.height / 2
            val lh = lineHeight.toPx()
            drawRoundRect(Track, Offset(inset, cy - lh / 2), Size(w, lh), CornerRadius(lh / 2))
            drawRoundRect(accent, Offset(inset, cy - lh / 2), Size(w * animated, lh), CornerRadius(lh / 2))
            if (steps.size >= 2) {
                steps.indices.forEach { i ->
                    val x = inset + w * i / steps.lastIndex
                    val done = x <= inset + w * animated + 0.5f
                    drawCircle(if (done) accent else Color(0xFF3A3A3C), dot.toPx() / 2, Offset(x, cy))
                    if (!done) drawCircle(Color.White.copy(alpha = 0.35f), dot.toPx() / 2, Offset(x, cy), style = Stroke(1.dp.toPx()))
                }
            }
            val mx = inset + w * animated
            drawCircle(accent.copy(alpha = 0.28f), marker.toPx() / 2, Offset(mx, cy))
            drawCircle(Color.White, marker.toPx() * 0.32f, Offset(mx, cy))
            drawCircle(accent, marker.toPx() * 0.32f, Offset(mx, cy), style = Stroke(2.5.dp.toPx()))
        }
        if (steps.size >= 2 && activity.stepIcons) {
            // Kurzform `steps: 5`: Punkte ohne Beschriftung, Arbeit am Anfang, Zuhause am Ende.
            Spacer(Modifier.height(if (large) 6.dp else 4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val iconSize = if (large) 20.dp else 15.dp
                Icon(painterResource(R.drawable.ic_work), "Arbeit", tint = if (reached >= 0) accent else Secondary, modifier = Modifier.size(iconSize))
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_home), "Zuhause", tint = if (reached == steps.lastIndex) accent else Secondary, modifier = Modifier.size(iconSize))
            }
        } else if (steps.size >= 2) {
            Spacer(Modifier.height(if (large) 6.dp else 4.dp))
            StepLabels(steps, reached, accent, inset = marker / 2, fontSize = if (large) 15 else 12)
        }
    }
}

/** Beschriftungen mittig unter den Punkten, am Rand bündig, damit nichts abgeschnitten wird. */
@Composable
private fun StepLabels(steps: List<String>, reached: Int, accent: Color, inset: Dp, fontSize: Int) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            steps.forEachIndexed { i, label ->
                val color by animateColorAsState(
                    when {
                        i == reached -> accent
                        i < reached -> Color.White.copy(alpha = 0.85f)
                        else -> Secondary
                    },
                    label = "stepLabel",
                )
                Text(
                    label, fontSize = fontSize.sp, color = color, maxLines = 1,
                    fontWeight = if (i == reached || i == 0 || i == steps.lastIndex) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        },
    ) { measurables, constraints ->
        val loose = Constraints(maxWidth = (constraints.maxWidth / steps.size.coerceAtLeast(1)) * 2)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val pad = inset.roundToPx()
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val center = pad + (width - 2 * pad) * i / steps.lastIndex.coerceAtLeast(1)
                val x = (center - p.width / 2).coerceIn(0, (width - p.width).coerceAtLeast(0))
                p.place(x, 0)
            }
        }
    }
}

/** Kleiner Fortschrittsring für die Pille. */
@Composable
private fun ProgressRing(fraction: Float, accent: Color, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(fraction, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessVeryLow), label = "ring")
    Canvas(modifier) {
        val stroke = 3.5.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(Track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        drawArc(accent, -90f, 360f * animated, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Karte
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun IconBadge(activity: LiveActivity, size: Dp) {
    val accent = activity.accentColor
    Box(Modifier.size(size).clip(CircleShape).background(accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(liveIcon(activity.icon)), null, tint = accent, modifier = Modifier.size(size * 0.56f))
    }
}

/**
 * Inhalt einer Live-Aktivität im Stil des Sperrbildschirms: Symbol, Titel, Untertitel, rechts Ankunft und
 * Countdown, darunter die Timeline. [expanded] zeigt zusätzlich `details`.
 */
@Composable
fun LiveActivityContent(activity: LiveActivity, now: Instant, expanded: Boolean, modifier: Modifier = Modifier, scale: Float = 1f) {
    val accent = activity.accentColor
    val zone = remember { ZoneId.systemDefault() }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(activity, (52 * scale).dp)
            Spacer(Modifier.width((16 * scale).dp))
            Column(Modifier.weight(1f)) {
                Text(
                    activity.title, fontSize = (25 * scale).sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                    maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                activity.subtitle?.let {
                    Text(it, fontSize = (17 * scale).sp, color = Secondary, maxLines = if (expanded) 3 else 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val eta = activity.eta
            if (eta != null) {
                Spacer(Modifier.width((16 * scale).dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("Ankunft", fontSize = (14 * scale).sp, color = Secondary)
                    Text(
                        clock.format(eta.atZone(zone)), fontSize = (32 * scale).sp, fontWeight = FontWeight.Bold,
                        fontFamily = InterDisplay, color = Color.White, maxLines = 1,
                    )
                    countdown(eta, now)?.let { Text(it, fontSize = (15 * scale).sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1) }
                }
            } else {
                activity.fraction?.takeIf { activity.steps.isEmpty() }?.let { f ->
                    Spacer(Modifier.width((16 * scale).dp))
                    Text("${(f * 100).roundToInt()} %", fontSize = (26 * scale).sp, fontWeight = FontWeight.Bold, fontFamily = InterDisplay, color = accent)
                }
            }
        }
        if (activity.fraction != null) {
            Spacer(Modifier.height((18 * scale).dp))
            LiveTimeline(activity, large = scale >= 1f)
        }
        if (expanded && activity.details.isNotEmpty()) {
            Spacer(Modifier.height((16 * scale).dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            Spacer(Modifier.height((12 * scale).dp))
            Column(verticalArrangement = Arrangement.spacedBy((6 * scale).dp)) {
                activity.details.forEach { line ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = (8 * scale).dp).size((6 * scale).dp).clip(CircleShape).background(accent.copy(alpha = 0.8f)))
                        Spacer(Modifier.width((10 * scale).dp))
                        Text(line, fontSize = (17 * scale).sp, color = Color.White.copy(alpha = 0.86f))
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Ruhebildschirm
// ----------------------------------------------------------------------------------------------------------------

/**
 * Karten im Stil des Sperrbildschirms unten in der Mitte, über Faces und Foto-Uhr. Gegen Einbrennen driften sie
 * langsam um einige Punkte; abgedunkelt werden sie etwas zurückgenommen. Antippen klappt `details` auf.
 */
@Composable
fun LiveActivityRestCards(activities: List<LiveActivity>, now: Instant, visible: Boolean, dimmed: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    // Drift: alle zwei Minuten ein neues Ziel auf einer langsamen Lissajous-Bahn, weich angefahren.
    val slot = now.epochSecond / 120
    val driftX by animateFloatAsState(if (reduced) 0f else 14f * sin(slot * 0.9).toFloat(), tween(30_000, easing = LinearEasing), label = "driftX")
    val driftY by animateFloatAsState(if (reduced) 0f else 8f * sin(slot * 0.55 + PI / 3).toFloat(), tween(30_000, easing = LinearEasing), label = "driftY")
    val alpha by animateFloatAsState(if (dimmed) 0.78f else 1f, tween(2_000), label = "liveDim")
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(visible) { if (!visible) expandedId = null }

    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = visible && activities.isNotEmpty(),
            enter = fadeIn(tween(700)) + slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)) { it / 3 },
            exit = fadeOut(tween(400)) + slideOutVertically(tween(400)) { it / 4 },
        ) {
            var shown by remember { mutableStateOf(activities) }
            if (activities.isNotEmpty()) shown = activities
            Column(
                Modifier
                    .padding(bottom = 40.dp)
                    .graphicsLayer {
                        translationX = driftX.dp.toPx()
                        translationY = driftY.dp.toPx()
                        this.alpha = alpha
                    }
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(0.62f)
                    .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val top = shown.take(MaxRestCards)
                top.forEach { a ->
                    val expanded = expandedId == a.id
                    LiveActivityContent(
                        a, now, expanded,
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(34.dp))
                            .background(Color.Black.copy(alpha = 0.52f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(34.dp))
                            .pointerInput(a.id) { detectTapGestures { expandedId = if (expanded) null else a.id } }
                            .padding(horizontal = 26.dp, vertical = 22.dp),
                        scale = if (top.size > 1 && !expanded) 0.9f else 1f,
                    )
                }
                if (shown.size > MaxRestCards) {
                    Text(
                        "und ${shown.size - MaxRestCards} weitere", fontSize = 15.sp, color = Secondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }
}

private const val MaxRestCards = 2

// ----------------------------------------------------------------------------------------------------------------
// Pille oben (wie die Dynamic Island)
// ----------------------------------------------------------------------------------------------------------------

/**
 * Kompakte schwarze Pille oben in der Mitte, solange das Tablet bedient wird. Sie zeigt die wichtigste Aktivität
 * und einen Zähler für weitere. Antippen klappt sie zur großen Karte mit Timeline, Ankunft und `details` auf;
 * Hochwischen oder Tippen daneben klappt sie wieder ein.
 */
@Composable
fun LiveActivityIsland(activities: List<LiveActivity>, now: Instant, visible: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    var expanded by remember { mutableStateOf(false) }
    var focusId by remember { mutableStateOf<String?>(null) }
    val show = visible && activities.isNotEmpty()
    LaunchedEffect(show) { if (!show) expanded = false }

    Box(modifier.fillMaxSize()) {
        // Tippen außerhalb klappt ein. Nur aufgeklappt vorhanden, damit die Pille sonst nichts abfängt.
        AnimatedVisibility(expanded && show, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .pointerInput(Unit) { detectTapGestures { expanded = false } },
            )
        }
        AnimatedVisibility(
            visible = show,
            modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 10.dp),
            enter = if (reduced) fadeIn(tween(120)) else fadeIn(tween(160)) +
                scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.4f, transformOrigin = TransformOrigin(0.5f, 0f)),
            exit = if (reduced) fadeOut(tween(120)) else fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.5f, transformOrigin = TransformOrigin(0.5f, 0f)),
        ) {
            var shown by remember { mutableStateOf(activities) }
            if (activities.isNotEmpty()) shown = activities
            val primary = shown.firstOrNull { it.id == focusId } ?: shown.first()
            val corner by animateDpAsState(if (expanded) 44.dp else 30.dp, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "islandCorner")
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    (fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90)))
                        .using(SizeTransform(clip = true) { _, _ -> spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow) })
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(corner))
                    .background(Color.Black)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(corner))
                    .pointerInput(Unit) {
                        var drag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { drag = 0f },
                            onDragEnd = { if (drag < -40.dp.toPx()) expanded = false else if (drag > 40.dp.toPx()) expanded = true },
                        ) { change, dy ->
                            change.consume()
                            drag += dy
                        }
                    },
                label = "island",
            ) { open ->
                if (open) {
                    IslandExpanded(shown, primary, now, onFocus = { focusId = it }, onCollapse = { expanded = false })
                } else {
                    IslandCompact(primary, shown.size, now, Modifier.pressable(pressedScale = 0.96f) { expanded = true })
                }
            }
        }
    }
}

@Composable
private fun IslandCompact(activity: LiveActivity, count: Int, now: Instant, modifier: Modifier) {
    val accent = activity.accentColor
    Row(
        modifier.height(52.dp).padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(liveIcon(activity.icon)), null, tint = accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            activity.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 300.dp),
        )
        val trailing = shortCountdown(activity.eta, now)
        val fraction = activity.fraction
        if (trailing != null || fraction != null) Spacer(Modifier.width(14.dp))
        if (trailing != null) {
            Text(trailing, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1)
            if (fraction != null) Spacer(Modifier.width(10.dp))
        }
        if (fraction != null) ProgressRing(fraction, accent, Modifier.size(24.dp))
        if (count > 1) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("+${count - 1}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
    }
}

@Composable
private fun IslandExpanded(all: List<LiveActivity>, primary: LiveActivity, now: Instant, onFocus: (String) -> Unit, onCollapse: () -> Unit) {
    Column(
        Modifier
            .width(640.dp)
            .pointerInput(Unit) { detectTapGestures { onCollapse() } }
            .padding(horizontal = 26.dp, vertical = 24.dp),
    ) {
        LiveActivityContent(primary, now, expanded = true)
        val others = all.filter { it.id != primary.id }
        if (others.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            Spacer(Modifier.height(8.dp))
            others.forEach { a ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .pressable(pressedScale = 0.97f) { onFocus(a.id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(liveIcon(a.icon)), null, tint = a.accentColor, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(a.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    shortCountdown(a.eta, now)?.let { Text(it, fontSize = 16.sp, color = a.accentColor, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/**
 * Die gesamte Ebene der Live-Aktivitäten, über Faces, Foto-Uhr und Apps. Eigener Composable, damit der Takt von
 * [rememberLiveNow] nur hier neu zusammensetzt und nicht die ganze App.
 * [resting]: Ruhebildschirm (Karten unten), [interactive]: das Tablet wird bedient (Pille oben).
 */
@Composable
fun LiveActivityLayer(resting: Boolean, interactive: Boolean, dimmed: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { de.heimdash.data.LiveActivities.load(context.applicationContext) }
    val settings = de.heimdash.data.LiveActivities.settings
    LaunchedEffect(de.heimdash.data.HomeAssistant.status, de.heimdash.data.HomeAssistant.calendarEntities, settings.enabled, settings.waste, settings.wasteCalendar) {
        de.heimdash.data.LiveActivities.refreshWasteLoop()
    }
    if (!settings.enabled) return
    val now by rememberLiveNow()
    LaunchedEffect(now) { de.heimdash.data.LiveActivities.prune(now) }
    val activities = de.heimdash.data.LiveActivities.current(now)
    LiveActivityRestCards(activities, now, visible = resting, dimmed = dimmed)
    LiveActivityIsland(activities, now, visible = interactive && !resting)
}
