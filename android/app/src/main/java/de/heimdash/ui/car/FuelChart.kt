package de.heimdash.ui.car

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stamp = DateTimeFormatter.ofPattern("dd.MM. HH:mm").withZone(ZoneId.systemDefault())
private fun label(seconds: Long) = stamp.format(Instant.ofEpochSecond(seconds))

@Composable
internal fun FuelChart(result: StationResult, type: FuelType, modifier: Modifier) {
    var days by remember { mutableIntStateOf(1) }
    val sensor = result.station.sensors[type]
    val status = HomeAssistant.status
    var samples by remember(sensor, days) { mutableStateOf<List<FuelSample>?>(null) }
    var end by remember(sensor, days) { mutableLongStateOf(0L) }
    var error by remember(sensor, days) { mutableStateOf(false) }
    var cursor by remember(sensor, days) { mutableStateOf<Float?>(null) }
    LaunchedEffect(sensor, days, result.price, status) {
        if (sensor == null) { samples = emptyList(); return@LaunchedEffect }
        while (true) {
            val now = Instant.now().epochSecond
            try {
                samples = fuelHistory(sensor, now - days * 86400L, now)
                end = now
                error = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            delay(300000)
        }
    }
    Column(modifier.background(Color(0xFF16293B)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(type.label + " · €/l", color = Color.White, fontSize = 17.sp)
            FuelButton("24 h", days == 1) { days = 1 }
            FuelButton(stringResource(R.string.fuel_week), days == 7) { days = 7 }
        }
        val rows = samples.orEmpty()
        val priced = rows.filter { it.price != null }
        val low = priced.minByOrNull { it.price!! }
        if (low == null || error) {
            Text(when {
                error -> stringResource(R.string.fuel_failed)
                samples == null -> "…"
                else -> stringResource(R.string.fuel_no_history)
            }, color = Color.White)
            return@Column
        }
        val min = low.price!!
        val max = priced.maxOf { it.price!! }
        // Do not squeeze a newly connected station into the last pixels of a week.
        val start = maxOf(end - days * 86400L, minOf(priced.first().time, end - 60L))
        val time = cursor?.let { start + ((end - start) * it).toLong() }
        val value = time?.let { t -> rows.lastOrNull { it.time <= t }?.price }
        val until = rows.getOrNull(rows.indexOf(low) + 1)?.time ?: end
        Text(if (time != null) label(time) + "   " + (value?.let(::fuelPrice) ?: "–") + " €/l"
            else stringResource(R.string.fuel_min) + " " + fuelPrice(min) + "   ·   " + label(low.time) + " – " + label(until),
            color = Mint, fontSize = 15.sp)
        val delta = result.price?.let { kotlin.math.round((it - min) * 1000).toInt() }
        Text(stringResource(R.string.fuel_max) + " " + fuelPrice(max) +
            (delta?.takeIf { it >= 0 }?.let { "    ·    " + stringResource(R.string.fuel_delta, it / 10.0) } ?: ""),
            color = Color.White, fontSize = 14.sp)
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp).pointerInput(Unit) {
            detectTapGestures(onTap = { cursor = (it.x / size.width).coerceIn(0f, 1f) }, onDoubleTap = { cursor = null })
        }) {
            fun x(t: Long) = size.width * (t - start).toFloat() / (end - start)
            fun y(v: Double) = if (max == min) size.height / 2 else size.height * ((max - v) / (max - min)).toFloat()
            for (i in 0..4) {
                val h = size.height * i / 4
                drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, h), Offset(size.width, h))
            }
            rows.forEachIndexed { i, point ->
                val price = point.price ?: return@forEachIndexed
                val next = rows.getOrNull(i + 1)
                val to = x(next?.time ?: end)
                drawLine(Mint, Offset(x(point.time), y(price)), Offset(to, y(price)), 2.dp.toPx())
                next?.price?.let { drawLine(Mint, Offset(to, y(price)), Offset(to, y(it)), 2.dp.toPx()) }
            }
            drawCircle(Mint, 5.dp.toPx(), Offset(x(low.time), y(min)))
            time?.let { drawLine(Color.White, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label(start), color = Color.White, fontSize = 13.sp)
            if (cursor != null) Text(stringResource(R.string.fuel_reset), Modifier.clickable { cursor = null }, color = Mint)
            Text(label(end), color = Color.White, fontSize = 13.sp)
        }
    }
}
