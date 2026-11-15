package de.heimdash.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import de.heimdash.R
import de.heimdash.data.DeviceKind
import de.heimdash.ui.components.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Geräte-Icon, das zeigt, was passiert: Der Lüfter dreht sich, der Stecker steckt sich ein,
 * aus dem Lautsprecher kommen Schallwellen, die Lampe strahlt beim Einschalten auf, der Rollladen
 * fährt, das Schloss schnappt zu und der Fernseher flimmert. Alles läuft nur im Draw-Schritt;
 * bei reduzierter Bewegung bleiben die Endzustände ohne Daueranimation stehen.
 */
@Composable
fun DeviceGlyph(kind: DeviceKind, isOn: Boolean, tint: Color, size: Dp, level: Int = 100, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        when (kind) {
            DeviceKind.Fan -> FanGlyph(isOn, tint)
            DeviceKind.Light -> LightGlyph(isOn, tint, level)
            DeviceKind.Plug -> PlugGlyph(isOn, tint)
            DeviceKind.Speaker -> SpeakerGlyph(isOn, tint)
            DeviceKind.Blinds -> BlindsGlyph(if (isOn) level else 0, tint)
            DeviceKind.Lock -> LockGlyph(isOn, tint)
            DeviceKind.Tv -> TvGlyph(isOn, tint)
            DeviceKind.Climate -> ClimateGlyph(isOn, tint)
            DeviceKind.Vacuum -> VacuumGlyph(isOn, tint)
            DeviceKind.Alarm -> Icon(painterResource(DeviceKind.Alarm.icon), null, tint = tint, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Phase 0..1, die mit [periodMs] umläuft, solange [running]. Nur im Draw-Schritt lesen. */
@Composable
private fun rememberLoop(running: Boolean, periodMs: Int): State<Float> {
    val active = running && !LocalReducedMotion.current
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) withFrameMillis { t ->
            phase.floatValue = (phase.floatValue + (t - last) / periodMs.toFloat()) % 1f
            last = t
        }
    }
    return phase
}

/** Wahr nur beim Wechsel nach dem ersten Anzeigen, damit nicht jede Kachel beim Öffnen aufblitzt. */
@Composable
private fun rememberTurnOn(isOn: Boolean): Animatable<Float, *> {
    val burst = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(isOn) {
        if (first[0]) {
            first[0] = false
            return@LaunchedEffect
        }
        if (isOn && !reduced) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(700))
        }
    }
    return burst
}

@Composable
private fun FanGlyph(isOn: Boolean, tint: Color) {
    // Läuft an und rollt aus, statt abrupt zu starten oder zu stehen.
    val speed by animateFloatAsState(if (isOn) 1f else 0f, tween(if (isOn) 900 else 1600), label = "fanSpeed")
    val reduced = LocalReducedMotion.current
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isOn, reduced) {
        if (reduced) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (isOn || speed > 0.01f) withFrameMillis { t ->
            angle.floatValue = (angle.floatValue + speed * (t - last) * 0.6f) % 360f
            last = t
        }
    }
    Icon(
        painterResource(R.drawable.ic_mode_fan), null, tint = tint,
        modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.floatValue },
    )
}

/** Saugroboter: fährt beim Reinigen eine kleine Acht (leichtes Pendeln und Kippen), steht sonst still. */
@Composable
private fun VacuumGlyph(isOn: Boolean, tint: Color) {
    val phase = rememberLoop(isOn, 2400)
    Icon(
        painterResource(R.drawable.ic_robot_vacuum), null, tint = tint,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            if (!isOn) return@graphicsLayer
            val a = phase.value * 2 * PI.toFloat()
            translationX = sin(a) * size.width * 0.06f
            translationY = sin(2 * a) * size.height * 0.03f
            rotationZ = cos(a) * 12f
        },
    )
}

@Composable
private fun LightGlyph(isOn: Boolean, tint: Color, level: Int) {
    val glow by animateFloatAsState(if (isOn) 0.35f + 0.65f * level / 100f else 0f, tween(400), label = "glow")
    val burst = rememberTurnOn(isOn)
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        if (glow > 0f) {
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.45f * glow), Color.Transparent), center, r * 1.1f), r * 1.1f)
        }
        // Strahlen schießen beim Einschalten nach außen und verblassen.
        val b = burst.value
        if (b < 1f) {
            for (i in 0 until 8) {
                val a = (i * PI / 4 - PI / 2).toFloat()
                val from = r * (0.72f + 0.25f * b)
                val to = from + r * 0.22f * (1f - b)
                drawLine(
                    tint.copy(alpha = 1f - b), Offset(center.x + cos(a) * from, center.y + sin(a) * from),
                    Offset(center.x + cos(a) * to, center.y + sin(a) * to), strokeWidth = r * 0.08f, cap = StrokeCap.Round,
                )
            }
        }
    }
    Icon(
        painterResource(R.drawable.ic_lightbulb), null, tint = tint,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            val pop = if (burst.value < 1f) 1f + 0.14f * sin(burst.value * PI.toFloat()) else 1f
            scaleX = pop
            scaleY = pop
        },
    )
}

@Composable
private fun PlugGlyph(isOn: Boolean, tint: Color) {
    val reduced = LocalReducedMotion.current
    val lift by animateFloatAsState(
        if (isOn) 0f else 1f,
        if (reduced) tween(0) else spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "plug",
    )
    val burst = rememberTurnOn(isOn)
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension
        val dy = -lift * s * 0.17f
        val bodyTop = s * 0.30f + dy
        val bodyBottom = s * 0.62f + dy
        // Kabel nach oben
        drawLine(tint, Offset(s * 0.5f, 0f), Offset(s * 0.5f, bodyTop + s * 0.02f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
        // Stifte
        for (x in listOf(0.38f, 0.56f)) {
            drawRoundRect(tint, Offset(s * x, bodyBottom - s * 0.02f), Size(s * 0.07f, s * 0.2f), CornerRadius(s * 0.03f))
        }
        drawRoundRect(tint, Offset(s * 0.26f, bodyTop), Size(s * 0.48f, bodyBottom - bodyTop), CornerRadius(s * 0.1f))
        // Steckdose: deckt die Stifte ab, sobald sie stecken
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(s * 0.14f, s * 0.74f), Size(s * 0.72f, s * 0.2f), CornerRadius(s * 0.08f))
        if (lift > 0.5f) {
            for (x in listOf(0.415f, 0.595f)) drawCircle(Color.Black.copy(alpha = 0.35f), s * 0.03f, Offset(s * x, s * 0.82f))
        }
        // Kurzer Funke beim Einstecken
        val b = burst.value
        if (b < 1f) {
            val a = 1f - b
            for (side in listOf(-1f, 1f)) {
                val x = s * (0.5f + side * 0.34f)
                drawLine(tint.copy(alpha = a), Offset(x, s * 0.7f), Offset(x + side * s * 0.12f * (0.4f + b), s * (0.62f - 0.08f * b)), s * 0.05f, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun SpeakerGlyph(isOn: Boolean, tint: Color) {
    val phase = rememberLoop(isOn, 1400)
    val amount by animateFloatAsState(if (isOn) 1f else 0f, tween(400), label = "sound")
    Canvas(Modifier.fillMaxSize()) {
        if (amount <= 0f) return@Canvas
        val s = size.minDimension
        // Drei Wellen je Seite wandern nach außen und verblassen.
        for (i in 0 until 3) {
            val t = (phase.value + i / 3f) % 1f
            val r = s * (0.3f + 0.2f * t)
            val alpha = amount * (1f - t) * 0.9f
            for (start in listOf(-40f, 140f)) {
                drawArc(
                    tint.copy(alpha = alpha), start, 80f, useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r), size = Size(r * 2, r * 2),
                    style = Stroke(width = s * 0.05f, cap = StrokeCap.Round),
                )
            }
        }
    }
    Icon(
        painterResource(R.drawable.ic_speaker), null, tint = tint,
        modifier = Modifier.fillMaxSize(0.62f).graphicsLayer {
            // Leichtes Pulsieren im Takt
            val p = 1f + 0.05f * amount * sin(phase.value * 4 * PI.toFloat()).coerceAtLeast(0f)
            scaleX = p
            scaleY = p
        },
    )
}

@Composable
private fun BlindsGlyph(level: Int, tint: Color) {
    val reduced = LocalReducedMotion.current
    val open by animateFloatAsState(level / 100f, if (reduced) tween(0) else tween(900), label = "blinds")
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension
        drawRoundRect(tint, Offset(s * 0.1f, s * 0.1f), Size(s * 0.8f, s * 0.09f), CornerRadius(s * 0.045f))
        val slats = 6
        val visible = (1f - open) * slats
        for (i in 0 until slats) {
            val part = (visible - i).coerceIn(0f, 1f)
            if (part <= 0f) break
            drawRoundRect(
                tint.copy(alpha = 0.35f + 0.65f * part),
                Offset(s * 0.16f, s * (0.24f + i * 0.11f)),
                Size(s * 0.68f, s * 0.07f * part),
                CornerRadius(s * 0.03f),
            )
        }
        // Zugschnur endet unter dem untersten Lamellenstreifen
        val cordEnd = s * (0.3f + visible * 0.11f).coerceAtMost(0.9f)
        drawLine(tint, Offset(s * 0.86f, s * 0.19f), Offset(s * 0.86f, cordEnd), s * 0.035f, StrokeCap.Round)
        drawCircle(tint, s * 0.045f, Offset(s * 0.86f, cordEnd))
    }
}

@Composable
private fun LockGlyph(locked: Boolean, tint: Color) {
    val reduced = LocalReducedMotion.current
    val lift by animateFloatAsState(
        if (locked) 0f else 1f,
        if (reduced) tween(0) else spring(dampingRatio = 0.4f, stiffness = 600f),
        label = "shackle",
    )
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension
        val up = lift * s * 0.13f
        val bodyTop = s * 0.44f
        val w = s * 0.085f
        val path = Path().apply {
            moveTo(s * 0.34f, bodyTop + s * 0.04f)
            lineTo(s * 0.34f, s * 0.3f - up)
            arcTo(androidx.compose.ui.geometry.Rect(s * 0.34f, s * 0.14f - up, s * 0.66f, s * 0.46f - up), 180f, 180f, false)
            lineTo(s * 0.66f, bodyTop + s * 0.04f - up)
        }
        drawPath(path, tint, style = Stroke(width = w, cap = StrokeCap.Round))
        drawRoundRect(tint, Offset(s * 0.2f, bodyTop), Size(s * 0.6f, s * 0.44f), CornerRadius(s * 0.1f))
        drawCircle(Color.Black.copy(alpha = 0.35f), s * 0.055f, Offset(s * 0.5f, bodyTop + s * 0.19f))
        drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(s * 0.48f, bodyTop + s * 0.2f), Size(s * 0.04f, s * 0.11f), CornerRadius(s * 0.02f))
    }
}

@Composable
private fun TvGlyph(isOn: Boolean, tint: Color) {
    val phase = rememberLoop(isOn, 3000)
    val amount by animateFloatAsState(if (isOn) 1f else 0f, tween(500), label = "screen")
    Canvas(Modifier.fillMaxSize()) {
        if (amount <= 0f) return@Canvas
        val s = size.minDimension
        val p = phase.value * 2 * PI.toFloat()
        drawRoundRect(
            Brush.linearGradient(
                listOf(Color(0xFFFF5EAE), Color(0xFF7A3CFF), Color(0xFF2FA8DE)).map { it.copy(alpha = 0.85f * amount) },
                Offset(s * (0.5f + 0.4f * cos(p)), s * 0.2f), Offset(s * (0.5f - 0.4f * cos(p)), s * 0.7f),
            ),
            Offset(s * 0.16f, s * 0.24f), Size(s * 0.68f, s * 0.42f), CornerRadius(s * 0.04f),
        )
    }
    Icon(painterResource(R.drawable.ic_tv), null, tint = tint, modifier = Modifier.fillMaxSize())
}

@Composable
private fun ClimateGlyph(isOn: Boolean, tint: Color) {
    val phase = rememberLoop(isOn, 2200)
    Canvas(Modifier.fillMaxSize()) {
        if (!isOn) return@Canvas
        heatShimmer(phase.value, tint)
    }
    Icon(painterResource(R.drawable.ic_thermostat), null, tint = tint, modifier = Modifier.fillMaxSize(0.8f))
}

/** Wärme steigt als drei weiche Wellenlinien neben dem Thermometer auf. */
private fun DrawScope.heatShimmer(phase: Float, tint: Color) {
    val s = size.minDimension
    for (i in 0 until 2) {
        val x = s * (0.12f + i * 0.76f)
        val t = (phase + i * 0.5f) % 1f
        val path = Path()
        for (k in 0..12) {
            val y = s * (0.8f - 0.5f * k / 12f) - t * s * 0.1f
            val xx = x + sin((k / 12f + t) * 2 * PI.toFloat()) * s * 0.04f
            if (k == 0) path.moveTo(xx, y) else path.lineTo(xx, y)
        }
        drawPath(path, tint.copy(alpha = 0.6f * (1f - t)), style = Stroke(s * 0.04f, cap = StrokeCap.Round))
    }
}
