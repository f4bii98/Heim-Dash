package de.heimdash.ui.components

import de.heimdash.tr
import androidx.annotation.StringRes
import de.heimdash.R
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hintergründe. Geometrie und Farben portiert aus HouseView (MIT, © 2026 dandoingdev),
 * siehe THIRD_PARTY_NOTICES.md.
 */
enum class WallpaperKind(@StringRes val labelRes: Int) {
    Glass(R.string.bd_photo), Teal(R.string.bd_teal), Dusk(R.string.bd_dusk), Slate(R.string.bd_slate), Sage(R.string.bd_sage), Silver(R.string.bd_silver), Champagne(R.string.bd_champagne), Blush(R.string.bd_blush),;

    val label: String get() = tr(labelRes)

}

private class RibbonColors(val ground: IntArray, val dark: Int, val mid: Int, val light: Int)

private fun c(hex: Long) = hex.toInt() or 0xFF000000.toInt()

private val ribbons = mapOf(
    WallpaperKind.Dusk to RibbonColors(intArrayOf(c(0xa696aa), c(0x64566c), c(0x8e7e96)), c(0x3e3044), c(0xa486a0), c(0xead8e6)),
    WallpaperKind.Slate to RibbonColors(intArrayOf(c(0x93a0b2), c(0x526070), c(0x7e8c9e)), c(0x2e3c4c), c(0x8496aa), c(0xd4e0ec)),
    WallpaperKind.Sage to RibbonColors(intArrayOf(c(0x9eae98), c(0x5c6a58), c(0x869684)), c(0x3a4638), c(0x92a88c), c(0xd8e6d4)),
    WallpaperKind.Silver to RibbonColors(intArrayOf(c(0xa7a8a5), c(0x74777a), c(0x949694)), c(0x51565b), c(0xa7a9a6), c(0xdeddd6)),
    WallpaperKind.Champagne to RibbonColors(intArrayOf(c(0xad947d), c(0x735e54), c(0xa68a73)), c(0x574642), c(0xb6997e), c(0xead8bb)),
    WallpaperKind.Blush to RibbonColors(intArrayOf(c(0xc4a49c), c(0x8a6460), c(0xb48c86)), c(0x5a3c38), c(0xc89a94), c(0xf6e2dc)),
)

/** Gradient relativ zur Bounding-Box eines Pfads, wie `objectBoundingBox` in SVG. */
private fun bboxGradient(path: Path, x1: Float, y1: Float, x2: Float, y2: Float, colors: IntArray, stops: FloatArray): LinearGradient {
    val b = RectF().also { path.computeBounds(it, true) }
    return LinearGradient(
        b.left + x1 * b.width(), b.top + y1 * b.height(),
        b.left + x2 * b.width(), b.top + y2 * b.height(),
        colors, stops, Shader.TileMode.CLAMP,
    )
}

private fun withAlpha(color: Int, alpha: Float) = (color and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)

object WallpaperRenderer {
    /** Eingebauter Foto-Hintergrund für [WallpaperKind.Glass]; wird beim Start einmal geladen. */
    @Volatile var builtIn: Bitmap? = null

    /** Eigenes Hintergrundbild aus „Fotos senden“, sonst `null`. */
    @Volatile private var custom: Bitmap? = null

    /** Zählt bei jedem neuen eigenen Bild hoch, damit alle [Backdrop]s neu zeichnen. */
    var version by mutableIntStateOf(0)
        private set

    private val glass get() = custom ?: builtIn

    /** Zeigt [photo] als Hintergrund, `null` kehrt zum eingebauten zurück. */
    fun showCustom(photo: Bitmap?) {
        if (photo === custom) return
        custom = photo
        version++
    }

    fun render(kind: WallpaperKind, width: Int, height: Int, dimmed: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (kind) {
            WallpaperKind.Glass -> glass?.let { drawPhoto(canvas, it, width, height) } ?: drawFolds(canvas, width, height)
            WallpaperKind.Teal -> drawFolds(canvas, width, height)
            else -> drawRibbons(canvas, width, height, ribbons.getValue(kind))
        }
        // Nachts ohne eigenen Nacht-Hintergrund: dunkler und etwas kühler, wie die dunkle Darstellung bei Apple.
        if (dimmed) canvas.drawColor(0x8C050A14.toInt())
        return bitmap
    }

    /** Füllt den Bildschirm mit dem Foto (mittig beschnitten) und dunkelt leicht ab, damit weiße Schrift lesbar bleibt. */
    private fun drawPhoto(canvas: Canvas, photo: Bitmap, width: Int, height: Int) {
        val s = max(width / photo.width.toFloat(), height / photo.height.toFloat())
        val matrix = Matrix().apply {
            setScale(s, s)
            postTranslate((width - photo.width * s) / 2f, (height - photo.height * s) / 2f)
        }
        canvas.drawBitmap(photo, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawColor(0x33102033)
    }

    /** Weich gezeichnete Kopie in 1/8 Auflösung – Grundlage für alle Glasflächen. */
    fun blurred(source: Bitmap): Bitmap {
        val w = max(1, source.width / 8)
        val h = max(1, source.height / 8)
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(pixels, w, h, radius = 4) }
        small.setPixels(pixels, 0, w, 0, 0, w, h)
        return small
    }

    /**
     * Weiche Kopie einer teils durchsichtigen Ebene in 1/[scale] Auflösung. Anders als [blurred] wird vorher mit
     * Alpha multipliziert, sonst zögen die durchsichtigen (schwarzen) Pixel dunkle Säume um jedes Element.
     */
    fun blurredLayer(source: Bitmap, scale: Int = 6, radius: Int = 3): Bitmap {
        val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        val w = max(1, soft.width / scale)
        val h = max(1, soft.height / scale)
        val small = Bitmap.createScaledBitmap(soft, w, h, true).let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            pixels[i] = (a shl 24) or ((((p shr 16) and 0xFF) * a / 255) shl 16) or
                ((((p shr 8) and 0xFF) * a / 255) shl 8) or ((p and 0xFF) * a / 255)
        }
        repeat(3) { boxBlur(pixels, w, h, radius) }
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            pixels[i] = if (a == 0) 0 else (a shl 24) or
                ((((p shr 16) and 0xFF) * 255 / a).coerceAtMost(255) shl 16) or
                ((((p shr 8) and 0xFF) * 255 / a).coerceAtMost(255) shl 8) or
                ((p and 0xFF) * 255 / a).coerceAtMost(255)
        }
        small.setPixels(pixels, 0, w, 0, 0, w, h)
        return small
    }

    private fun drawRibbons(canvas: Canvas, width: Int, height: Int, colors: RibbonColors) {
        val s = max(width / 1600f, height / 1000f)
        canvas.translate((width - 1600 * s) / 2f, (height - 1000 * s) / 2f)
        canvas.scale(s, s)

        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 1600f, 1000f, colors.ground, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(-400f, -400f, 2000f, 1400f, ground)

        val satinColors = intArrayOf(colors.dark, colors.mid, colors.light, colors.mid, colors.dark)
        val satinStops = floatArrayOf(0f, 0.28f, 0.5f, 0.67f, 1f)
        val edgeColors = intArrayOf(colors.light, colors.mid, colors.dark, colors.light)
        val edgeStops = floatArrayOf(0f, 0.25f, 0.74f, 1f)

        fun stroke(path: Path, width: Float, shader: Shader? = null, color: Int = 0, alpha: Float = 1f, blur: Boolean = false) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                if (shader != null) this.shader = shader else this.color = color
                this.alpha = (alpha * 255).roundToInt()
                if (blur) maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, paint)
        }

        // SVG „S“-Befehle aufgelöst: erster Kontrollpunkt = Spiegelung des vorherigen.
        val shade1 = Path().apply { moveTo(-340f, 220f); cubicTo(230f, -100f, 470f, 280f, 510f, 580f); cubicTo(550f, 880f, 930f, 1160f, 1650f, 750f) }
        stroke(shade1, 360f, color = colors.dark, alpha = 0.45f, blur = true)

        val satin1 = Path().apply { moveTo(-320f, 150f); cubicTo(250f, -180f, 500f, 210f, 540f, 540f); cubicTo(580f, 870f, 940f, 1100f, 1670f, 690f) }
        stroke(satin1, 300f, shader = bboxGradient(satin1, 0f, 0f, 1f, 0.4f, satinColors, satinStops))

        val shade2 = Path().apply { moveTo(1100f, -260f); cubicTo(850f, 210f, 1150f, 330f, 1300f, 360f); cubicTo(1450f, 390f, 1700f, 520f, 1560f, 1170f) }
        stroke(shade2, 330f, color = colors.dark, alpha = 0.38f, blur = true)

        val edge = Path().apply { moveTo(1060f, -280f); cubicTo(810f, 180f, 1110f, 300f, 1260f, 330f); cubicTo(1410f, 360f, 1660f, 490f, 1520f, 1140f) }
        stroke(edge, 260f, shader = bboxGradient(edge, 0f, 0f, 0.5f, 1f, edgeColors, edgeStops))

        val satin2 = Path().apply { moveTo(-120f, 1050f); cubicTo(320f, 820f, 570f, 800f, 1040f, 520f); cubicTo(1510f, 240f, 1560f, 250f, 1760f, 310f) }
        stroke(satin2, 190f, shader = bboxGradient(satin2, 0f, 0f, 1f, 0.4f, satinColors, satinStops), alpha = 0.8f)
    }

    private fun drawFolds(canvas: Canvas, width: Int, height: Int) {
        val s = max(width / 1200f, height / 1000f)
        val tileW = (600 * s).roundToInt()
        val tileH = (500 * s).roundToInt()
        val tile = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        Canvas(tile).apply {
            scale(tileW / 600f, tileH / 500f)
            clipRect(0f, 0f, 600f, 500f)
            drawRect(0f, 0f, 600f, 500f, Paint().apply {
                shader = LinearGradient(0f, 0f, 600f, 500f, intArrayOf(c(0x063f40), c(0x146c69), c(0x093f42)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            })
            val foldColors = intArrayOf(c(0x042f35), c(0x268a83), c(0x75c4b5), c(0x247d78), c(0x0b4a4e))
            val foldStops = floatArrayOf(0f, 0.42f, 0.53f, 0.59f, 1f)
            val edgeColors = intArrayOf(withAlpha(c(0x9ddbd0), 0.7f), c(0x1b7f79), c(0x053d42))
            val edgeStops = floatArrayOf(0f, 0.45f, 1f)
            fun fill(path: Path, fold: Boolean) {
                val shader = if (fold) bboxGradient(path, 0f, 0f, 1f, 0f, foldColors, foldStops) else bboxGradient(path, 0f, 0f, 0f, 1f, edgeColors, edgeStops)
                drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
            }
            fill(Path().apply {
                moveTo(-150f, -100f); lineTo(150f, 0f); lineTo(450f, 500f); lineTo(150f, 400f); close()
                moveTo(150f, -100f); lineTo(450f, 0f); lineTo(750f, 500f); lineTo(450f, 400f); close()
            }, fold = true)
            fill(Path().apply { moveTo(-50f, 500f); quadTo(-60f, 120f, 300f, 0f); quadTo(75f, 260f, 300f, 500f); close() }, fold = false)
            fill(Path().apply { moveTo(0f, 500f); quadTo(-10f, 190f, 300f, 0f); quadTo(125f, 280f, 350f, 500f); close() }, fold = true)
            fill(Path().apply { moveTo(75f, 500f); quadTo(40f, 230f, 300f, 0f); quadTo(200f, 310f, 425f, 500f); close() }, fold = false)
            fill(Path().apply { moveTo(150f, 500f); quadTo(115f, 260f, 300f, 0f); quadTo(275f, 350f, 500f, 500f); close() }, fold = true)
            fill(Path().apply { moveTo(225f, 500f); quadTo(190f, 280f, 300f, 0f); lineTo(575f, 500f); close() }, fold = false)
        }
        val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply {
                postRotate(-15f)
                postTranslate((width - 1200 * s) / 2f, (height - 1000 * s) / 2f)
            })
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { this.shader = shader })
        canvas.drawColor(withAlpha(c(0x073e40), 0.16f))
    }

    /** Einfacher horizontaler + vertikaler Kastenfilter, drei Durchläufe ≈ Gauß. */
    private fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int) {
        val tmp = IntArray(px.size)
        pass(px, tmp, w, h, radius, horizontal = true)
        pass(tmp, px, w, h, radius, horizontal = false)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            var a = 0; var red = 0; var g = 0; var b = 0
            fun idx(i: Int): Int {
                val k = i.coerceIn(0, len - 1)
                return if (horizontal) line * w + k else k * w + line
            }
            for (i in -r..r) {
                val p = src[idx(i)]
                a += p ushr 24; red += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            for (i in 0 until len) {
                dst[idx(i)] = ((a / div) shl 24) or ((red / div) shl 16) or ((g / div) shl 8) or (b / div)
                val pOut = src[idx(i - r)]
                val pIn = src[idx(i + r + 1)]
                a += (pIn ushr 24) - (pOut ushr 24)
                red += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                g += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                b += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }
}

/** Hält den gerenderten Hintergrund und seine unscharfe Kopie für alle Glasflächen. */
@Stable
/**
 * Ob HeimDash den ganzen Bildschirm gerade selbst deckend bemalt. Nur dann lässt MainActivity ihre Grundfarbe weg. Der
 * Fensterhintergrund lag sonst bei jedem Frame unsichtbar unter allem, auf dem Honor Pad eine ganze Bildschirmfläche
 * GPU-Arbeit pro Frame (2508 × 1504 px).
 */
object WindowCover {
    var opaque by mutableStateOf(false)
}

class Backdrop(kind: WallpaperKind) {
    var kind by mutableStateOf(kind)
    /** Abgedunkelt für die Nacht, siehe [WallpaperChoice.dimmed]. */
    var dimmed by mutableStateOf(false)
    var size by mutableStateOf(IntSize.Zero)
        internal set
    var sharp by mutableStateOf<ImageBitmap?>(null)
        private set
    var blurred by mutableStateOf<ImageBitmap?>(null)
        private set

    internal fun renderNow() {
        if (size.width <= 0 || size.height <= 0) return
        val bitmap = WallpaperRenderer.render(kind, size.width, size.height, dimmed)
        sharp = bitmap.asImageBitmap()
        blurred = WallpaperRenderer.blurred(bitmap).asImageBitmap()
    }

    internal suspend fun render() {
        if (size.width <= 0 || size.height <= 0) return
        val (s, b) = withContext(Dispatchers.Default) {
            val bitmap = WallpaperRenderer.render(kind, size.width, size.height, dimmed)
            bitmap.asImageBitmap() to WallpaperRenderer.blurred(bitmap).asImageBitmap()
        }
        sharp = s
        blurred = b
    }

    /** Zeichnet den unscharfen Hintergrund so, als läge er hinter einem Element an [origin]. */
    fun DrawScope.drawBlurredAt(originX: Float, originY: Float) {
        val img = blurred ?: return
        drawImage(
            img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(-originX.roundToInt(), -originY.roundToInt()),
            dstSize = this@Backdrop.size,
            filterQuality = FilterQuality.Low,
        )
    }
}

/** Ein gewählter Hintergrund: eingebaut oder, bei [WallpaperKind.Glass] mit [photo], ein bestimmtes eigenes Bild. */
data class WallpaperPick(val kind: WallpaperKind, val photo: String? = null)

/** Erscheinungsbild wie bei Apple: fest hell, fest dunkel oder automatisch nach Sonnenauf- und -untergang. */
enum class Appearance(@StringRes val labelRes: Int) { Auto(R.string.appearance_auto), Light(R.string.appearance_light), Dark(R.string.appearance_dark);

    val label: String get() = tr(labelRes)
 }

/**
 * Erscheinungsbild und Hintergründe, unter Einstellungen → Hintergrund. Bleibt über Neustarts erhalten. Hell zeigt
 * [day], dunkel [nightPick]; ohne eigene Wahl für dunkel wird der helle Hintergrund abgedunkelt.
 */
object WallpaperChoice {
    private const val Prefs = "wallpaper"

    var day by mutableStateOf(WallpaperPick(WallpaperKind.Glass))
        private set
    var nightPick by mutableStateOf<WallpaperPick?>(null)
        private set
    var appearance by mutableStateOf(Appearance.Auto)
        private set

    /** Ob gerade Nacht ist; setzt die App jede Minute aus dem Wetter (Sonnenauf- und -untergang). */
    var isNight by mutableStateOf(false)

    /** Ob gerade das dunkle Erscheinungsbild gilt. */
    val isDark: Boolean get() = when (appearance) {
        Appearance.Light -> false
        Appearance.Dark -> true
        Appearance.Auto -> isNight
    }

    /** Was gerade zu sehen ist. */
    val current: WallpaperPick get() = if (isDark) nightPick ?: day else day
    val kind: WallpaperKind get() = current.kind
    val photo: String? get() = current.photo?.takeIf { current.kind == WallpaperKind.Glass }

    /** Dunkel ohne eigene Wahl: der helle Hintergrund, abgedunkelt. */
    val dimmed: Boolean get() = isDark && nightPick == null

    fun load(context: android.content.Context) {
        val p = context.getSharedPreferences(Prefs, android.content.Context.MODE_PRIVATE)
        fun pick(prefix: String): WallpaperPick? {
            val kind = WallpaperKind.entries.firstOrNull { it.name == p.getString(prefix + "kind", null) } ?: return null
            return WallpaperPick(kind, p.getString(prefix + "photo", null))
        }
        day = pick("") ?: WallpaperPick(WallpaperKind.Glass)
        nightPick = pick("night_")
        // Ältere Versionen kannten nur „Automatisch wechseln“ an oder aus; aus hieß immer der helle Hintergrund.
        appearance = Appearance.entries.firstOrNull { it.name == p.getString("appearance", null) }
            ?: if (!p.contains("auto") || p.getBoolean("auto", false)) Appearance.Auto else Appearance.Light
    }

    /** Wählt den Hintergrund für hell; mit [night] den für dunkel. */
    fun select(context: android.content.Context, choice: WallpaperKind, photo: String? = null, night: Boolean = false) {
        val pick = WallpaperPick(choice, photo.takeIf { choice == WallpaperKind.Glass })
        if (night) nightPick = pick else day = pick
        save(context)
    }

    /** Dunkel wieder den abgedunkelten hellen Hintergrund zeigen. */
    fun clearNight(context: android.content.Context) {
        nightPick = null
        save(context)
    }

    fun setAppearance(context: android.content.Context, value: Appearance) {
        appearance = value
        save(context)
    }

    /** Ein gelöschtes eigenes Bild aus hell und dunkel entfernen. */
    fun forget(context: android.content.Context, photo: String) {
        if (day.photo == photo) day = WallpaperPick(WallpaperKind.Glass)
        if (nightPick?.photo == photo) nightPick = null
        save(context)
    }

    private fun save(context: android.content.Context) {
        context.getSharedPreferences(Prefs, android.content.Context.MODE_PRIVATE).edit()
            .putString("kind", day.kind.name).putString("photo", day.photo)
            .putString("night_kind", nightPick?.kind?.name).putString("night_photo", nightPick?.photo)
            .putString("appearance", appearance.name)
            .apply()
    }
}

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Bezugsfläche, an der Glas seine Lage im Hintergrund misst. Liegt sie innerhalb einer Ebene, die als Ganzes
 * verschoben oder skaliert wird (der einfahrende Startbildschirm, ein App-Fenster beim Wegziehen), bleibt die Lage
 * des Glases dabei gleich. Sonst würde jedes Glas in jedem Frame neu zeichnen, und die Ebene könnte ihr
 * zwischengespeichertes Bild nicht einfach verschieben.
 */
class GlassFrame {
    internal var coordinates: LayoutCoordinates? = null
}

val LocalGlassFrame = staticCompositionLocalOf<GlassFrame?> { null }

/** Macht diese Fläche zur [GlassFrame]; muss nach dem graphicsLayer stehen, der sie bewegt. */
fun Modifier.glassFrame(frame: GlassFrame): Modifier = onPlaced { frame.coordinates = it }

/** Lage dieses Elements für [Backdrop.drawBlurredAt], gemessen an [frame] oder sonst am Bildschirm. */
fun LayoutCoordinates.glassOrigin(frame: GlassFrame?): Offset {
    val reference = frame?.coordinates?.takeIf { it.isAttached }
    return reference?.localPositionOf(this, Offset.Zero) ?: positionInRoot()
}

/**
 * Bildschirmfüllender Hintergrund; stellt [LocalBackdrop] für Glasflächen bereit. Ohne [drawSharp] zeichnet der Inhalt
 * den Hintergrund selbst, sodass er nicht doppelt gefüllt wird.
 */
@Composable
fun BackdropHost(backdrop: Backdrop, modifier: Modifier = Modifier, drawSharp: Boolean = true, content: @Composable () -> Unit) {
    val inspection = LocalInspectionMode.current
    LaunchedEffect(backdrop.size, backdrop.kind, backdrop.dimmed, WallpaperRenderer.version) { if (!inspection) backdrop.render() }
    Box(
        modifier
            .onSizeChanged {
                backdrop.size = it
                if (inspection) backdrop.renderNow()
            }
            .then(
                if (drawSharp) {
                    Modifier.drawBehind {
                        val img = backdrop.sharp
                        if (img != null) drawImage(img) else drawRect(Color(0xFF0E3A3C))
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        CompositionLocalProvider(LocalBackdrop provides backdrop) { content() }
    }
}

@Composable
fun rememberBackdrop(kind: WallpaperKind = WallpaperKind.Glass) = remember { Backdrop(kind) }
