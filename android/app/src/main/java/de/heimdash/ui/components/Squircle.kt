package de.heimdash.ui.components

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Abgerundetes Rechteck mit durchgehend gekrümmten Ecken wie Apples `RoundedCornerStyle.continuous` (Squircle):
 * Die Krümmung setzt weich an der Kante ein, statt wie beim Kreisbogen abrupt. Eine Ecke mit Radius r ist eine
 * Superellipse |x|⁴ + |y|⁴ = E⁴, die mit E = 1,528 · r etwas weiter in die Kanten reicht als ein Kreisbogen und dafür
 * an der Spitze ähnlich viel wegnimmt. Wird r so groß wie die halbe kurze Seite, geht sie in eine Kapsel über.
 *
 * Dieselbe Formel steckt im Glas-Shader von Vitro (`corner()` in `GlassShaders.kt`); beide müssen gleich bleiben,
 * sonst passt die Glaskante nicht zum Zuschnitt des Inhalts.
 */
class SquircleShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize) =
        SquircleShape(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) return Outline.Rectangle(size.toRect())
        val ltr = layoutDirection == LayoutDirection.Ltr
        val tl = if (ltr) topStart else topEnd
        val tr = if (ltr) topEnd else topStart
        val br = if (ltr) bottomEnd else bottomStart
        val bl = if (ltr) bottomStart else bottomEnd
        return Outline.Generic(squirclePath(size, tl, tr, br, bl))
    }

    override fun equals(other: Any?) = other is SquircleShape && topStart == other.topStart && topEnd == other.topEnd &&
        bottomEnd == other.bottomEnd && bottomStart == other.bottomStart

    override fun hashCode() = ((topStart.hashCode() * 31 + topEnd.hashCode()) * 31 + bottomEnd.hashCode()) * 31 + bottomStart.hashCode()

    override fun toString() = "SquircleShape(topStart=$topStart, topEnd=$topEnd, bottomEnd=$bottomEnd, bottomStart=$bottomStart)"
}

fun SquircleShape(radius: Dp) = CornerSize(radius).let { SquircleShape(it, it, it, it) }

fun SquircleShape(topStart: Dp, topEnd: Dp, bottomEnd: Dp, bottomStart: Dp) =
    SquircleShape(CornerSize(topStart), CornerSize(topEnd), CornerSize(bottomEnd), CornerSize(bottomStart))

/** Wie weit eine Ecke mit Radius [r] in die Kanten reicht (E) und ihr Exponent (n); siehe [SquircleShape]. */
internal fun squircleCorner(r: Float, halfMin: Float): Pair<Float, Float> {
    val k = if (r > 0f) ((halfMin - r) / (0.528f * r)).coerceIn(0f, 1f) else 0f
    return r * (1f + 0.528f * k) to 2f + 2f * k
}

private const val Steps = 20

private fun Size.toRect() = androidx.compose.ui.geometry.Rect(0f, 0f, width, height)

/** Umriss aus vier Superellipsen-Ecken (Radien im Uhrzeigersinn ab oben links, in Pixeln). */
fun squirclePath(size: Size, tl: Float, tr: Float, br: Float, bl: Float): Path {
    val w = size.width
    val h = size.height
    val halfMin = min(w, h) / 2f
    val path = Path()
    // Ecke um den Punkt (cx, cy), der um E von der Bildecke nach innen liegt; sx/sy zeigen zur Bildecke hin.
    fun corner(r: Float, cx: Float, cy: Float, sx: Float, sy: Float, first: Boolean) {
        val (e, n) = squircleCorner(r.coerceIn(0f, halfMin), halfMin)
        val x0 = cx + sx * e
        val y0 = cy + sy * e
        if (e <= 0f) {
            if (first) path.moveTo(x0, y0) else path.lineTo(x0, y0)
            return
        }
        // Von der einen Kante zur anderen, im Uhrzeigersinn.
        val clockwiseFromX = sx * sy > 0f
        for (i in 0..Steps) {
            val t = (i.toFloat() / Steps) * (PI / 2).toFloat()
            val a = if (clockwiseFromX) t else (PI / 2).toFloat() - t
            val px = cx + sx * e * abs(cos(a)).pow(2f / n)
            val py = cy + sy * e * abs(sin(a)).pow(2f / n)
            if (i == 0 && first) path.moveTo(px, py) else path.lineTo(px, py)
        }
    }
    fun e(r: Float) = squircleCorner(r.coerceIn(0f, halfMin), halfMin).first
    corner(tl, e(tl), e(tl), -1f, -1f, first = true)
    corner(tr, w - e(tr), e(tr), 1f, -1f, first = false)
    corner(br, w - e(br), h - e(br), 1f, 1f, first = false)
    corner(bl, e(bl), h - e(bl), -1f, 1f, first = false)
    path.close()
    return path
}

/**
 * Behälter für konzentrische Ecken wie Apples `ConcentricRectangle`: Elemente darin, die [concentricShape] nutzen,
 * runden jede Ecke um den Radius des Behälters minus ihren Abstand zu dessen Ecke. So laufen innere und äußere
 * Rundung parallel. Wer weit weg von einer Behälterecke sitzt, bekommt den Mindestradius.
 */
@Stable
class ConcentricContainer(radius: Dp) {
    var radius by mutableStateOf(radius)
    internal var coordinates: LayoutCoordinates? = null
}

val LocalConcentricContainer = staticCompositionLocalOf<ConcentricContainer?> { null }

/** Macht diese Fläche zum [ConcentricContainer]; vor Modifiern setzen, die sie verschieben oder skalieren. */
fun Modifier.concentricContainer(container: ConcentricContainer): Modifier = onPlaced { container.coordinates = it }

/** Konzentrische Form eines Elements: [shape] ändert sich, sobald [measure] die Lage im Behälter kennt. */
@Stable
class ConcentricShape internal constructor(minimum: Dp) {
    var shape by mutableStateOf(SquircleShape(minimum))
        internal set
    lateinit var measure: Modifier
        internal set
}

/**
 * Ecken konzentrisch zum umgebenden [ConcentricContainer], jede mindestens [minimum]. Den Modifier
 * [ConcentricShape.measure] ganz außen an das Element setzen (vor Einfedern und Verschieben), [ConcentricShape.shape]
 * für Zuschnitt, Glas und Rand nutzen. Ohne Behälter bleibt es bei [minimum].
 */
@Composable
fun rememberConcentricShape(minimum: Dp): ConcentricShape {
    val container = LocalConcentricContainer.current
    val density = LocalDensity.current
    val result = remember(minimum) { ConcentricShape(minimum) }
    result.measure = Modifier.onPlaced { coords ->
        val outer = container?.coordinates?.takeIf { it.isAttached } ?: return@onPlaced
        val box = outer.localBoundingBoxOf(coords, clipBounds = false)
        val left = box.left
        val top = box.top
        val right = outer.size.width - box.right
        val bottom = outer.size.height - box.bottom
        with(density) {
            val r = container.radius.toPx()
            val min = minimum.toPx()
            fun radius(a: Float, b: Float) = max(r - max(a, b), min).toDp()
            val next = SquircleShape(radius(left, top), radius(right, top), radius(right, bottom), radius(left, bottom))
            if (next != result.shape) result.shape = next
        }
    }
    return result
}

/**
 * Eckenradius des Displays. Android meldet ihn über die Insets; manche Tablets (Honor) melden 0, obwohl das Glas
 * gerundet ist. Dann gilt der dort gemessene Wert.
 */
@Composable
fun displayCornerRadius(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    val reported = view.rootWindowInsets?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
    return if (reported > 0) with(density) { reported.toDp() } else DisplayCornerFallback
}

private val DisplayCornerFallback = 18.dp
