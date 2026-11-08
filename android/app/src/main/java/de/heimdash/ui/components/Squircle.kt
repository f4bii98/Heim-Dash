package de.heimdash.ui.components

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
 * Abgerundetes Rechteck mit durchgehend gekrümmten Ecken wie SwiftUIs `RoundedRectangle(style: .continuous)` (Squircle):
 * Die Krümmung setzt weich an der Kante ein, statt wie beim Kreisbogen abrupt. Gezeichnet wird genau Apples Eckkurve
 * (drei Bézier-Stücke je Ecke, die 1,528 · r weit in die Kanten reichen). Wird r so groß, dass das nicht mehr passt,
 * geht die Ecke stufenlos in eine Kapsel über.
 *
 * Der Glas-Shader von Vitro (`corner()` in `GlassShaders.kt`) braucht eine Formel statt Bézier-Kurven. Er nutzt die
 * Superellipse aus [squircleCorner], die Apples Kurve auf 0,3 % des Radius trifft (unter einem Pixel). Beide müssen
 * zusammenpassen, sonst sitzt die Glaskante neben dem Zuschnitt des Inhalts.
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

/**
 * Superellipse |x|ⁿ + |y|ⁿ = Eⁿ für eine Ecke mit Radius [r]: (E, n). Mit E = 1,22 · r und n = 2,56 folgt sie Apples
 * Eckkurve (siehe [AppleCorner]) auf 0,3 % von r genau; gegen eine Kapsel (r nahe [halfMin]) wird sie zum Kreis.
 */
internal fun squircleCorner(r: Float, halfMin: Float): Pair<Float, Float> {
    val k = if (r > 0f) ((halfMin - r) / (0.22f * r)).coerceIn(0f, 1f) else 0f
    return r * (1f + 0.22f * k) to 2f + 0.56f * k
}

/** Wie weit Apples Eckkurve in die Kanten reicht, in Vielfachen von r. */
internal const val AppleCornerExtent = 1.52866483f

/**
 * Apples kontinuierliche Ecke (UIBezierPath/SwiftUI `.continuous`) oben rechts, von der oberen Kante zur rechten.
 * Je Punkt: Abstand von der rechten Kante, Abstand von der oberen Kante, in Vielfachen von r. Je Stück drei Punkte
 * (zwei Kontrollpunkte, Endpunkt) einer kubischen Bézier-Kurve.
 */
internal val AppleCorner = arrayOf(
    floatArrayOf(1.08849323f, 0f, 0.86840689f, 0f, 0.66993427f, 0.06549600f),
    floatArrayOf(0.66993427f, 0.06549600f, 0.63149399f, 0.07491100f, 0.63149399f, 0.07491100f),
    floatArrayOf(0.37282392f, 0.16905899f, 0.16906013f, 0.37282401f, 0.07491176f, 0.63149399f),
    floatArrayOf(0.07491176f, 0.63149399f, 0.06549600f, 0.66993427f, 0.06549600f, 0.66993427f),
    floatArrayOf(0f, 0.86840701f, 0f, 1.08849299f, 0f, AppleCornerExtent),
)

private const val Steps = 20

private fun Size.toRect() = androidx.compose.ui.geometry.Rect(0f, 0f, width, height)

/** Umriss mit vier kontinuierlichen Ecken (Radien im Uhrzeigersinn ab oben links, in Pixeln). */
fun squirclePath(size: Size, tl: Float, tr: Float, br: Float, bl: Float): Path {
    val w = size.width
    val h = size.height
    val halfMin = min(w, h) / 2f
    val path = Path()
    var started = false
    fun to(x: Float, y: Float) {
        if (started) path.lineTo(x, y) else path.moveTo(x, y)
        started = true
    }
    // Ecke an der Bildecke (cx, cy); sx/sy zeigen von innen zur Bildecke hin. Im Uhrzeigersinn gezeichnet.
    fun corner(radius: Float, cx: Float, cy: Float, sx: Float, sy: Float) {
        val r = radius.coerceIn(0f, halfMin)
        // Von der waagrechten zur senkrechten Kante (oben rechts, unten links) oder umgekehrt.
        val fromTop = sx * sy < 0f
        if (r <= 0f) return to(cx, cy)
        if (r * AppleCornerExtent <= halfMin) {
            // Genau Apples Kurve. Punkte (a = Abstand von der senkrechten Kante, b = von der waagrechten) in Pixel.
            fun px(a: Float) = cx - sx * a * r
            fun py(b: Float) = cy - sy * b * r
            if (fromTop) {
                to(px(AppleCornerExtent), py(0f))
                for (c in AppleCorner) path.cubicTo(px(c[0]), py(c[1]), px(c[2]), py(c[3]), px(c[4]), py(c[5]))
            } else {
                to(px(0f), py(AppleCornerExtent))
                // Rückwärts: Stücke in umgekehrter Folge, Kontrollpunkte getauscht, Ziel ist der vorige Endpunkt.
                for (i in AppleCorner.indices.reversed()) {
                    val c = AppleCorner[i]
                    val end = if (i > 0) AppleCorner[i - 1].let { it[4] to it[5] } else AppleCornerExtent to 0f
                    path.cubicTo(px(c[2]), py(c[3]), px(c[0]), py(c[1]), px(end.first), py(end.second))
                }
            }
            return
        }
        // Zu groß für Apples Kurve: Superellipse bis hin zur Kapsel, wie im Shader.
        val (e, n) = squircleCorner(r, halfMin)
        val ox = cx - sx * e
        val oy = cy - sy * e
        for (i in 0..Steps) {
            val t = (i.toFloat() / Steps) * (PI / 2).toFloat()
            val a = if (fromTop) t else (PI / 2).toFloat() - t
            // a = 0: auf der waagrechten Kante, a = π/2: auf der senkrechten.
            to(ox + sx * e * abs(sin(a)).pow(2f / n), oy + sy * e * abs(cos(a)).pow(2f / n))
        }
    }
    corner(tl, 0f, 0f, -1f, -1f)
    corner(tr, w, 0f, 1f, -1f)
    corner(br, w, h, 1f, 1f)
    corner(bl, 0f, h, -1f, 1f)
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

/**
 * Schneidet auf einen Squircle zu wie `clip(shape)`, aber als eigene, zwischengespeicherte Ebene. Ein Squircle ist
 * ein Pfad; ihn bei jedem Frame neu als Maske anzuwenden (etwa für jedes Icon beim Scrollen) kostet auf dem Tablet
 * spürbar GPU, anders als ein Kreisbogen-Rechteck. So wird einmal zugeschnitten und danach nur das fertige Bild
 * verschoben. Für Flächen, die sich selbst selten ändern (Icons, Widgets).
 */
fun Modifier.squircleClip(shape: androidx.compose.ui.graphics.Shape): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).clip(shape)
