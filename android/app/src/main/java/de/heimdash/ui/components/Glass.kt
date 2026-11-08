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
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.staticCompositionLocalOf
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.launcher.softShadow
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.GlassAppearance
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import kotlin.math.roundToInt

/**
 * Milchglas: zeigt den vorberechneten, unscharfen Hintergrund an der eigenen Position,
 * darüber eine helle Tönung und eine feine Kante. Kostet pro Frame keinen Blur. Ohne [edge] bleibt die Kante weg,
 * etwa wenn [liquidRim] eine eigene, ungleichmäßig beleuchtete zeichnet.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    fill: Color = HdColors.GlassFill,
    useBackdrop: Boolean = true,
    edge: Boolean = true,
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
        .then(
            if (edge) {
                Modifier.border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(listOf(HdColors.GlassEdgeTop, HdColors.GlassEdgeBottom)),
                    shape = shape,
                )
            } else {
                Modifier
            },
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
 * heller Saum innen und eine Lichtkante, die oben links und unten rechts
 * aufglänzt. Gedacht für abgerundete Rechtecke mit [corner]. Die weichen Säume brauchen Blur-Masken; der Rand
 * wird deshalb einmal als Bild gerendert und danach nur noch gezeichnet, bis sich Größe, Lage oder Hintergrund ändern.
 */
@Composable
fun Modifier.liquidRim(corner: Dp, width: Dp = 8.dp): Modifier {
    val backdrop = LocalBackdrop.current
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
        .drawWithCache {
            val key = RimKey(size, corner.toPx(), width.toPx(), origin.value, backdrop?.blurred)
            val image = rimCache?.takeIf { it.first == key }?.second ?: renderRim(key, backdrop).also { rimCache = key to it }
            // Das Bild ist nur am Rand sichtbar: Innen bleibt es durchsichtig, kostete aber als Ganzes gezeichnet jedes Frame
            // einen bildschirmgroßen Durchgang. Gezeichnet werden deshalb nur die vier Randbänder. Breit genug für den
            // weichen Saum (bis ~3 × width nach innen) und die Rundung (ein Bogen reicht höchstens 0,3 × Radius in beide
            // Richtungen hinein).
            val band = (0.3f * key.corner + 4f * key.width).roundToInt() + 2
            val iw = image.width
            val ih = image.height
            onDrawWithContent {
                drawContent()
                if (band * 2 >= iw || band * 2 >= ih) {
                    drawImage(image)
                } else {
                    fun part(x: Int, y: Int, w: Int, h: Int) =
                        drawImage(image, IntOffset(x, y), IntSize(w, h), IntOffset(x, y), IntSize(w, h))
                    part(0, 0, iw, band)
                    part(0, ih - band, iw, band)
                    part(0, band, band, ih - 2 * band)
                    part(iw - band, band, band, ih - 2 * band)
                }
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
    val canvas = drawContext.canvas.nativeCanvas
    val w = key.width
    val r = key.corner
    val outer = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
    fun inset(by: Float) = android.graphics.Path().apply {
        addRoundRect(by, by, size.width - by, size.height - by, (r - by).coerceAtLeast(0f), (r - by).coerceAtLeast(0f), android.graphics.Path.Direction.CW)
    }
    // Licht fällt von oben links: Dort und gegenüber unten rechts glänzt das Glas, an den Seiten kaum.
    fun light(vararg alphas: Float) = android.graphics.LinearGradient(
        0f, 0f, size.width, size.height,
        alphas.map { android.graphics.Color.argb((it * 255).toInt(), 255, 255, 255) }.toIntArray(),
        floatArrayOf(0f, 0.22f, 0.5f, 0.8f, 1f).take(alphas.size).toFloatArray(),
        android.graphics.Shader.TileMode.CLAMP,
    )
    fun soft(blur: Float) = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)

    // Brechung im Rand: der Hintergrund leicht vergrößert, nach innen weich in die Scheibe auslaufend statt an einer
    // harten Kante zu enden.
    canvas.saveLayer(null, null)
    clipPath(outer) {
        if (backdrop != null) scale(1.035f, center) { with(backdrop) { drawBlurredAt(key.origin.x, key.origin.y) } }
        drawRect(Color.White.copy(alpha = 0.07f))
    }
    val erase = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
        maskFilter = soft(w * 0.9f)
    }
    canvas.drawPath(inset(w * 1.6f), erase)
    canvas.restore()

    // Gewölbte Kante: Licht sammelt sich weich zur Außenkante hin, ungleich verteilt wie echte Reflexe.
    val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    canvas.save()
    canvas.clipPath(outer.asAndroidPath())
    glow.apply { strokeWidth = w * 1.2f; maskFilter = soft(w * 0.8f); shader = light(0.55f, 0.18f, 0.06f, 0.12f, 0.35f) }
    canvas.drawPath(outer.asAndroidPath(), glow)
    // Innen ein Hauch von Gegenlicht, kräftiger unten rechts, ohne harte Linie.
    glow.apply { strokeWidth = 2.dp.toPx(); maskFilter = soft(2.5.dp.toPx()); shader = light(0.08f, 0.04f, 0.04f, 0.12f, 0.3f) }
    canvas.drawPath(inset(w * 1.1f), glow)
    canvas.restore()

    // Lichtkante außen: hell oben links, kaum sichtbar an den Seiten, schwächer unten rechts.
    val edge = 1.2.dp.toPx()
    val lit = Path().apply { addRoundRect(RoundRect(edge / 2, edge / 2, size.width - edge / 2, size.height - edge / 2, CornerRadius(r - edge / 2))) }
    drawPath(
        lit,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.9f),
            0.22f to Color.White.copy(alpha = 0.25f),
            0.5f to Color.White.copy(alpha = 0.08f),
            0.8f to Color.White.copy(alpha = 0.2f),
            1f to Color.White.copy(alpha = 0.6f),
            start = Offset.Zero, end = Offset(size.width, size.height),
        ),
        style = Stroke(edge),
    )
}

/**
 * Liquid Glass über dem scharfen Hintergrund der Faces (Vitro). Gesetzt von der Faces-Ebene, die den Hintergrund
 * dafür als `glassBackdrop` markiert; außerhalb davon `null`, dann fällt [liquidGlass] auf [glass] zurück.
 */
val LocalLiquidBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * Glas der Kacheln: weicher als bei Knöpfen, damit Schrift über dem Foto ruhig bleibt; Licht von oben links. Immer das
 * dunkle Material, denn Text und Symbole auf den Kacheln sind weiß; das helle wählte Vitro über hellen Hintergründen.
 */
val TileGlass = Glass.Regular.copy(
    appearance = GlassAppearance.Dark,
    // Weich ist schon der Hintergrund, den das Glas sieht (siehe hiddenGlassBackdrop in HeimDashApp).
    blurRadius = 0.dp,
    refractionHeight = 18.dp,
    refractionAmount = 30.dp,
    highlightIntensity = 1.5f,
    // Vitros Schatten ist ein Shader, der in jedem Frame neu läuft (auf dem Tablet ~25 ms GPU pro Frame für sechs
    // Kacheln). Den Schatten zeichnet stattdessen das zwischengespeicherte softShadow, siehe liquidGlass.
    shadowOpacity = 0f,
)

/**
 * Die große Scheibe des Startbildschirms: stark weichgezeichnet wie bei Apple, mit breitem brechenden Rand und kaum
 * Schatten, weil sie fast den ganzen Bildschirm füllt.
 */
val PanelGlass = Glass.Regular.copy(
    appearance = GlassAppearance.Dark,
    // Weich ist schon der Hintergrund, den das Glas sieht (siehe hiddenGlassBackdrop in HeimDashApp).
    blurRadius = 0.dp,
    refractionHeight = 24.dp,
    refractionAmount = 40.dp,
    highlightIntensity = 1.6f,
    shadowOpacity = 0f,
)

/**
 * Kachel aus Liquid Glass: bricht den Hintergrund am Rand, mit Glanzlicht und Schatten. [fill] wie bei [glass]; ist
 * sie heller als [HdColors.GlassFill] (eingeschaltete Geräte), legt sie sich deckend aufs Glas, sodass die Kachel
 * beim Einschalten weich hell wird. Ohne [LocalLiquidBackdrop] bleibt es beim bisherigen Milchglas.
 */
@Composable
fun Modifier.liquidGlass(shape: CornerBasedShape, fill: Color = HdColors.GlassFill): Modifier {
    val liquid = LocalLiquidBackdrop.current ?: return glass(shape, fill)
    val base = HdColors.GlassFill.alpha
    val density = androidx.compose.ui.platform.LocalDensity.current
    val corner = with(density) { shape.topStart.toPx(Size(1000f, 1000f), density).toDp() }
    return this
        .softShadow(corner = corner, blur = 16.dp, alpha = 0.22f, offsetY = 6.dp)
        .glassEffect(liquid, TileGlass, shape)
        .clip(shape)
        .drawBehind {
            val on = ((fill.alpha - base) / (1f - base)).coerceIn(0f, 1f)
            if (on > 0f) drawRect(fill.copy(alpha = on * fill.alpha))
        }
}

/**
 * [liquidGlass] als Squircle, dessen Ecken konzentrisch zum umgebenden [ConcentricContainer] laufen (wie Apples
 * `ConcentricRectangle`), mindestens aber [minimum] rund sind.
 */
@Composable
fun Modifier.liquidGlass(minimum: Dp, fill: Color = HdColors.GlassFill): Modifier {
    val concentric = rememberConcentricShape(minimum)
    return this.then(concentric.measure).liquidGlass(concentric.shape, fill)
}
