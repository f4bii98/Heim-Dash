package de.heimdash.ui.components

import de.heimdash.tr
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import de.heimdash.R
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HdType

/**
 * Laufende Aufnahme eines App-Inhalts, durch die Glasknöpfe darüber wie durch eine Linse blicken. Für Apps mit
 * eigenem Hintergrund (Wetter, Musik), deren Himmel oder Cover im unscharfen [LocalBackdrop] nicht vorkommt.
 * Die Aufnahme ist nur eine Zeichenliste; sie wird nicht gerastert und kostet keinen zweiten Aufbau.
 */
@Stable
class LiveLens internal constructor(internal val layer: GraphicsLayer) {
    internal var origin = Offset.Zero
}

@Composable
fun rememberLiveLens(): LiveLens {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiveLens(layer) }
}

/** Zeichnet den Inhalt wie gewohnt und nimmt ihn dabei für [lens] auf. */
@Composable
fun Modifier.liveLensSource(lens: LiveLens): Modifier {
    val frame = LocalGlassFrame.current
    return this.liveLensSource(lens, frame)
}

private fun Modifier.liveLensSource(lens: LiveLens, frame: GlassFrame?): Modifier = this
    .onGloballyPositioned { lens.origin = it.glassOrigin(frame) }
    .drawWithContent {
        lens.layer.record { this@drawWithContent.drawContent() }
        drawLayer(lens.layer)
    }

/**
 * Runder Knopf im Liquid-Glass-Stil: Der unscharfe Hintergrund dahinter erscheint leicht vergrößert wie durch
 * eine Linse, dazu Glanzlicht oben links, ein Lichtrand und beim Drücken ein Aufhellen mit Einfedern.
 * [light] für helle Apps (Kalender): milchig weiß statt dunkel getönt. Mit [useBackdrop] = false (Apps mit
 * eigenem Hintergrund wie Musik oder Wetter) bleibt es bei Tönung, Glanz und Rand, außer [lens] liefert deren
 * Inhalt: Dann bricht das Glas den echten Himmel darunter, und beim Drücken wölbt sich die Linse stärker.
 * Alles nur im Zeichenschritt.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    light: Boolean = false,
    useBackdrop: Boolean = true,
    lens: LiveLens? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = if (useBackdrop && lens == null) LocalBackdrop.current else null
    val glassy = backdrop != null || lens != null
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val glow = animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 90 else 260), label = "glassGlow")
    val lensLayer = rememberGraphicsLayer()
    Box(
        modifier
            .size(size)
            .then(if (glassy) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
            .pressable(pressedScale = 0.88f, interactionSource = source, onClick = onClick)
            .clip(CircleShape)
            .then(
                if (lens == null) Modifier else Modifier.drawBehind {
                    // Linse über dem App-Inhalt: vergrößert und unscharf; gedrückt wölbt sie sich weiter.
                    val blur = 14.dp.toPx()
                    val layer = lensLayer
                    layer.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
                    layer.record {
                        scale(1.18f + 0.14f * glow.value, center) {
                            translate(lens.origin.x - origin.value.x, lens.origin.y - origin.value.y) { drawLayer(lens.layer) }
                        }
                    }
                    drawLayer(layer)
                },
            )
            .drawBehind {
                val r = this.size.minDimension / 2f
                if (backdrop != null) {
                    // Linse: Hintergrund um die Mitte leicht vergrößert, dadurch wirkt der Rand gebrochen.
                    scale(1.18f, center) { with(backdrop) { drawBlurredAt(origin.value.x, origin.value.y) } }
                }
                drawCircle(if (light) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = if (glassy) 0.10f else 0.16f))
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

/**
 * Runder Symbolknopf im selben Glas-Stil wie [GlassCloseButton], z. B. für Aktionen in Kopfzeilen und auf
 * Vollbildern. [label] ist Pflicht und wird als Beschreibung für Screenreader angesagt. [size] ist mindestens
 * 48 dp (Tippfläche). [tint] färbt das Symbol, Standard weiß bzw. dunkel bei [light]. [useBackdrop] und [lens]
 * wie bei [GlassButton].
 */
@Composable
fun CircleIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    tint: Color? = null,
    light: Boolean = false,
    useBackdrop: Boolean = true,
    lens: LiveLens? = null,
) {
    val buttonSize = size.coerceAtLeast(48.dp)
    GlassButton(
        onClick,
        modifier.semantics { role = Role.Button },
        size = buttonSize,
        light = light,
        useBackdrop = useBackdrop,
        lens = lens,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = label,
            tint = tint ?: if (light) Color(0xFF1C2433) else Color.White,
            modifier = Modifier.size(buttonSize * 0.5f),
        )
    }
}

/**
 * Kapselknopf mit Text und optionalem Symbol, für Dialoge, Leerzustände und Aktionszeilen. Ohne [fill] ist er aus
 * hellem Glas (zweitrangige Aktion), mit [fill] deckend in dieser Farbe (Hauptaktion, z. B. [HdColors.SystemBlue]
 * oder [HdColors.SystemRed] für Löschen). [large] für Vollbilder und Dialoge (56 dp hoch).
 */
@Composable
fun GlassPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    fill: Color? = null,
    ink: Color = Color.White,
    large: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier
            .heightIn(min = if (large) 56.dp else 48.dp)
            .pressable(pressedScale = 0.95f) { if (enabled) onClick() }
            .then(if (fill == null) Modifier.glass(shape, fill = HdColors.GlassFillStrong) else Modifier.clip(shape).background(fill))
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { role = Role.Button }
            .padding(horizontal = if (large) 26.dp else 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(if (large) 24.dp else 20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = if (large) HdType.Button.copy(fontSize = 19.sp) else HdType.Button, color = ink, maxLines = 1)
    }
}

/** Das Schließen-Kreuz oben links in jeder Standard-App. */
@Composable
fun GlassCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, light: Boolean = false, useBackdrop: Boolean = true, lens: LiveLens? = null) {
    GlassButton(onClick, modifier, light = light, useBackdrop = useBackdrop, lens = lens) {
        Icon(painterResource(R.drawable.ic_close), contentDescription = tr(R.string.cmn_close), tint = if (light) Color(0xFF1C2433) else Color.White, modifier = Modifier.size(26.dp))
    }
}
