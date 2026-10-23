package de.homedash.ui.faces

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.DeviceKind
import de.homedash.data.HomeState
import de.homedash.data.demoWeather
import de.homedash.ui.components.BackdropHost
import de.homedash.ui.components.glass
import de.homedash.ui.components.rememberBackdrop
import de.homedash.ui.home.DeviceTile
import de.homedash.ui.home.ThermostatTile
import de.homedash.ui.theme.HdColors
import de.homedash.ui.theme.HomeDashTheme
import de.homedash.ui.theme.InterDisplay
import de.homedash.ui.theme.LocalDimens
import de.homedash.ui.weather.WeatherGlyph
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val longDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

// ---------------------------------------------------------------- Home-Mosaik

private data class Cell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1)

/**
 * Face mit fester Kachelgröße: Thermostat (2×2), Uhr, Kamera, Wetter, Datum und Lieblingsgeräte.
 * Die Spaltenzahl ergibt sich aus dem Seitenverhältnis, die Zeilen sind immer drei.
 */
@Composable
fun ModularFace(home: HomeState, modifier: Modifier = Modifier) {
    val dimens = LocalDimens.current
    BoxWithConstraints(modifier.fillMaxSize().padding(dimens.gutter), contentAlignment = Alignment.Center) {
        val gap = dimens.gap
        val rows = 3
        val cell = (maxHeight - gap * (rows - 1) - 24.dp) / rows
        val columns = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(3, 6)
        val cellW = min(cell, (maxWidth - gap * (columns - 1)) / columns)

        val occupied = Array(rows) { BooleanArray(columns) }
        fun take(c: Cell): Cell? {
            if (c.x + c.w > columns || c.y + c.h > rows) return null
            for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) if (occupied[yy][xx]) return null
            for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) occupied[yy][xx] = true
            return c
        }
        val thermostat = home.devices.firstOrNull { it.kind == DeviceKind.Climate && it.favorite }
        val thermoCell = thermostat?.let { take(Cell(0, 0, 2, 2)) }
        val clockCell = take(Cell(2, 0))
        val cameraCell = take(Cell(2, 1))
        val weatherCell = if (columns >= 5) take(Cell(3, 0, 2, 1)) else take(Cell(columns - 1, 0))
        val dateCell = if (columns >= 6) take(Cell(5, 0)) else null
        val favorites = home.devices.filter { it.favorite && it.kind != DeviceKind.Climate }
        val favCells = buildList {
            for (yy in 0 until rows) for (xx in 0 until columns) if (!occupied[yy][xx]) add(Cell(xx, yy))
        }.zip(favorites)

        Box(Modifier.width(cellW * columns + gap * (columns - 1)).height(cell * rows + gap * (rows - 1))) {
            @Composable
            fun Place(c: Cell, content: @Composable (Modifier) -> Unit) {
                content(
                    Modifier
                        .offset(x = (cellW + gap) * c.x, y = (cell + gap) * c.y)
                        .size(width = cellW * c.w + gap * (c.w - 1), height = cell * c.h + gap * (c.h - 1)),
                )
            }
            if (thermostat != null && thermoCell != null) Place(thermoCell) {
                ThermostatTile(
                    device = thermostat,
                    roomName = home.roomName(thermostat.roomId),
                    onAdjust = { d -> home.adjustTarget(thermostat.id, d) },
                    onToggle = { home.toggle(thermostat.id) },
                    modifier = it,
                )
            }
            clockCell?.let { c -> Place(c) { ClockTile(it) } }
            cameraCell?.let { c -> Place(c) { CameraTile("Haustür", it) } }
            weatherCell?.let { c -> Place(c) { WeatherTile(wide = c.w > 1, modifier = it) } }
            dateCell?.let { c -> Place(c) { DateTile(it) } }
            favCells.forEach { (c, device) ->
                Place(c) {
                    DeviceTile(
                        device = device,
                        onToggle = { home.toggle(device.id) },
                        onOpenDetail = {},
                        subtitle = home.roomName(device.roomId),
                        modifier = it,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClockTile(modifier: Modifier) {
    Box(modifier.glass(RoundedCornerShape(LocalDimens.current.tileRadius)), contentAlignment = Alignment.Center) {
        ClockDial(Modifier.fillMaxSize().padding(14.dp), showSeconds = true)
    }
}

/** Platzhalter, bis Kamerabilder aus Home Assistant kommen. */
@Composable
private fun CameraTile(name: String, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(LocalDimens.current.tileRadius))) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFC49482), Color(0xFF9A7468))))
            val w = size.width
            val h = size.height
            drawPath(Path().apply {
                moveTo(0f, h * 0.62f); lineTo(w * 0.28f, h * 0.42f); lineTo(w * 0.5f, h * 0.58f)
                lineTo(w * 0.78f, h * 0.34f); lineTo(w, h * 0.5f); lineTo(w, h); lineTo(0f, h); close()
            }, Color(0xFF5E463F))
            drawRect(Color(0xFF2D2724), topLeft = Offset(0f, h * 0.72f), size = Size(w, h * 0.28f))
        }
        Text(name, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Box(
            Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 8.dp, vertical = 3.dp),
        ) { Text("DEMO", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun WeatherTile(wide: Boolean, modifier: Modifier) {
    val now by rememberNow()
    val weather = demoWeather(now)
    Box(modifier.glass(RoundedCornerShape(LocalDimens.current.tileRadius)).padding(20.dp)) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text("Zuhause", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.Light, fontSize = if (wide) 64.sp else 48.sp, letterSpacing = (-0.02).em)
        }
        if (wide) {
            WeatherGlyph(weather.condition, weather.night, Modifier.align(Alignment.TopEnd).size(44.dp))
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(weather.condition.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = 15.sp, color = HdColors.TextSecondary)
        }
    }
}

@Composable
private fun DateTile(modifier: Modifier) {
    val now by rememberNow()
    Column(
        modifier.glass(RoundedCornerShape(LocalDimens.current.tileRadius)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            Text(now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(now.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = HdColors.TextSecondary)
        }
        Text("${now.dayOfMonth}", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 64.sp)
    }
}

// ---------------------------------------------------------------- Digitaluhr

@Composable
fun DigitalFace(modifier: Modifier = Modifier) {
    val now by rememberNow()
    val dimens = LocalDimens.current
    Column(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            now.format(longDate).uppercase(Locale.GERMAN),
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.12.em,
            color = Color.White.copy(alpha = 0.85f),
        )
        Text(
            now.format(timeFormat),
            fontFamily = InterDisplay,
            fontWeight = FontWeight.SemiBold,
            fontSize = dimens.clockSize,
            letterSpacing = (-0.03).em,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            color = Color.White,
        )
    }
}

// ---------------------------------------------------------------- Analoguhr mit großen Ziffern

@Composable
fun AnalogFace(modifier: Modifier = Modifier) {
    val ink = Color(0xFF10261A)
    Box(modifier.fillMaxSize().background(Color(0xFF3E9B66)), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.padding(vertical = 28.dp).fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val numeral = (maxWidth.value * 0.27f).sp
            val style = Modifier.padding(0.dp)
            Text("12", style.align(Alignment.TopCenter), fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = numeral, color = ink, lineHeight = numeral)
            Text("6", style.align(Alignment.BottomCenter), fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = numeral, color = ink, lineHeight = numeral)
            Text("9", style.align(Alignment.CenterStart), fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = numeral, color = ink, lineHeight = numeral)
            Text("3", style.align(Alignment.CenterEnd), fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = numeral, color = ink, lineHeight = numeral)
            ClockDial(Modifier.fillMaxSize(), showTicks = false, handColor = Color.White, secondColor = Color(0xFFFFE066))
        }
        val now by rememberNow()
        Text(
            now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).uppercase(Locale.GERMAN).removeSuffix(".") + " ${now.dayOfMonth}",
            Modifier.align(Alignment.BottomStart).padding(32.dp),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
        )
    }
}

// ---------------------------------------------------------------- Wetter

@Composable
fun WeatherFace(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3C7BD0), Color(0xFF6FA6E3), Color(0xFF8DBBEB))))) {
        // Wolken: weiche, weiße Ellipsen. Einmal gezeichnet und vom System als Layer gecacht.
        Canvas(Modifier.fillMaxSize().blur(36.dp)) {
            val w = size.width
            val h = size.height
            drawCircle(Color.White.copy(alpha = 0.55f), w * 0.16f, Offset(w * 0.18f, h * 0.2f))
            drawCircle(Color.White.copy(alpha = 0.6f), w * 0.2f, Offset(w * 0.42f, h * 0.12f))
            drawCircle(Color.White.copy(alpha = 0.5f), w * 0.18f, Offset(w * 0.7f, h * 0.2f))
            drawCircle(Color.White.copy(alpha = 0.45f), w * 0.14f, Offset(w * 0.92f, h * 0.1f))
            drawCircle(Color(0xFFFFF4D6).copy(alpha = 0.7f), w * 0.06f, Offset(w * 0.3f, h * 0.05f))
        }
        val now by rememberNow()
        val weather = demoWeather(now)
        Text(now.format(timeFormat), Modifier.align(Alignment.TopEnd).padding(28.dp), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Zuhause", fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
            Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.Thin, fontSize = 150.sp, lineHeight = 150.sp)
            Text(weather.condition.label, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            Text("H: ${weather.high}°   T: ${weather.low}°", fontSize = 24.sp, fontWeight = FontWeight.Medium)
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(28.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(32.dp), Color(0x332B5FA8), useBackdrop = false)
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            WeatherStat(R.drawable.ic_wb_twilight, "18:12", "Sonnenuntergang")
            WeatherStat(R.drawable.ic_air, "12 km/h", "Wind")
            WeatherStat(R.drawable.ic_water_drop, "76 %", "Feuchte")
            WeatherStat(R.drawable.ic_eco, "21", "Luftqualität")
        }
        Text("Demo-Daten", Modifier.align(Alignment.TopStart).padding(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun WeatherStat(icon: Int, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(6.dp))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(label, fontSize = 15.sp, color = Color.White.copy(alpha = 0.8f))
    }
}

// ---------------------------------------------------------------- Kalender

@Composable
fun CalendarFace(modifier: Modifier = Modifier) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val red = HdColors.Accent
    val ink = Color(0xFF1D2B53)
    Box(modifier.fillMaxSize().background(Color(0xFFF7F6F3)).padding(horizontal = 56.dp, vertical = 36.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    today.month.getDisplayName(TextStyle.FULL, Locale.GERMAN) + " ${today.year}",
                    color = red, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                Text(now.format(timeFormat), color = red, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(20.dp))
            val first = today.withDayOfMonth(1)
            val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
            val weekdays = listOf("M", "D", "M", "D", "F", "S", "S")
            Row(Modifier.fillMaxWidth()) {
                weekdays.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                for (week in 0 until 6) {
                    Row(Modifier.fillMaxWidth()) {
                        for (d in 0 until 7) {
                            val day = start.plusDays((week * 7 + d).toLong())
                            DayCell(day, today, ink, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, today: LocalDate, ink: Color, modifier: Modifier) {
    val inMonth = day.month == today.month
    val isToday = day == today
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(if (isToday) ink else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${day.dayOfMonth}",
                fontSize = 26.sp,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    isToday -> Color.White
                    inMonth -> ink
                    else -> ink.copy(alpha = 0.3f)
                },
            )
        }
    }
}

@Preview(name = "Home-Mosaik", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun ModularFacePreview() {
    HomeDashTheme {
        BackdropHost(rememberBackdrop(), Modifier.fillMaxSize()) {
            ModularFace(HomeState())
        }
    }
}

@Preview(name = "Kalender", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CalendarFacePreview() {
    HomeDashTheme { CalendarFace() }
}
