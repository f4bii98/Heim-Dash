package de.heimdash.ui.recipes

import de.heimdash.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.data.recipes.Attention
import de.heimdash.data.recipes.CookingPlan
import de.heimdash.data.recipes.Recipe
import de.heimdash.data.recipes.Resource
import de.heimdash.data.recipes.StepProgress
import java.time.LocalTime
import de.heimdash.ui.theme.Inter

private enum class Lane(@androidx.annotation.StringRes val labelRes: Int, val color: Color) {
    Hands(R.string.rec_lane_you, Color(0xFFFF7A6B)),
    Stove(R.string.rec_stove, Color(0xFF64D2FF)),
    Oven(R.string.rec_oven, Color(0xFFFF9F0A)),
    Rest(R.string.rec_lane_rest, Color(0xFFBF5AF2));

    val label: String get() = de.heimdash.ui.AppText.get(labelRes)
}

private data class Block(val stepId: String, val lane: Lane, val start: Int, val end: Int)

/**
 * Zeitplan als Spuren: Hände, Herd, Ofen, Ruhen. Erledigtes ist blass, [current] hervorgehoben. Mit [nowMinute]
 * gibt es den Jetzt-Strich und Uhrzeiten ab [startClock]; ohne sind es Minuten ab Beginn.
 */
@Composable
fun Timeline(
    recipe: Recipe,
    plan: CookingPlan,
    nowMinute: Int?,
    progress: Map<String, StepProgress>,
    modifier: Modifier = Modifier,
    current: String? = null,
    startClock: LocalTime? = null,
    onTap: (String) -> Unit = {},
) {
    val blocks = remember(plan, recipe) {
        plan.steps.flatMap { p ->
            val step = recipe.step(p.stepId) ?: return@flatMap emptyList()
            buildList {
                if (p.handsEnd > p.start) add(Block(p.stepId, Lane.Hands, p.start, p.handsEnd))
                val lane = when {
                    step.resource == Resource.Oven -> Lane.Oven
                    step.resource == Resource.Stove -> Lane.Stove
                    step.attention == Attention.Passive -> Lane.Rest
                    else -> null
                }
                if (lane != null && p.end > p.start) add(Block(p.stepId, lane, p.start, p.end))
            }
        }
    }
    val lanes = Lane.entries.filter { l -> blocks.any { it.lane == l } }
    val measurer = rememberTextMeasurer()
    val total = maxOf(plan.totalMinutes, (nowMinute ?: 0) + 1, 1)
    val laneHeight = 34.dp
    val height = laneHeight * lanes.size + 30.dp
    Canvas(
        modifier.fillMaxWidth().height(height).pointerInput(blocks, lanes, total) {
            detectTapGestures { pos ->
                val labelW = 64.dp.toPx()
                val lane = (pos.y / laneHeight.toPx()).toInt()
                if (lane !in lanes.indices || pos.x < labelW) return@detectTapGestures
                val minute = (pos.x - labelW) / (size.width - labelW) * total
                blocks.firstOrNull { it.lane == lanes[lane] && minute >= it.start - 0.5f && minute <= it.end + 0.5f }?.let { onTap(it.stepId) }
            }
        },
    ) {
        val labelW = 64.dp.toPx()
        val w = size.width - labelW
        val lh = laneHeight.toPx()
        fun x(minute: Float) = labelW + minute / total * w
        lanes.forEachIndexed { i, lane ->
            val y = i * lh
            drawText(measurer, lane.label, Offset(0f, y + lh / 2 - 10.sp.toPx()), TextStyle(fontFamily = Inter, fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.SemiBold))
            drawRoundRect(Color.White.copy(alpha = 0.05f), Offset(labelW, y + 5.dp.toPx()), Size(w, lh - 10.dp.toPx()), CornerRadius(8.dp.toPx()))
            blocks.filter { it.lane == lane }.forEach { b ->
                val done = progress[b.stepId] is StepProgress.Done
                val alpha = when {
                    done -> 0.28f
                    b.stepId == current -> 1f
                    else -> 0.72f
                }
                val left = x(b.start.toFloat())
                val right = maxOf(x(b.end.toFloat()), left + 4.dp.toPx())
                drawRoundRect(lane.color.copy(alpha = alpha), Offset(left, y + 5.dp.toPx()), Size(right - left - 1.dp.toPx(), lh - 10.dp.toPx()), CornerRadius(8.dp.toPx()))
                if (b.stepId == current) drawRoundRect(Color.White, Offset(left, y + 5.dp.toPx()), Size(right - left - 1.dp.toPx(), lh - 10.dp.toPx()), CornerRadius(8.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                val n = recipe.steps.indexOfFirst { it.id == b.stepId } + 1
                if (right - left > 22.dp.toPx()) drawText(measurer, "$n", Offset(left + 7.dp.toPx(), y + lh / 2 - 9.sp.toPx()), TextStyle(fontFamily = Inter, fontSize = 13.sp, color = Color.Black.copy(alpha = 0.75f), fontWeight = FontWeight.Bold))
            }
        }
        // Zeitachse
        val axisY = lanes.size * lh + 6.dp.toPx()
        val step = when { total <= 30 -> 5; total <= 90 -> 15; total <= 180 -> 30; else -> 60 }
        var m = 0
        while (m <= total) {
            val label = startClock?.plusMinutes(m.toLong())?.format(de.heimdash.data.recipes.RecipeHub.TimeFormat) ?: if (m == 0) de.heimdash.ui.AppText.get(R.string.rec_tl_start) else "+$m"
            drawText(measurer, label, Offset(x(m.toFloat()) - 12.dp.toPx(), axisY), TextStyle(fontFamily = Inter, fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f)))
            m += step
        }
        nowMinute?.let { now ->
            val nx = x(now.toFloat())
            drawLine(Color.White, Offset(nx, 0f), Offset(nx, lanes.size * lh), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        }
        val endX = x(plan.totalMinutes.toFloat())
        drawLine(Color(0xFF30D158), Offset(endX, 0f), Offset(endX, lanes.size * lh), 2.dp.toPx())
    }
}
