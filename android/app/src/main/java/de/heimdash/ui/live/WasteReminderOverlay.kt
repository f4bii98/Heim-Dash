package de.heimdash.ui.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.WasteDue
import de.heimdash.data.wasteColor
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Müll-Erinnerung als Vollbild: eine hüpfende Mülltonne mit Gesicht, deren Deckel beim Sprechen klappert, dazu zwei
 * Fliegen. Darunter, was rausmuss, und „Erledigt“ / „Später“. Schließt sich nach [autoCloseMs] von selbst (wie „Später“).
 * [talking]: Solange die Stimme spricht, klappert der Deckel wie ein Mund.
 */
@Composable
fun WasteReminderOverlay(
    due: WasteDue?,
    eve: Boolean,
    line: String,
    talking: Boolean,
    onDone: () -> Unit,
    onLater: () -> Unit,
    autoCloseMs: Long = 45_000L,
) {
    AnimatedVisibility(
        visible = due != null,
        enter = fadeIn(tween(350)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.92f),
        exit = fadeOut(tween(300)),
    ) {
        val shown = remember { due } ?: return@AnimatedVisibility
        LaunchedEffect(shown) {
            delay(autoCloseMs)
            onLater()
        }
        val accent = wasteColor(shown.kinds)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .pointerInput(Unit) { detectTapGestures { onLater() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 720.dp).padding(24.dp)) {
                TalkingBin(accent, talking, Modifier.size(300.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    if (eve) "Heute Abend raus: ${shown.title}" else "Heute wird abgeholt: ${shown.title}",
                    fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, lineHeight = 46.sp,
                )
                Spacer(Modifier.height(12.dp))
                Text(line, fontSize = 22.sp, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center, lineHeight = 30.sp)
                Spacer(Modifier.height(32.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    ReminderButton("Später", Color.White.copy(alpha = 0.16f), Color.White, onLater)
                    ReminderButton("Erledigt", accent, if (accent.luminance() > 0.6f) Color(0xFF1C1C1E) else Color.White, onDone)
                }
            }
        }
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
private fun ReminderButton(label: String, fill: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .pressable(pressedScale = 0.95f, onClick = onClick)
            .background(fill, SquircleShape(28.dp))
            .padding(horizontal = 44.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

/** Die Tonne mit Gesicht; läuft mit eigener Uhr, solange sie zu sehen ist. */
@Composable
private fun TalkingBin(color: Color, talking: Boolean, modifier: Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (isActive) withFrameNanos { n ->
            if (last != 0L) t += ((n - last) / 1e9f).coerceAtMost(0.05f)
            last = n
        }
    }
    Canvas(modifier) {
        drawBin(t, color, talking)
    }
}

private fun DrawScope.drawBin(t: Float, color: Color, talking: Boolean) {
    val u = size.minDimension / 300f
    val cx = size.width / 2f
    val ground = size.height * 0.94f
    // Hüpfen mit Stauchen und Strecken: in der Luft gestreckt, bei der Landung gestaucht.
    val hopPeriod = 1.1f
    val phase = (t % hopPeriod) / hopPeriod
    val air = sin(phase * PI.toFloat()).coerceAtLeast(0f)
    val lift = air * 34f * u
    val squash = if (phase < 0.12f || phase > 0.9f) 0.9f else 1f + 0.05f * air
    val sway = sin(t * 2.2f) * 4f

    // Schatten am Boden.
    drawOval(Color.Black.copy(alpha = 0.28f * (1f - air * 0.5f)), Offset(cx - 80f * u * (1f - air * 0.3f), ground - 8f * u), Size(160f * u * (1f - air * 0.3f), 16f * u))

    withTransform({
        translate(cx, ground - lift)
        rotate(sway, Offset.Zero)
        scale(u / squash.coerceAtLeast(0.85f) * (if (squash < 1f) 1.06f else 1f), u * squash, Offset.Zero)
    }) {
        // Räder.
        drawCircle(Color(0xFF1C1C1E), 16f, Offset(-50f, -14f))
        drawCircle(Color(0xFF1C1C1E), 16f, Offset(50f, -14f))
        drawCircle(Color(0xFF636366), 6f, Offset(-50f, -14f))
        drawCircle(Color(0xFF636366), 6f, Offset(50f, -14f))
        // Korpus: unten schmaler als oben.
        val body = Path().apply {
            moveTo(-62f, -24f)
            lineTo(-78f, -196f)
            quadraticTo(-79f, -204f, -70f, -204f)
            lineTo(70f, -204f)
            quadraticTo(79f, -204f, 78f, -196f)
            lineTo(62f, -24f)
            quadraticTo(60f, -16f, 52f, -16f)
            lineTo(-52f, -16f)
            quadraticTo(-60f, -16f, -62f, -24f)
            close()
        }
        drawPath(body, lerp(color, Color.Black, 0.18f))
        withTransform({ translate(-6f, 0f) }) { drawPath(body, color) }
        // Rillen und Glanzlicht.
        for (x in listOf(-40f, 0f, 40f)) {
            drawLine(lerp(color, Color.Black, 0.22f), Offset(x * 0.92f, -50f), Offset(x, -170f), 5f, StrokeCap.Round)
        }
        drawLine(Color.White.copy(alpha = 0.35f), Offset(-62f, -60f), Offset(-70f, -180f), 7f, StrokeCap.Round)

        // Gesicht: Augen mit Blinzeln und Blick, Bäckchen, Mund.
        val blink = ((t % 3.7f) > 3.55f)
        val look = sin(t * 0.9f) * 4f
        for (side in listOf(-1f, 1f)) {
            val eye = Offset(side * 28f, -140f)
            if (blink) {
                drawLine(Color(0xFF1C1C1E), eye - Offset(12f, 0f), eye + Offset(12f, 0f), 5f, StrokeCap.Round)
            } else {
                drawCircle(Color.White, 17f, eye)
                drawCircle(Color(0xFF1C1C1E), 8.5f, eye + Offset(look, 2f))
                drawCircle(Color.White, 3f, eye + Offset(look + 3f, -1f))
            }
            drawCircle(Color(0xFFFF6B8A).copy(alpha = 0.45f), 11f, Offset(side * 46f, -112f))
        }
        val mouthOpen = if (talking) (0.5f + 0.5f * sin(t * 15f)).pow(1.5f) else 0f
        drawArc(
            Color(0xFF3A0D12), 0f, 180f, true,
            Offset(-20f, -112f - 4f * mouthOpen), Size(40f, 14f + 22f * mouthOpen),
        )

        // Arme winken.
        val wave = sin(t * 7f) * 0.5f
        withTransform({ rotate(-35f + wave * 40f, Offset(72f, -120f)) }) {
            drawLine(lerp(color, Color.Black, 0.25f), Offset(72f, -120f), Offset(112f, -150f), 11f, StrokeCap.Round)
            drawCircle(Color.White, 10f, Offset(115f, -153f))
        }
        drawLine(lerp(color, Color.Black, 0.25f), Offset(-72f, -110f), Offset(-104f, -88f), 11f, StrokeCap.Round)
        drawCircle(Color.White, 10f, Offset(-107f, -86f))

        // Deckel, hinten angeschlagen; klappert beim Sprechen, sonst hebt er sich ab und zu verschmitzt.
        val peek = max(0f, sin(t * 1.3f)).pow(16)
        val lidAngle = -(if (talking) 8f + 22f * mouthOpen else 26f * peek)
        val hinge = Offset(-82f, -206f)
        rotate(lidAngle, hinge) {
            drawRoundRect(lerp(color, Color.Black, 0.28f), Offset(-86f, -222f), Size(172f, 20f), CornerRadius(10f))
            drawRoundRect(lerp(color, Color.Black, 0.1f), Offset(-30f, -232f), Size(60f, 12f), CornerRadius(6f))
        }
        // Wenn der Deckel offen ist, schaut etwas heraus: eine Bananenschale.
        val open = abs(lidAngle) / 30f
        if (open > 0.3f) {
            val banana = Path().apply {
                moveTo(10f, -205f)
                quadraticTo(26f, -232f - 20f * open, 50f, -226f - 16f * open)
                quadraticTo(34f, -222f, 22f, -205f)
                close()
            }
            drawPath(banana, Color(0xFFFFD84D).copy(alpha = ((open - 0.3f) * 3f).coerceAtMost(1f)))
        }
    }

    // Zwei Fliegen kreisen über der Tonne.
    for (k in 0 until 2) {
        val a = t * (2.4f + k * 0.7f) + k * 2.5f
        val center = Offset(cx + cos(a) * (70f + 20f * k) * u, ground - lift - (250f + 18f * sin(a * 1.7f)) * u)
        val wing = 0.5f + 0.5f * sin(t * 60f + k)
        drawOval(Color.White.copy(alpha = 0.55f), center + Offset(-7f * u, -9f * u * wing), Size(7f * u, 7f * u))
        drawOval(Color.White.copy(alpha = 0.55f), center + Offset(0f, -9f * u * wing), Size(7f * u, 7f * u))
        drawCircle(Color(0xFF1C1C1E), 4.5f * u, center)
        // Flugbahn als kleine gestrichelte Spur.
        for (j in 1..3) {
            val b = a - j * 0.18f
            val p = Offset(cx + cos(b) * (70f + 20f * k) * u, ground - lift - (250f + 18f * sin(b * 1.7f)) * u)
            drawCircle(Color.White.copy(alpha = 0.25f / j), 2f * u, p)
        }
    }
    // Duftwolken, zum Schmunzeln.
    for (k in 0 until 3) {
        val p = ((t * 0.5f + k / 3f) % 1f)
        val x = cx + (-30f + 30f * k) * u + sin(p * 6f + k) * 8f * u
        val y = ground - lift - (215f + 70f * p) * u
        drawArc(
            Color(0xFF9BE37A).copy(alpha = 0.5f * (1f - p)), 200f, 140f, false,
            Offset(x - 10f * u, y - 8f * u), Size(20f * u, 16f * u), style = Stroke(3f * u, cap = StrokeCap.Round),
        )
    }
}
