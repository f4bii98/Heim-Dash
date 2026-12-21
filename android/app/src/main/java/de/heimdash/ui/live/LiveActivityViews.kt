package de.heimdash.ui.live

import de.heimdash.tr
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import de.heimdash.ui.components.SquircleShape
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
import androidx.compose.ui.graphics.drawscope.rotate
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
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.em
import de.heimdash.data.WasteSchedule
import kotlinx.coroutines.launch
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
        has("robot", "vacuum") -> R.drawable.ic_robot_vacuum
        has("trash", "delete", "recycle", "bin") -> R.drawable.ic_delete
        has("cart", "shopping", "basket", "store", "shop") -> R.drawable.ic_shopping_cart
        has("roundabout", "kreisel") -> R.drawable.ic_roundabout
        has("road", "highway") -> R.drawable.ic_road
        has("city", "town", "village") -> R.drawable.ic_location_city
        has("forest", "tree", "pine") -> R.drawable.ic_forest
        has("dumbbell", "weight", "gym", "fitness") -> R.drawable.ic_fitness_center
        has("hamburger", "burger", "fast-food", "fastfood") -> R.drawable.ic_lunch_dining
        has("briefcase", "office", "work") -> R.drawable.ic_work
        has("gas-station", "fuel", "ev-station", "charging") -> R.drawable.ic_local_gas_station
        has("truck", "package", "parcel", "dolly") -> R.drawable.ic_local_shipping
        has("train", "tram", "subway", "bus") -> R.drawable.ic_train
        has("car", "taxi", "van", "jeep", "steering") -> R.drawable.ic_directions_car
        has("walk", "run", "bike", "bicycle", "navigation", "map-marker-path") -> R.drawable.ic_near_me
        has("map-marker", "crosshairs", "pin") -> R.drawable.ic_location_on
        has("home", "house") -> R.drawable.ic_home
        has("timer") -> R.drawable.ic_timer
        has("clock", "alarm") -> R.drawable.ic_schedule
        has("calendar") -> R.drawable.ic_calendar_month
        has("washing-machine", "washing_machine", "laundry") -> R.drawable.ic_washing_machine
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
        minutes <= 0 -> tr(R.string.cmn_now)
        minutes < 60 -> tr(R.string.live_in_min, minutes)
        else -> tr(R.string.live_in_h, minutes / 60) + if (minutes % 60 != 0L) tr(R.string.live_min_part, minutes % 60) else ""
    }
}

internal fun shortCountdown(eta: Instant?, now: Instant): String? {
    eta ?: return null
    val minutes = Duration.between(now, eta).seconds.let { (it + 59) / 60 }
    return when {
        minutes <= 0 -> tr(R.string.cmn_now)
        minutes < 60 -> tr(R.string.live_n_min, minutes)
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
    val lineHeight = if (large) 8.dp else 4.dp
    val dot = if (large) 16.dp else 8.dp
    val marker = if (large) 32.dp else 16.dp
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
        if (steps.size >= 2 && activity.hasStepSymbols) {
            // Benannte Stationen mit Symbol (Route): Symbol und Name unter jedem Punkt.
            Spacer(Modifier.height(if (large) 8.dp else 4.dp))
            StepMarks(steps, activity.stepIconNames, reached, accent, inset = marker / 2, large = large)
        } else if (steps.size >= 2 && activity.stepIcons) {
            // Kurzform `steps: 5`: Punkte ohne Beschriftung, Arbeit am Anfang, Zuhause am Ende.
            Spacer(Modifier.height(if (large) 8.dp else 4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val iconSize = if (large) 34.dp else 15.dp
                Icon(painterResource(R.drawable.ic_work), tr(R.string.live_work), tint = if (reached >= 0) accent else Secondary, modifier = Modifier.size(iconSize))
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_home), tr(R.string.live_home), tint = if (reached == steps.lastIndex) accent else Secondary, modifier = Modifier.size(iconSize))
            }
        } else if (steps.size >= 2) {
            Spacer(Modifier.height(if (large) 6.dp else 4.dp))
            StepLabels(steps, reached, accent, inset = marker / 2, fontSize = if (large) 15 else 12)
        }
    }
}

/**
 * Stationen unter den Punkten: Symbol, darunter der Name, mittig unter dem Punkt und am Rand bündig. Erreichte
 * Stationen leuchten in der Akzentfarbe, die aktuelle etwas kräftiger, kommende sind grau.
 */
@Composable
private fun StepMarks(steps: List<String>, icons: List<String?>, reached: Int, accent: Color, inset: Dp, large: Boolean) {
    val iconSize = if (large) 30.dp else 16.dp
    val fontSize = if (large) 14 else 10
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            steps.forEachIndexed { i, label ->
                val color by animateColorAsState(
                    when {
                        i == reached -> accent
                        i < reached -> accent.copy(alpha = 0.75f)
                        else -> Secondary
                    },
                    label = "stepMark",
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val icon = icons.getOrNull(i)
                    if (icon != null) Icon(painterResource(liveIcon(icon)), null, tint = color, modifier = Modifier.size(iconSize))
                    else Spacer(Modifier.size(iconSize))
                    if (label.isNotBlank()) {
                        Text(
                            label, fontSize = fontSize.sp, color = if (i == reached) accent else color, maxLines = 1,
                            fontWeight = if (i == reached) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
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
// Symbol
// ----------------------------------------------------------------------------------------------------------------

/** Ob [activity] die Müllabfuhr ist; dann die Tonnen („Gelber Sack“, „Papier“) aus dem Titel, sonst null. */
private fun wasteKinds(activity: LiveActivity): List<String>? {
    val isWaste = activity.id.endsWith("waste") || activity.id == WasteSchedule.Id ||
        activity.icon?.let { "trash" in it || "recycle" in it } == true
    if (!isWaste) return null
    val main = splitTitle(activity.title).second
    return main.split(", ", " und ").map { it.trim() }.filter { it.isNotEmpty() }.take(3).ifEmpty { listOf(main) }
}

/** „Morgen: Restmüll“ → („Morgen“, „Restmüll“). Kurze Vorsilben werden zur kleinen Zeile darüber. */
private fun splitTitle(title: String): Pair<String?, String> {
    val i = title.indexOf(": ")
    return if (i in 1..16 && i + 2 < title.length) title.substring(0, i) to title.substring(i + 2) else null to title
}

/** Akzentfarbe, die auf Schwarz sicher lesbar ist (das Grau vom Restmüll wird etwas heller). */
internal val LiveActivity.readableAccent: Color
    get() = accentColor.let { if (it.luminance() < 0.35f) lerp(it, Color.White, 0.35f) else it }

/**
 * Symbol als Kachel wie ein App-Symbol: Verlauf in der Akzentfarbe mit weißem Zeichen. Die Müllabfuhr bekommt
 * gezeichnete Tonnen in ihren Farben, deren Deckel ab und zu kurz aufklappt.
 */
@Composable
fun LiveIconTile(activity: LiveActivity, size: Dp, animate: Boolean = true, corner: Dp = size * 0.28f) {
    val shape = RoundedCornerShape(corner)
    val kinds = remember(activity.id, activity.title, activity.icon) { wasteKinds(activity) }
    if (kinds != null) {
        Box(
            Modifier.size(size).clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF48484A), Color(0xFF242426))))
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
            contentAlignment = Alignment.Center,
        ) {
            WasteBins(kinds.map { Color(WasteSchedule.accentFor(listOf(it))) }, animate, Modifier.size(size * 0.8f))
        }
    } else {
        val accent = activity.accentColor
        val light = accent.luminance() > 0.55f
        Box(
            Modifier.size(size).clip(shape).background(Brush.verticalGradient(listOf(lerp(accent, Color.White, 0.28f), accent))),
            contentAlignment = Alignment.Center,
        ) {
            if (activity.id == de.heimdash.data.WasherLive.Id) {
                WasherGlyph(
                    spinning = animate && activity.state == de.heimdash.data.WasherLive.Running,
                    tint = if (light) Color.Black.copy(alpha = 0.78f) else Color.White,
                    modifier = Modifier.size(size * 0.62f),
                )
                return@Box
            }
            Icon(
                painterResource(liveIcon(activity.icon)), null,
                tint = if (light) Color.Black.copy(alpha = 0.78f) else Color.White,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

/**
 * Waschmaschine als Zeichnung: Gehäuse mit zwei Knöpfen und einer Tür, in der die Wäsche mit dem Wasser rund läuft,
 * solange [spinning] gilt. Steht sie still, ruht auch die Animation und kostet keine Frames.
 */
@Composable
private fun WasherGlyph(spinning: Boolean, tint: Color, modifier: Modifier) {
    val angle = if (spinning) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "washer").animateFloat(
            0f, 360f,
            androidx.compose.animation.core.infiniteRepeatable(tween(2600, easing = LinearEasing)),
            label = "drum",
        ).value
    } else 0f
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        val left = w * 0.13f
        val top = h * 0.05f
        val bodyW = w * 0.74f
        val bodyH = h * 0.90f
        drawRoundRect(
            tint, Offset(left, top), Size(bodyW, bodyH),
            androidx.compose.ui.geometry.CornerRadius(w * 0.12f), style = Stroke(stroke),
        )
        // Knöpfe oben links, Linie darunter trennt das Bedienfeld von der Tür.
        drawCircle(tint, w * 0.045f, Offset(left + bodyW * 0.18f, top + bodyH * 0.12f))
        drawCircle(tint, w * 0.045f, Offset(left + bodyW * 0.34f, top + bodyH * 0.12f))
        drawLine(tint, Offset(left, top + bodyH * 0.23f), Offset(left + bodyW, top + bodyH * 0.23f), stroke * 0.7f)
        val center = Offset(w / 2f, top + bodyH * 0.61f)
        val door = bodyW * 0.36f
        drawCircle(tint, door, center, style = Stroke(stroke))
        // Wäsche und Wasser: eine halbe Scheibe, die in der Trommel rund läuft.
        val inner = door - stroke * 0.9f
        rotate(angle, center) {
            drawArc(
                tint.copy(alpha = 0.55f), 0f, 180f, true,
                Offset(center.x - inner, center.y - inner), Size(inner * 2, inner * 2),
            )
            drawCircle(tint, inner * 0.16f, Offset(center.x - inner * 0.45f, center.y + inner * 0.38f))
        }
    }
}

/**
 * Eine bis drei Mülltonnen mit Gesicht nebeneinander. Mit [animate] rollen sie beim Erscheinen von links ins Symbol
 * (Räder drehen sich, sie wippen und schauen in Fahrtrichtung), federn kurz nach und lächeln. Danach hebt sich alle
 * paar Sekunden nacheinander ihr Deckel, ab und zu blinzeln sie, und etwa jede halbe Minute rollen sie rechts hinaus
 * und links wieder herein. Dazwischen steht alles still, damit nichts dauerhaft Frames kostet. Was über das Symbol
 * hinausragt, schneidet die Kachel ab.
 */
@Composable
private fun WasteBins(colors: List<Color>, animate: Boolean, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val moving = animate && !reduced
    val lids = remember(colors.size) { List(colors.size) { Animatable(0f) } }
    // Lage in Breiten des Symbols: −1,2 links draußen, 0 in der Mitte, +1,2 rechts draußen.
    val roll = remember { Animatable(if (moving) -1.2f else 0f) }
    val blink = remember { Animatable(1f) }
    if (moving) {
        LaunchedEffect(lids) {
            suspend fun rollIn() {
                roll.snapTo(-1.2f)
                roll.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessVeryLow))
            }
            suspend fun lidsUp() = kotlinx.coroutines.coroutineScope {
                lids.forEachIndexed { i, lid ->
                    launch {
                        delay(i * 220L)
                        lid.animateTo(34f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
                        delay(260)
                        lid.animateTo(0f, spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            }
            suspend fun blinkOnce() {
                blink.animateTo(0.1f, tween(70))
                blink.animateTo(1f, tween(110))
            }
            delay(300)
            rollIn()
            delay(400)
            lidsUp()
            var cycle = 0
            while (true) {
                delay(3_500)
                blinkOnce()
                delay(3_500)
                cycle++
                if (cycle % 4 == 0) {
                    roll.animateTo(1.2f, tween(1_100, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                    delay(500)
                    rollIn()
                    delay(300)
                    blinkOnce()
                } else {
                    lidsUp()
                }
            }
        }
    }
    Canvas(modifier) {
        val n = colors.size
        val gap = size.width * 0.04f
        val bw = ((size.width - gap * (n - 1)) / n).coerceAtMost(size.height * 0.72f)
        val bh = bw / 0.72f
        val total = bw * n + gap * (n - 1)
        val shift = roll.value * size.width * 1.1f
        val x0 = (size.width - total) / 2 + shift
        // Beim Rollen wippt die Tonne leicht; die Räder drehen sich mit der gefahrenen Strecke.
        val travel = shift
        val bob = if (roll.value != 0f) kotlin.math.abs(sin(travel / bw * 3.2f)) * bh * 0.025f else 0f
        val y0 = (size.height - bh) / 2 + bh * 0.04f - bob
        val wheel = bw * 0.1f
        val spin = travel / wheel
        // Blick in Fahrtrichtung: nach rechts beim Hereinrollen von links.
        val velocity = roll.velocity
        val look = (velocity * 0.6f).coerceIn(-1f, 1f)
        colors.forEachIndexed { i, c ->
            val left = x0 + i * (bw + gap)
            val dark = lerp(c, Color.Black, 0.32f)
            // Räder mit Speiche, die sich mitdreht
            listOf(0.26f, 0.74f).forEach { fx ->
                val center = Offset(left + bw * fx, y0 + bh * 0.92f + bob)
                drawCircle(Color(0xFF111113), wheel, center)
                drawCircle(Color(0xFF8E8E93), wheel * 0.38f, center)
                val spoke = Offset(kotlin.math.cos(spin) * wheel * 0.75f, kotlin.math.sin(spin) * wheel * 0.75f)
                drawLine(Color(0xFF8E8E93), center - spoke, center + spoke, strokeWidth = wheel * 0.22f, cap = StrokeCap.Round)
            }
            // Korpus: oben etwas breiter, leicht gerundet
            val body = Path().apply {
                val top = y0 + bh * 0.25f
                val bottom = y0 + bh * 0.88f
                val r = bw * 0.08f
                moveTo(left + bw * 0.08f, top)
                lineTo(left + bw * 0.92f, top)
                lineTo(left + bw * 0.84f, bottom - r)
                quadraticTo(left + bw * 0.83f, bottom, left + bw * 0.84f - r * 1.6f, bottom)
                lineTo(left + bw * 0.16f + r * 1.6f, bottom)
                quadraticTo(left + bw * 0.17f, bottom, left + bw * 0.16f, bottom - r)
                close()
            }
            drawPath(body, Brush.verticalGradient(listOf(lerp(c, Color.White, 0.12f), lerp(c, Color.Black, 0.12f)), y0 + bh * 0.25f, y0 + bh * 0.88f))
            // Glanzkante
            drawLine(Color.White.copy(alpha = 0.35f), Offset(left + bw * 0.19f, y0 + bh * 0.34f), Offset(left + bw * 0.24f, y0 + bh * 0.76f), strokeWidth = bw * 0.04f, cap = StrokeCap.Round)
            // Gesicht: zwei Augen mit Pupillen, die in Fahrtrichtung schauen und blinzeln, darunter ein Lächeln
            val eyeY = y0 + bh * 0.47f
            val eyeR = bw * 0.095f
            listOf(0.38f, 0.62f).forEach { fx ->
                val eye = Offset(left + bw * fx, eyeY)
                drawOval(Color.White, Offset(eye.x - eyeR, eye.y - eyeR * blink.value), Size(eyeR * 2, eyeR * 2 * blink.value))
                if (blink.value > 0.4f) {
                    drawCircle(Color(0xFF1C1C1E), eyeR * 0.52f, Offset(eye.x + look * eyeR * 0.4f, eye.y + eyeR * 0.1f))
                    drawCircle(Color.White, eyeR * 0.16f, Offset(eye.x + look * eyeR * 0.4f + eyeR * 0.18f, eye.y - eyeR * 0.12f))
                }
            }
            // Wangen
            listOf(0.27f, 0.73f).forEach { fx ->
                drawCircle(Color(0xFFFF6B6B).copy(alpha = 0.35f), bw * 0.055f, Offset(left + bw * fx, y0 + bh * 0.58f))
            }
            val mouth = Path().apply {
                moveTo(left + bw * 0.39f, y0 + bh * 0.6f)
                quadraticTo(left + bw * 0.5f, y0 + bh * 0.69f, left + bw * 0.61f, y0 + bh * 0.6f)
            }
            drawPath(mouth, dark, style = Stroke(bw * 0.045f, cap = StrokeCap.Round))
            // Deckel mit Griff, dreht um das hintere (rechte) Scharnier
            // Positiv = im Uhrzeigersinn um das rechte Scharnier: Die vordere (linke) Kante hebt sich. Nachfedern unter 0
            // würde den Deckel in die Tonne drücken, daher abgeschnitten.
            rotate((lids.getOrNull(i)?.value ?: 0f).coerceAtLeast(0f), pivot = Offset(left + bw * 0.96f, y0 + bh * 0.24f)) {
                drawRoundRect(dark, Offset(left + bw * 0.02f, y0 + bh * 0.15f), Size(bw * 0.96f, bh * 0.1f), CornerRadius(bw * 0.05f))
                drawRoundRect(dark, Offset(left + bw * 0.4f, y0 + bh * 0.1f), Size(bw * 0.2f, bh * 0.06f), CornerRadius(bw * 0.03f))
                drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(left + bw * 0.06f, y0 + bh * 0.155f), Size(bw * 0.88f, bh * 0.025f), CornerRadius(bw * 0.02f))
            }
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Karte
// ----------------------------------------------------------------------------------------------------------------

/** Maße einer Karte: groß für den Ruhebildschirm (von weitem lesbar), kompakt für die Ecke beim Bedienen. */
internal class CardSpec(
    val tile: Dp, val gap: Dp, val eyebrow: Int, val title: Int, val subtitle: Int,
    val etaLabel: Int, val eta: Int, val countdown: Int, val percent: Int, val detail: Int, val large: Boolean,
)

internal val RestSpec = CardSpec(tile = 140.dp, gap = 34.dp, eyebrow = 24, title = 60, subtitle = 30, etaLabel = 20, eta = 58, countdown = 24, percent = 50, detail = 24, large = true)
internal val CornerSpec = CardSpec(tile = 76.dp, gap = 14.dp, eyebrow = 13, title = 22, subtitle = 15, etaLabel = 12, eta = 26, countdown = 14, percent = 22, detail = 16, large = false)

/** Aufgeklappt in der Lasche: groß, mit viel Platz für die Details. */
internal val ExpandedSpec = CardSpec(tile = 116.dp, gap = 28.dp, eyebrow = 20, title = 42, subtitle = 24, etaLabel = 17, eta = 46, countdown = 20, percent = 40, detail = 24, large = true)

internal fun CardSpec.scaled(f: Float) = if (f == 1f) this else CardSpec(
    tile * f, gap * f, (eyebrow * f).roundToInt(), (title * f).roundToInt(), (subtitle * f).roundToInt(),
    (etaLabel * f).roundToInt(), (eta * f).roundToInt(), (countdown * f).roundToInt(), (percent * f).roundToInt(), (detail * f).roundToInt(), large,
)

/**
 * Inhalt einer Live-Aktivität im Stil des Sperrbildschirms: Symbolkachel, kleine farbige Zeile („MORGEN“), großer
 * Titel, Untertitel, rechts Ankunft und Countdown, darunter die Timeline. [expanded] zeigt zusätzlich `details`.
 */
@Composable
internal fun LiveActivityContent(activity: LiveActivity, now: Instant, expanded: Boolean, spec: CardSpec, modifier: Modifier = Modifier) {
    val accent = activity.readableAccent
    val zone = remember { ZoneId.systemDefault() }
    val (eyebrow, main) = remember(activity.title) { splitTitle(activity.title) }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveIconTile(activity, spec.tile)
            Spacer(Modifier.width(spec.gap))
            Column(Modifier.weight(1f)) {
                eyebrow?.let {
                    Text(
                        it.uppercase(), fontSize = spec.eyebrow.sp, fontWeight = FontWeight.Bold, color = accent,
                        letterSpacing = 0.06.em, maxLines = 1,
                    )
                }
                Text(
                    main, fontSize = spec.title.sp, lineHeight = (spec.title * 1.08f).sp, fontFamily = InterDisplay,
                    fontWeight = FontWeight.SemiBold, color = Color.White, letterSpacing = (-0.01).em,
                    maxLines = if (expanded || spec.large) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                activity.subtitle?.let {
                    Text(
                        it, fontSize = spec.subtitle.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.7f),
                        maxLines = if (expanded) 3 else 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = (spec.subtitle * 0.15f).dp),
                    )
                }
            }
            val eta = activity.eta
            if (eta != null) {
                Spacer(Modifier.width(spec.gap))
                Column(horizontalAlignment = Alignment.End) {
                    Text(activity.etaLabel ?: tr(R.string.live_arrival), fontSize = spec.etaLabel.sp, color = Secondary)
                    Text(
                        clock.format(eta.atZone(zone)), fontSize = spec.eta.sp, fontWeight = FontWeight.Bold,
                        fontFamily = InterDisplay, color = Color.White, maxLines = 1,
                    )
                    countdown(eta, now)?.let { Text(it, fontSize = spec.countdown.sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1) }
                }
            } else {
                activity.fraction?.takeIf { activity.steps.isEmpty() }?.let { f ->
                    Spacer(Modifier.width(spec.gap))
                    Text("${(f * 100).roundToInt()} %", fontSize = spec.percent.sp, fontWeight = FontWeight.Bold, fontFamily = InterDisplay, color = accent)
                }
            }
        }
        if (activity.fraction != null) {
            Spacer(Modifier.height(if (spec.large) 22.dp else 12.dp))
            LiveTimeline(activity, large = spec.large)
        }
        if (expanded && activity.details.isNotEmpty()) {
            // Alle Details in einer dezenten Zeile, damit Titel und Timeline das Wichtigste bleiben.
            Spacer(Modifier.height(if (spec.large) 16.dp else 10.dp))
            Text(
                remember(activity.details) { detailLine(activity.details) },
                fontSize = (spec.detail * 0.8f).sp, color = Color.White.copy(alpha = 0.5f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Fasst die Detailzeilen zu einer Zeile zusammen. Eine Zeile mit Doppelpunkt am Ende ist eine Überschrift
 * („Nächste Abholungen:“) und leitet die folgenden Einträge ein; sonst trennt ein Punkt mit breitem Abstand, damit er
 * sich vom „·“ innerhalb eines Eintrags („Mo. 7. Dez. · Restmüll“) abhebt.
 */
internal fun detailLine(details: List<String>): String = buildString {
    var afterHeading = false
    details.map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (isNotEmpty()) append(if (afterHeading) " " else " · ")
        append(line)
        afterHeading = line.endsWith(":")
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Dynamic Island (beim Bedienen, zusammen mit den Timern)
// ----------------------------------------------------------------------------------------------------------------

/** Sichtbare Live-Aktivitäten für die Dynamic Island; aktualisiert sich selbst alle zwei Sekunden. Leer, wenn ausgeschaltet. */
@Composable
fun rememberCornerActivities(enabled: Boolean): Pair<List<LiveActivity>, Instant> {
    if (!enabled || !de.heimdash.data.LiveActivities.settings.enabled) return emptyList<LiveActivity>() to Instant.EPOCH
    val now by rememberLiveNow()
    return de.heimdash.data.LiveActivities.current(now) to now
}

/**
 * Pflegt die Live-Aktivitäten im Hintergrund: lädt sie, holt den Müllkalender, räumt Abgelaufenes weg und meldet
 * geschlummerte Aktivitäten, deren Zeit gekommen ist („In 30 Min.“). Gezeichnet wird nichts; die Aktivitäten zeigt
 * in Ruhe wie beim Bedienen die Lasche am oberen Rand ([de.heimdash.ui.island.DynamicIsland]). Eigener Composable,
 * damit der Takt von [rememberLiveNow] nur hier neu zusammensetzt und nicht die ganze App.
 */
@Composable
fun LiveActivityLayer() {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { de.heimdash.data.LiveActivities.load(context.applicationContext) }
    val settings = de.heimdash.data.LiveActivities.settings
    LaunchedEffect(de.heimdash.data.HomeAssistant.status, de.heimdash.data.HomeAssistant.calendarEntities, settings.enabled, settings.waste, settings.wasteCalendar) {
        de.heimdash.data.LiveActivities.refreshWasteLoop()
    }
    if (!settings.enabled) return
    val now by rememberLiveNow()
    LaunchedEffect(now) {
        de.heimdash.data.LiveActivities.prune(now)
        val due = de.heimdash.data.LiveSnoozes.takeDue(now)
        if (due.isNotEmpty()) {
            // Nur erinnern, was noch läuft; die Insel klappt es auf, die Müllabfuhr kommt zusätzlich mit Tonne und Stimme.
            val visible = de.heimdash.data.LiveActivities.current(now).map { it.id }.toSet()
            due.filter { it in visible }.forEach { id ->
                de.heimdash.data.LiveSnoozes.remind = id
                if (id == WasteSchedule.Id) de.heimdash.data.WasteReminders.remindNow()
            }
        }
    }
}
