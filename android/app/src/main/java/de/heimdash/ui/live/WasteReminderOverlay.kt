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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.WasteDue
import de.heimdash.data.wasteColor
import de.heimdash.ui.components.LocalReducedMotion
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
 * Müll-Erinnerung als Vollbild: eine Mülltonne mit Gesicht, die hereinrollt, den Deckel wie einen Hut lüftet und winkt;
 * beim Sprechen klappert der Deckel, eine Fliege kreist. Darunter, was rausmuss, und „Erledigt“ / „Später“. Schließt sich nach [autoCloseMs] von selbst (wie „Später“).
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
                .background(Color.Black.copy(alpha = 0.72f))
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

/**
 * Die Tonne mit Gesicht; läuft mit eigener Uhr, solange sie zu sehen ist. Ihr Auftritt: rollt von links herein,
 * bremst und wippt nach, schaut einen an, lüftet den Deckel wie einen Hut und winkt. Danach steht sie ruhig da,
 * atmet, blinzelt und lugt ab und zu unter dem Deckel hervor.
 */
@Composable
private fun TalkingBin(color: Color, talking: Boolean, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    var t by remember { mutableFloatStateOf(if (reduced) BinIdleFrom else 0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (isActive) withFrameNanos { n ->
            if (last != 0L) t += ((n - last) / 1e9f).coerceAtMost(0.05f)
            last = n
        }
    }
    // Von weit links herein, auch über den Rand der Zeichenfläche hinaus (Canvas schneidet nicht ab).
    val screenPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    Canvas(modifier) {
        drawBin(t, color, talking, entryDistance = screenPx / 2f + size.width)
    }
}

/** Ab hier ist der Auftritt vorbei und die Tonne steht ruhig. */
private const val BinIdleFrom = 6f

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { 1f - (1f - it).pow(3) }
private fun bump(t: Float, from: Float, to: Float): Float {
    val x = ((t - from) / (to - from)).coerceIn(0f, 1f)
    return sin(x * PI.toFloat())
}

private fun DrawScope.drawBin(t: Float, color: Color, talking: Boolean, entryDistance: Float) {
    val u = size.minDimension / 300f
    val ground = size.height * 0.94f

    // Hereinrollen (0–1,5 s), bis kurz vor Schluss zügig, dann hartes Bremsen.
    val roll = ease(t / 1.5f)
    val x = -entryDistance * (1f - roll)
    val cx = size.width / 2f + x
    // Beim Rollen nach vorn gelehnt, beim Bremsen kippt sie nach vorn und schaukelt aus.
    val brake = (t - 1.35f).coerceAtLeast(0f)
    val lean = 7f * (1f - roll) + if (t > 1.35f) 11f * kotlin.math.exp(-4.5f * brake) * sin(brake * 10f) else 0f
    // Danach ruhiges Atmen und ganz leichtes Wiegen.
    val idle = ((t - 2f) / 1.5f).coerceIn(0f, 1f)
    val breathe = 1f + 0.014f * sin(t * 1.9f) * idle
    val sway = sin(t * 0.8f) * 1.5f * idle
    // Raddrehung aus dem zurückgelegten Weg (Radius 16 Einheiten).
    val wheelAngle = (x / (16f * u)) * (180f / PI.toFloat())

    // Lichtkegel hinter der Tonne, damit sie sich vom Foto abhebt.
    val glowCenter = Offset(cx, ground - 120f * u)
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f), Color.Transparent), glowCenter, 190f * u),
        190f * u, glowCenter,
    )
    // Schatten am Boden.
    drawOval(Color.Black.copy(alpha = 0.35f), Offset(cx - 80f * u, ground - 8f * u), Size(160f * u, 16f * u))

    // Hut ziehen (2,5–3,9 s): Arm hoch, Deckel hebt sich und kippt; darunter liegt die Bananenschale.
    val hat = bump(t, 2.5f, 3.9f)
    // Winken (3,9–5,8 s), gemächlich.
    val waveEnv = bump(t, 3.9f, 5.8f)
    val wave = sin((t - 3.9f) * 6f) * waveEnv

    val outline = Color.White.copy(alpha = 0.9f)
    val dark = Color(0xFF1C1C1E)
    withTransform({
        translate(cx, ground)
        rotate(lean + sway, Offset.Zero)
        scale(u, u * breathe, Offset.Zero)
    }) {
        // Räder mit drehenden Speichen und heller Kontur.
        for (wx in listOf(-50f, 50f)) {
            val c = Offset(wx, -14f)
            drawCircle(outline, 19.5f, c)
            drawCircle(dark, 16f, c)
            rotate(wheelAngle, c) {
                drawLine(Color(0xFF8E8E93), c - Offset(10f, 0f), c + Offset(10f, 0f), 3f, StrokeCap.Round)
                drawLine(Color(0xFF8E8E93), c - Offset(0f, 10f), c + Offset(0f, 10f), 3f, StrokeCap.Round)
            }
            drawCircle(Color(0xFF636366), 5f, c)
        }
        // Korpus: unten schmaler als oben; heller Rand wie ein Sticker.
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
        // Arme hinter dem Korpus zuerst, mit Kontur.
        fun arm(from: Offset, to: Offset) {
            drawLine(outline, from, to, 17f, StrokeCap.Round)
            drawLine(lerp(color, Color.Black, 0.25f), from, to, 11f, StrokeCap.Round)
            drawCircle(outline, 13f, to)
            drawCircle(Color.White, 10f, to)
        }
        // Rechter Arm: winkt oder greift zum Deckel.
        val shoulderR = Offset(72f, -120f)
        withTransform({ rotate(-35f - 75f * hat + wave * 35f, shoulderR) }) {
            arm(shoulderR, Offset(112f, -150f))
        }
        // Linker Arm hängt locker, schwingt beim Rollen nach hinten.
        val shoulderL = Offset(-72f, -110f)
        withTransform({ rotate(-18f * (1f - roll) + 4f * sin(t * 1.3f) * idle, shoulderL) }) {
            arm(shoulderL, Offset(-104f, -88f))
        }
        drawPath(body, outline, style = Stroke(9f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawPath(body, lerp(color, Color.Black, 0.18f))
        withTransform({ translate(-6f, 0f) }) { drawPath(body, color) }
        // Rillen und Glanzlicht.
        for (gx in listOf(-40f, 0f, 40f)) {
            drawLine(lerp(color, Color.Black, 0.22f), Offset(gx * 0.92f, -50f), Offset(gx, -170f), 5f, StrokeCap.Round)
        }
        drawLine(Color.White.copy(alpha = 0.4f), Offset(-62f, -60f), Offset(-70f, -180f), 7f, StrokeCap.Round)

        // Gesicht: Beim Rollen schaut sie nach vorn, dann einen an; Blinzeln nach dem Bremsen und dann ab und zu.
        val blink = (t in 2.05f..2.2f) || (t > BinIdleFrom && (t % 4.3f) > 4.15f)
        val look = when {
            t < 1.7f -> 5f
            t < 2.1f -> 5f * (1f - (t - 1.7f) / 0.4f)
            else -> sin(t * 0.5f) * 3f * idle
        }
        for (side in listOf(-1f, 1f)) {
            val eye = Offset(side * 28f, -140f)
            if (blink) {
                drawLine(dark, eye - Offset(12f, 0f), eye + Offset(12f, 0f), 5f, StrokeCap.Round)
            } else {
                drawCircle(Color.White, 17f, eye)
                drawCircle(dark, 8.5f, eye + Offset(look, 2f))
                drawCircle(Color.White, 3f, eye + Offset(look + 3f, -1f))
            }
            drawCircle(Color(0xFFFF6B8A).copy(alpha = 0.45f + 0.25f * hat), 11f, Offset(side * 46f, -112f))
        }
        // Mund: spricht, grinst beim Hutziehen breiter.
        val mouthOpen = if (talking) (0.5f + 0.5f * sin(t * 12f)).pow(1.5f) else 0.25f * hat
        drawArc(
            Color(0xFF3A0D12), 0f, 180f, true,
            Offset(-20f - 4f * hat, -112f - 4f * mouthOpen), Size(40f + 8f * hat, 14f + 22f * mouthOpen),
        )

        // Deckel: hinten angeschlagen, klappert beim Sprechen; beim Hutziehen hebt er sich ganz ab.
        val peek = if (t > BinIdleFrom) max(0f, sin(t * 0.7f)).pow(20) else 0f
        val lidAngle = -(if (talking && hat < 0.05f) 6f + 18f * mouthOpen else 22f * peek) - 14f * hat
        val hinge = Offset(-82f, -206f)
        val lift = 38f * hat
        // Unter dem Deckel: eine Bananenschale, die mit hochkommt.
        val open = max(abs(lidAngle) / 30f, hat)
        if (open > 0.3f) {
            val a = ((open - 0.3f) * 3f).coerceAtMost(1f)
            val banana = Path().apply {
                moveTo(10f, -205f)
                quadraticTo(26f, -232f - 20f * open, 50f, -226f - 16f * open)
                quadraticTo(34f, -222f, 22f, -205f)
                close()
            }
            drawPath(banana, Color(0xFFFFD84D).copy(alpha = a))
        }
        withTransform({
            translate(0f, -lift)
            rotate(lidAngle, hinge)
        }) {
            drawRoundRect(outline, Offset(-90f, -226f), Size(180f, 28f), CornerRadius(14f))
            drawRoundRect(outline, Offset(-34f, -236f), Size(68f, 20f), CornerRadius(10f))
            drawRoundRect(lerp(color, Color.Black, 0.28f), Offset(-86f, -222f), Size(172f, 20f), CornerRadius(10f))
            drawRoundRect(lerp(color, Color.Black, 0.1f), Offset(-30f, -232f), Size(60f, 12f), CornerRadius(6f))
        }
    }

    // Eine Fliege kreist gemächlich, erst wenn die Tonne steht.
    val flyIn = ((t - 2.5f) / 1f).coerceIn(0f, 1f)
    if (flyIn > 0f) {
        val a = t * 1.3f
        fun flyAt(b: Float) = Offset(cx + cos(b) * 80f * u, ground - (255f + 14f * sin(b * 1.5f)) * u)
        val center = flyAt(a)
        val wing = 0.5f + 0.5f * sin(t * 50f)
        drawOval(Color.White.copy(alpha = 0.7f * flyIn), center + Offset(-7f * u, -9f * u * wing), Size(7f * u, 7f * u))
        drawOval(Color.White.copy(alpha = 0.7f * flyIn), center + Offset(0f, -9f * u * wing), Size(7f * u, 7f * u))
        drawCircle(dark.copy(alpha = flyIn), 4.5f * u, center)
        for (j in 1..2) drawCircle(Color.White.copy(alpha = 0.3f * flyIn / j), 2f * u, flyAt(a - j * 0.2f))
    }
    // Duftwolken, ruhig aufsteigend.
    for (k in 0 until 2) {
        val p = ((t * 0.3f + k / 2f) % 1f)
        val wx = cx + (-20f + 40f * k) * u + sin(p * 4f + k) * 6f * u
        val wy = ground - (215f + 70f * p) * u
        drawArc(
            Color(0xFF9BE37A).copy(alpha = 0.55f * (1f - p) * idle), 200f, 140f, false,
            Offset(wx - 10f * u, wy - 8f * u), Size(20f * u, 16f * u), style = Stroke(3f * u, cap = StrokeCap.Round),
        )
    }
}
