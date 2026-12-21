package de.heimdash.ui.components

import de.heimdash.tr
import de.heimdash.R
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HdType

/**
 * Bestätigung im Glas-Stil als Ersatz für Material-`AlertDialog`, nach dem Vorbild von `MopConfirm` und
 * `ConfirmStop`: abgedunkelter Grund, mittig eine Glaskarte mit optionalem Symbol, Titel, Text und zwei
 * Kapselknöpfen. Kein eigenes Fenster: als letztes Kind in eine bildschirmfüllende Box legen (die App-Fläche),
 * damit Glas und Hintergrund stimmen. [visible] blendet ein und aus.
 *
 * Tippen neben die Karte und Zurück rufen [onDismiss]. [destructive] färbt die Bestätigung rot (Löschen,
 * Abmelden). [dismissLabel] = null zeigt nur den einen Knopf (reiner Hinweis).
 */
@Composable
fun GlassDialog(
    visible: Boolean,
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    confirmLabel: String = "OK",
    dismissLabel: String? = tr(R.string.cmn_cancel),
    destructive: Boolean = false,
    @DrawableRes icon: Int? = null,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val accent = if (destructive) HdColors.SystemRed else HdColors.SystemBlue
    AnimatedVisibility(visible, modifier, enter = fadeIn(HdMotion.quick()), exit = fadeOut(HdMotion.quick())) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible,
                enter = scaleIn(HdMotion.defaultSpring(), initialScale = 0.92f) + fadeIn(HdMotion.standard()),
                exit = scaleOut(HdMotion.quick(), targetScale = 0.95f) + fadeOut(HdMotion.quick()),
            ) {
                Column(
                    Modifier
                        .padding(24.dp)
                        .widthIn(max = 560.dp)
                        .glass(RoundedCornerShape(36.dp), fill = HdColors.SurfaceRaised.copy(alpha = 0.86f))
                        .pointerInput(Unit) { detectTapGestures { } }
                        .semantics { paneTitle = title }
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (icon != null) {
                        Box(Modifier.size(72.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    Text(title, style = HdType.LargeTitle, color = HdColors.TextPrimary, textAlign = TextAlign.Center)
                    if (text != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(text, style = HdType.Body.copy(fontSize = HdType.Row.fontSize), color = HdColors.TextSecondary, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(26.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (dismissLabel != null) {
                            GlassPill(dismissLabel, onDismiss, Modifier.weight(1f), large = true)
                        }
                        GlassPill(confirmLabel, onConfirm, Modifier.weight(1f), fill = accent, large = true)
                    }
                }
            }
        }
    }
}
