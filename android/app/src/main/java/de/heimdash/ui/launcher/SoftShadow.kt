package de.heimdash.ui.launcher

import de.heimdash.ui.components.squirclePath
import androidx.compose.ui.graphics.asAndroidPath
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Weicher Schlagschatten unter einer abgerundeten Fläche, einmal als Bild gerendert und geteilt.
 * `shadow()` lässt Android den Schatten nach dem Lichteinfall an der aktuellen Bildschirmposition
 * berechnen, beim Scrollen also in jedem Frame neu für jedes Icon. Dieses Bild wird nur verschoben.
 * [blur] entspricht ungefähr der Elevation von `shadow()`.
 */
fun Modifier.softShadow(corner: Dp, blur: Dp, alpha: Float, offsetY: Dp = blur * 0.4f): Modifier = drawWithCache {
    val radius = blur.toPx()
    val pad = ceil(radius * 2f).toInt()
    val image = shadowImage(size.width.roundToInt(), size.height.roundToInt(), corner.toPx(), radius, pad, alpha)
    val dy = offsetY.toPx()
    onDrawBehind { drawImage(image, Offset(-pad.toFloat(), dy - pad)) }
}

private data class ShadowKey(val w: Int, val h: Int, val corner: Float, val radius: Float, val alpha: Float)

// Alle Icons haben dieselbe Größe und teilen sich ein Bild; nur Drehen oder neue Rastermaße bringen neue.
private val shadows = HashMap<ShadowKey, ImageBitmap>()

private fun shadowImage(w: Int, h: Int, corner: Float, radius: Float, pad: Int, alpha: Float): ImageBitmap {
    val key = ShadowKey(w, h, corner, radius, alpha)
    shadows[key]?.let { return it }
    if (shadows.size > 24) shadows.clear()
    val bitmap = Bitmap.createBitmap((w + pad * 2).coerceAtLeast(1), (h + pad * 2).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((alpha * 255).roundToInt(), 0, 0, 0)
        if (radius > 0f) maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
    }
    // Squircle wie die Icons und Widgets darüber, sonst lugte der Kreisbogen-Schatten an den Ecken hervor.
    val outline = squirclePath(androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()), corner, corner, corner, corner).asAndroidPath()
    outline.offset(pad.toFloat(), pad.toFloat())
    Canvas(bitmap).drawPath(outline, paint)
    bitmap.prepareToDraw()
    return bitmap.asImageBitmap().also { shadows[key] = it }
}
