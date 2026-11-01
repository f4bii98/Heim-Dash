package de.heimdash.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import de.heimdash.ui.theme.HdColors
import kotlin.math.roundToInt

/**
 * Milchglas: zeigt den vorberechneten, unscharfen Hintergrund an der eigenen Position,
 * darüber eine helle Tönung und eine feine Kante. Kostet pro Frame keinen Blur.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    fill: Color = HdColors.GlassFill,
    useBackdrop: Boolean = true,
): Modifier {
    val backdrop = if (useBackdrop) LocalBackdrop.current else null
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
        .clip(shape)
        .drawBehind {
            if (backdrop != null) with(backdrop) { drawBlurredAt(origin.value.x, origin.value.y) }
            drawRect(fill)
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)))
        }
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(HdColors.GlassEdgeTop, HdColors.GlassEdgeBottom)),
            shape = shape,
        )
}

/** Tönung über dem unscharfen Hintergrund hinter geöffneten Apps. */
val FrostTint = Color.Black.copy(alpha = 0.22f)

/** Vollflächig unscharfer Hintergrund, z. B. hinter geöffneten Apps. */
@Composable
fun Modifier.frostedBackground(tint: Color = FrostTint): Modifier {
    val backdrop = LocalBackdrop.current
    return drawBehind {
        if (backdrop != null) with(backdrop) { drawBlurredAt(0f, 0f) }
        drawRect(tint)
    }
}

/** Antippbar mit leichtem Einfedern und Haptik, ohne Ripple. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    val haptic = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            onLongClick = onLongClick?.let {
                {
                    LongPressClaims.claim()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    it()
                }
            },
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

/**
 * Rand einer großen Glasscheibe im Liquid-Glass-Stil, über den Inhalt gezeichnet: Im Randstreifen [width]
 * erscheint der unscharfe Hintergrund leicht vergrößert, als bräche ihn die dickere Kante, dazu ein weicher
 * heller Saum innen, eine dunklere Fuge zur Fläche hin und eine Lichtkante, die oben links und unten rechts
 * aufglänzt. Gedacht für abgerundete Rechtecke mit [corner]. Die weichen Säume brauchen Blur-Masken; der Rand
 * wird deshalb einmal als Bild gerendert und danach nur noch gezeichnet, bis sich Größe, Lage oder Hintergrund ändern.
 */
@Composable
fun Modifier.liquidRim(corner: Dp, width: Dp = 18.dp): Modifier {
    val backdrop = LocalBackdrop.current
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
        .drawWithCache {
            val key = RimKey(size, corner.toPx(), width.toPx(), origin.value, backdrop?.blurred)
            val image = rimCache?.takeIf { it.first == key }?.second ?: renderRim(key, backdrop).also { rimCache = key to it }
            onDrawWithContent {
                drawContent()
                drawImage(image)
            }
        }
}

private data class RimKey(val size: Size, val corner: Float, val width: Float, val origin: Offset, val blurred: ImageBitmap?)

// Es gibt nur eine große Scheibe (den Startbildschirm); sie behält ihr Bild auch, wenn sie neu aufgebaut wird.
private var rimCache: Pair<RimKey, ImageBitmap>? = null

private fun CacheDrawScope.renderRim(key: RimKey, backdrop: Backdrop?): ImageBitmap {
    val image = ImageBitmap(key.size.width.roundToInt().coerceAtLeast(1), key.size.height.roundToInt().coerceAtLeast(1))
    CanvasDrawScope().draw(this, layoutDirection, Canvas(image), key.size) { drawRim(key, backdrop) }
    image.asAndroidBitmap().prepareToDraw()
    return image
}

private fun DrawScope.drawRim(key: RimKey, backdrop: Backdrop?) {
    val glowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    fun glow(stroke: Float, blur: Float, alpha: Int, dark: Boolean = false) = glowPaint.apply {
        strokeWidth = stroke
        color = if (dark) android.graphics.Color.argb(alpha, 0, 0, 0) else android.graphics.Color.argb(alpha, 255, 255, 255)
        maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val w = key.width
    val r = key.corner
    val outer = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
    val inner = Path().apply { addRoundRect(RoundRect(w, w, size.width - w, size.height - w, CornerRadius((r - w).coerceAtLeast(0f)))) }
    val ring = Path.combine(PathOperation.Difference, outer, inner)
    clipPath(ring) {
        if (backdrop != null) {
            // Brechung: Der Hintergrund im Rand ist um die Mitte etwas vergrößert und verschiebt sich nach außen.
            scale(1.035f, center) { with(backdrop) { drawBlurredAt(key.origin.x, key.origin.y) } }
        }
        drawRect(Color.White.copy(alpha = 0.05f))
        // Kein harter Streifen: Licht sammelt sich weich zur Außenkante hin, wie in einer gewölbten Kante,
        // und ein schmaler Saum glänzt innen, wo die Kante in die Fläche übergeht.
        val canvas = drawContext.canvas.nativeCanvas
        glow(w * 0.7f, w * 0.45f, 64)
        canvas.drawPath(outer.asAndroidPath(), glowPaint)
        glow(2.dp.toPx(), 3.dp.toPx(), 80)
        canvas.drawPath(inner.asAndroidPath(), glowPaint)
    }
    // Weiche dunkle Fuge innen, damit die Kante von der Fläche absetzt.
    glow(2.dp.toPx(), 2.5.dp.toPx(), 28, dark = true)
    drawContext.canvas.nativeCanvas.drawPath(inner.asAndroidPath(), glowPaint)
    // Lichtkante außen: hell oben links, kaum sichtbar an den Seiten, schwächer unten rechts.
    val edge = 1.5.dp.toPx()
    val lit = Path().apply { addRoundRect(RoundRect(edge / 2, edge / 2, size.width - edge / 2, size.height - edge / 2, CornerRadius(r - edge / 2))) }
    drawPath(
        lit,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.85f),
            0.28f to Color.White.copy(alpha = 0.18f),
            0.72f to Color.White.copy(alpha = 0.12f),
            1f to Color.White.copy(alpha = 0.55f),
            start = Offset.Zero, end = Offset(size.width, size.height),
        ),
        style = Stroke(edge),
    )
}
