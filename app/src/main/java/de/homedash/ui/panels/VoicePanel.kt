package de.homedash.ui.panels

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.ui.components.LocalReducedMotion
import de.homedash.ui.theme.HdColors
import kotlin.math.roundToInt

/** Ab diesem Zug löst sich die Blase vom Rand. */
private const val DetachAt = 0.85f

private val BubbleHeight = 84.dp
private val BubbleGap = 22.dp
private val Goo = 22.dp

/** Farbe von Vorhang und Blase: fast schwarz, wie Siri bei HomeView. */
private val Ink = Color(0xFF0E0E12)

private val SiriColors = listOf(
    Color(0xFFFF4FA3), Color(0xFFA35CFF), Color(0xFF2F8BFF), Color(0xFF34D8D0), Color(0xFFFF9A4F), Color(0xFFFF4FA3),
)

/**
 * Sprach-Overlay nach dem Vorbild von Siri bei HomeView: Beim Herunterziehen wird vom oberen Rand Dunkelheit
 * heruntergezogen, aus der ein Tropfen wächst. Ab [DetachAt] reißt er ab und wird zur Sprachblase.
 * [progress] folgt dem Finger (0 = zu, 1 = offen). Die Sprachkette aus VOICE.md fehlt noch.
 */
@Composable
fun VoiceOverlay(progress: () -> Float, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val detached by remember { derivedStateOf { progress() >= DetachAt } }
    // Leicht überschwingende Feder, damit die Blase beim Abreißen nachfedert.
    val detach by animateFloatAsState(
        if (detached) 1f else 0f,
        if (reducedMotion) snap() else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "detach",
    )
    val content by animateFloatAsState(
        if (detached) 1f else 0f,
        if (reducedMotion) snap() else tween(if (detached) 320 else 120, delayMillis = if (detached) 120 else 0),
        label = "content",
    )
    LaunchedEffect(detached) {
        if (detached) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Dunkelheit vom oberen Rand: oben kräftig, nach unten auslaufend.
            .drawBehind {
                val k = progress()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.78f * k),
                        0.55f to Color.Black.copy(alpha = 0.45f * k),
                        1f to Color.Black.copy(alpha = 0.3f * k),
                    ),
                )
            },
    ) {
        val density = LocalDensity.current
        val insetTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
        val bubbleTop = insetTop + BubbleGap
        val bubbleWidth = (maxWidth * 0.62f).coerceAtMost(620.dp)
        val layerHeight = bubbleTop + BubbleHeight + Goo * 3
        val goo = remember(density) { gooEffect(with(density) { Goo.toPx() }) }

        // Vorhang und Blase verschmelzen in einer Ebene mit Weichzeichner und harter Alphakante.
        Box(
            Modifier
                .fillMaxWidth()
                .height(layerHeight)
                .graphicsLayer { renderEffect = goo }
                .drawBehind {
                    val k = progress()
                    val d = detach
                    // Vorhang: wächst mit dem Zug und zieht sich beim Abreißen zurück, zuletzt ganz über den Rand.
                    val curtain = k * (bubbleTop + BubbleHeight * 0.25f).toPx() * (1f - d).coerceAtLeast(0f) - Goo.toPx() * d
                    drawRect(Ink, Offset(0f, -Goo.toPx()), Size(size.width, curtain + Goo.toPx()))
                    // Tropfen: hängt erst schmal im Vorhang und streckt sich zur Blase.
                    val w = bubbleWidth.toPx() * lerp(0.28f + 0.3f * k, 1f, d)
                    val h = BubbleHeight.toPx() * lerp(0.7f, 1f, d.coerceAtMost(1f))
                    val top = lerp(-h * 0.8f, bubbleTop.toPx() - 10.dp.toPx(), k) + 10.dp.toPx() * d
                    drawRoundRect(Ink, Offset((size.width - w) / 2f, top), Size(w, h), CornerRadius(h / 2f))
                },
        )

        BubbleContent(
            visible = { content },
            animate = !reducedMotion,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, (bubbleTop + 10.dp * (detach - 1f)).roundToPx()) }
                .width(bubbleWidth)
                .height(BubbleHeight),
        )
    }
}

@Composable
private fun BubbleContent(visible: () -> Float, animate: Boolean, modifier: Modifier) {
    val spin = rememberInfiniteTransition(label = "orb")
    val angle by spin.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(4_000, easing = LinearEasing)),
        label = "angle",
    )
    Row(
        modifier.graphicsLayer {
            val v = visible()
            alpha = v
            scaleX = 0.94f + 0.06f * v
            scaleY = 0.94f + 0.06f * v
        },
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(18.dp))
        SiriOrb(angle = { if (animate) angle else 0f }, size = 52.dp)
        Spacer(Modifier.width(18.dp))
        Column {
            Text("Wie kann ich helfen?", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Sprachsteuerung folgt in einem der nächsten Schritte", fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}

/** Leuchtende, sich drehende Farbkugel als Zeichen, dass zugehört wird. */
@Composable
private fun SiriOrb(angle: () -> Float, size: Dp) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        rotate(angle()) {
            drawCircle(Brush.sweepGradient(SiriColors, center), radius = r)
        }
        rotate(-angle() * 1.6f) {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0f)),
                    center = center + Offset(r * 0.25f, -r * 0.2f),
                    radius = r * 0.9f,
                ),
                radius = r,
            )
        }
        drawCircle(Ink.copy(alpha = 0.35f), radius = r * 0.42f)
    }
}

/**
 * „Gooey“-Effekt: Weichzeichnen und danach die Alphakante wieder hart ziehen. Nahe Formen fließen so
 * ineinander und reißen beim Auseinanderziehen mit einem Hals ab. Farbe wird auf [Ink] gesetzt.
 */
private fun gooEffect(blurPx: Float) = RenderEffect.createChainEffect(
    RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, Ink.red * 255f,
                    0f, 0f, 0f, 0f, Ink.green * 255f,
                    0f, 0f, 0f, 0f, Ink.blue * 255f,
                    0f, 0f, 0f, 36f, -16f * 255f,
                ),
            ),
        ),
    ),
    RenderEffect.createBlurEffect(blurPx / 2f, blurPx / 2f, Shader.TileMode.CLAMP),
).asComposeRenderEffect()

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
