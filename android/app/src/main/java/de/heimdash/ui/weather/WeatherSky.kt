package de.heimdash.ui.weather

import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntSize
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
 * Laufende Wetterszene: Himmel, Partikel und Blitz teilen sich eine Uhr, damit die Wetter-App dieselbe Szene
 * unter ihrem Kopf noch einmal zeichnen kann, ohne dass Wolken oder Regen springen. [time] läuft mit
 * höchstens 30 Bildern pro Sekunde für den Himmel, [fall] flüssig für Regen und Schnee; bei reduzierter
 * Bewegung stehen beide still.
 */
@Stable
class WeatherScene internal constructor(
    val condition: Condition,
    val night: Boolean,
    internal val time: State<Float>,
    internal val fall: State<Float>,
    internal val flash: State<Float>,
    private val shader: Any?,
) {
    internal val sky = skyFor(condition, night)
    private val drops = rainFor(condition)
    private val flakes = if (condition == Condition.Snow) snowFlakes else null

    /** Von [WeatherSky] in einem Drittel der Auflösung gerenderter Himmel; null, solange keiner zu sehen ist. */
    internal var lowRes: GraphicsLayer? = null

    /**
     * Derselbe Himmel noch einmal, z. B. unter den weichen Rändern der Wetter-App: das fertige Bild aus [WeatherSky]
     * statt den Shader ein zweites Mal in voller Auflösung zu rechnen.
     */
    fun DrawScope.drawSkyAgain() {
        val layer = lowRes
        if (layer == null) drawSky() else scale(SkyScale.toFloat(), Offset.Zero) { drawLayer(layer) }
    }

    /** Himmel samt Wolken, Sonne, Sternen und Nebel; ohne Shader (vor Android 13) nur der Verlauf. */
    fun DrawScope.drawSky() {
        if (Build.VERSION.SDK_INT >= 33 && shader != null) {
            val s = shader as RuntimeShader
            s.setFloatUniform("res", size.width, size.height)
            s.setFloatUniform("time", time.value)
            s.setFloatUniform("flash", flash.value)
            drawRect(ShaderBrush(s))
        } else {
            drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom)))
        }
    }

    /** Regen oder Schnee, in mehreren Tiefen: hinten fein und langsam, vorne kräftiger und schneller. */
    fun DrawScope.drawParticles(alpha: Float = 1f) {
        // Ohne Niederschlag die Uhr gar nicht erst lesen, sonst würde jedes Bild neu gezeichnet.
        if (alpha <= 0f || (drops == null && flakes == null)) return
        val t = fall.value
        val w = size.width
        val h = size.height
        drops?.let { rain ->
            val length = rain.length
            rain.drops.forEach { d ->
                val l = length * d.depth
                val y = frac(d.y + t * d.speed) * (h * (1f + l)) - h * l
                val top = Offset(d.x * w * 1.15f - w * 0.05f, y)
                val slant = Offset(-h * l * 0.22f, h * l)
                drawLine(
                    Color.White.copy(alpha = alpha * rain.alpha * (0.35f + 0.65f * d.depth)),
                    top, top + slant, (0.8f + 1.4f * d.depth).dp.toPx(), StrokeCap.Round,
                )
            }
        }
        flakes?.forEach { f ->
            // Fallzahl und Pendeln ganzzahlig pro Schleife, damit sie nahtlos weiterläuft.
            val y = frac(f.y + t * f.speed) * (h + 20f) - 10f
            val x = f.x * w + sin(2 * PI.toFloat() * (t * f.sway + f.phase)) * (8f + 14f * f.depth).dp.toPx()
            drawCircle(Color.White.copy(alpha = alpha * (0.45f + 0.5f * f.depth)), (1.2f + 3.2f * f.depth).dp.toPx(), Offset(x, y))
        }
    }

    /** Blitz als gezackter Strahl, solange der Himmel aufleuchtet. */
    fun DrawScope.drawBolt(alpha: Float = 1f) {
        if (condition != Condition.Thunder) return
        val f = flash.value
        if (f < 0.25f) return
        val path = Path()
        bolt.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * size.width, y * size.height) else path.lineTo(x * size.width, y * size.height) }
        val a = alpha * ((f - 0.25f) / 0.45f).coerceIn(0f, 1f)
        drawPath(path, Color(0xFFDCE6FF).copy(alpha = 0.35f * a), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Color.White.copy(alpha = a), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun rememberWeatherScene(condition: Condition, night: Boolean): WeatherScene {
    val reduced = LocalReducedMotion.current
    val time = remember { mutableFloatStateOf(40f) }
    // Der Himmel ändert sich langsam; 30 Bilder pro Sekunde reichen und halbieren die Arbeit des Shaders.
    if (!reduced) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it } - (time.floatValue * 1000).toLong()
            var last = 0L
            while (true) {
                withFrameMillis { now ->
                    if (now - last >= 33) {
                        last = now
                        time.floatValue = (now - start) / 1000f
                    }
                }
            }
        }
    }
    val falling = condition == Condition.Snow || rainFor(condition) != null
    val fall = if (falling) loop(if (condition == Condition.Snow) 14_000 else 1_100, "fall") else remember { mutableFloatStateOf(0f) }
    val flash = if (condition == Condition.Thunder) lightning() else remember { mutableFloatStateOf(0f) }
    val sky = skyFor(condition, night)
    val shader = remember(condition, night) { if (Build.VERSION.SDK_INT >= 33) skyShader(condition, night, sky) else null }
    return remember(condition, night, shader) { WeatherScene(condition, night, time, fall, flash, shader) }
}

/**
 * Animierter Himmel wie in der Wetter-App von Apple: Ein Shader malt Verlauf, weich ziehende Wolken in zwei
 * Ebenen, Sonnenschein mit Strahlen, funkelnde Sterne und Nebel; darüber fallen Regen oder Schnee in
 * mehreren Tiefen, bei Gewitter leuchten die Wolken mit Blitzen auf. Der Shader rechnet in einem Drittel der Auflösung
 * und mit höchstens 30 Bildern pro Sekunde. Bei reduzierter Bewegung steht die Szene still.
 */
@Composable
fun WeatherSky(condition: Condition, night: Boolean, modifier: Modifier = Modifier) {
    WeatherSky(rememberWeatherScene(condition, night), modifier)
}

@Composable
fun WeatherSky(scene: WeatherScene, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        if (Build.VERSION.SDK_INT >= 33) {
            // Ein Drittel der Auflösung in eigenem Puffer, hochskaliert; Wolken und Licht sind ohnehin weich.
            // Der Puffer steht auch anderen Stellen zur Verfügung, die den Himmel noch einmal zeigen.
            val layer = rememberGraphicsLayer()
            DisposableEffect(scene, layer) {
                scene.lowRes = layer
                onDispose { if (scene.lowRes === layer) scene.lowRes = null }
            }
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    layer.compositingStrategy = CompositingStrategy.Offscreen
                    layer.record(IntSize((size.width / SkyScale).toInt().coerceAtLeast(1), (size.height / SkyScale).toInt().coerceAtLeast(1))) {
                        with(scene) { drawSky() }
                    }
                    scale(SkyScale.toFloat(), Offset.Zero) { drawLayer(layer) }
                },
            )
        } else {
            val sky = scene.sky
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(sky.top, sky.bottom))))
            when {
                scene.night && (scene.condition == Condition.Clear || scene.condition == Condition.PartlyCloudy) -> Stars()
                !scene.night && scene.condition == Condition.Clear -> SunRays()
            }
            if (scene.condition == Condition.Fog) FogBanks()
            DriftingClouds(sky)
            if (scene.condition == Condition.Thunder) Canvas(Modifier.fillMaxSize()) { drawRect(Color.White.copy(alpha = scene.flash.value * 0.6f)) }
        }
        Canvas(Modifier.fillMaxSize()) {
            with(scene) {
                drawBolt()
                drawParticles()
            }
        }
    }
}

/** Der Himmel wird in 1/SkyScale der Auflösung gerechnet und hochskaliert. */
private const val SkyScale = 3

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

/**
 * Weiche Wolken, die langsam durchziehen. Die unscharfen Formen entstehen einmal je Größe als Bild in einem Viertel
 * der Auflösung (weiche Verläufe statt eines Blurs über die ganze Fläche in jedem Bild); danach wird nur noch die
 * Ebene verschoben.
 */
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
    Spacer(
        Modifier
            .fillMaxSize()
            // Breiter als der Bildschirm, damit beim Verschieben nie eine Kante sichtbar wird.
            .graphicsLayer {
                scaleX = 1.3f
                translationX = (drift.value - 0.5f) * size.width * 0.12f
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val a = sky.clouds
                // Früher blur(40 dp) über die Kreise; der weiche Rand reicht etwa 60 dp nach innen und außen.
                val soft = 60.dp.toPx()
                val image = renderSoft(size, OffscreenScale) {
                    softCircle(Offset(w * 0.12f, h * 0.12f), w * 0.16f, soft, 0.5f * a)
                    softCircle(Offset(w * 0.38f, h * 0.04f), w * 0.2f, soft, 0.55f * a)
                    softCircle(Offset(w * 0.68f, h * 0.14f), w * 0.17f, soft, 0.45f * a)
                    softCircle(Offset(w * 0.94f, h * 0.06f), w * 0.15f, soft, 0.4f * a)
                    softCircle(Offset(w * 0.8f, h * 0.7f), w * 0.22f, soft, 0.22f * a)
                }
                onDrawBehind {
                    drawImage(image, dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.Low)
                }
            },
    )
}

/** Vorab gerenderte Flächen laufen in einem Viertel der Auflösung; sie sind ohnehin ganz weich. */
private const val OffscreenScale = 0.25f

/** Zeichnet [block] einmal in ein Bild mit [factor] der Größe [size]; Koordinaten in [block] wie in voller Größe. */
private fun renderSoft(size: Size, factor: Float, block: DrawScope.() -> Unit): ImageBitmap {
    val image = ImageBitmap((size.width * factor).toInt().coerceAtLeast(1), (size.height * factor).toInt().coerceAtLeast(1))
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
        scale(factor, Offset.Zero) { block() }
    }
    return image
}

/**
 * Weißer Kreis mit Radius [radius], dessen Rand über ±[soft] ausläuft wie bei einem Gaußschen Weichzeichner:
 * innen deckend mit [alpha], an der Kante halb, außen durchsichtig.
 */
private fun DrawScope.softCircle(center: Offset, radius: Float, soft: Float, alpha: Float) {
    val outer = radius + soft
    fun at(r: Float) = (r / outer).coerceIn(0f, 1f)
    val c = Color.White
    drawCircle(
        Brush.radialGradient(
            0f to c.copy(alpha = alpha),
            at(radius - soft) to c.copy(alpha = alpha),
            at(radius - soft / 2) to c.copy(alpha = alpha * 0.84f),
            at(radius) to c.copy(alpha = alpha * 0.5f),
            at(radius + soft / 2) to c.copy(alpha = alpha * 0.16f),
            1f to c.copy(alpha = 0f),
            center = center,
            radius = outer,
        ),
        outer,
        center,
    )
}

private class Drop(val x: Float, val y: Float, val speed: Int, val depth: Float)
private class RainKind(val drops: List<Drop>, val length: Float, val alpha: Float)

/** Regentropfen in drei Tiefen; jeder fällt pro Schleife ein- bis dreimal durchs Bild, so schließt sie nahtlos. */
private fun rainDrops(count: Int): List<Drop> {
    val rnd = Random(7)
    return List(count) {
        val depth = listOf(0.35f, 0.65f, 1f)[rnd.nextInt(3)]
        Drop(rnd.nextFloat(), rnd.nextFloat(), if (depth < 0.5f) 1 else if (depth < 0.9f) 2 else 3, depth)
    }
}

private fun rainFor(condition: Condition): RainKind? = when (condition) {
    Condition.Drizzle -> RainKind(rainDrops(70), 0.025f, 0.4f)
    Condition.Rain -> RainKind(rainDrops(150), 0.045f, 0.5f)
    Condition.HeavyRain -> RainKind(rainDrops(260), 0.065f, 0.6f)
    Condition.Thunder -> RainKind(rainDrops(190), 0.055f, 0.55f)
    else -> null
}

private class Flake(val x: Float, val y: Float, val speed: Int, val sway: Int, val phase: Float, val depth: Float)

private val snowFlakes by lazy {
    val rnd = Random(11)
    List(140) { Flake(rnd.nextFloat(), rnd.nextFloat(), 1 + rnd.nextInt(2), 2 + rnd.nextInt(3), rnd.nextFloat(), 0.2f + rnd.nextFloat() * 0.8f) }
}

/** Ein fester, gezackter Blitz von oben bis etwa zur Bildmitte. */
private val bolt = listOf(0.62f to 0f, 0.6f to 0.08f, 0.64f to 0.14f, 0.58f to 0.24f, 0.61f to 0.3f, 0.55f to 0.42f, 0.57f to 0.47f, 0.52f to 0.56f)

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

/**
 * Zwei breite Nebelbänke, die gegenläufig hin- und herziehen. Sie sind breiter als das Bild, damit nie ein Ende zu
 * sehen ist. Jede Bank ist ein einmal je Größe vorab weich gezeichnetes Bild, das pro Bild nur verschoben wird.
 */
@Composable
private fun FogBanks() {
    val t = loop(48_000, "fog")
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val h = size.height
            // Früher blur(30 dp) über die Ovale; der weiche Rand reicht etwa 45 dp nach innen und außen.
            val soft = 45.dp.toPx()
            fun bank(height: Float, alpha: Float): Pair<ImageBitmap, Size> {
                val box = Size(w * 1.6f + 2 * soft, height + 2 * soft)
                val image = renderSoft(box, OffscreenScale) {
                    // Oval als gestauchter weicher Kreis: senkrecht stimmt der Rand, waagerecht liegt er außerhalb des Bilds.
                    val r = height / 2f
                    scale(box.width / box.height, 1f, Offset(box.width / 2f, box.height / 2f)) {
                        softCircle(Offset(box.width / 2f, box.height / 2f), r, soft, alpha)
                    }
                }
                return image to box
            }
            val upper = bank(h * 0.22f, 0.35f)
            val lower = bank(h * 0.3f, 0.45f)
            onDrawBehind {
                val swing = sin(2 * PI.toFloat() * t.value)
                fun draw(bank: Pair<ImageBitmap, Size>, y: Float, dx: Float) {
                    val (image, box) = bank
                    drawImage(
                        image,
                        dstOffset = IntOffset((-w * 0.3f + dx - soft).toInt(), (y - soft).toInt()),
                        dstSize = IntSize(box.width.toInt(), box.height.toInt()),
                        filterQuality = FilterQuality.Low,
                    )
                }
                draw(upper, h * 0.42f, swing * w * 0.05f)
                draw(lower, h * 0.62f, -swing * w * 0.07f)
            }
        },
    )
}

/** Helligkeit eines Doppelblitzes alle neun Sekunden; bei reduzierter Bewegung kein Blitz. */
@Composable
private fun lightning(): State<Float> {
    if (LocalReducedMotion.current) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "flash").animateFloat(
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
}
