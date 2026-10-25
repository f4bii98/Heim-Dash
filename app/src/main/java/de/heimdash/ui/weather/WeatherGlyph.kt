package de.heimdash.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import de.heimdash.data.Condition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SunYellow = Color(0xFFFFD43B)
private val CloudWhite = Color(0xFFF2F5FA)
private val CloudGrey = Color(0xFFC9D1DC)
private val RainBlue = Color(0xFF4CC3FF)
private val BoltYellow = Color(0xFFFFCC1F)

/**
 * Mehrfarbige Wetter-Symbole, selbst gezeichnet: gelbe Sonne, weiße Wolken, blaue Tropfen.
 * Eigene Gestaltung im Stil der bekannten Wetter-Apps, keine fremden Grafiken.
 */
@Composable
fun WeatherGlyph(condition: Condition, night: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        translate((size.width - s) / 2f, (size.height - s) / 2f) {
            when (condition) {
                Condition.Clear -> if (night) moon(Offset(s * 0.5f, s * 0.5f), s * 0.34f) else sun(Offset(s * 0.5f, s * 0.5f), s * 0.2f, s * 0.42f)
                Condition.PartlyCloudy -> {
                    if (night) moon(Offset(s * 0.64f, s * 0.36f), s * 0.24f) else sun(Offset(s * 0.64f, s * 0.36f), s * 0.15f, s * 0.31f)
                    cloud(Rect(s * 0.04f, s * 0.36f, s * 0.8f, s * 0.86f), CloudWhite)
                }
                Condition.Cloudy -> {
                    cloud(Rect(s * 0.3f, s * 0.14f, s * 0.98f, s * 0.6f), CloudGrey)
                    cloud(Rect(s * 0.02f, s * 0.3f, s * 0.86f, s * 0.86f), CloudWhite)
                }
                Condition.Fog -> {
                    cloud(Rect(s * 0.1f, s * 0.08f, s * 0.9f, s * 0.6f), CloudWhite)
                    val stroke = s * 0.07f
                    drawLine(CloudGrey, Offset(s * 0.12f, s * 0.72f), Offset(s * 0.88f, s * 0.72f), stroke, StrokeCap.Round)
                    drawLine(CloudGrey, Offset(s * 0.22f, s * 0.88f), Offset(s * 0.78f, s * 0.88f), stroke, StrokeCap.Round)
                }
                Condition.Drizzle -> {
                    cloud(Rect(s * 0.06f, s * 0.06f, s * 0.94f, s * 0.62f), CloudWhite)
                    listOf(0.3f to 0.74f, 0.5f to 0.84f, 0.7f to 0.74f, 0.4f to 0.94f, 0.6f to 0.94f).forEach { (x, y) ->
                        drawCircle(RainBlue, s * 0.045f, Offset(s * x, s * y))
                    }
                }
                Condition.Rain, Condition.HeavyRain -> {
                    cloud(Rect(s * 0.06f, s * 0.04f, s * 0.94f, s * 0.6f), CloudWhite)
                    val xs = if (condition == Condition.HeavyRain) listOf(0.24f, 0.4f, 0.56f, 0.72f) else listOf(0.3f, 0.5f, 0.7f)
                    xs.forEach { x -> drop(Offset(s * x, s * 0.7f), s * 0.24f, s * 0.07f) }
                }
                Condition.Thunder -> {
                    cloud(Rect(s * 0.06f, s * 0.04f, s * 0.94f, s * 0.6f), CloudGrey)
                    val bolt = Path().apply {
                        moveTo(s * 0.54f, s * 0.5f)
                        lineTo(s * 0.36f, s * 0.76f)
                        lineTo(s * 0.5f, s * 0.76f)
                        lineTo(s * 0.42f, s * 0.98f)
                        lineTo(s * 0.68f, s * 0.66f)
                        lineTo(s * 0.54f, s * 0.66f)
                        lineTo(s * 0.62f, s * 0.5f)
                        close()
                    }
                    drawPath(bolt, BoltYellow)
                }
                Condition.Snow -> {
                    cloud(Rect(s * 0.06f, s * 0.04f, s * 0.94f, s * 0.6f), CloudWhite)
                    listOf(0.3f to 0.76f, 0.5f to 0.9f, 0.7f to 0.76f).forEach { (x, y) -> flake(Offset(s * x, s * y), s * 0.08f) }
                }
            }
        }
    }
}

/** Sonnenauf- oder -untergang: halbe Sonne über dem Horizont, Pfeil nach oben oder unten. */
@Composable
fun SunEventGlyph(rise: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        translate((size.width - s) / 2f, (size.height - s) / 2f) {
            val horizon = s * 0.72f
            val c = Offset(s * 0.5f, horizon)
            clipHalf(horizon) { sun(c, s * 0.2f, s * 0.4f) }
            drawLine(Color.White, Offset(s * 0.06f, horizon), Offset(s * 0.94f, horizon), s * 0.06f, StrokeCap.Round)
            val ax = s * 0.5f
            val (from, to) = if (rise) s * 0.24f to s * 0.04f else s * 0.04f to s * 0.24f
            val stroke = s * 0.06f
            drawLine(Color.White, Offset(ax, from), Offset(ax, to), stroke, StrokeCap.Round)
            drawLine(Color.White, Offset(ax - s * 0.08f, to + (from - to).sign() * s * 0.08f), Offset(ax, to), stroke, StrokeCap.Round)
            drawLine(Color.White, Offset(ax + s * 0.08f, to + (from - to).sign() * s * 0.08f), Offset(ax, to), stroke, StrokeCap.Round)
        }
    }
}

private fun Float.sign() = if (this >= 0f) 1f else -1f

private inline fun DrawScope.clipHalf(horizon: Float, block: DrawScope.() -> Unit) =
    clipRect(bottom = horizon - size.minDimension * 0.06f, block = block)

private fun DrawScope.sun(center: Offset, radius: Float, rayEnd: Float) {
    val rayStart = radius * 1.4f
    repeat(8) { i ->
        val a = i * PI.toFloat() / 4f
        val dir = Offset(cos(a), sin(a))
        drawLine(SunYellow, center + dir * rayStart, center + dir * rayEnd, radius * 0.32f, StrokeCap.Round)
    }
    drawCircle(SunYellow, radius, center)
}

private fun DrawScope.moon(center: Offset, radius: Float) {
    val full = Path().apply { addOval(Rect(center, radius)) }
    val cut = Path().apply { addOval(Rect(center + Offset(radius * 0.55f, -radius * 0.45f), radius * 0.9f)) }
    drawPath(Path.combine(PathOperation.Difference, full, cut), Color(0xFFF4F1E4))
}

/** Wolke aus drei Kreisen und einem abgerundeten Sockel, eingepasst in [box]. */
private fun DrawScope.cloud(box: Rect, color: Color) {
    val w = box.width
    val h = box.height
    val base = RoundRect(box.left, box.top + h * 0.52f, box.right, box.bottom, CornerRadius(h * 0.24f))
    drawPath(Path().apply { addRoundRect(base) }, color)
    drawCircle(color, h * 0.3f, Offset(box.left + w * 0.28f, box.top + h * 0.56f))
    drawCircle(color, h * 0.42f, Offset(box.left + w * 0.55f, box.top + h * 0.44f))
    drawCircle(color, h * 0.26f, Offset(box.left + w * 0.78f, box.top + h * 0.62f))
}

private fun DrawScope.drop(top: Offset, length: Float, width: Float) {
    drawLine(RainBlue, top, top + Offset(-length * 0.3f, length), width, StrokeCap.Round)
}

private fun DrawScope.flake(center: Offset, radius: Float) {
    repeat(3) { i ->
        val a = i * PI.toFloat() / 3f + PI.toFloat() / 2f
        val d = Offset(cos(a), sin(a)) * radius
        drawLine(Color.White, center - d, center + d, radius * 0.4f, StrokeCap.Round)
    }
}
