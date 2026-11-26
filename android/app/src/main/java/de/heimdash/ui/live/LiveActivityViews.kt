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
import androidx.compose.foundation.layout.navigationBarsPadding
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
        has("trash", "delete", "recycle", "bin") -> R.drawable.ic_delete
        has("cart", "shopping", "basket", "store", "shop") -> R.drawable.ic_shopping_cart
        has("roundabout", "kreisel") -> R.drawable.ic_roundabout
        has("road", "highway") -> R.drawable.ic_road
        has("city", "town", "village") -> R.drawable.ic_location_city
        has("forest", "tree", "pine") -> R.drawable.ic_forest
        has("dumbbell", "weight", "gym", "fitness") -> R.drawable.ic_fitness_center
        has("hamburger", "burger", "fast-food", "fastfood") -> R.drawable.ic_lunch_dining
        has("briefcase", "office", "work") -> R.drawable.ic_work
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

internal fun shortCountdown(eta: Instant?, now: Instant): String? {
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
fun LiveIconTile(activity: LiveActivity, size: Dp, animate: Boolean = true) {
    val shape = RoundedCornerShape(size * 0.28f)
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
            Icon(
                painterResource(liveIcon(activity.icon)), null,
                tint = if (light) Color.Black.copy(alpha = 0.78f) else Color.White,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

/**
 * Eine bis drei Mülltonnen nebeneinander. Alle paar Sekunden hebt sich nacheinander kurz ihr Deckel; dazwischen
 * steht alles still, damit nichts dauerhaft Frames kostet.
 */
@Composable
private fun WasteBins(colors: List<Color>, animate: Boolean, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val lids = remember(colors.size) { List(colors.size) { Animatable(0f) } }
    if (animate && !reduced) {
        LaunchedEffect(lids) {
            delay(1_200)
            while (true) {
                kotlinx.coroutines.coroutineScope {
                    lids.forEachIndexed { i, lid ->
                        launch {
                            delay(i * 220L)
                            lid.animateTo(-34f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
                            delay(260)
                            lid.animateTo(0f, spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                }
                delay(7_000)
            }
        }
    }
    Canvas(modifier) {
        val n = colors.size
        val gap = size.width * 0.04f
        val bw = ((size.width - gap * (n - 1)) / n).coerceAtMost(size.height * 0.72f)
        val bh = bw / 0.72f
        val total = bw * n + gap * (n - 1)
        val x0 = (size.width - total) / 2
        val y0 = (size.height - bh) / 2 + bh * 0.04f
        colors.forEachIndexed { i, c ->
            val left = x0 + i * (bw + gap)
            val dark = lerp(c, Color.Black, 0.32f)
            // Räder
            val wheel = bw * 0.1f
            drawCircle(Color(0xFF111113), wheel, Offset(left + bw * 0.26f, y0 + bh * 0.92f))
            drawCircle(Color(0xFF111113), wheel, Offset(left + bw * 0.74f, y0 + bh * 0.92f))
            drawCircle(Color(0xFF8E8E93), wheel * 0.38f, Offset(left + bw * 0.26f, y0 + bh * 0.92f))
            drawCircle(Color(0xFF8E8E93), wheel * 0.38f, Offset(left + bw * 0.74f, y0 + bh * 0.92f))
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
            // Rippen und Glanzkante
            listOf(0.38f, 0.62f).forEach { f ->
                drawLine(dark.copy(alpha = 0.55f), Offset(left + bw * f, y0 + bh * 0.36f), Offset(left + bw * (0.5f + (f - 0.5f) * 0.9f), y0 + bh * 0.78f), strokeWidth = bw * 0.045f, cap = StrokeCap.Round)
            }
            drawLine(Color.White.copy(alpha = 0.35f), Offset(left + bw * 0.19f, y0 + bh * 0.34f), Offset(left + bw * 0.24f, y0 + bh * 0.76f), strokeWidth = bw * 0.04f, cap = StrokeCap.Round)
            // Deckel mit Griff, dreht um das hintere (rechte) Scharnier
            rotate(lids.getOrNull(i)?.value ?: 0f, pivot = Offset(left + bw * 0.96f, y0 + bh * 0.24f)) {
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

private val RestSpec = CardSpec(tile = 132.dp, gap = 30.dp, eyebrow = 21, title = 44, subtitle = 25, etaLabel = 18, eta = 50, countdown = 21, percent = 42, detail = 22, large = true)
internal val CornerSpec = CardSpec(tile = 76.dp, gap = 14.dp, eyebrow = 13, title = 22, subtitle = 15, etaLabel = 12, eta = 26, countdown = 14, percent = 22, detail = 16, large = false)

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
                    Text("Ankunft", fontSize = spec.etaLabel.sp, color = Secondary)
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
            Spacer(Modifier.height(if (spec.large) 18.dp else 12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
            Spacer(Modifier.height(if (spec.large) 14.dp else 10.dp))
            Column(verticalArrangement = Arrangement.spacedBy((spec.detail * 0.4f).dp)) {
                activity.details.forEach { line ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = (spec.detail * 0.45f).dp).size((spec.detail * 0.32f).dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width((spec.detail * 0.55f).dp))
                        Text(line, fontSize = spec.detail.sp, color = Color.White.copy(alpha = 0.88f))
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
 * Große Karten im Stil des Sperrbildschirms unten in der Mitte, über Faces und Foto-Uhr, von weitem lesbar. Gegen
 * Einbrennen driften sie langsam um einige Punkte; abgedunkelt werden sie etwas zurückgenommen. Antippen klappt
 * `details` auf.
 */
@Composable
fun LiveActivityRestCards(activities: List<LiveActivity>, now: Instant, visible: Boolean, dimmed: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    // Drift: alle zwei Minuten ein neues Ziel auf einer langsamen Lissajous-Bahn, weich angefahren.
    val slot = now.epochSecond / 120
    val driftX by animateFloatAsState(if (reduced) 0f else 14f * sin(slot * 0.9).toFloat(), tween(30_000, easing = LinearEasing), label = "driftX")
    val alpha by animateFloatAsState(if (dimmed) 0.8f else 1f, tween(2_000), label = "liveDim")
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(visible) { if (!visible) expandedId = null }

    // Unten offen: Die Karte wächst aus dem unteren Displayrand, deshalb dort kein Inset.
    Box(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = visible && activities.isNotEmpty(),
            // Fährt ganz aus dem Rand heraus und wieder hinein.
            enter = fadeIn(tween(500)) + slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)) { it },
            exit = fadeOut(tween(400)) + slideOutVertically(tween(450)) { it },
        ) {
            var shown by remember { mutableStateOf(activities) }
            if (activities.isNotEmpty()) shown = activities
            // Oben runde Squircle-Ecken, unten eckig: Der Displayrand schneidet die Karte ab.
            val shape = SquircleShape(topStart = 52.dp, topEnd = 52.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
            Column(
                Modifier
                    .graphicsLayer {
                        // Nur seitlich driften, damit die Karte am Rand bleibt.
                        translationX = driftX.dp.toPx()
                        this.alpha = alpha
                    }
                    .widthIn(max = 1120.dp)
                    .fillMaxWidth(0.8f)
                    .clip(shape)
                    // Fast deckend, damit die Karte auch auf hellen Fotos lesbar bleibt.
                    .background(Brush.verticalGradient(listOf(Color(0xE61C1C1E), Color(0xF00A0A0B))))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp)
                    .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)),
            ) {
                val top = shown.take(MaxRestCards)
                top.forEachIndexed { i, a ->
                    val expanded = expandedId == a.id
                    if (i > 0) Box(Modifier.padding(horizontal = 40.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                    LiveActivityContent(
                        a, now, expanded,
                        if (top.size > 1 && !expanded) RestSpec.scaled(0.82f) else RestSpec,
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(a.id) { detectTapGestures { expandedId = if (expanded) null else a.id } }
                            .padding(horizontal = 40.dp, vertical = 28.dp),
                    )
                }
                if (shown.size > MaxRestCards) {
                    Text(
                        "und ${shown.size - MaxRestCards} weitere", fontSize = 19.sp, color = Secondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
                    )
                }
            }
        }
    }
}

private const val MaxRestCards = 2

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
 * Die Ebene der Live-Aktivitäten für den Ruhebildschirm, über Faces und Foto-Uhr. Eigener Composable, damit der
 * Takt von [rememberLiveNow] nur hier neu zusammensetzt und nicht die ganze App. Beim Bedienen zeigt
 * die Dynamic Island ([de.heimdash.ui.island.DynamicIsland]) die Aktivitäten oben in der Mitte.
 */
@Composable
fun LiveActivityLayer(resting: Boolean, dimmed: Boolean) {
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
}
