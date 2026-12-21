package de.heimdash.ui.components

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Grün wie bei Apple für die Kamera, Orange für das Mikrofon. */
val CameraGreen = Color(0xFF34C759)
val MicOrange = Color(0xFFFF9500)

/** Dezente Rundung der schwarzen Bildschirmecken. */
private val ScreenCorner = 18.dp

/** Nur aktive Aufnahmen zeigen eine Punkte in den schwarzen oberen Ecken; lokale Bereitschaft bleibt unauffällig. */
@Composable
fun PrivacyIndicator(cameraActive: Boolean, micActive: Boolean, labels: () -> List<String> = { emptyList() }) {
    val tabSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
    val camera = animateFloatAsState(if (cameraActive) 1f else 0f, tabSpring, label = "privacyCamera")
    val mic = animateFloatAsState(if (micActive) 1f else 0f, tabSpring, label = "privacyMic")
    var details by remember { mutableStateOf(false) }
    val any = cameraActive || micActive
    LaunchedEffect(details) { if (details) { delay(3_000); details = false } }
    LaunchedEffect(any) { if (!any) details = false }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val c = camera.value.coerceIn(0f, 1.2f)
            val m = mic.value.coerceIn(0f, 1.2f)
            drawCornersAndIndicators(c, m)
        }
        // Tippfläche an der Ecke; der Punkt bleibt vollständig in der schwarzen Rundung.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(32.dp)
                .then(if (any) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { details = !details } else Modifier),
        )
        AnimatedVisibility(
            details && any,
            Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 8.dp),
            enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f)),
            exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.95f, transformOrigin = TransformOrigin(1f, 0f)),
        ) {
            Text(
                labels().joinToString(" · ").ifEmpty { if (cameraActive) tr(R.string.cmn_camera) else tr(R.string.cmn_microphone) },
                Modifier.glass(CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White,
            )
        }
    }
}

/** Kamera oben rechts; ein gleichzeitig aktives Mikrofon oben links. Bereitschaft wird vom Aufrufer ausgefiltert. */
private fun DrawScope.drawCornersAndIndicators(c: Float, m: Float) {
    val w = size.width
    val h = size.height
    val r = ScreenCorner.toPx()
    val black = Path().apply {
        addRect(Rect(0f, 0f, w, h))
        op(this, Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(r))) }, PathOperation.Difference)
    }
    drawPath(black, Color.Black)
    // At this inset the complete dot fits outside the rounded content boundary.
    val inset = 3.dp.toPx()
    val radius = 2.5.dp.toPx()
    if (c > 0.001f) drawCircle(CameraGreen.copy(alpha = c.coerceIn(0f, 1f)), radius, Offset(w - inset, inset))
    if (m > 0.001f) drawCircle(
        MicOrange.copy(alpha = m.coerceIn(0f, 1f)), radius,
        Offset(if (c > 0.001f) inset else w - inset, inset),
    )
}
