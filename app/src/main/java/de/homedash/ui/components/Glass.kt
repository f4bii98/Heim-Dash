package de.homedash.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import de.homedash.ui.theme.HdColors

/** Glasfläche: halbtransparente Füllung mit heller Kante oben. */
fun Modifier.glass(shape: Shape, fill: Color = HdColors.GlassFill): Modifier = this
    .clip(shape)
    .background(fill)
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(listOf(HdColors.GlassEdgeTop, HdColors.GlassEdgeBottom)),
        shape = shape,
    )

/** Antippbar mit leichtem Einfedern und Haptik, ohne Ripple. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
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

/** Statischer Verlaufs-Hintergrund. Wird einmal pro Größe berechnet. */
@Composable
fun Wallpaper(modifier: Modifier = Modifier) {
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val warm = Brush.radialGradient(
                listOf(Color(0xCCE07A3F), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.05f),
                radius = maxOf(w, h) * 0.65f,
            )
            val blue = Brush.radialGradient(
                listOf(Color(0xCC1E4E8C), Color.Transparent),
                center = Offset(w * 0.95f, h * 0.95f),
                radius = maxOf(w, h) * 0.75f,
            )
            val violet = Brush.radialGradient(
                listOf(Color(0x995B3A8E), Color.Transparent),
                center = Offset(w * 0.6f, h * 0.2f),
                radius = maxOf(w, h) * 0.5f,
            )
            onDrawBehind {
                drawRect(HdColors.Background)
                drawRect(blue)
                drawRect(violet)
                drawRect(warm)
            }
        },
    )
}
