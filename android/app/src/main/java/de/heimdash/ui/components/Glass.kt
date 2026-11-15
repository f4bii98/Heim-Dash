package de.heimdash.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.graphics.compositeOver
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
    backdropBelow: () -> Boolean = { false },
): Modifier {
    val backdrop = if (useBackdrop) LocalBackdrop.current else null
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    // Tönung und Glanz in einem Verlauf statt zwei bildfüllender Flächen übereinander.
    val top = Color.White.copy(alpha = 0.06f).compositeOver(fill)
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
        .clip(shape)
        .drawBehind {
            // Liegt derselbe unscharfe Hintergrund schon deckungsgleich darunter ([backdropBelow]), wäre er hier nur
            // ein zweites Mal gezeichnet. Bei der Scheibe des Startbildschirms ist das eine ganze Bildschirmfläche.
            if (backdrop != null && !backdropBelow()) with(backdrop) { drawBlurredAt(origin.value.x, origin.value.y) }
            drawRect(Brush.verticalGradient(listOf(top, fill)))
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

/**
 * Wie weit ein [pressable] gerade gedrückt ist, damit Teile darin mitreagieren können, etwa ein Icon,
 * das sich wie bei Apple abdunkelt ([pressDim]). Nur beim Zeichnen lesen, dann komponiert nichts neu.
 */
@Stable
class PressFeedback {
    internal val scale = Animatable(1f)
    internal var pressedScale = 0.95f

    /** 0 = losgelassen, 1 = ganz eingedrückt. Das Nachfedern über 1 hinaus zählt als losgelassen. */
    val progress: Float get() = ((1f - scale.value) / (1f - pressedScale).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
}

@Composable
fun rememberPressFeedback(): PressFeedback = remember { PressFeedback() }

/**
 * Dunkelt den Inhalt ab, solange der Finger auf dem zugehörigen [pressable] liegt, wie Icons auf dem iPhone.
 * Hinter einem Clip angewendet folgt die Tönung dessen Form.
 */
fun Modifier.pressDim(feedback: PressFeedback, maxAlpha: Float = 0.35f): Modifier = drawWithContent {
    drawContent()
    val p = feedback.progress
    if (p > 0f) drawRect(Color.Black.copy(alpha = maxAlpha * p))
}

/**
 * Antippbar mit Einfedern und Haptik, ohne Ripple.
 *
 * Das Einfedern beginnt sofort beim Aufsetzen des Fingers. Compose meldet „gedrückt“ in scrollbaren Flächen erst
 * verzögert; bei einem schnellen Tipp sah man dann fast nichts und der Klick wirkte tot. Nach dem Loslassen federt es
 * erst ganz ein und dann zurück, damit auch der kürzeste Tipp sichtbar ist. Fängt stattdessen das Scrollen an, geht
 * es ohne Klick zurück.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    feedback: PressFeedback? = null,
    onClick: () -> Unit,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressFeedback = feedback ?: remember { PressFeedback() }
    pressFeedback.pressedScale = pressedScale
    val scale = pressFeedback.scale
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(pressedScale) {
            awaitEachGesture {
                // Nur mitlesen, nichts verbrauchen: Klick und Scrollen laufen weiter wie gehabt.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val press = scope.launch { scale.animateTo(pressedScale, tween(90, easing = FastOutSlowInEasing)) }
                // Nicht waitForUpOrCancellation(): Das Antippen darunter verbraucht schon das Aufsetzen und das Loslassen,
                // das hielt es für einen Abbruch, und das Einfedern endete nach einem Frame. Hier zählt nur, ob der
                // Finger losgelassen wurde, die Fläche verlassen hat oder ein Scrollen die Bewegung übernommen hat.
                var released: Boolean? = null
                while (released == null) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                    released = when {
                        change == null -> false
                        change.changedToUpIgnoreConsumed() -> true
                        change.changedToDownIgnoreConsumed() -> null
                        !change.pressed -> true
                        change.isOutOfBounds(size, extendedTouchPadding) -> false
                        change.isConsumed -> false
                        else -> null
                    }
                }
                val up = released
                scope.launch {
                    if (up) press.join() else press.cancel()
                    scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
                }
            }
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
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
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
            val rim = rimCache?.takeIf { it.first == key }?.second ?: renderRim(key, backdrop).also { rimCache = key to it }
            onDrawWithContent {
                drawContent()
                rim.parts.forEach { (at, image) -> drawImage(image, at) }
            }
        }
}

private data class RimKey(val size: Size, val corner: Float, val width: Float, val origin: Offset, val blurred: ImageBitmap?)

/** Der fertige Rand als einzelne Bilder samt Lage: die vier Randbänder oder, bei sehr kleinen Flächen, das ganze Bild. */
private class RimImages(val parts: List<Pair<Offset, ImageBitmap>>)

// Es gibt nur eine große Scheibe (den Startbildschirm); sie behält ihr Bild auch, wenn sie neu aufgebaut wird.
private var rimCache: Pair<RimKey, RimImages>? = null

private fun CacheDrawScope.renderRim(key: RimKey, backdrop: Backdrop?): RimImages {
    val iw = key.size.width.roundToInt().coerceAtLeast(1)
    val ih = key.size.height.roundToInt().coerceAtLeast(1)
    val image = ImageBitmap(iw, ih)
    CanvasDrawScope().draw(this, layoutDirection, Canvas(image), key.size) { drawRim(key, backdrop) }
    val drawn = image.asAndroidBitmap()
    // Das Bild ist nur am Rand sichtbar, innen bleibt es durchsichtig. Behalten werden deshalb nur die vier Randbänder,
    // als eigene, unveränderliche Bilder: breit genug für den weichen Saum (bis ~3 × width nach innen) und die Rundung
    // (ein Bogen reicht höchstens 0,3 × Radius in beide Richtungen hinein). Als ein bildschirmgroßes Bild (8 MB), von
    // dem nur Ausschnitte gezeichnet wurden, lud Android es beim Öffnen von Apps in jedem Frame neu in den
    // Grafikspeicher (gemessen ~1,8 ms pro Frame). Die Bänder sind zusammen etwa ein Fünftel davon.
    val band = (0.3f * key.corner + 4f * key.width).roundToInt() + 2
    if (band * 2 >= iw || band * 2 >= ih) {
        val whole = drawn.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: drawn
        if (whole !== drawn) drawn.recycle()
        whole.prepareToDraw()
        return RimImages(listOf(Offset.Zero to whole.asImageBitmap()))
    }
    fun part(x: Int, y: Int, w: Int, h: Int): Pair<Offset, ImageBitmap> {
        val piece = android.graphics.Bitmap.createBitmap(drawn, x, y, w, h)
        piece.prepareToDraw()
        return Offset(x.toFloat(), y.toFloat()) to piece.asImageBitmap()
    }
    val parts = listOf(
        part(0, 0, iw, band),
        part(0, ih - band, iw, band),
        part(0, band, band, ih - 2 * band),
        part(iw - band, band, band, ih - 2 * band),
    )
    drawn.recycle()
    return RimImages(parts)
}

private fun DrawScope.drawRim(key: RimKey, backdrop: Backdrop?) {
    val canvas = drawContext.canvas.nativeCanvas
    val w = key.width
    val r = key.corner
    // Squircles wie die Scheibe selbst (SquircleShape), nach innen konzentrisch kleiner.
    val outer = squirclePath(size, r, r, r, r)
    fun inset(by: Float): android.graphics.Path {
        val ri = (r - by).coerceAtLeast(0f)
        return squirclePath(Size(size.width - 2 * by, size.height - 2 * by), ri, ri, ri, ri).asAndroidPath().apply { offset(by, by) }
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
    val lit = squirclePath(Size(size.width - edge, size.height - edge), r - edge / 2, r - edge / 2, r - edge / 2, r - edge / 2).apply { translate(Offset(edge / 2, edge / 2)) }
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
    // Live weichgezeichnet wie bei Apple, aber nur, wenn das Glas neu rechnet (Lage, Größe oder Druck ändern sich);
    // im Stillstand liegt das Ergebnis zwischengespeichert vor.
    blurRadius = 10.dp,
    refractionHeight = 18.dp,
    refractionAmount = 30.dp,
    highlightIntensity = 1.5f,
    // Kein Schatten: Vitros Schatten ist ein Shader, der in jedem Frame neu läuft (auf dem Tablet ~25 ms GPU pro
    // Frame für sechs Kacheln), und beim dunklen Glas ohnehin kaum zu sehen.
    shadowOpacity = 0f,
).interactive()

/**
 * Wie weit eine Kachel beim Drücken einfedert: Auf Liquid Glass gar nicht, dort wölbt und dehnt sich das Glas selbst
 * unter dem Finger (Vitros `interactive`); doppelt wirkte es zu viel. Sonst [scale].
 */
@Composable
fun liquidPressScale(scale: Float): Float = if (LocalLiquidBackdrop.current != null) 1f else scale

/**
 * Kachel aus Liquid Glass: bricht den Hintergrund am Rand, mit Glanzlicht und Schatten. [fill] wie bei [glass]; ist
 * sie heller als [HdColors.GlassFill] (eingeschaltete Geräte), legt sie sich deckend aufs Glas, sodass die Kachel
 * beim Einschalten weich hell wird. Ohne [LocalLiquidBackdrop] bleibt es beim bisherigen Milchglas.
 */
@Composable
fun Modifier.liquidGlass(shape: CornerBasedShape, fill: Color = HdColors.GlassFill): Modifier {
    val liquid = LocalLiquidBackdrop.current ?: return glass(shape, fill)
    val base = HdColors.GlassFill.alpha
    return this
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
