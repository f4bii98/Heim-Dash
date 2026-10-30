package de.heimdash.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.heimdash.R

/**
 * Runder Knopf im Liquid-Glass-Stil: Der unscharfe Hintergrund dahinter erscheint leicht vergrößert wie durch
 * eine Linse, dazu Glanzlicht oben links, ein Lichtrand und beim Drücken ein Aufhellen mit Einfedern.
 * [light] für helle Apps (Kalender): milchig weiß statt dunkel getönt. Mit [useBackdrop] = false (Apps mit
 * eigenem Hintergrund wie Musik oder Wetter) bleibt es bei Tönung, Glanz und Rand. Alles nur im Zeichenschritt.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    light: Boolean = false,
    useBackdrop: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = if (useBackdrop) LocalBackdrop.current else null
    val origin = remember { mutableStateOf(Offset.Zero) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val glow = animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 90 else 260), label = "glassGlow")
    Box(
        modifier
            .size(size)
            .pressable(pressedScale = 0.88f, interactionSource = source, onClick = onClick)
            .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.positionInRoot() } else Modifier)
            .clip(CircleShape)
            .drawBehind {
                val r = this.size.minDimension / 2f
                if (backdrop != null) {
                    // Linse: Hintergrund um die Mitte leicht vergrößert, dadurch wirkt der Rand gebrochen.
                    scale(1.18f, center) { with(backdrop) { drawBlurredAt(origin.value.x, origin.value.y) } }
                }
                drawCircle(if (light) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = if (backdrop != null) 0.10f else 0.16f))
                // Innen am Rand etwas dunkler, als würde das Glas dort dicker.
                drawCircle(Brush.radialGradient(0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = if (light) 0.06f else 0.16f), center = center, radius = r))
                // Glanzlicht oben links und schwacher Gegenschein unten rechts.
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f + 0.2f * glow.value), Color.Transparent), Offset(r * 0.62f, r * 0.42f), r * 0.95f))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent), Offset(r * 1.5f, r * 1.62f), r * 0.6f))
                if (glow.value > 0f) drawCircle(Color.White.copy(alpha = 0.12f * glow.value))
                val stroke = 1.2.dp.toPx()
                drawCircle(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.32f)),
                        start = Offset.Zero, end = Offset(this.size.width, this.size.height),
                    ),
                    radius = r - stroke / 2f, style = Stroke(stroke),
                )
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Das Schließen-Kreuz oben links in jeder Standard-App. */
@Composable
fun GlassCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, light: Boolean = false, useBackdrop: Boolean = true) {
    GlassButton(onClick, modifier, light = light, useBackdrop = useBackdrop) {
        Icon(painterResource(R.drawable.ic_close), contentDescription = "Schließen", tint = if (light) Color(0xFF1C2433) else Color.White, modifier = Modifier.size(26.dp))
    }
}
