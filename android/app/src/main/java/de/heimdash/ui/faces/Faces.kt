package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.SquircleShape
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.FaceColor
import de.heimdash.data.FaceFont
import de.heimdash.data.WeatherService
import de.heimdash.ui.components.glass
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
import de.heimdash.ui.theme.Inter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val longDate get() = de.heimdash.ui.AppFormat.date("EEEEdMMMM")

// ---------------------------------------------------------------- Digitaluhr

/**
 * Unterer Abstand für die Inhalte der Faces, solange die Schneewehe der Weihnachtszeit unten liegt (siehe
 * [de.heimdash.ui.seasonal.faceSnowInset]). Hintergründe reichen weiter bis zum Rand, nur Uhr, Datum und Kacheln rücken hoch.
 */
val LocalFaceSnowInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
fun DigitalFace(modifier: Modifier = Modifier, color: FaceColor? = null, font: FaceFont = FaceFont.Standard) {
    val now by rememberNow()
    val snow = LocalFaceSnowInset.current
    val dimens = LocalDimens.current
    val digits = color?.base ?: Color.White
    Column(
        modifier.fillMaxSize().padding(bottom = snow),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            now.format(longDate).uppercase(Locale.getDefault()),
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
            style = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
            color = digits,
        )
    }
}

// ---------------------------------------------------------------- Analoguhr mit großen Ziffern

@Composable
fun AnalogFace(modifier: Modifier = Modifier, color: FaceColor? = null, style: Int = 0) {
    val ink = color?.ink ?: Color(0xFF10261A)
    Box(modifier.fillMaxSize().background(color?.base ?: Color(0xFF3E9B66)).padding(bottom = LocalFaceSnowInset.current), contentAlignment = Alignment.Center) {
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
            now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(Locale.getDefault()).removeSuffix(".") + " ${now.dayOfMonth}",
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
    val snow = LocalFaceSnowInset.current
    Box(modifier.fillMaxSize()) {
        // Der Himmel folgt Wetter und Tageszeit: Wolken ziehen, Regen fällt, nachts funkeln Sterne.
        WeatherSky(weather.condition, weather.night)
        Text(now.format(timeFormat), Modifier.align(Alignment.TopEnd).padding(28.dp), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 120.dp + snow),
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
                .padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 28.dp + snow)
                .fillMaxWidth()
                .glass(SquircleShape(32.dp), Color.Black.copy(alpha = 0.16f), useBackdrop = false)
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            WeatherStat(R.drawable.ic_wb_twilight, weather.sunset.format(timeFormat), stringResource(R.string.face_sunset))
            WeatherStat(R.drawable.ic_air, "${weather.windSpeed} km/h", stringResource(R.string.face_wind))
            WeatherStat(R.drawable.ic_water_drop, "${weather.humidity} %", stringResource(R.string.face_humidity))
            WeatherStat(R.drawable.ic_eco, "${weather.airQuality}", stringResource(R.string.face_air_quality))
        }
        if (WeatherService.isDemo) Text(stringResource(R.string.face_demo_data), Modifier.align(Alignment.TopStart).padding(28.dp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f))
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
    Box(modifier.fillMaxSize().background(Color(0xFFF7F6F3)).padding(horizontal = 56.dp, vertical = 36.dp).padding(bottom = LocalFaceSnowInset.current)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    today.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " ${today.year}",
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
            // Nur so viele Wochen, wie der Monat braucht: eine sechste Zeile ganz im Folgemonat fällt weg.
            val weeks = ((first.lengthOfMonth() + first.dayOfWeek.value - 1) + 6) / 7
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                for (week in 0 until weeks) {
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

@Preview(name = "Kalender", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CalendarFacePreview() {
    HeimDashTheme { CalendarFace() }
}
