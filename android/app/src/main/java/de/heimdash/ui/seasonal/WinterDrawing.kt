package de.heimdash.ui.seasonal

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private val SnowTop = Color(0xFFFFFFFF)
private val SnowShade = Color(0xFFD9E5F3)
private val SantaRed = Color(0xFFD32F2F)
private val SantaRedDark = Color(0xFFA51D1D)
private val Skin = Color(0xFFF6C8A6)
private val SkinDark = Color(0xFFE9AE8A)
private val Gold = Color(0xFFE9B949)
private val Fur = Color(0xFFFDFDFD)
private val Coal = Color(0xFF26262B)
private val PineGreen = Color(0xFF2E7D32)
private val Reindeer = Color(0xFF8B5A3C)
private val ReindeerDark = Color(0xFF5E3A25)
private val Antler = Color(0xFFDCC7A1)
private val BulbColors = listOf(Color(0xFFFF4D4D), Color(0xFFFFC94D), Color(0xFF4DDB7A), Color(0xFF5AA9FF), Color(0xFFFFF0CF))

/** Hilfsrahmen: zeichnet [block] in einem Einheitenraum mit Ursprung [at], Maßstab [s], optional gespiegelt und gedreht. */
private inline fun DrawScope.units(at: Offset, s: Float, flip: Boolean = false, degrees: Float = 0f, block: DrawScope.() -> Unit) =
    withTransform({
        translate(at.x, at.y)
        if (degrees != 0f) rotate(degrees, Offset.Zero)
        scale(if (flip) -s else s, s, Offset.Zero)
    }, block)

private fun ease(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** Auftauchen, verweilen, wieder abtauchen: 0..1..0 über den Fortschritt [p]. */
private fun rise(p: Float, inEnd: Float = 0.18f, outStart: Float = 0.82f): Float = when {
    p < inEnd -> ease(p / inEnd)
    p > outStart -> 1f - ease((p - outStart) / (1f - outStart))
    else -> 1f
}

/** Welcher Teil der Szene gezeichnet wird: alles, nur was hinter den Personen eines Fotos liegt, oder nur davor. */
internal enum class WinterPass {
    All, Back, Front,
    /** Faces: nur die fernen Flocken, hinter Kacheln und Uhren. */
    FlakesBehind,
    /** Faces: alles außer den fernen Flocken, vor Kacheln und Uhren. */
    FlakesInFront,
}

/**
 * Zeichnet die Winterszene. [sprite] ist eine weiche, runde Flocke. Mit [pass] lässt sie sich auf dem Sperrbildschirm
 * teilen: [WinterPass.Back] (ferne Flocken, Polarlicht, Schlitten, Sternschnuppen, Besuch, Adventskranz, Lichterkette)
 * liegt zwischen Foto und freigestellten Personen, [WinterPass.Front] (nahe Flocken, Schneewehe, Funken) darüber.
 */
internal fun DrawScope.drawWinterScene(scene: WinterScene, sprite: ImageBitmap, showLights: Boolean, pass: WinterPass = WinterPass.All) {
    val t = scene.time
    val v = scene.visitor
    if (pass == WinterPass.FlakesBehind) {
        if (scene.snow) drawFlakes(scene, sprite, back = true)
        return
    }
    val back = pass != WinterPass.Front
    val front = pass != WinterPass.Back
    if (back) {
        if (v?.kind == VisitorKind.Aurora) drawAurora(scene, v)
        if (scene.snow && pass != WinterPass.FlakesInFront) drawFlakes(scene, sprite, back = true)
        when (v?.kind) {
            VisitorKind.ShootingStar -> drawShootingStar(scene, v)
            VisitorKind.Sleigh -> drawSleigh(scene, v)
            VisitorKind.StarShower -> drawStarShower(scene, v)
            else -> Unit
        }
    }
    if (front) {
        drawPiles(scene, t)
        drawChunks(scene)
    }
    if (back) {
        if (scene.adventCandles > 0) drawAdventWreath(scene, t)
        when (v?.kind) {
            VisitorKind.Gift -> drawGift(scene, v)
            VisitorKind.Penguin -> drawPenguin(scene, v)
            VisitorKind.Robin -> drawRobin(scene, v)
            VisitorKind.ReindeerPeek -> drawReindeerPeek(scene, v)
            VisitorKind.SantaPeek -> drawSantaPeek(scene, v)
            VisitorKind.Snowman -> drawSnowman(scene, v)
            else -> Unit
        }
        // Getrennt hängt die Kette hinter den Personen; sonst wie bisher ganz vorn (siehe unten).
        if (showLights && pass == WinterPass.Back) drawLights(scene, t)
    }
    if (front) {
        if (scene.snow) drawDrift(scene)
        if (scene.snow) drawFlakes(scene, sprite, back = false)
        drawSparks(scene)
        if (showLights && (pass == WinterPass.All || pass == WinterPass.FlakesInFront)) drawLights(scene, t)
    }
}

// --- Schnee -----------------------------------------------------------------------------------------------------

private fun DrawScope.drawFlakes(scene: WinterScene, sprite: ImageBitmap, back: Boolean) {
    val dp = scene.dp
    for (i in 0 until scene.flakeCount) {
        val d = scene.fDepth[i]
        if ((d < 0.5f) != back) continue
        val s = scene.fSize[i]
        val x = scene.fx[i]
        val y = scene.fy[i]
        if (y < -s * 2f) continue
        val bokeh = s > dp * 8f
        val alpha = if (bokeh) 0.16f else 0.32f + 0.6f * d
        if (s < dp * 2.8f) {
            drawCircle(Color.White.copy(alpha = alpha), s * 0.5f, Offset(x, y))
        } else {
            val r = s
            drawImage(
                sprite,
                dstOffset = IntOffset((x - r).toInt(), (y - r).toInt()),
                dstSize = IntSize((r * 2f).toInt(), (r * 2f).toInt()),
                alpha = alpha,
            )
        }
    }
}

private val pilePath = Path()

private fun DrawScope.drawPiles(scene: WinterScene, t: Float) {
    val dp = scene.dp
    for (pile in scene.piles.values) {
        val h = pile.heights
        var top = 0f
        for (value in h) top = max(top, value)
        if (top < dp * 0.6f) continue
        val r = pile.rect
        val bw = pile.binWidth
        // Kontaktschatten auf der Kachel direkt unter dem Schnee.
        val inset = pile.corner * 0.8f
        if (r.width > inset * 2f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.16f * (top / (dp * 10f)).coerceAtMost(1f)), Color.Transparent), r.top, r.top + dp * 6f),
                topLeft = Offset(r.left + inset, r.top),
                size = Size(r.width - inset * 2f, dp * 6f),
            )
        }
        pilePath.reset()
        pilePath.moveTo(r.left, r.top + dp)
        var px = r.left
        var py = r.top - h[0]
        pilePath.lineTo(px, py)
        for (i in 1 until h.size) {
            val x = r.left + (i + 0.5f) * bw
            val y = r.top - h[i]
            pilePath.quadraticTo(px, py, (px + x) / 2f, (py + y) / 2f)
            px = x
            py = y
        }
        pilePath.lineTo(r.right, r.top - h.last())
        pilePath.lineTo(r.right, r.top + dp)
        pilePath.close()
        drawPath(pilePath, Brush.verticalGradient(listOf(SnowTop, SnowShade), r.top - top, r.top + dp))
        // Ein paar glitzernde Kristalle auf größeren Haufen.
        if (top > dp * 4f) {
            for (j in 0 until 3) {
                val idx = ((r.left * 0.37f + j * 53.7f).toInt() and 0x7fffffff) % h.size
                if (h[idx] < dp * 3f) continue
                val glint = max(0f, sin(t * 2.1f + j * 2.3f + r.left * 0.013f)).pow(10)
                if (glint < 0.05f) continue
                drawTwinkle(Offset(r.left + (idx + 0.5f) * bw, r.top - h[idx] + dp * 1.5f), dp * 4f * glint, Color.White.copy(alpha = glint))
            }
        }
    }
}

private fun DrawScope.drawChunks(scene: WinterScene) {
    for (k in 0 until scene.chunkMax) {
        val life = scene.cLife[k]
        if (life <= 0f) continue
        val a = life.coerceAtMost(1f)
        val c = Offset(scene.cx[k], scene.cy[k])
        val r = scene.cr[k]
        drawCircle(Color(0xFF8FA3BF).copy(alpha = 0.35f * a), r, c + Offset(0f, r * 0.25f))
        drawCircle(Color.White.copy(alpha = a), r, c)
    }
}

private val driftPath = Path()

private fun DrawScope.drawDrift(scene: WinterScene) {
    val w = size.width
    val h = size.height
    val n = scene.driftBins
    var top = 0f
    for (value in scene.drift) top = max(top, value)
    driftPath.reset()
    driftPath.moveTo(0f, h + 2f)
    var px = 0f
    var py = h - scene.drift[0]
    driftPath.lineTo(px, py)
    for (i in 1 until n) {
        val x = (i + 0.5f) / n * w
        val y = h - scene.drift[i]
        driftPath.quadraticTo(px, py, (px + x) / 2f, (py + y) / 2f)
        px = x
        py = y
    }
    driftPath.lineTo(w, h - scene.drift[n - 1])
    driftPath.lineTo(w, h + 2f)
    driftPath.close()
    drawPath(driftPath, Brush.verticalGradient(listOf(SnowTop.copy(alpha = 0.97f), SnowShade), h - top, h))
}

private fun DrawScope.drawSparks(scene: WinterScene) {
    for (k in 0 until scene.sparkMax) {
        val life = scene.sLife[k]
        if (life <= 0f) continue
        val a = (life / scene.sMaxLife[k]).coerceIn(0f, 1f)
        val color = (scene.sColor[k] ?: Color.White).copy(alpha = a)
        val c = Offset(scene.sx[k], scene.sy[k])
        val s = scene.sSize[k]
        if (s > scene.dp * 2.6f) drawTwinkle(c, s * 1.5f, color) else drawCircle(color, s * 0.5f, c)
    }
}

/** Vierzackiger Glitzerstern. */
private fun DrawScope.drawTwinkle(c: Offset, r: Float, color: Color) {
    val w = max(1f, r * 0.18f)
    drawLine(color, c - Offset(r, 0f), c + Offset(r, 0f), w, StrokeCap.Round)
    drawLine(color, c - Offset(0f, r), c + Offset(0f, r), w, StrokeCap.Round)
    drawCircle(color, r * 0.28f, c)
}

// --- Lichterkette -----------------------------------------------------------------------------------------------

private val wirePath = Path()

private fun DrawScope.drawLights(scene: WinterScene, t: Float) {
    val dp = scene.dp
    val w = size.width
    val top = -dp * 3f
    val perSwag = 8
    // Zwei Bögen; in der Mitte hängt die Kette hoch, damit Datum und Uhr frei bleiben. Jeder Bogen schwingt langsam
    // wie im Luftzug: Er hängt mal etwas tiefer und pendelt leicht zur Seite, in der Mitte am meisten.
    for (swag in 0 until 2) {
        val xa = w * swag / 2f
        val xb = w * (swag + 1) / 2f
        val phase = swag * 2.3f
        val sag = size.height * 0.036f * (1f + 0.09f * sin(t * 0.55f + phase) + 0.04f * sin(t * 1.3f + phase * 1.7f))
        val swing = dp * 7f * sin(t * 0.8f + phase) + dp * 2.5f * sin(t * 1.9f + phase)
        fun bow(u: Float) = 1f - (2f * u - 1f).pow(2)
        fun xAt(u: Float) = xa + (xb - xa) * u + swing * bow(u)
        fun yAt(u: Float) = top + sag * bow(u)
        for (strand in 0 until 2) {
            wirePath.reset()
            for (j in 0..32) {
                val u = j / 32f
                val x = xAt(u)
                val y = yAt(u) + if (strand == 1) sin(u * 40f) * dp * 1.2f else 0f
                if (j == 0) wirePath.moveTo(x, y) else wirePath.lineTo(x, y)
            }
            drawPath(wirePath, Color(0xFF1C2E22).copy(alpha = if (strand == 0) 0.9f else 0.55f), style = Stroke(dp * 1.5f))
        }
        for (k in 0 until perSwag) {
            val u = (k + 0.5f) / perSwag
            val x = xAt(u)
            val y = yAt(u)
            // Die Birne hängt an der Fassung und pendelt mit der Bewegung der Kette leicht nach.
            val tilt = (swing * bow(u) / (dp * 7f)) * -10f + 3f * sin(t * 1.6f + k * 0.9f + phase)
            val idx = swag * perSwag + k
            val base = BulbColors[idx % BulbColors.size]
            val speed = 0.8f + ((idx * 37) % 7) * 0.12f
            // Weiches Auf- und Abglimmen je Birne, eine langsame Welle über die Kette und ab und zu ein Funkeln.
            val own = 0.5f + 0.5f * sin(t * speed * 1.4f + idx * 1.7f)
            val wave = 0.5f + 0.5f * sin(t * 1.1f - idx * 0.55f)
            val sparkle = max(0f, sin(t * 0.7f + idx * 2.9f)).pow(30)
            val b = (0.18f + 0.5f * smooth(own) + 0.32f * smooth(wave) + 0.4f * sparkle).coerceAtMost(1f)
            val center = Offset(x, y + dp * 10f)
            drawCircle(
                Brush.radialGradient(listOf(base.copy(alpha = 0.55f * b), base.copy(alpha = 0.14f * b), Color.Transparent), center, dp * 32f),
                dp * 32f, center,
            )
            withTransform({ rotate(tilt, Offset(x, y)) }) {
                drawRoundRect(Color(0xFF243A2B), Offset(x - dp * 2.6f, y), Size(dp * 5.2f, dp * 4.5f), CornerRadius(dp))
                drawOval(lerp(base.copy(alpha = 1f), Color.Black, 0.55f * (1f - b)), Offset(x - dp * 4f, y + dp * 3.5f), Size(dp * 8f, dp * 12f))
                drawOval(Color.White.copy(alpha = 0.6f * b), Offset(x - dp * 2.2f, y + dp * 5.5f), Size(dp * 2.4f, dp * 4.5f))
            }
        }
    }
}

/** Weicher Übergang (Smoothstep) für 0…1, damit das Glimmen an den Enden sanft verweilt. */
private fun smooth(x: Float) = x * x * (3f - 2f * x)

// --- Polarlicht -------------------------------------------------------------------------------------------------

private val auroraPath = Path()

private fun DrawScope.drawAurora(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val a = sin(p * PI.toFloat()).pow(2) * 0.6f
    if (a < 0.01f) return
    val t = scene.time
    val w = size.width
    val h = size.height
    val colors = listOf(Color(0xFF41FFB0), Color(0xFF3FD9FF), Color(0xFFB57BFF))
    for (k in colors.indices) {
        auroraPath.reset()
        val steps = 40
        for (j in 0..steps) {
            val u = j / steps.toFloat()
            val y = h * (0.05f + 0.05f * sin(u * 6f + t * 0.25f + k * 1.7f) + 0.02f * sin(u * 17f + t * 0.6f + k))
            if (j == 0) auroraPath.moveTo(u * w, y) else auroraPath.lineTo(u * w, y)
        }
        for (j in steps downTo 0) {
            val u = j / steps.toFloat()
            val y = h * (0.05f + 0.05f * sin(u * 6f + t * 0.25f + k * 1.7f) + 0.2f + 0.07f * sin(u * 4f + t * 0.2f + k * 2.3f))
            auroraPath.lineTo(u * w, y)
        }
        auroraPath.close()
        val c = colors[k]
        drawPath(
            auroraPath,
            Brush.verticalGradient(
                0f to Color.Transparent, 0.45f to c.copy(alpha = a * 0.35f), 0.8f to c.copy(alpha = a * 0.6f), 1f to Color.Transparent,
                startY = 0f, endY = h * 0.38f,
            ),
        )
    }
}

// --- Sternschnuppe ----------------------------------------------------------------------------------------------

private fun DrawScope.drawShootingStar(scene: WinterScene, v: Visitor) =
    drawStarStreak(scene, v.a, v.b, v.dir, v.progress(scene.time), 0.05f / v.duration, length = 0.5f, scale = 1f)

/**
 * Sternschnuppen-Regen: vier kleinere Schnuppen nacheinander aus derselben Richtung, dazu rieselt goldener Glitzer
 * (Funken, siehe [WinterScene]).
 */
private fun DrawScope.drawStarShower(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val span = 0.24f
    for (k in 0 until 4) {
        val q = (p - k * 0.19f) / span
        if (q <= 0f || q >= 1f) continue
        val a = (v.a + k * 0.37f) % 1f
        val b = (v.b + k * 0.53f) % 1f
        drawStarStreak(scene, a, b, v.dir, q, 0.05f / (v.duration * span), length = 0.32f, scale = 0.7f)
    }
}

/** Eine Sternschnuppe bei Fortschritt [p]; [step] ist der Fortschritt in 50 ms (für die Richtung des Schweifs). */
private fun DrawScope.drawStarStreak(scene: WinterScene, a: Float, b: Float, dir: Float, p: Float, step: Float, length: Float, scale: Float) {
    if (p <= 0f || p >= 1f) return
    val fade = (p / 0.1f).coerceAtMost(1f) * (1f - ((p - 0.7f) / 0.3f).coerceIn(0f, 1f))
    if (fade <= 0f) return
    val head = scene.starHead(a, b, dir, p, length)
    val before = scene.starHead(a, b, dir, p - step, length)
    var dx = head.x - before.x
    var dy = head.y - before.y
    val len = sqrt(dx * dx + dy * dy)
    if (len < 0.01f) return
    dx /= len
    dy /= len
    val tail = head - Offset(dx, dy) * (size.width * 0.16f * scale)
    drawLine(
        Brush.linearGradient(listOf(Color.Transparent, Color(0xFFCFE2FF).copy(alpha = 0.8f * fade), Color.White.copy(alpha = fade)), tail, head),
        tail, head, scene.dp * 2.6f * scale, StrokeCap.Round,
    )
    val glow = scene.dp * 14f * scale
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = fade), Color(0x66CFE2FF), Color.Transparent), head, glow), glow, head)
}

// --- Schlitten mit Rentieren -----------------------------------------------------------------------------------

private fun DrawScope.drawSleigh(scene: WinterScene, v: Visitor) {
    val t = scene.time
    val pos = scene.sleighPosition(v, t)
    val next = scene.sleighPosition(v, t + 0.05f)
    val angle = (atan2(next.y - pos.y, abs(next.x - pos.x)) * 180f / PI.toFloat()).coerceIn(-14f, 14f) * v.dir
    units(pos, scene.sleighScale(), flip = v.dir < 0, degrees = angle) {
        // Rentiere voraus, an einer Leine.
        val deer = 4
        drawLine(ReindeerDark, Offset(14f, -30f), Offset(95f + (deer - 1) * 58f + 6f, -30f), 1.6f)
        for (i in deer - 1 downTo 0) drawReindeer(Offset(95f + i * 58f, 0f), t * 9f + i * 0.9f, t + i)
        drawSantaInSleigh(t)
    }
}

private fun DrawScope.drawReindeer(at: Offset, gallop: Float, t: Float) {
    units(at, 1f) {
        // Beine: vorn und hinten gegenläufig, wie im fliegenden Galopp.
        fun leg(hipX: Float, phase: Float, far: Boolean) {
            val a = sin(phase) * 0.7f
            val hip = Offset(hipX, -24f)
            val knee = hip + Offset(sin(a) * 11f, kotlin.math.cos(a) * 11f)
            val b = a + 0.6f + 0.3f * sin(phase + 1f)
            val hoof = knee + Offset(sin(b) * 10f, kotlin.math.cos(b) * 10f)
            val c = if (far) ReindeerDark else Reindeer
            drawLine(c, hip, knee, 4.2f, StrokeCap.Round)
            drawLine(c, knee, hoof, 3.4f, StrokeCap.Round)
            drawCircle(Coal, 2.2f, hoof)
        }
        leg(12f, gallop + PI.toFloat(), far = true)
        leg(-14f, gallop, far = true)
        // Körper, Bauch, Schwanz.
        drawOval(Reindeer, Offset(-23f, -36f), Size(46f, 20f))
        drawOval(Color(0xFFB98563), Offset(-16f, -26f), Size(30f, 9f))
        drawCircle(Fur, 3.5f, Offset(-23f, -32f))
        // Geschirr mit Glöckchen, das ab und zu aufblitzt.
        drawLine(SantaRed, Offset(10f, -37f), Offset(6f, -17f), 3.5f, StrokeCap.Round)
        drawCircle(Gold, 2.8f, Offset(7f, -18f))
        val glint = max(0f, sin(t * 3.1f)).pow(12)
        if (glint > 0.05f) drawTwinkle(Offset(8f, -19f), 5f * glint, Color.White.copy(alpha = glint))
        // Hals, Kopf, Ohr, Schnauze, Auge.
        drawLine(Reindeer, Offset(15f, -31f), Offset(27f, -48f), 9f, StrokeCap.Round)
        drawOval(Reindeer, Offset(23f, -56f), Size(20f, 11f))
        drawOval(ReindeerDark, Offset(21f, -60f), Size(6f, 4f))
        drawCircle(ReindeerDark, 3.2f, Offset(42f, -50f))
        drawCircle(Coal, 1.4f, Offset(31f, -53f))
        // Geweih.
        fun antler(dx: Float, c: Color) {
            drawLine(c, Offset(26f + dx, -56f), Offset(22f + dx, -73f), 2.2f, StrokeCap.Round)
            drawLine(c, Offset(23.5f + dx, -66f), Offset(16f + dx, -71f), 1.8f, StrokeCap.Round)
            drawLine(c, Offset(22.5f + dx, -71f), Offset(28f + dx, -80f), 1.8f, StrokeCap.Round)
            drawLine(c, Offset(22f + dx, -73f), Offset(17f + dx, -81f), 1.6f, StrokeCap.Round)
        }
        antler(-4f, lerp(Antler, Color.Black, 0.25f))
        antler(2f, Antler)
        leg(14f, gallop + PI.toFloat() + 0.5f, far = false)
        leg(-12f, gallop + 0.5f, far = false)
    }
}

private val sleighPath = Path().apply {
    moveTo(-78f, -34f)
    cubicTo(-84f, -12f, -72f, 0f, -52f, 0f)
    lineTo(14f, 0f)
    cubicTo(36f, 0f, 42f, -16f, 32f, -29f)
    cubicTo(27f, -36f, 19f, -31f, 22f, -25f)
    lineTo(10f, -22f)
    lineTo(-56f, -22f)
    cubicTo(-66f, -22f, -70f, -30f, -78f, -34f)
    close()
}

private val runnerPath = Path().apply {
    moveTo(-72f, 11f)
    lineTo(30f, 11f)
    cubicTo(50f, 11f, 54f, -2f, 45f, -9f)
}

private val sleighHatPath = Path().apply {
    moveTo(-37f, -68f)
    cubicTo(-38f, -82f, -46f, -90f, -52f, -88f)
    cubicTo(-40f, -84f, -26f, -82f, -16f, -69f)
    close()
}

private fun DrawScope.drawSantaInSleigh(t: Float) {
    // Sack mit Geschenken hinten.
    drawCircle(Color(0xFF9C6B3E), 19f, Offset(-62f, -36f))
    drawRect(Color(0xFF2E9E5B), Offset(-72f, -60f), Size(13f, 13f))
    drawRect(Gold, Offset(-66.5f, -60f), Size(2.5f, 13f))
    drawRect(Color(0xFF3D7BE0), Offset(-58f, -57f), Size(11f, 11f))
    drawRect(Color.White, Offset(-58f, -52.5f), Size(11f, 2.2f))
    // Weihnachtsmann: Körper, Gürtel, Kopf, Bart, Mütze, Arm mit Zügeln.
    drawCircle(SantaRed, 21f, Offset(-30f, -38f))
    drawRect(Coal, Offset(-50f, -32f), Size(40f, 5f))
    drawRect(Gold, Offset(-33f, -33f), Size(6f, 7f))
    drawCircle(Skin, 10.5f, Offset(-26f, -64f))
    drawCircle(Fur, 10f, Offset(-22f, -55f))
    drawCircle(Fur, 8f, Offset(-29f, -53f))
    drawCircle(Fur, 6.5f, Offset(-17f, -58f))
    drawCircle(SkinDark, 2.6f, Offset(-17.5f, -63f))
    drawCircle(Coal, 1.3f, Offset(-22f, -67f))
    drawPath(sleighHatPath, SantaRed)
    drawRoundRect(Fur, Offset(-39f, -72f), Size(25f, 6.5f), CornerRadius(3f))
    drawCircle(Fur, 4.5f, Offset(-52f, -87f))
    val pull = sin(t * 4.5f) * 1.5f
    drawLine(SantaRed, Offset(-22f, -44f), Offset(2f, -41f + pull), 7f, StrokeCap.Round)
    drawCircle(Fur, 4.2f, Offset(-4f, -41.5f + pull * 0.8f))
    drawCircle(PineGreen, 4.6f, Offset(4f, -41f + pull))
    drawLine(ReindeerDark, Offset(5f, -41f + pull), Offset(14f, -30f), 1.4f)
    // Schlitten davor: Kufen, Streben, Kasten mit Goldrand.
    drawPath(runnerPath, Gold, style = Stroke(3.2f, cap = StrokeCap.Round))
    drawLine(Gold, Offset(-46f, 0f), Offset(-46f, 11f), 2.4f)
    drawLine(Gold, Offset(4f, 0f), Offset(4f, 11f), 2.4f)
    drawPath(sleighPath, SantaRedDark)
    withTransform({ translate(0f, -1.5f) }) { drawPath(sleighPath, SantaRed) }
    drawLine(Gold, Offset(-56f, -22.5f), Offset(10f, -22.5f), 2.4f, StrokeCap.Round)
    drawCircle(Gold, 5f, Offset(-28f, -11f), style = Stroke(1.8f))
    drawCircle(Gold, 1.6f, Offset(-28f, -11f))
}

// --- Weihnachtsmann schaut herein -------------------------------------------------------------------------------

private val peekHatPath = Path().apply {
    moveTo(-33f, -72f)
    cubicTo(-31f, -112f, 0f, -130f, 32f, -134f)
    cubicTo(22f, -118f, 30f, -96f, 33f, -72f)
    close()
}

private fun DrawScope.drawSantaPeek(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val t = scene.time
    val h = size.height
    val s = h * 0.0017f
    val r = rise(p)
    val right = v.dir > 0
    val x = if (right) size.width * 0.86f else size.width * 0.14f
    val at = Offset(x, h + 160f * s - r * 172f * s)
    // Schaut zur Bildmitte.
    units(at, s, flip = !right, degrees = (if (right) -6f else 6f) * r) {
        val wave = if (p in 0.28f..0.74f) ease(((p - 0.28f) / 0.08f)) * (1f - ease((p - 0.66f) / 0.08f)) else 0f
        // Winkender Arm (vom Bildrand her).
        val hand = Offset(-62f, -40f - 24f * wave) + Offset(sin(t * 9f) * 9f * wave, 0f)
        if (wave > 0.01f) {
            drawLine(SantaRed, Offset(-40f, 60f), hand + Offset(4f, 10f), 20f, StrokeCap.Round)
            drawCircle(Fur, 11f, hand + Offset(3f, 9f))
            drawOval(PineGreen, hand - Offset(10f, 14f), Size(20f, 24f))
            drawOval(PineGreen, hand + Offset(-15f, -4f), Size(9f, 12f))
        }
        // Gesicht und Ohren.
        drawCircle(SkinDark, 7f, Offset(-30f, -40f))
        drawCircle(SkinDark, 7f, Offset(30f, -40f))
        drawCircle(Skin, 30f, Offset(0f, -42f))
        drawCircle(Color(0xFFF29C9C).copy(alpha = 0.5f), 7f, Offset(-18f, -36f))
        drawCircle(Color(0xFFF29C9C).copy(alpha = 0.5f), 7f, Offset(18f, -36f))
        // Augen; in der Mitte des Besuchs zwinkert er.
        val wink = p in 0.5f..0.58f
        drawOval(Coal, Offset(-14f, -53f), Size(6f, 7.5f))
        drawCircle(Color.White, 1.3f, Offset(-9.8f, -50.5f))
        if (wink) drawArc(Coal, 200f, 140f, false, Offset(7f, -52f), Size(10f, 6f), style = Stroke(2.4f, cap = StrokeCap.Round))
        else {
            drawOval(Coal, Offset(8f, -53f), Size(6f, 7.5f))
            drawCircle(Color.White, 1.3f, Offset(12.2f, -50.5f))
        }
        drawLine(Fur, Offset(-17f, -60f), Offset(-6f, -62f), 4f, StrokeCap.Round)
        drawLine(Fur, Offset(6f, -62f), Offset(17f, -60f), 4f, StrokeCap.Round)
        // Bart, Schnurrbart, Nase.
        drawCircle(Fur, 24f, Offset(0f, -4f))
        drawCircle(Fur, 22f, Offset(-23f, -14f))
        drawCircle(Fur, 22f, Offset(23f, -14f))
        drawCircle(Fur, 26f, Offset(0f, 18f))
        drawCircle(Fur, 18f, Offset(-28f, 8f))
        drawCircle(Fur, 18f, Offset(28f, 8f))
        drawCircle(Color(0xFFE8EEF5), 10f, Offset(0f, 30f))
        drawOval(Fur, Offset(-23f, -35f), Size(23f, 12f))
        drawOval(Fur, Offset(0f, -35f), Size(23f, 12f))
        drawCircle(Color(0xFFE79A82), 7f, Offset(0f, -37f))
        drawCircle(Color.White.copy(alpha = 0.5f), 2f, Offset(-2f, -39.5f))
        // Mütze mit Bommel, der beim Winken wippt.
        drawPath(peekHatPath, SantaRed)
        drawPath(peekHatPath, SantaRedDark, style = Stroke(2f))
        drawRoundRect(Fur, Offset(-38f, -80f), Size(76f, 17f), CornerRadius(8.5f))
        drawCircle(Fur, 10f, Offset(34f, -134f + sin(t * 9f) * 2.5f * wave))
    }
}

// --- Schneemann ---------------------------------------------------------------------------------------------------

private fun DrawScope.snowBall(c: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFEFF4FA), Color(0xFFCCDAEA)), c + Offset(-r * 0.35f, -r * 0.4f), r * 1.5f), r, c)
}

private fun DrawScope.drawSnowman(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val t = scene.time
    val h = size.height
    val s = h * 0.0016f
    val r = rise(p)
    val left = v.dir > 0
    val x = if (left) size.width * 0.1f else size.width * 0.9f
    val ground = scene.driftTopAt(x) + scene.drift.max() * 0.4f
    val at = Offset(x, ground + (1f - r) * 180f * s)
    val tip = if (p in 0.35f..0.75f) ease((p - 0.35f) / 0.08f) * (1f - ease((p - 0.67f) / 0.08f)) else 0f
    units(at, s, flip = !left) {
        // Arme aus Zweigen; der rechte winkt.
        drawLine(ReindeerDark, Offset(-22f, -88f), Offset(-52f, -104f), 3.2f, StrokeCap.Round)
        drawLine(ReindeerDark, Offset(-42f, -99f), Offset(-46f, -112f), 2.4f, StrokeCap.Round)
        val armAngle = -0.9f + sin(t * 7f) * 0.35f * tip
        val elbow = Offset(22f, -88f)
        val handEnd = elbow + Offset(kotlin.math.cos(armAngle) * 34f, sin(armAngle) * 34f)
        drawLine(ReindeerDark, elbow, handEnd, 3.2f, StrokeCap.Round)
        snowBall(Offset(0f, -32f), 34f)
        snowBall(Offset(0f, -86f), 25f)
        snowBall(Offset(0f, -126f), 18f)
        drawCircle(Coal, 3f, Offset(0f, -94f))
        drawCircle(Coal, 3f, Offset(0f, -80f))
        drawCircle(Coal, 3f, Offset(0f, -48f))
        // Schal.
        drawRoundRect(SantaRed, Offset(-21f, -111f), Size(42f, 9f), CornerRadius(4.5f))
        drawRoundRect(SantaRed, Offset(7f, -106f), Size(9f, 24f), CornerRadius(3f))
        drawLine(Color.White.copy(alpha = 0.8f), Offset(7f, -92f), Offset(16f, -92f), 1.8f)
        drawLine(Color.White.copy(alpha = 0.8f), Offset(7f, -87f), Offset(16f, -87f), 1.8f)
        // Gesicht: Kohleaugen, Karottennase, Lächeln.
        drawCircle(Coal, 2.6f, Offset(-6f, -131f))
        drawCircle(Coal, 2.6f, Offset(7f, -131f))
        val carrot = Path().apply {
            moveTo(0f, -126f); lineTo(23f, -121f); lineTo(0f, -120f); close()
        }
        drawPath(carrot, Color(0xFFFF8A2B))
        for (k in 0 until 5) drawCircle(Coal, 1.5f, Offset(-8f + k * 4f, -115f + abs(k - 2f) * -1.2f))
        // Zylinder, der zum Gruß gelupft wird.
        units(Offset(-2f, -142f), 1f, degrees = -22f * tip) {
            withTransform({ translate(0f, -12f * tip) }) {
                drawRect(Coal, Offset(-19f, -3f), Size(38f, 5f))
                drawRect(Coal, Offset(-12f, -27f), Size(24f, 25f))
                drawRect(SantaRed, Offset(-12f, -8f), Size(24f, 4f))
                drawRect(PineGreen, Offset(6f, -12f), Size(4f, 6f))
            }
        }
    }
}

// --- Geschenk am Fallschirm -----------------------------------------------------------------------------------

private fun DrawScope.drawGift(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    if (p >= 0.9f) return
    val t = scene.time
    val dp = scene.dp
    val c = scene.giftPosition(v, t)
    val falling = p < 0.7f
    val sway = if (falling) sin(t * 1.7f + 0.6f) * 9f else 0f
    val chute = 1f - ((p - 0.68f) / 0.1f).coerceIn(0f, 1f)
    val pop = ((p - 0.86f) / 0.04f).coerceIn(0f, 1f)
    val boxColor = if (v.b > 0.5f) Color(0xFFE53935) else Color(0xFF2E7DD1)
    val ribbon = if (v.b > 0.5f) Gold else Color(0xFFF3F6FA)
    units(c, dp * (1f + 0.4f * pop), degrees = sway) {
        if (chute > 0f) {
            val a = chute
            for (k in 0 until 6) {
                val col = if (k % 2 == 0) Color.White else Color(0xFFE53935)
                drawArc(col.copy(alpha = a), 180f + k * 30f, 30f, true, Offset(-36f, -96f), Size(72f, 72f))
            }
            for (sx in listOf(-36f, -12f, 12f, 36f)) {
                drawLine(Color(0xFF8A99AD).copy(alpha = a), Offset(sx, -60f), Offset(if (sx < 0) -17f else 17f, -22f), 1f)
            }
        }
        val alpha = 1f - pop
        drawRect(lerp(boxColor, Color.Black, 0.25f).copy(alpha = alpha), Offset(-20f, -18f), Size(40f, 36f))
        drawRect(boxColor.copy(alpha = alpha), Offset(-20f, -18f), Size(34f, 36f))
        drawRect(ribbon.copy(alpha = alpha), Offset(-4f, -18f), Size(8f, 36f))
        drawRect(lerp(boxColor, Color.Black, 0.12f).copy(alpha = alpha), Offset(-23f, -26f), Size(46f, 10f))
        drawRect(ribbon.copy(alpha = alpha), Offset(-4f, -26f), Size(8f, 10f))
        drawOval(ribbon.copy(alpha = alpha), Offset(-15f, -37f), Size(14f, 11f))
        drawOval(ribbon.copy(alpha = alpha), Offset(1f, -37f), Size(14f, 11f))
        drawCircle(lerp(ribbon, Color.Black, 0.15f).copy(alpha = alpha), 3.5f, Offset(0f, -28f))
    }
}

private fun mix(a: Float, b: Float, f: Float) = a + (b - a) * f

// --- Pinguin rutscht über die Schneewehe -------------------------------------------------------------------------

private val PenguinBlack = Color(0xFF1E2430)
private val PenguinFlipper = Color(0xFF2B3342)
private val PenguinOrange = Color(0xFFFF9F2E)

private val penguinBeak = Path().apply {
    moveTo(13f, -48f)
    lineTo(25f, -44f)
    lineTo(13f, -40f)
    close()
}

private val penguinHat = Path().apply {
    moveTo(-14f, -57f)
    cubicTo(-14f, -74f, -24f, -82f, -33f, -77f)
    cubicTo(-20f, -80f, 0f, -80f, 14f, -57f)
    close()
}

/** Watschelt mit Mütze und Schal herein, wirft sich auf den Bauch und rutscht immer schneller aus dem Bild. */
private fun DrawScope.drawPenguin(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val t = scene.time
    val pos = scene.penguinPosition(v, t)
    val lean = ease((p - scene.penguinSlideStart) / 0.05f)
    val walk = t * 9f
    val waddle = 7f * sin(walk) * (1f - lean)
    val bob = -abs(sin(walk)) * 2f * (1f - lean)
    units(pos, scene.penguinScale(), flip = v.dir < 0, degrees = waddle) {
        // Liegend dreht sich der Körper um die Bauchmitte nach vorn; der Bauch liegt dann auf dem Schnee.
        withTransform({
            translate(0f, bob)
            rotate(84f * lean, Offset(0f, -19f))
        }) {
            val lift = 4f * (1f - lean)
            drawOval(PenguinOrange, Offset(-12f, -4f - max(0f, sin(walk)) * lift), Size(13f, 6f))
            drawOval(PenguinOrange, Offset(1f, -4f - max(0f, -sin(walk)) * lift), Size(14f, 6f))
            drawOval(PenguinBlack, Offset(-19f, -66f), Size(38f, 64f))
            drawOval(Color.White, Offset(-6f, -52f), Size(24f, 48f))
            // Flügel: schwingt beim Watscheln, liegt beim Rutschen angelegt nach hinten.
            val flipper = mix(12f * sin(walk + 0.8f), -30f, lean)
            withTransform({ rotate(flipper, Offset(1f, -34f)) }) {
                drawOval(PenguinFlipper, Offset(-4f, -36f), Size(10f, 26f))
            }
            drawCircle(Color.White, 4.2f, Offset(9f, -47f))
            drawCircle(Coal, 2.2f, Offset(10.5f, -47f))
            drawCircle(Color.White, 0.8f, Offset(11.2f, -48.2f))
            drawCircle(Color(0xFFF29C9C).copy(alpha = 0.5f), 2.6f, Offset(12f, -40f))
            drawPath(penguinBeak, PenguinOrange)
            // Schal, dessen Ende im Fahrtwind flattert.
            val flutter = sin(t * 14f) * 3f * lean
            drawLine(PineGreen, Offset(-12f, -34f), Offset(-22f - 4f * lean, -24f + flutter - 8f * lean), 6f, StrokeCap.Round)
            drawRoundRect(PineGreen, Offset(-17f, -38f), Size(35f, 7f), CornerRadius(3.5f))
            // Zipfelmütze mit Bommel.
            drawPath(penguinHat, SantaRed)
            drawRoundRect(Fur, Offset(-16f, -61f), Size(32f, 7f), CornerRadius(3.5f))
            drawCircle(Fur, 5f, Offset(-33f, -77f))
        }
    }
}

// --- Rotkehlchen landet auf der Wehe -----------------------------------------------------------------------------

private val RobinBrown = Color(0xFF7A5B3F)
private val RobinBrownDark = Color(0xFF5C4330)
private val RobinBreast = Color(0xFFE8622F)
private val RobinCream = Color(0xFFF3E6D2)

/** Fliegt herein, landet auf der Schneewehe, hüpft zweimal, pickt im Schnee und fliegt wieder davon. */
private fun DrawScope.drawRobin(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val t = scene.time
    val w = size.width
    val h = size.height
    val perch = scene.robinPerch(v)
    val inEnd = 0.2f
    val outStart = 0.82f
    fun hop(at: Float) = ((p - at) / 0.04f).coerceIn(0f, 1f)
    val h1 = hop(0.31f)
    val h2 = hop(0.57f)
    val s = h * 0.0016f
    val gx = perch.x + (ease(h1) + ease(h2)) * 16f * s * v.dir
    val gy = scene.driftTopAt(gx) + scene.dp * 2f - (sin(h1 * PI.toFloat()) + sin(h2 * PI.toFloat())) * 9f * s
    val flying = p < inEnd || p > outStart
    val pos: Offset
    var tilt = 0f
    when {
        p < inEnd -> {
            val e = 1f - (1f - p / inEnd).pow(2)
            val sx = if (v.dir > 0) -w * 0.06f else w * 1.06f
            val sy = h * (0.3f + 0.15f * v.b)
            pos = Offset(mix(sx, gx, e), mix(sy, gy, e) - sin(e * PI.toFloat()) * h * 0.06f)
            tilt = 10f * (1f - e)
        }
        p > outStart -> {
            val e = ((p - outStart) / (1f - outStart)).pow(2)
            pos = Offset(gx + v.dir * w * 0.7f * e, gy - h * 0.45f * e)
            tilt = -18f * ease(e * 4f)
        }
        else -> {
            pos = Offset(gx, gy)
            // Zweimal pickt es ein paar Mal in den Schnee.
            fun peck(a: Float) = if (p in a..a + 0.13f) abs(sin((p - a) / 0.13f * 3f * PI.toFloat())) else 0f
            tilt = 38f * max(peck(0.37f), peck(0.63f))
        }
    }
    units(pos, s, flip = v.dir < 0) {
        withTransform({ rotate(tilt, Offset(0f, -4f)) }) {
            if (!flying) {
                drawLine(RobinBrownDark, Offset(-1f, -7f), Offset(-3f, 0f), 1.6f, StrokeCap.Round)
                drawLine(RobinBrownDark, Offset(4f, -7f), Offset(5f, 0f), 1.6f, StrokeCap.Round)
            }
            // Schwanz, der leicht wippt.
            withTransform({ rotate(-12f + 6f * sin(t * 2.6f), Offset(-10f, -14f)) }) {
                drawOval(RobinBrownDark, Offset(-27f, -18f), Size(19f, 7f))
            }
            drawOval(RobinBrown, Offset(-15f, -27f), Size(30f, 22f))
            drawOval(RobinCream, Offset(-6f, -15f), Size(16f, 9f))
            drawOval(RobinBreast, Offset(1f, -26f), Size(15f, 17f))
            drawCircle(RobinBrown, 8.5f, Offset(9f, -29f))
            drawCircle(RobinBreast, 5.5f, Offset(12.5f, -26f))
            drawCircle(Coal, 1.7f, Offset(11.5f, -31f))
            drawCircle(Color.White, 0.6f, Offset(12.1f, -31.6f))
            drawLine(Coal, Offset(16.5f, -29f), Offset(21.5f, -28f), 2.2f, StrokeCap.Round)
            // Flügel: angelegt, im Flug schnell auf und ab.
            if (flying) {
                withTransform({ rotate(50f + 45f * sin(t * 32f), Offset(-1f, -22f)) }) {
                    drawOval(RobinBrownDark, Offset(-21f, -27f), Size(22f, 9f))
                }
            } else {
                withTransform({ rotate(-8f, Offset(-2f, -19f)) }) {
                    drawOval(RobinBrownDark, Offset(-11f, -24f), Size(19f, 10f))
                }
            }
        }
    }
}

// --- Rentier schaut herein ---------------------------------------------------------------------------------------

private val ReindeerSnout = Color(0xFFB98563)
private val ReindeerEar = Color(0xFFE8B49A)
private val NoseRed = Color(0xFFE53935)

/** Ein Rentier schiebt den Kopf vom Bildrand herein, legt ihn schief, zwinkert, und die Nase glimmt rot. */
private fun DrawScope.drawReindeerPeek(scene: WinterScene, v: Visitor) {
    val p = v.progress(scene.time)
    val t = scene.time
    val h = size.height
    val s = h * 0.0017f
    val r = rise(p, 0.2f, 0.8f)
    val left = v.dir > 0
    val at = Offset(if (left) 0f else size.width, h * (0.56f + 0.12f * v.a))
    val curious = if (p in 0.3f..0.7f) ease((p - 0.3f) / 0.1f) * (1f - ease((p - 0.6f) / 0.1f)) else 0f
    val twitch = max(0f, sin(t * 2.2f)).pow(16) * 18f
    val blink = p in 0.42f..0.45f || p in 0.66f..0.685f
    units(at, s, flip = !left) {
        withTransform({
            translate(-160f * (1f - r), 0f)
            rotate(-12f * curious + 2f * sin(t * 1.3f), Offset(-60f, 10f))
        }) {
            // Hals mit Halsband und Glöckchen.
            drawLine(Reindeer, Offset(-130f, 70f), Offset(-30f, 6f), 44f, StrokeCap.Round)
            drawLine(SantaRed, Offset(-72f, 12f), Offset(-56f, 58f), 9f, StrokeCap.Round)
            drawCircle(Gold, 6f, Offset(-58f, 54f))
            drawLine(Coal, Offset(-61f, 56f), Offset(-55f, 56f), 1.4f, StrokeCap.Round)
            val glint = max(0f, sin(t * 2.7f)).pow(12)
            if (glint > 0.05f) drawTwinkle(Offset(-56f, 51f), 8f * glint, Color.White.copy(alpha = glint))
            // Geweih und hinteres Ohr liegen hinter dem Kopf.
            fun antler(dx: Float, c: Color) {
                drawLine(c, Offset(-10f + dx, -30f), Offset(-20f + dx, -70f), 4.5f, StrokeCap.Round)
                drawLine(c, Offset(-14f + dx, -48f), Offset(-30f + dx, -58f), 3.5f, StrokeCap.Round)
                drawLine(c, Offset(-18f + dx, -62f), Offset(-6f + dx, -82f), 3.5f, StrokeCap.Round)
                drawLine(c, Offset(-20f + dx, -70f), Offset(-30f + dx, -86f), 3f, StrokeCap.Round)
            }
            antler(-12f, lerp(Antler, Color.Black, 0.25f))
            antler(4f, Antler)
            units(Offset(-20f, -26f), 1f, degrees = -40f - twitch) { drawOval(ReindeerDark, Offset(-22f, -6f), Size(24f, 12f)) }
            // Kopf, Schnauze, Maul.
            drawOval(Reindeer, Offset(-40f, -34f), Size(66f, 50f))
            drawOval(ReindeerSnout, Offset(10f, -18f), Size(42f, 30f))
            drawArc(ReindeerDark, 20f, 110f, false, Offset(22f, -8f), Size(16f, 9f), style = Stroke(2f, cap = StrokeCap.Round))
            // Auge mit Lichtpunkt; ab und zu blinzelt es.
            if (blink) {
                drawLine(Coal, Offset(0f, -16f), Offset(9f, -15f), 2.4f, StrokeCap.Round)
            } else {
                drawOval(Coal, Offset(0f, -22f), Size(9f, 11f))
                drawCircle(Color.White, 2f, Offset(6.5f, -19.5f))
            }
            drawLine(ReindeerDark, Offset(-2f, -26f), Offset(9f, -27f), 2.4f, StrokeCap.Round)
            // Rote Nase, die sanft glimmt.
            val g = 0.5f + 0.5f * sin(t * 2.4f)
            val nose = Offset(50f, -8f)
            drawCircle(Brush.radialGradient(listOf(NoseRed.copy(alpha = 0.45f * g), Color.Transparent), nose, 30f), 30f, nose)
            drawCircle(lerp(NoseRed, Color(0xFFFF8A80), 0.35f * g), 8.5f, nose)
            drawCircle(Color.White.copy(alpha = 0.6f), 2.5f, Offset(47f, -11f))
            // Vorderes Ohr, zuckt ab und zu.
            units(Offset(-24f, -27f), 1f, degrees = -25f - twitch) {
                drawOval(Reindeer, Offset(-25f, -7f), Size(26f, 13f))
                drawOval(ReindeerEar, Offset(-20f, -4f), Size(16f, 7f))
            }
        }
    }
}

// --- Adventskranz -------------------------------------------------------------------------------------------------

private const val WreathRx = 62f
private const val WreathRy = 20f
private val WreathBase = Color(0xFF1F4D2B)
private val WreathDark = Color(0xFF2A6236)
private val WreathLight = Color(0xFF3F8A4A)
private val CandleRed = Color(0xFFC62828)
private val CandleShade = Color(0xFF9A1B1B)
private val CandleTop = Color(0xFFE35151)
private val FlameOuter = Color(0xFFFFB238)
private val FlameInner = Color(0xFFFFF4C8)
private val FlameGlow = Color(0xFFFFC46B)

/** Winkel der vier Kerzen auf dem Kranz, in der Reihenfolge, in der sie angezündet werden. */
private val CandleAngles = floatArrayOf(140f, 220f, 320f, 40f)

private val wreathStroke = Stroke(18f)

/** Nadelbüschel des Kranzes, einmal berechnet: 0 hinten dunkel, 1 hinten hell, 2 vorn dunkel, 3 vorn hell. */
private val wreathPaths: Array<Path> = Array(4) { Path() }.also { paths ->
    val n = 44
    for (ring in 0 until 2) {
        val scale = if (ring == 0) 1.08f else 0.84f
        for (i in 0 until n) {
            val th = (i + ring * 0.5f) / n * 2f * PI.toFloat()
            val bx = cos(th) * WreathRx * scale
            val by = sin(th) * WreathRy * scale
            // Schräg zur Umlaufrichtung, abwechselnd nach außen und innen; in der Höhe flach wie im Blick von schräg oben.
            val ang = th + PI.toFloat() / 2f + if ((i + ring) % 2 == 0) 0.7f else -0.7f
            val dx = cos(ang)
            val dy = sin(ang) * 0.55f
            val len = 17f
            val tipX = bx + dx * len
            val tipY = by + dy * len - 3f
            val mx = (bx + tipX) / 2f
            val my = (by + tipY) / 2f
            val nl = sqrt(dx * dx + dy * dy)
            val nx = -dy / nl * 5f
            val ny = dx / nl * 5f
            val path = paths[(if (by < 0f) 0 else 2) + (i + ring) % 2]
            path.moveTo(bx, by)
            path.quadraticTo(mx + nx, my + ny, tipX, tipY)
            path.quadraticTo(mx - nx, my - ny, bx, by)
            path.close()
        }
    }
}

/** Beeren (rot) und Kugeln (gold) auf dem Kranz, als Winkel in Grad. */
private val wreathBerries = floatArrayOf(15f, 75f, 100f, 165f, 195f, 250f, 285f, 345f)
private val wreathBaubles = floatArrayOf(60f, 180f, 270f, 120f)

private val flamePath = Path().apply {
    moveTo(0f, 0f)
    cubicTo(-0.6f, 0f, -0.5f, -0.45f, 0f, -1f)
    cubicTo(0.5f, -0.45f, 0.6f, 0f, 0f, 0f)
    close()
}

/**
 * Adventskranz rechts unten auf der Schneewehe (nur Sperrbildschirm): Tannengrün mit Beeren, Kugeln und Schleife,
 * vier rote Kerzen. An jedem Adventssonntag brennt eine mehr; früher angezündete sind schon weiter heruntergebrannt.
 */
private fun DrawScope.drawAdventWreath(scene: WinterScene, t: Float) {
    val s = size.height * 0.0015f
    val x = size.width * 0.89f
    val lit = scene.adventCandles.coerceIn(0, 4)
    units(Offset(x, scene.driftTopAt(x) - 22f * s), s) {
        // Warmer Schein der Kerzen auf dem Foto dahinter.
        val warm = Offset(0f, -40f)
        drawCircle(Brush.radialGradient(listOf(FlameGlow.copy(alpha = 0.06f * lit), Color.Transparent), warm, 150f), 150f, warm)
        drawOval(WreathBase, Offset(-WreathRx * 0.95f, -WreathRy * 0.95f), Size(WreathRx * 1.9f, WreathRy * 1.9f), style = wreathStroke)
        drawPath(wreathPaths[0], WreathDark)
        drawPath(wreathPaths[1], WreathLight)
        drawCandle(1, lit, t)
        drawCandle(2, lit, t)
        drawPath(wreathPaths[2], WreathDark)
        drawPath(wreathPaths[3], WreathLight)
        for (deg in wreathBerries) {
            val a = deg * PI.toFloat() / 180f
            val c = Offset(cos(a) * WreathRx * 0.98f, sin(a) * WreathRy * 0.98f - 2f)
            drawCircle(SantaRed, 3.4f, c)
            drawCircle(Color.White.copy(alpha = 0.5f), 1f, c + Offset(-1f, -1.2f))
        }
        for (k in wreathBaubles.indices) {
            val a = wreathBaubles[k] * PI.toFloat() / 180f
            val c = Offset(cos(a) * WreathRx * 0.9f, sin(a) * WreathRy * 0.9f - 3f)
            drawCircle(Gold, 4.6f, c)
            drawCircle(Color.White.copy(alpha = 0.55f), 1.4f, c + Offset(-1.5f, -1.6f))
            val glint = max(0f, sin(t * 1.3f + k * 2.1f)).pow(14)
            if (glint > 0.05f) drawTwinkle(c + Offset(-1.5f, -1.6f), 6f * glint, Color.White.copy(alpha = glint))
        }
        // Schleife vorn.
        val bow = Offset(0f, WreathRy - 2f)
        drawLine(SantaRedDark, bow, bow + Offset(-7f, 15f), 4.5f, StrokeCap.Round)
        drawLine(SantaRedDark, bow, bow + Offset(8f, 14f), 4.5f, StrokeCap.Round)
        units(bow, 1f, degrees = -18f) { drawOval(SantaRed, Offset(-17f, -6f), Size(17f, 11f)) }
        units(bow, 1f, degrees = 18f) { drawOval(SantaRed, Offset(0f, -6f), Size(17f, 11f)) }
        drawCircle(SantaRedDark, 4f, bow)
        drawCandle(0, lit, t)
        drawCandle(3, lit, t)
    }
}

private fun DrawScope.drawCandle(k: Int, lit: Int, t: Float) {
    val a = CandleAngles[k] * PI.toFloat() / 180f
    val cx = cos(a) * WreathRx * 0.8f
    val cy = sin(a) * WreathRy * 0.8f
    val burning = k < lit
    val height = 46f - if (burning) (lit - 1 - k) * 7f else 0f
    val top = cy - height
    drawRoundRect(CandleRed, Offset(cx - 7f, top), Size(14f, height + 2f), CornerRadius(3f))
    drawRect(CandleShade, Offset(cx + 3f, top + 2f), Size(4f, height - 1f))
    drawRect(Color.White.copy(alpha = 0.22f), Offset(cx - 5f, top + 3f), Size(3f, height - 5f))
    drawOval(CandleTop, Offset(cx - 7f, top - 2.5f), Size(14f, 5f))
    if (!burning) {
        drawLine(Coal, Offset(cx, top), Offset(cx, top - 5f), 1.4f, StrokeCap.Round)
        return
    }
    // Flamme: flackert in der Höhe und neigt sich leicht wie im Luftzug.
    val flicker = 1f + 0.1f * sin(t * 11f + k * 1.9f) + 0.06f * sin(t * 17.3f + k)
    val sway = 7f * sin(t * 2.3f + k * 1.3f) + 3f * sin(t * 7f + k)
    drawLine(Coal, Offset(cx, top), Offset(cx + sway * 0.05f, top - 5f), 1.4f, StrokeCap.Round)
    val base = Offset(cx, top - 3f)
    val glowAt = base + Offset(0f, -9f)
    drawCircle(Brush.radialGradient(listOf(FlameGlow.copy(alpha = 0.4f * flicker), Color.Transparent), glowAt, 30f), 30f, glowAt)
    withTransform({
        translate(base.x, base.y + 1.5f)
        rotate(sway, Offset.Zero)
        scale(8f, 20f * flicker, Offset.Zero)
    }) { drawPath(flamePath, FlameOuter) }
    withTransform({
        translate(base.x, base.y + 0.5f)
        rotate(sway, Offset.Zero)
        scale(4.5f, 11f * flicker, Offset.Zero)
    }) { drawPath(flamePath, FlameInner) }
}
