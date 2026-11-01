package de.heimdash.ui.faces

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import de.heimdash.ui.components.LocalReducedMotion
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Aktuelle Zeit; aktualisiert jede Sekunde oder genau zum Minutenwechsel. */
@Composable
fun rememberNow(everySecond: Boolean = false): State<LocalDateTime> = produceState(LocalDateTime.now(), everySecond) {
    while (true) {
        val now = LocalDateTime.now()
        value = now
        val ms = now.nano / 1_000_000L
        delay(if (everySecond) 1000L - ms else 60_000L - (now.second * 1000L + ms))
    }
}

/**
 * Zeit mit Millisekunden, einmal pro Frame. Nur im Draw-Schritt lesen: dann wird pro Frame
 * neu gezeichnet, aber nicht neu komponiert.
 */
@Composable
fun rememberSmoothTime(): State<LocalTime> = produceState(LocalTime.now()) {
    while (true) withFrameMillis { value = LocalTime.now() }
}

enum class DialStyle { Ticks, Minutes }

/**
 * Analoge Uhr. Die Zeiger werden nur im Draw-Schritt gelesen, daher keine Recomposition pro Sekunde.
 * Mit [smooth] gleitet der Sekundenzeiger gleichmäßig wie bei einer Bahnhofsuhr, sonst springt er. Gleiten zeichnet
 * jedes Frame den ganzen Bildschirm neu; auf schwachen Tablets bremst das alles andere aus, daher springt er standardmäßig.
 * [shaded] gibt den Zeigern Verlauf und Schlagschatten (Face „Relief“).
 */
@Composable
fun ClockDial(
    modifier: Modifier = Modifier,
    style: DialStyle = DialStyle.Ticks,
    tickColor: Color = Color.White,
    handColor: Color = Color.White,
    secondColor: Color = Color(0xFFFF9F2E),
    showTicks: Boolean = true,
    showSeconds: Boolean = true,
    smooth: Boolean = false,
    shaded: Boolean = false,
) {
    val gliding = showSeconds && smooth && !LocalReducedMotion.current
    val ticking by rememberNow(everySecond = showSeconds && !gliding)
    val frame = if (gliding) rememberSmoothTime() else null
    Canvas(modifier) {
        val r = min(size.width, size.height) / 2f
        val c = center
        if (showTicks) drawTicks(c, r, style, tickColor)
        val t = frame?.value ?: ticking.toLocalTime()
        val seconds = t.second + if (gliding) t.nano / 1e9f else 0f
        val minutes = t.minute + seconds / 60f
        val hours = (t.hour % 12) + minutes / 60f
        hand(c, hours / 12f, r * 0.5f, r * 0.055f, handColor, shaded = shaded, r = r)
        hand(c, minutes / 60f, r * 0.78f, r * 0.045f, handColor, shaded = shaded, r = r)
        if (showSeconds) {
            hand(c, seconds / 60f, r * 0.86f, r * 0.016f, secondColor, tail = r * 0.14f, shaded = shaded, r = r)
            drawCircle(secondColor, r * 0.035f, c)
        } else {
            drawCircle(handColor, r * 0.045f, c)
        }
    }
}

private fun DrawScope.drawTicks(c: Offset, r: Float, style: DialStyle, color: Color) {
    val count = if (style == DialStyle.Minutes) 60 else 12
    for (i in 0 until count) {
        val major = style == DialStyle.Ticks || i % 5 == 0
        val a = 2 * PI * i / count - PI / 2
        val outer = r * 0.94f
        val inner = if (major) r * 0.78f else r * 0.87f
        drawLine(
            color.copy(alpha = if (major) color.alpha else color.alpha * 0.5f),
            Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner),
            Offset(c.x + cos(a).toFloat() * outer, c.y + sin(a).toFloat() * outer),
            strokeWidth = if (major) r * 0.03f else r * 0.012f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.hand(
    c: Offset,
    turns: Float,
    length: Float,
    width: Float,
    color: Color,
    tail: Float = 0f,
    shaded: Boolean = false,
    r: Float = 0f,
) {
    val a = 2 * PI * turns - PI / 2
    val dx = cos(a).toFloat()
    val dy = sin(a).toFloat()
    val start = Offset(c.x - dx * tail, c.y - dy * tail)
    val end = Offset(c.x + dx * length, c.y + dy * length)
    if (!shaded) {
        drawLine(color, start, end, strokeWidth = width, cap = StrokeCap.Round)
        return
    }
    // Schatten fällt nach rechts unten, als käme das Licht von oben links.
    val shadow = Offset(r * 0.012f, r * 0.022f)
    drawLine(Color.Black.copy(alpha = 0.22f), start + shadow, end + shadow, strokeWidth = width * 1.1f, cap = StrokeCap.Round)
    // Verlauf quer zum Zeiger: hell auf der Lichtseite, dunkler auf der Schattenseite.
    val across = Offset(-dy, dx) * (width / 2f)
    drawLine(
        Brush.linearGradient(listOf(lerp(color, Color.White, 0.35f), color, lerp(color, Color.Black, 0.25f)), c - across, c + across),
        start,
        end,
        strokeWidth = width,
        cap = StrokeCap.Round,
    )
}
