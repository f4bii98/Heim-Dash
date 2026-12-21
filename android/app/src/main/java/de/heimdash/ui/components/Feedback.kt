package de.heimdash.ui.components

import de.heimdash.tr
import de.heimdash.R
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HdType

/**
 * Ruhiger, zentrierter Leer- oder Fehlerzustand: Symbol in einem runden Glasfeld, Titel, optional ein Hinweis
 * und eine Aktion als [GlassPill] (z. B. „Erneut laden“). Füllt nicht selbst; der Aufrufer gibt Größe und Lage
 * über [modifier] vor (meist `Modifier.fillMaxSize()`). [light] für helle Apps (Kalender).
 * Fehlertexte vorher mit [userMessage] in kurzes Deutsch übersetzen.
 */
@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    light: Boolean = false,
) {
    val ink = if (light) HdColors.TextOnLight else HdColors.TextPrimary
    val muted = if (light) HdColors.TextOnLightSecondary else HdColors.TextSecondary
    Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 460.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(if (light) Color.Black.copy(alpha = 0.06f) else HdColors.GlassFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, tint = muted, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(title, style = HdType.Section, color = ink, textAlign = TextAlign.Center)
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(hint, style = HdType.Body, color = muted, textAlign = TextAlign.Center)
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(24.dp))
                GlassPill(
                    actionLabel,
                    onAction,
                    fill = if (light) HdColors.SystemBlue else null,
                    large = true,
                )
            }
        }
    }
}

/**
 * Kleine Status-Pille: farbiger Punkt und kurzer Text auf dunklem Glas, z. B. „Offline“, „Verbinde …“.
 * [pulsing] lässt den Punkt sanft atmen (steht bei reduzierter Bewegung still). Screenreader sagen
 * Änderungen des Texts an.
 */
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color = HdColors.SystemOrange,
    pulsing: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    val dotAlpha = if (pulsing && !reduced) {
        val transition = rememberInfiniteTransition(label = "statusDot")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "statusDotAlpha",
        )
    } else {
        null
    }
    Row(
        modifier
            .glass(RoundedCornerShape(percent = 50), fill = HdColors.SurfaceRaised.copy(alpha = 0.78f))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .graphicsLayer { alpha = dotAlpha?.value ?: 1f }
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = HdType.Hint.copy(fontWeight = FontWeight.Medium), color = HdColors.TextPrimary, maxLines = 1)
    }
}

/** Status-Pille für fehlende Verbindung, gedacht für die Shell („Home Assistant nicht erreichbar“). */
@Composable
fun OfflinePill(
    modifier: Modifier = Modifier,
    text: String = tr(R.string.cmn_ha_unreachable),
) {
    StatusPill(text, modifier, dotColor = HdColors.SystemOrange, pulsing = true)
}
