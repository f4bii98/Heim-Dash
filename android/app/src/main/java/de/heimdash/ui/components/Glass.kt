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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import de.heimdash.ui.theme.HdColors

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
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.positionInRoot() } else Modifier)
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
