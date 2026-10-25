package de.heimdash.ui.weather

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import de.heimdash.data.Condition
import de.heimdash.ui.components.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Himmelsfarben je nach Wetter und Tageszeit; die Karten sind eine dunklere, durchscheinende Variante davon. */
internal data class Sky(val top: Color, val bottom: Color, val clouds: Float) {
    val card = lerp(top, Color.Black, 0.35f).copy(alpha = 0.38f)
    val divider = Color.White.copy(alpha = 0.16f)
}

internal fun skyFor(condition: Condition, night: Boolean): Sky = when {
    night && condition == Condition.Clear -> Sky(Color(0xFF0A1430), Color(0xFF2A3A66), 0f)
    night && condition == Condition.PartlyCloudy -> Sky(Color(0xFF111B36), Color(0xFF34436A), 0.25f)
    night -> Sky(Color(0xFF1B2332), Color(0xFF3D4859), 0.3f)
    condition == Condition.Clear -> Sky(Color(0xFF2B6CD4), Color(0xFF74B3EE), 0f)
    condition == Condition.PartlyCloudy -> Sky(Color(0xFF3C7BD0), Color(0xFF8DBBEB), 0.55f)
    condition == Condition.Snow -> Sky(Color(0xFF7F92AB), Color(0xFFC3CFDC), 0.6f)
    condition == Condition.Thunder -> Sky(Color(0xFF2E3442), Color(0xFF59627A), 0.75f)
    condition == Condition.Cloudy || condition == Condition.Fog -> Sky(Color(0xFF677A92), Color(0xFFA2B1C3), 0.7f)
    else -> Sky(Color(0xFF475769), Color(0xFF79889A), 0.6f)
}

/**
 * Animierter Himmel nach dem Vorbild der HouseView-Wetterszene: Verlauf nach Wetter und Tageszeit,
 * langsam ziehende Wolken und je nach Lage Regen, Schnee, Nebelbänke, Blitze, Sterne oder Sonnenstrahlen.
 * Höchstens drei Animationen gleichzeitig; alles wird nur im Draw-Schritt bewegt, ohne Recomposition.
 * Bei reduzierter Bewegung steht die Szene still.
 */
@Composable
fun WeatherSky(condition: Condition, night: Boolean, modifier: Modifier = Modifier) {
    val sky = skyFor(condition, night)
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(sky.top, sky.bottom)))) {
        when {
            night && (condition == Condition.Clear || condition == Condition.PartlyCloudy) -> Stars()
            !night && condition == Condition.Clear -> SunRays()
        }
        if (condition == Condition.Fog) FogBanks()
        DriftingClouds(sky)
        when (condition) {
            Condition.Drizzle -> Rain(count = 50, length = 0.025f, alpha = 0.35f)
            Condition.Rain -> Rain(count = 110, length = 0.04f, alpha = 0.45f)
            Condition.HeavyRain -> Rain(count = 200, length = 0.06f, alpha = 0.55f)
            Condition.Thunder -> {
                Rain(count = 140, length = 0.05f, alpha = 0.5f)
                Lightning()
            }
            Condition.Snow -> Snow()
            else -> Unit
        }
    }
}

/** Endlosschleife 0..1; bei reduzierter Bewegung ein fester Wert. */
@Composable
private fun loop(durationMs: Int, label: String): State<Float> {
    if (LocalReducedMotion.current) return remember { mutableFloatStateOf(0.35f) }
    return rememberInfiniteTransition(label = label).animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing)),
        label = label,
    )
}

private fun frac(x: Float) = x - kotlin.math.floor(x)

/** Weiche Wolken, die langsam durchziehen. Gezeichnet wird einmal, bewegt wird nur die Ebene. */
@Composable
internal fun DriftingClouds(sky: Sky) {
    if (sky.clouds <= 0f) return
    val reduced = LocalReducedMotion.current
    val drift = if (reduced) remember { mutableFloatStateOf(0.5f) } else rememberInfiniteTransition(label = "clouds").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(90_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Canvas(
        Modifier
            .fillMaxSize()
            // Breiter als der Bildschirm, damit beim Verschieben nie eine Kante sichtbar wird.
            .graphicsLayer {
                scaleX = 1.3f
                translationX = (drift.value - 0.5f) * size.width * 0.12f
            }
            .blur(40.dp, BlurredEdgeTreatment.Unbounded),
    ) {
        val w = size.width
        val h = size.height
        val a = sky.clouds
        drawCircle(Color.White.copy(alpha = 0.5f * a), w * 0.16f, Offset(w * 0.12f, h * 0.12f))
        drawCircle(Color.White.copy(alpha = 0.55f * a), w * 0.2f, Offset(w * 0.38f, h * 0.04f))
        drawCircle(Color.White.copy(alpha = 0.45f * a), w * 0.17f, Offset(w * 0.68f, h * 0.14f))
        drawCircle(Color.White.copy(alpha = 0.4f * a), w * 0.15f, Offset(w * 0.94f, h * 0.06f))
        drawCircle(Color.White.copy(alpha = 0.22f * a), w * 0.22f, Offset(w * 0.8f, h * 0.7f))
    }
}

/** Regen als schräge Striche. Jeder Tropfen fällt pro Schleife ein- oder zweimal durchs Bild, so schließt die Schleife nahtlos. */
@Composable
private fun Rain(count: Int, length: Float, alpha: Float) {
    val drops = remember(count) {
        val rnd = Random(7)
        List(count) { Triple(rnd.nextFloat(), rnd.nextFloat(), 1 + rnd.nextInt(2)) }
    }
    val t = loop(1_100, "rain")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val slant = Offset(-h * length * 0.25f, h * length)
        drops.forEach { (x, y0, speed) ->
            val y = frac(y0 + t.value * speed) * (h * (1f + length)) - h * length
            val top = Offset(x * w * 1.1f, y)
            drawLine(Color.White.copy(alpha = alpha * (0.6f + 0.4f * (speed - 1))), top, top + slant, 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Schneeflocken mit leichtem Pendeln; Pendel- und Fallfrequenz sind ganzzahlig, damit die Schleife nahtlos ist. */
@Composable
private fun Snow() {
    val flakes = remember {
        val rnd = Random(11)
        List(120) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 1f + rnd.nextInt(2), rnd.nextFloat(), 1.5f + rnd.nextFloat() * 2.5f) }
    }
    val t = loop(14_000, "snow")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        flakes.forEach { (x0, y0, speed, phase, radius) ->
            val y = frac(y0 + t.value * speed) * (h + 20f) - 10f
            val x = x0 * w + sin(2 * PI.toFloat() * (t.value * 3 + phase)) * 18.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.85f), radius.dp.toPx(), Offset(x, y))
        }
    }
}

/** Funkelnde Sterne für klare Nächte; jeder Stern hat seine eigene Phase. */
@Composable
private fun Stars() {
    val stars = remember {
        val rnd = Random(3)
        List(70) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat() * 0.6f, rnd.nextFloat(), 0.6f + rnd.nextFloat() * 1.4f) }
    }
    val t = loop(9_000, "twinkle")
    Canvas(Modifier.fillMaxSize()) {
        stars.forEach { (x, y, phase, r) ->
            val a = 0.35f + 0.65f * (0.5f + 0.5f * sin(2 * PI.toFloat() * (t.value + phase)))
            drawCircle(Color.White.copy(alpha = a), r.dp.toPx(), Offset(x * size.width, y * size.height))
        }
    }
}

/** Sonne oben links mit weichen, sich langsam drehenden Strahlen. */
@Composable
private fun SunRays() {
    val t = loop(80_000, "rays")
    Canvas(Modifier.fillMaxSize()) {
        val sun = Offset(size.width * 0.12f, size.height * 0.08f)
        val reach = size.maxDimension * 0.9f
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFF4D6), Color.Transparent), sun, reach * 0.45f), reach * 0.45f, sun)
        rotate(t.value * 360f, sun) {
            repeat(12) { i ->
                rotate(i * 30f, sun) {
                    drawLine(
                        Brush.linearGradient(listOf(Color(0x33FFF4D6), Color.Transparent), sun, sun + Offset(reach, 0f)),
                        sun,
                        sun + Offset(reach, 0f),
                        strokeWidth = if (i % 2 == 0) 46.dp.toPx() else 24.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        drawCircle(Color(0xFFFFF4D6), 34.dp.toPx(), sun)
    }
}

/** Zwei breite Nebelbänke, die gegenläufig hin- und herziehen. Sie sind breiter als das Bild, damit nie ein Ende zu sehen ist. */
@Composable
private fun FogBanks() {
    val t = loop(48_000, "fog")
    Canvas(Modifier.fillMaxSize().blur(30.dp, BlurredEdgeTreatment.Unbounded)) {
        val w = size.width
        val h = size.height
        val swing = sin(2 * PI.toFloat() * t.value)
        fun bank(y: Float, height: Float, dx: Float, alpha: Float) {
            drawOval(Color.White.copy(alpha = alpha), Offset(-w * 0.3f + dx, y), Size(w * 1.6f, height))
        }
        bank(h * 0.42f, h * 0.22f, swing * w * 0.05f, 0.35f)
        bank(h * 0.62f, h * 0.3f, -swing * w * 0.07f, 0.45f)
    }
}

/** Ein heller Doppelblitz alle neun Sekunden. */
@Composable
private fun Lightning() {
    if (LocalReducedMotion.current) return
    val flash = rememberInfiniteTransition(label = "flash").animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 9_000
                0f at 6_000
                0.7f at 6_060
                0f at 6_220
                0.45f at 6_380
                0f at 6_700
            },
        ),
        label = "flash",
    )
    Canvas(Modifier.fillMaxSize()) { drawRect(Color.White.copy(alpha = flash.value)) }
}
