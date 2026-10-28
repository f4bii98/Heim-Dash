package de.heimdash.ui.faces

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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.FaceColor
import de.heimdash.data.FaceFont
import de.heimdash.data.HomeState
import de.heimdash.data.WeatherService
import de.heimdash.data.faceDevices
import de.heimdash.ui.components.BackdropHost
import de.heimdash.data.MaxFaceCameras
import de.heimdash.ui.cameras.Camera
import de.heimdash.ui.cameras.CameraFeed
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.home.DeviceTile
import de.heimdash.ui.home.ThermostatTile
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import de.heimdash.ui.weather.WeatherGlyph
import de.heimdash.ui.weather.WeatherSky
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val longDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

// ---------------------------------------------------------------- Home-Mosaik

private data class Cell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1)

/**
 * Face mit fester Kachelgröße: Thermostat (2×2), Uhr, Kameras, Wetter, Datum und Lieblingsgeräte.
 * Die Spaltenzahl ergibt sich aus dem Seitenverhältnis, die Zeilen sind immer drei.
 * [selection] legt die Geräte fest (siehe [faceDevices]); was nicht mehr passt, bleibt weg.
 * [cameraIds] kommt aus der Face-Konfiguration: null heißt die erste Kamera, leer heißt keine.
 */
@Composable
fun ModularFace(
    home: HomeState,
    modifier: Modifier = Modifier,
    selection: List<String> = emptyList(),
    cameraIds: List<String>? = null,
    onOpenLevel: (String) -> Unit = {},
    onOpenCamera: (String) -> Unit = {},
) {
    val dimens = LocalDimens.current
    val now by rememberNow()
    BoxWithConstraints(modifier.fillMaxSize().padding(dimens.gutter), contentAlignment = Alignment.Center) {
        val gap = dimens.gap
        val rows = 3
        val header = 52.dp
        val cell = (maxHeight - gap * (rows - 1) - 24.dp - header) / rows
        val columns = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(3, 6)
        val cellW = min(cell, (maxWidth - gap * (columns - 1)) / columns)

        val occupied = Array(rows) { BooleanArray(columns) }
        fun take(c: Cell): Cell? {
            if (c.x + c.w > columns || c.y + c.h > rows) return null
            for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) if (occupied[yy][xx]) return null
            for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) occupied[yy][xx] = true
            return c
        }
        val (thermostat, favorites) = faceDevices(home.devices, selection)
        val thermoCell = thermostat?.let { take(Cell(0, 0, 2, 2)) }
        val clockCell = take(Cell(2, 0))
        val cameras = faceCameras(cameraIds)
        val firstCameraCell = cameras.firstOrNull()?.let { take(Cell(2, 1)) }
        val weatherCell = if (columns >= 5) take(Cell(3, 0, 2, 1)) else take(Cell(columns - 1, 0))
        val dateCell = if (columns >= 6) take(Cell(5, 0)) else null
        // Weitere Kameras rücken neben die erste, vor die Lieblingsgeräte: erst mittlere Reihe, dann unten, dann oben.
        val cameraCells = listOfNotNull(firstCameraCell) + buildList {
            for (yy in listOf(1, 2, 0)) for (xx in 0 until columns) if (!occupied[yy][xx]) add(Cell(xx, yy))
        }.take((cameras.size - 1).coerceAtLeast(0)).mapNotNull { take(it) }
        val favCells = buildList {
            for (yy in 0 until rows) for (xx in 0 until columns) if (!occupied[yy][xx]) add(Cell(xx, yy))
        }.zip(favorites)

        val gridWidth = cellW * columns + gap * (columns - 1)
        Column {
        // Datum und Uhrzeit über dem Mosaik, damit das Face auch als Uhr taugt
        Row(Modifier.width(gridWidth).height(header).padding(horizontal = 6.dp), verticalAlignment = Alignment.Top) {
            Text(
                now.format(longDate).uppercase(Locale.GERMAN),
                Modifier.weight(1f).padding(top = 6.dp),
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em,
                color = Color.White.copy(alpha = 0.9f),
            )
            Text(
                now.format(timeFormat),
                fontFamily = InterDisplay, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Box(Modifier.width(gridWidth).height(cell * rows + gap * (rows - 1))) {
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
            cameraCells.zip(cameras).forEach { (c, cam) ->
                Place(c) { CameraTile(cam, home, it, onClick = { onOpenCamera(cam.id) }) }
            }
            weatherCell?.let { c -> Place(c) { WeatherTile(wide = c.w > 1, modifier = it) } }
            dateCell?.let { c -> Place(c) { DateTile(it) } }
            favCells.forEach { (c, device) ->
                Place(c) {
                    DeviceTile(
                        device = device,
                        onToggle = { home.toggle(device.id) },
                        onOpenDetail = { if (device.kind.hasLevel) onOpenLevel(device.id) },
                        subtitle = home.roomName(device.roomId),
                        modifier = it,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ClockTile(modifier: Modifier) {
    val now by rememberNow()
    BoxWithConstraints(modifier.glass(RoundedCornerShape(LocalDimens.current.tileRadius)), contentAlignment = Alignment.Center) {
        // Wochentag und Tag im unteren Teil des Zifferblatts, wie eine Komplikation
        Text(
            now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix(".").uppercase(Locale.GERMAN) + " ${now.dayOfMonth}",
            Modifier.align(Alignment.BottomCenter).padding(bottom = maxHeight * 0.24f),
            fontSize = (maxWidth.value * 0.085f).sp, fontWeight = FontWeight.Bold, color = HdColors.Accent,
        )
        ClockDial(Modifier.fillMaxSize().padding(14.dp), showSeconds = true)
    }
}

/** Kameras des Home-Faces nach [ids]; unbekannte (etwa in Home Assistant gelöschte) fallen still heraus. */
@Composable
private fun faceCameras(ids: List<String>?): List<Camera> {
    val all = cameraList()
    return if (ids == null) all.take(1) else ids.mapNotNull { id -> all.firstOrNull { it.id == id } }.take(MaxFaceCameras)
}

/** Bild einer Kamera; Antippen öffnet die Vollansicht mit Kurzbefehlen. */
@Composable
private fun CameraTile(camera: Camera, home: HomeState, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.pressable(pressedScale = 0.96f, onClick = onClick).clip(RoundedCornerShape(LocalDimens.current.tileRadius))) {
        CameraFeed(camera, home, Modifier.fillMaxSize(), showStamp = false)
        Text(
            camera.name,
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))))
                .padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 12.dp),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Echte Kameras zeigen Laden und Offline selbst; der rote Punkt gehört zum gemalten Demo-Bild.
        if (!camera.isHomeAssistant) Box(
            Modifier.align(Alignment.TopStart).padding(10.dp).size(10.dp).clip(CircleShape).background(Color(0xFFFF3B30)),
        )
    }
}

@Composable
private fun WeatherTile(wide: Boolean, modifier: Modifier) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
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
fun DigitalFace(modifier: Modifier = Modifier, color: FaceColor? = null, font: FaceFont = FaceFont.Standard) {
    val now by rememberNow()
    val dimens = LocalDimens.current
    val digits = color?.base ?: Color.White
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
            color = lerp(digits, Color.White, 0.4f).copy(alpha = 0.85f),
        )
        Text(
            now.format(timeFormat),
            fontFamily = font.family(),
            fontWeight = font.weight(FontWeight.SemiBold),
            fontSize = dimens.clockSize,
            letterSpacing = (-0.03).em,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            color = digits,
        )
    }
}

// ---------------------------------------------------------------- Analoguhr mit großen Ziffern

@Composable
fun AnalogFace(modifier: Modifier = Modifier, color: FaceColor? = null, style: Int = 0) {
    val ink = color?.ink ?: Color(0xFF10261A)
    Box(modifier.fillMaxSize().background(color?.base ?: Color(0xFF3E9B66)), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.padding(vertical = 28.dp).fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val second = if (color == null) Color(0xFFFFE066) else Color.White
            when (style) {
                // Ziffern: die vier großen Zahlen ragen ins Zifferblatt
                0 -> {
                    val numeral = (maxWidth.value * 0.27f).sp
                    @Composable
                    fun Numeral(text: String, align: Alignment) = Text(
                        text, Modifier.align(align), fontFamily = InterDisplay, fontWeight = FontWeight.Medium,
                        fontSize = numeral, color = ink, lineHeight = numeral,
                    )
                    Numeral("12", Alignment.TopCenter)
                    Numeral("6", Alignment.BottomCenter)
                    Numeral("9", Alignment.CenterStart)
                    Numeral("3", Alignment.CenterEnd)
                    ClockDial(Modifier.fillMaxSize(), showTicks = false, handColor = Color.White, secondColor = second)
                }
                // Striche: Minutenteilung wie eine klassische Bahnhofsuhr
                1 -> ClockDial(Modifier.fillMaxSize(), style = DialStyle.Minutes, tickColor = ink, handColor = Color.White, secondColor = second)
                // Minimal: nur vier Punkte und die Zeiger
                else -> {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2 * 0.9f
                        for (i in 0 until 4) {
                            val a = i * Math.PI / 2
                            drawCircle(ink, r * 0.04f, center + Offset((kotlin.math.cos(a) * r).toFloat(), (kotlin.math.sin(a) * r).toFloat()))
                        }
                    }
                    ClockDial(Modifier.fillMaxSize(0.92f), showTicks = false, handColor = Color.White, secondColor = second)
                }
            }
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
    val now by rememberNow()
    val weather = WeatherService.current(now)
    Box(modifier.fillMaxSize()) {
        // Der Himmel folgt Wetter und Tageszeit: Wolken ziehen, Regen fällt, nachts funkeln Sterne.
        WeatherSky(weather.condition, weather.night)
        Text(now.format(timeFormat), Modifier.align(Alignment.TopEnd).padding(28.dp), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(weather.location, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
            Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.Thin, fontSize = 150.sp, lineHeight = 150.sp)
            Text(weather.condition.label, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            Text("H: ${weather.high}°   T: ${weather.low}°", fontSize = 24.sp, fontWeight = FontWeight.Medium)
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(28.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(32.dp), Color.Black.copy(alpha = 0.16f), useBackdrop = false)
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            WeatherStat(R.drawable.ic_wb_twilight, weather.sunset.format(timeFormat), "Sonnenuntergang")
            WeatherStat(R.drawable.ic_air, "${weather.windSpeed} km/h", "Wind")
            WeatherStat(R.drawable.ic_water_drop, "${weather.humidity} %", "Feuchte")
            WeatherStat(R.drawable.ic_eco, "${weather.airQuality}", "Luftqualität")
        }
        if (WeatherService.isDemo) Text("Demo-Daten", Modifier.align(Alignment.TopStart).padding(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f))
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
    HeimDashTheme {
        BackdropHost(rememberBackdrop(), Modifier.fillMaxSize()) {
            ModularFace(HomeState())
        }
    }
}

@Preview(name = "Kalender", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CalendarFacePreview() {
    HeimDashTheme { CalendarFace() }
}
