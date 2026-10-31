package de.heimdash.ui.components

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Grün wie bei Apple für die Kamera, Orange für das Mikrofon. */
val CameraGreen = Color(0xFF34C759)
val MicOrange = Color(0xFFFF9500)

/** Rundung der schwarzen Bildschirmecken, deutlich runder als die des Displays selbst. */
private val ScreenCorner = 34.dp

/** Höhe der schwarzen Lasche oben rechts: tiefer als die Ecke, damit sie diese ganz deckt, und so, dass die Symbole mit dem System-Punkt auf einer Linie liegen. */
private val TabHeight = 36.dp
private val TabCorner = 16.dp
private val TabFillet = 10.dp
private val IconSize = 20.dp
private val IconGap = 12.dp
private val TabPadStart = 14.dp

/**
 * Rechter Rand der Symbole. Zeigt MagicOS zusätzlich seinen eigenen Datenschutz-Punkt, sitzt dieser ganz rechts in der
 * Ecke; die eigenen Symbole halten Abstand und der Punkt liegt dann mit in der schwarzen Lasche.
 */
private val TabPadEnd = 30.dp

/**
 * Schwarze, runde Bildschirmecken über allem, dazu die Datenschutz-Anzeige: Benutzt HeimDash Kamera oder Mikrofon,
 * wächst aus der Ecke oben rechts eine schwarze Lasche mit den Symbolen, Kamera grün, Mikrofon orange wie bei Apple.
 * Antippen der Lasche zeigt kurz eine Glas-Pille mit [labels]. Die Ecken fangen keine Berührungen ab; die Lasche nur,
 * solange etwas aktiv ist, und Wischgesten vom Rand (Kontrollzentrum) gehen trotzdem durch.
 */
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
            drawCornersAndTab(c, m)
        }
        // Tippfläche über der Lasche, großzügig für den Finger.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(150.dp, TabHeight + 16.dp)
                .then(if (any) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { details = !details } else Modifier),
        )
        AnimatedVisibility(
            details && any,
            Modifier.align(Alignment.TopEnd).padding(top = TabHeight + 10.dp, end = 14.dp),
            enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f)),
            exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.95f, transformOrigin = TransformOrigin(1f, 0f)),
        ) {
            Text(
                labels().joinToString(" · ").ifEmpty { if (cameraActive) "Kamera" else "Mikrofon" },
                Modifier.glass(CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White,
            )
        }
    }
}

/**
 * Zeichnet die schwarzen Ecken und die Lasche als eine Fläche. Die Lasche geht mit weichen Hohlkehlen in den oberen und
 * rechten Rand über, wie eine Aussparung im Bild. [c] und [m] blenden Kamera und Mikrofon ein (0..1, Feder schwingt leicht über).
 */
private fun DrawScope.drawCornersAndTab(c: Float, m: Float) {
    val w = size.width
    val h = size.height
    val r = ScreenCorner.toPx()
    val black = Path().apply {
        addRect(Rect(0f, 0f, w, h))
        op(this, Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(r))) }, PathOperation.Difference)
    }
    val shown = maxOf(c, m).coerceAtMost(1f)
    val icon = IconSize.toPx()
    if (shown > 0.001f) {
        // Breite folgt den sichtbaren Symbolen, damit ein einzelnes nicht neben einer Lücke sitzt.
        val content = icon * (c + m) + IconGap.toPx() * minOf(c, m)
        val tabW = r + (TabPadStart.toPx() + content + TabPadEnd.toPx() - r) * shown
        val tabH = TabHeight.toPx() * shown
        val corner = minOf(TabCorner.toPx(), tabH / 2f, tabW / 2f)
        val f = TabFillet.toPx() * shown
        val left = w - tabW
        val tab = Path().apply {
            addRoundRect(RoundRect(Rect(left, 0f, w, tabH), bottomLeft = CornerRadius(corner)))
            // Hohlkehle zum oberen Rand
            op(this, fillet(Offset(left - f, 0f), f, Offset(left - f, f)), PathOperation.Union)
            // Hohlkehle zum rechten Rand
            op(this, fillet(Offset(w - f, tabH), f, Offset(w - f, tabH + f)), PathOperation.Union)
        }
        black.op(black, tab, PathOperation.Union)
        drawPath(black, Color.Black)

        val top = (TabHeight.toPx() - icon) / 2f * shown
        var x = w - TabPadEnd.toPx() * shown
        if (c > 0.001f) {
            x -= icon * c
            drawIcon(Offset(x, top), icon, c) { drawCamera(it) }
            x -= IconGap.toPx() * minOf(c, m)
        }
        if (m > 0.001f) {
            x -= icon * m
            drawIcon(Offset(x, top), icon, m) { drawMic(it) }
        }
    } else {
        drawPath(black, Color.Black)
    }
}

/** Quadrat [topLeft]..+[f] ohne den Viertelkreis um [center]: die schwarze Hohlkehle zwischen Lasche und Rand. */
private fun fillet(topLeft: Offset, f: Float, center: Offset) = Path().apply {
    addRect(Rect(topLeft, Size(f, f)))
    op(this, Path().apply { addOval(Rect(center, f)) }, PathOperation.Difference)
}

/** Symbol, das beim Einblenden aus der Mitte wächst. */
private inline fun DrawScope.drawIcon(at: Offset, size: Float, shown: Float, draw: DrawScope.(Float) -> Unit) {
    val s = 0.5f + 0.5f * shown.coerceAtMost(1f)
    val inset = size * (1f - s) / 2f
    translate(at.x + inset, at.y + inset) { draw(size * s) }
}

/** Mikrofon wie das SF-Symbol: Kapsel, Bügel und Fuß. */
private fun DrawScope.drawMic(s: Float) {
    val stroke = Stroke(width = s * 0.1f, cap = StrokeCap.Round)
    drawRoundRect(MicOrange, Offset(s * 0.34f, 0f), Size(s * 0.32f, s * 0.6f), CornerRadius(s * 0.16f))
    drawArc(MicOrange, 0f, 180f, false, Offset(s * 0.18f, s * 0.12f), Size(s * 0.64f, s * 0.62f), style = stroke)
    drawLine(MicOrange, Offset(s * 0.5f, s * 0.74f), Offset(s * 0.5f, s * 0.94f), s * 0.1f, StrokeCap.Round)
}

/** Videokamera wie das SF-Symbol: Gehäuse und Objektiv-Trichter. */
private fun DrawScope.drawCamera(s: Float) {
    drawRoundRect(CameraGreen, Offset(0f, s * 0.22f), Size(s * 0.66f, s * 0.56f), CornerRadius(s * 0.14f))
    val lens = Path().apply {
        moveTo(s * 0.72f, s * 0.42f)
        lineTo(s, s * 0.24f)
        lineTo(s, s * 0.76f)
        lineTo(s * 0.72f, s * 0.58f)
        close()
    }
    drawPath(lens, CameraGreen)
}
