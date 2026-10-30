package de.heimdash.ui.components

import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Was hinter einer Scrollfläche liegt; die weichen Ränder blenden den Inhalt genau in diesen Hintergrund aus. */
sealed interface EdgeBackground {
    /** Unscharfer Hintergrund aus [LocalBackdrop] mit Tönung wie [frostedBackground], der Normalfall in Apps. */
    data class Frosted(val tint: Color = FrostTint) : EdgeBackground

    /** Einfarbiger Hintergrund, z. B. der helle Kalender. */
    data class Solid(val color: Color) : EdgeBackground

    /**
     * Eigener Hintergrund (Verlauf, Coverfarben), den die Ränder im schmalen Streifen noch einmal zeichnen.
     * Koordinaten wie die Fläche selbst, sie sollte also genauso groß sein wie der Hintergrund.
     */
    class Custom(val draw: DrawScope.() -> Unit) : EdgeBackground
}

/**
 * Weiche Ränder für Scrollflächen wie bei iOS: Oben läuft der Inhalt hinter dem Kopf nicht an einer harten Kante
 * aus, sondern geht über einen Verlauf in den (unscharfen) Hintergrund über; bis [top] minus [fade] ist er ganz
 * verdeckt. Unten optional dasselbe über [bottom].
 *
 * Kein Blur pro Frame und keine bildschirmgroße Ebene: Bei [EdgeBackground.Frosted] maskiert ein Shader das
 * vorab unscharfe Bild direkt, bei [EdgeBackground.Custom] gibt es nur einen Puffer in Streifengröße.
 * [top] (Pixel) und [strength] (0…1, z. B. aus dem Scrollstand) werden erst beim Zeichnen gelesen.
 */
@Composable
fun Modifier.softEdges(
    top: () -> Float,
    background: EdgeBackground = EdgeBackground.Frosted(),
    fade: Dp = 36.dp,
    bottom: Dp = 0.dp,
    strength: () -> Float = { 1f },
): Modifier {
    val backdrop = if (background is EdgeBackground.Frosted) LocalBackdrop.current else null
    val origin = remember { mutableStateOf(Offset.Zero) }
    val frost = remember { FrostStrip() }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.positionInRoot() } else Modifier)
        .drawWithContent {
            drawContent()
            val s = strength().coerceIn(0f, 1f)
            if (s == 0f) return@drawWithContent
            val end = top().coerceIn(0f, size.height)
            val fadePx = fade.toPx()
            if (end > 0f) edge(background, frost, backdrop, origin.value, 0f, end, (end - fadePx).coerceAtLeast(0f), s)
            val b = bottom.toPx()
            if (b > 0f) edge(background, frost, backdrop, origin.value, size.height, size.height - b, size.height - b, s)
        }
}

/**
 * Ein Randstreifen von [solid] (ganz deckend) über [clear] (durchsichtig); [solid] darf unter [clear] liegen
 * (unterer Rand). Bis [opaqueUntil] bleibt er oben voll deckend.
 */
private fun ContentDrawScope.edge(
    background: EdgeBackground, frost: FrostStrip, backdrop: Backdrop?, origin: Offset,
    solid: Float, clear: Float, opaqueUntil: Float, strength: Float,
) {
    val y0 = minOf(solid, clear)
    val y1 = maxOf(solid, clear)
    if (y1 - y0 < 1f) return
    // Vom deckenden Ende zum durchsichtigen: bei oben erst ab opaqueUntil auslaufen.
    val from = if (solid < clear) opaqueUntil else solid
    val mask = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = strength), Color.Black.copy(alpha = 0f)),
        startY = from, endY = clear,
    )
    when (background) {
        is EdgeBackground.Solid -> drawRect(
            Brush.verticalGradient(listOf(background.color.copy(alpha = background.color.alpha * strength), background.color.copy(alpha = 0f)), startY = from, endY = clear),
            topLeft = Offset(0f, y0), size = Size(size.width, y1 - y0),
        )
        is EdgeBackground.Frosted -> {
            val img = backdrop?.blurred
            if (img != null) {
                drawContext.canvas.nativeCanvas.drawRect(0f, y0, size.width, y1, frost.paint(img, backdrop.size, origin, from, clear, strength))
            }
            val t = background.tint
            drawRect(
                Brush.verticalGradient(listOf(t.copy(alpha = t.alpha * strength), t.copy(alpha = 0f)), startY = from, endY = clear),
                topLeft = Offset(0f, y0), size = Size(size.width, y1 - y0),
            )
        }
        is EdgeBackground.Custom -> {
            val canvas = drawContext.canvas
            canvas.saveLayer(Rect(0f, y0, size.width, y1), Paint())
            clipRect(0f, y0, size.width, y1) {
                background.draw(this)
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
            canvas.restore()
        }
    }
}

/**
 * Malt das unscharfe Hintergrundbild mit eingebautem Alpha-Verlauf (BitmapShader, per DST_IN mit einem
 * LinearGradient verknüpft). Der Shader wird nur neu gebaut, wenn sich Bild, Lage oder Verlauf ändern.
 */
private class FrostStrip {
    private val paint = android.graphics.Paint().apply { isFilterBitmap = true }
    private var key: List<Any>? = null

    fun paint(img: ImageBitmap, full: IntSize, origin: Offset, from: Float, clear: Float, strength: Float): android.graphics.Paint {
        val k = listOf(img, full, origin, from, clear, strength)
        if (k != key) {
            key = k
            val bitmap = BitmapShader(img.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(full.width.toFloat() / img.width, full.height.toFloat() / img.height)
                    postTranslate(-origin.x, -origin.y)
                })
            }
            val alpha = (strength * 255).toInt().coerceIn(0, 255) shl 24
            val mask = LinearGradient(0f, from, 0f, clear, alpha, 0, Shader.TileMode.CLAMP)
            paint.shader = ComposeShader(bitmap, mask, PorterDuff.Mode.DST_IN)
        }
        return paint
    }
}

/** Platz, den HeimDash über jeder App freihält: links das Schließen-Kreuz, rechts die Uhrzeit. */
object AppChromeInsets {
    val Start = 92.dp
    val End = 120.dp
    val Top = 20.dp
    val Bar = 52.dp
    /** Höhe des Kopfs einer Standard-App bis zum Beginn des Inhalts. */
    val Header = 88.dp
}

/**
 * Rahmen für Standard-Apps: Titel oben neben dem Liquid-Glass-Kreuz (das HeimDash über jede App legt), rechts
 * optional [actions] vor der Uhr, darunter der Inhalt bis zum unteren Bildschirmrand. Der Inhalt läuft weich
 * hinter den Kopf ([softEdges]); [content] bekommt die Innenabstände für Kopf und Navigationsleiste und
 * sollte sie als contentPadding seiner Liste nutzen, damit er bis an die Ränder scrollt.
 *
 * [leading] steht direkt nach dem Titel (oder statt seiner, z. B. ein Segment), [trailing] ganz rechts außen
 * reserviert Platz für Zusätze anderer Bereiche (z. B. das Profil im Kalender).
 */
@Composable
fun AppScaffold(
    title: String?,
    modifier: Modifier = Modifier,
    background: EdgeBackground = EdgeBackground.Frosted(),
    titleColor: Color = Color.White,
    header: Dp = AppChromeInsets.Header,
    strength: () -> Float = { 1f },
    leading: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier.fillMaxSize()) {
        val headerPx = with(LocalDensity.current) { header.toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .softEdges(top = { headerPx }, background = background, bottom = bottom + 12.dp, strength = strength),
        ) {
            content(PaddingValues(top = header, bottom = bottom + 24.dp))
        }
        AppHeader(title, titleColor, leading, actions)
    }
}

/** Kopfzeile einer App in Höhe des Schließen-Kreuzes, ohne eigenen Hintergrund. */
@Composable
fun AppHeader(
    title: String?,
    titleColor: Color = Color.White,
    leading: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(start = AppChromeInsets.Start, end = AppChromeInsets.End, top = AppChromeInsets.Top).height(AppChromeInsets.Bar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title != null) {
            Text(title, Modifier.weight(1f, fill = false), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.padding(start = 16.dp))
        }
        leading()
        Spacer(Modifier.weight(1f))
        actions()
    }
}
