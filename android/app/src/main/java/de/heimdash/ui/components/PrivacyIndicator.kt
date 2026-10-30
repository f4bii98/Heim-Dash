package de.heimdash.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Grün wie bei Apple für die Kamera, Orange für das Mikrofon. */
val CameraGreen = Color(0xFF34C759)
val MicOrange = Color(0xFFFF9500)

/**
 * Hinweis wie bei iPhone und iPad: ein kleiner Punkt oben in der Mitte nahe der Frontkamera, grün für die Kamera,
 * orange für das Mikrofon, bei beiden zwei Punkte. Ohne Text; Antippen zeigt kurz eine Glas-Pille mit [labels].
 * Fängt außerhalb des Punkts keine Berührungen ab, die Deckkraft wird nur im Zeichenschritt gelesen.
 */
@Composable
fun PrivacyIndicator(cameraActive: Boolean, micActive: Boolean, labels: () -> List<String> = { emptyList() }) {
    val camera = animateFloatAsState(if (cameraActive) 1f else 0f, tween(300), label = "privacyCamera")
    val mic = animateFloatAsState(if (micActive) 1f else 0f, tween(300), label = "privacyMic")
    var details by remember { mutableStateOf(false) }
    val any = cameraActive || micActive
    LaunchedEffect(details) { if (details) { delay(3_000); details = false } }
    LaunchedEffect(any) { if (!any) details = false }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier
                    // Großzügige Tippfläche um die kleinen Punkte, nur solange etwas aktiv ist.
                    .then(if (any) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { details = !details } else Modifier)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Dot(CameraGreen) { camera.value }
                Dot(MicOrange) { mic.value }
            }
            AnimatedVisibility(details && any, enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.9f), exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.95f)) {
                Text(
                    labels().joinToString(" · ").ifEmpty { if (cameraActive) "Kamera" else "Mikrofon" },
                    Modifier.glass(CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White,
                )
            }
        }
    }
}

/** Punkt, der ein- und ausblendet; ganz ausgeblendet nimmt er keinen Platz ein, damit ein einzelner mittig sitzt. */
@Composable
private fun Dot(color: Color, shown: () -> Float) {
    Box(
        Modifier
            .layoutWhen(shown)
            .graphicsLayer { alpha = shown(); scaleX = 0.6f + 0.4f * shown(); scaleY = scaleX }
            .drawBehind { drawCircle(color) },
    )
}

private fun Modifier.layoutWhen(shown: () -> Float) = layout { measurable, _ ->
    val size = 9.dp.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(size, size))
    layout(if (shown() > 0f) size else 0, size) { placeable.place(0, 0) }
}
