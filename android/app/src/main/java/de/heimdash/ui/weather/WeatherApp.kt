package de.heimdash.ui.weather

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt
import de.heimdash.ui.components.softEdges
import de.heimdash.ui.components.EdgeBackground
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.layout.layout
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import de.heimdash.ui.components.SquircleShape
import de.heimdash.data.WeatherGap
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Condition
import de.heimdash.data.DayForecast
import de.heimdash.data.HourEntry
import de.heimdash.data.WeatherReport
import de.heimdash.data.airQualityLabel
import de.heimdash.data.WeatherService
import de.heimdash.data.at
import de.heimdash.data.WeatherSource
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalUriHandler
import de.heimdash.data.uvLabel
import de.heimdash.data.windDirection
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import de.heimdash.ui.theme.Inter

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val PrecipBlue = Color(0xFF7FD6FF)
private val Secondary = Color.White.copy(alpha = 0.6f)
private val headerShadow = Shadow(Color.Black.copy(alpha = 0.18f), Offset(0f, 1f), 8f)

/**
 * Wetter-App nach dem Vorbild der bekannten Wetter-Apps: Himmel als Hintergrund, großer Kopf mit Ort und
 * Temperatur, der beim Scrollen zu einer Zeile schrumpft, darunter Stundenleiste, 10-Tage-Liste und Info-Kacheln.
 * Auf breiten Bildschirmen stehen Vorhersagen links und Kacheln rechts.
 */
@Composable
fun WeatherApp(modifier: Modifier = Modifier) {
    val now by rememberNow()
    // Nach einem anderen Ort gefragt: dessen Wetter, sonst das eigene.
    val report = WeatherService.visit?.at(now) ?: WeatherService.current(now)
    val gaps = WeatherService.shownGaps
    val sky = skyFor(report.condition, report.night)
    val dimens = LocalDimens.current
    val density = LocalDensity.current
    val maxHeader = with(density) { 250.dp.toPx() }
    val minHeader = with(density) { 96.dp.toPx() }
    val fadePx = with(density) { 44.dp.toPx() }
    val scroll = rememberScrollState()
    // Der Kopf schrumpft mit dem Scrollen, der Inhalt läuft darunter weich in den Himmel aus.
    val header = { (maxHeader - scroll.value).coerceAtLeast(minHeader) }
    val progress = { (maxHeader - header()) / (maxHeader - minHeader) }

    val scene = rememberWeatherScene(report.condition, report.night)
    // Wie weit der Inhalt den Kopf schon verdeckt; dort zeichnet die Szene ihre Partikel noch einmal darüber.
    val covered = { (scroll.value / with(density) { 24.dp.toPx() }).coerceIn(0f, 1f) }

    Box(modifier.fillMaxSize()) {
        WeatherSky(scene)
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .softEdges(
                    // Bis zur Unterkante des Kopfs ist der Inhalt ganz verdeckt und läuft erst darunter aus,
                    // damit er nie halb durchscheinend unter Temperatur und Zustand liegt.
                    top = { header() + fadePx },
                    background = EdgeBackground.Custom { with(scene) { drawSkyAgain() } },
                    fade = 44.dp,
                    bottom = 28.dp,
                    // In Ruhe liegt nichts unter dem Kopf; dann bleiben auch Wolken und Regen dort sichtbar.
                    strength = covered,
                ),
        ) {
            val wide = maxWidth >= 840.dp
            val gap = 14.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = dimens.gutter)
                    .padding(top = 250.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                if (wide) {
                    // Die breiten Kacheln (Luftqualität, Wind) stehen links unter den Vorhersagen, damit beide
                    // Spalten etwa gleich lang sind und links beim Scrollen keine leere Fläche bleibt.
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                            HourlyCard(report, sky)
                            DailyCard(report, sky)
                            WideTiles(report, gaps, sky)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                            SquareTiles(report, gaps, sky, now, gap)
                        }
                    }
                } else {
                    HourlyCard(report, sky)
                    DailyCard(report, sky)
                    WideTiles(report, gaps, sky)
                    SquareTiles(report, gaps, sky, now, gap)
                }
                SourceNote()
            }
        }
        // Regen, Schnee und Blitze laufen auch über dem Kopf weiter, wenn der Inhalt darunter verdeckt ist.
        Canvas(Modifier.fillMaxSize()) {
            val c = covered()
            if (c > 0f) clipRect(bottom = header()) {
                with(scene) {
                    drawBolt(c)
                    drawParticles(c)
                }
            }
        }
        Header(
            report, progress,
            Modifier.layout { measurable, constraints ->
                val h = header().roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                layout(placeable.width, h) { placeable.place(0, 0) }
            },
        )
    }
}

@Composable
private fun Header(report: WeatherReport, progress: () -> Float, modifier: Modifier) {
    val shadow = TextStyle(fontFamily = Inter, shadow = headerShadow)
    Box(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            // Die Unterkante schneidet den Text nicht hart ab, sondern lässt ihn weich ausblenden; eingeklappt
            // bleibt die kurze Zeile voll stehen.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val rest = 1f - ((progress() - 0.75f) * 4f).coerceIn(0f, 1f)
                if (rest > 0f) {
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - rest)), startY = size.height - 24.dp.toPx(), endY = size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(report.location, style = shadow, fontSize = 34.sp, fontWeight = FontWeight.Medium)
            Box(contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.graphicsLayer { alpha = (1f - progress() * 1.8f).coerceIn(0f, 1f) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "${report.temp}°",
                        Modifier.padding(start = 24.dp),
                        style = shadow,
                        fontFamily = InterDisplay,
                        fontWeight = FontWeight.Thin,
                        fontSize = 104.sp,
                        lineHeight = 108.sp,
                    )
                    Text(report.condition.label, style = shadow, fontSize = 21.sp, fontWeight = FontWeight.Medium)
                    Text("H: ${report.high}°   T: ${report.low}°", style = shadow, fontSize = 21.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    "${report.temp}°  |  ${report.condition.label}",
                    Modifier.graphicsLayer { alpha = ((progress() - 0.5f) * 2f).coerceIn(0f, 1f) },
                    style = shadow,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Karten

@Composable
private fun WeatherCard(
    sky: Sky,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(SquircleShape(24.dp))
            .background(sky.card)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(painterResource(icon), null, tint = Secondary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(title.uppercase(Locale.getDefault()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.03.em, color = Secondary)
            }
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
private fun Divider(sky: Sky, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(sky.divider))
}

@Composable
private fun HourlyCard(report: WeatherReport, sky: Sky) {
    WeatherCard(sky) {
        Text(report.summary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Divider(sky)
        Spacer(Modifier.height(4.dp))
        val list = rememberLazyListState()
        // Rechts (und nach dem Scrollen links) laufen die Stunden weich aus, statt hart abgeschnitten zu werden.
        LazyRow(
            Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = 36.dp.toPx()
                    if (list.canScrollForward) {
                        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width), blendMode = BlendMode.DstIn)
                    }
                    if (list.canScrollBackward) {
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade), blendMode = BlendMode.DstIn)
                    }
                },
            state = list,
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(report.hourly, key = { it.time.toString() + (it is HourEntry.Sun) }) { entry ->
                HourColumn(entry, isFirst = entry === report.hourly.first())
            }
        }
    }
}

@Composable
private fun HourColumn(entry: HourEntry, isFirst: Boolean) {
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val label = when {
            isFirst -> stringResource(R.string.wx_now)
            entry is HourEntry.Sun -> entry.time.format(clock)
            else -> stringResource(R.string.wx_hour_clock, entry.time.hour)
        }
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        Box(Modifier.height(58.dp), contentAlignment = Alignment.Center) {
            when (entry) {
                is HourEntry.Hour -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WeatherGlyph(entry.condition, entry.night, Modifier.size(30.dp))
                    if (entry.precipChance >= 20) {
                        Text("${entry.precipChance} %", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrecipBlue)
                    }
                }
                is HourEntry.Sun -> SunEventGlyph(entry.rise, Modifier.size(30.dp))
            }
        }
        when (entry) {
            is HourEntry.Hour -> Text("${entry.temp}°", fontSize = 20.sp, fontWeight = FontWeight.Medium)
            is HourEntry.Sun -> Text(if (entry.rise) stringResource(R.string.wx_rise) else stringResource(R.string.wx_set), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, lineHeight = 26.sp)
        }
    }
}

@Composable
private fun DailyCard(report: WeatherReport, sky: Sky) {
    val lowest = report.daily.minOf { it.low }
    val highest = report.daily.maxOf { it.high }
    // Der Titel nennt, wie viele Tage die Quelle wirklich liefert (Home Assistant oft nur 5 bis 7).
    val count = report.daily.size
    WeatherCard(sky, icon = R.drawable.ic_calendar_month, title = if (count > 1) stringResource(R.string.wx_n_day_forecast, count) else stringResource(R.string.wx_forecast)) {
        report.daily.forEachIndexed { i, day ->
            Divider(sky)
            DayRow(day, lowest, highest, current = if (i == 0) report.temp else null, sky = sky)
        }
    }
}

@Composable
private fun DayRow(day: DayForecast, lowest: Int, highest: Int, current: Int?, sky: Sky) {
    val name = if (current != null) stringResource(R.string.wx_today) else day.date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).removeSuffix(".")
    Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(68.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            WeatherGlyph(day.condition, night = false, modifier = Modifier.size(28.dp))
            if (day.precipChance >= 20) Text("${day.precipChance} %", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrecipBlue)
        }
        Text("${day.low}°", Modifier.width(52.dp), textAlign = TextAlign.End, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Secondary)
        TempBar(day.low, day.high, lowest, highest, current, sky, Modifier.weight(1f).padding(horizontal = 14.dp).height(6.dp))
        Text("${day.high}°", Modifier.width(40.dp), fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

/** Temperaturspanne eines Tages relativ zur ganzen Woche, eingefärbt von kalt (blau) nach warm (rot). */
@Composable
private fun TempBar(low: Int, high: Int, lowest: Int, highest: Int, current: Int?, sky: Sky, modifier: Modifier) {
    Canvas(modifier) {
        val span = max(1, highest - lowest).toFloat()
        val r = size.height / 2f
        drawLine(Color.Black.copy(alpha = 0.22f), Offset(r, r), Offset(size.width - r, r), size.height, StrokeCap.Round)
        val x0 = r + (low - lowest) / span * (size.width - 2 * r)
        val x1 = r + (high - lowest) / span * (size.width - 2 * r)
        val stops = (0..4).map { i -> tempColor(low + (high - low) * i / 4f) }
        drawLine(Brush.horizontalGradient(stops, startX = x0, endX = max(x1, x0 + 1f)), Offset(x0, r), Offset(x1, r), size.height, StrokeCap.Round)
        if (current != null) {
            val xc = r + (current.coerceIn(low, high) - lowest) / span * (size.width - 2 * r)
            drawCircle(sky.card.copy(alpha = 1f), r * 1.9f, Offset(xc, r))
            drawCircle(Color.White, r * 1.25f, Offset(xc, r))
        }
    }
}

private val tempStops = listOf(
    -10f to Color(0xFF7A6CF0),
    0f to Color(0xFF4FA8F5),
    8f to Color(0xFF55D3C4),
    14f to Color(0xFFB8DD52),
    20f to Color(0xFFF7CF45),
    26f to Color(0xFFF79A3B),
    32f to Color(0xFFE8543A),
)

internal fun tempColor(t: Float): Color {
    if (t <= tempStops.first().first) return tempStops.first().second
    tempStops.zipWithNext().forEach { (a, b) ->
        if (t <= b.first) return lerp(a.second, b.second, (t - a.first) / (b.first - a.first))
    }
    return tempStops.last().second
}

// ---------------------------------------------------------------- Info-Kacheln

/** Breite Kacheln. Ohne Luftqualitätswert (etwa bei Home Assistant) fehlt die Kachel ganz. */
@Composable
private fun WideTiles(report: WeatherReport, gaps: Set<WeatherGap>, sky: Sky) {
    if (WeatherGap.AirQuality !in gaps) AirQualityTile(report, sky)
    WindTile(report, gaps, sky)
}

/** Quadratische Kacheln paarweise; fehlende Werte zeigen „–“ statt einer falschen 0. */
@Composable
private fun SquareTiles(report: WeatherReport, gaps: Set<WeatherGap>, sky: Sky, now: LocalDateTime, gap: Dp) {
    TileRow(gap) {
        UvTile(report, WeatherGap.UvIndex in gaps, sky, it)
        SunTile(report, sky, now, it)
    }
    TileRow(gap) {
        PrecipTile(report, sky, it)
        FeelsLikeTile(report, sky, it)
    }
    TileRow(gap) {
        HumidityTile(report, gaps, sky, it)
        VisibilityTile(report, WeatherGap.Visibility in gaps, sky, it)
    }
    TileRow(gap) {
        PressureTile(report, WeatherGap.Pressure in gaps, sky, it)
        MoonTile(now.toLocalDate(), sky, it)
    }
}

private const val Missing = "–"

@Composable
private fun TileRow(gap: Dp, content: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        content(Modifier.weight(1f).aspectRatio(1f))
    }
}

@Composable
private fun BigValue(text: String, size: TextUnit = 40.sp) {
    Text(text, fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size * 1.1f)
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
}

/** Skala als Farbverlauf mit weißem Punkt an der aktuellen Stelle (UV-Index, Luftqualität). */
@Composable
private fun ScaleBar(fraction: Float, colors: List<Color>, sky: Sky, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val r = size.height / 2f
        drawLine(Brush.horizontalGradient(colors), Offset(r, r), Offset(size.width - r, r), size.height, StrokeCap.Round)
        val x = r + fraction.coerceIn(0f, 1f) * (size.width - 2 * r)
        drawCircle(sky.card.copy(alpha = 1f), r * 1.9f, Offset(x, r))
        drawCircle(Color.White, r * 1.25f, Offset(x, r))
    }
}

private val severity = listOf(Color(0xFF3DD16B), Color(0xFFFFD43B), Color(0xFFFF9500), Color(0xFFFF3B30), Color(0xFFAF52DE))

@Composable
private fun AirQualityTile(report: WeatherReport, sky: Sky) {
    WeatherCard(sky, Modifier.fillMaxWidth(), R.drawable.ic_eco, stringResource(R.string.wx_air_quality)) {
        BigValue("${report.airQuality}", 34.sp)
        Text(airQualityLabel(report.airQuality), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        ScaleBar(report.airQuality / 100f, severity, sky)
        Spacer(Modifier.height(12.dp))
        Note(
            when {
                report.airQuality <= 40 -> stringResource(R.string.wx_aq_ideal)
                report.airQuality <= 60 -> stringResource(R.string.wx_aq_sensitive)
                else -> stringResource(R.string.wx_aq_limit)
            },
        )
    }
}

@Composable
private fun UvTile(report: WeatherReport, missing: Boolean, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_wb_sunny, "UV-Index") {
        if (missing) {
            BigValue(Missing)
            Spacer(Modifier.weight(1f))
            Note(stringResource(R.string.wx_no_uv))
            return@WeatherCard
        }
        BigValue("${report.uvIndex}")
        Text(uvLabel(report.uvIndex), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        ScaleBar(report.uvIndex / 11f, severity, sky)
        Spacer(Modifier.weight(1f))
        Note(stringResource(R.string.wx_uv_rest, uvLabel(report.uvIndex)))
    }
}

/** Nächstes Sonnenereignis groß, darunter der Sonnenbogen über den Tag mit der Sonne an der aktuellen Stelle. */
@Composable
private fun SunTile(report: WeatherReport, sky: Sky, now: LocalDateTime, modifier: Modifier) {
    val t = now.toLocalTime()
    val beforeSunset = t > report.sunrise && t < report.sunset
    WeatherCard(sky, modifier, R.drawable.ic_wb_twilight, if (beforeSunset) stringResource(R.string.wx_sunset) else stringResource(R.string.wx_sunrise)) {
        BigValue((if (beforeSunset) report.sunset else report.sunrise).format(clock))
        SunArc(report.sunrise, report.sunset, t, Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp))
        Note(if (beforeSunset) stringResource(R.string.wx_sunrise_at, report.sunrise.format(clock)) else stringResource(R.string.wx_sunset_at, report.sunset.format(clock)))
    }
}

@Composable
private fun SunArc(sunrise: LocalTime, sunset: LocalTime, now: LocalTime, modifier: Modifier) {
    Canvas(modifier) {
        fun hours(t: LocalTime) = t.toSecondOfDay() / 3600f
        val noon = (hours(sunrise) + hours(sunset)) / 2f
        val horizonLevel = cos((hours(sunset) - noon) / 24f * 2f * PI.toFloat())
        val amp = size.height * 0.42f
        val mid = size.height * 0.62f
        fun y(h: Float) = mid - amp * (cos((h - noon) / 24f * 2f * PI.toFloat()) - horizonLevel) / (1f - horizonLevel + 0.6f)
        val path = Path().apply {
            moveTo(0f, y(0f))
            for (i in 1..96) lineTo(size.width * i / 96f, y(24f * i / 96f))
        }
        clipRect(bottom = mid) { drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(2.5.dp.toPx())) }
        clipRect(top = mid) { drawPath(path, Color.White.copy(alpha = 0.3f), style = Stroke(2.5.dp.toPx())) }
        drawLine(Color.White.copy(alpha = 0.4f), Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        val sun = Offset(size.width * hours(now) / 24f, y(hours(now)))
        drawCircle(Color.White.copy(alpha = 0.25f), 11.dp.toPx(), sun)
        drawCircle(Color.White, 6.dp.toPx(), sun)
    }
}

@Composable
private fun WindTile(report: WeatherReport, gaps: Set<WeatherGap>, sky: Sky) {
    WeatherCard(sky, Modifier.fillMaxWidth(), R.drawable.ic_air, stringResource(R.string.wx_wind)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                WindLine(stringResource(R.string.wx_wind), "${report.windSpeed} km/h")
                Divider(sky)
                WindLine(stringResource(R.string.wx_gusts), if (WeatherGap.WindGust in gaps) Missing else "${report.windGust} km/h")
                Divider(sky)
                WindLine(stringResource(R.string.wx_direction), "${report.windDegrees}° ${windDirection(report.windDegrees)}")
            }
            Spacer(Modifier.width(20.dp))
            Compass(report.windDegrees, report.windSpeed, sky, Modifier.size(150.dp))
        }
    }
}

@Composable
private fun WindLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Secondary)
    }
}

/** Windrose: Teilstriche, Himmelsrichtungen und ein Pfeil in Zugrichtung, in der Mitte die Geschwindigkeit. */
@Composable
private fun Compass(degrees: Int, speed: Int, sky: Sky, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2f
            repeat(72) { i ->
                val major = i % 6 == 0
                rotate(i * 5f, c) {
                    drawLine(
                        Color.White.copy(alpha = if (major) 0.7f else 0.3f),
                        Offset(c.x, c.y - r),
                        Offset(c.x, c.y - r + if (major) 9.dp.toPx() else 6.dp.toPx()),
                        if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                    )
                }
            }
            // Wind kommt aus [degrees], der Pfeil zeigt dorthin, wohin er weht.
            rotate(degrees + 180f, c) {
                val tip = Offset(c.x, c.y - r * 0.8f)
                val tail = Offset(c.x, c.y + r * 0.8f)
                drawLine(Color.White, tail, tip, 2.5.dp.toPx(), StrokeCap.Round)
                drawCircle(Color.White, 4.5.dp.toPx(), tail)
                val head = Path().apply {
                    moveTo(tip.x, tip.y - 4.dp.toPx())
                    lineTo(tip.x - 8.dp.toPx(), tip.y + 10.dp.toPx())
                    lineTo(tip.x + 8.dp.toPx(), tip.y + 10.dp.toPx())
                    close()
                }
                drawPath(head, Color.White)
            }
            drawCircle(lerp(sky.top, Color.Black, 0.35f), r * 0.36f, c)
        }
        listOf(stringResource(R.string.wx_compass_n) to Alignment.TopCenter, stringResource(R.string.wx_compass_e) to Alignment.CenterEnd, stringResource(R.string.wx_compass_s) to Alignment.BottomCenter, stringResource(R.string.wx_compass_w) to Alignment.CenterStart).forEach { (l, a) ->
            Text(l, Modifier.align(a).padding(15.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Secondary)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$speed", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
            Text("km/h", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun PrecipTile(report: WeatherReport, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_umbrella, stringResource(R.string.wx_precip)) {
        BigValue("${report.precipLast24} mm")
        Text(stringResource(R.string.wx_last_24h), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Note(stringResource(R.string.wx_next_24h, report.precipNext24))
    }
}

@Composable
private fun FeelsLikeTile(report: WeatherReport, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_device_thermostat, stringResource(R.string.wx_feels_like)) {
        BigValue("${report.feelsLike}°")
        Spacer(Modifier.weight(1f))
        Note(if (report.feelsLike < report.temp) stringResource(R.string.wx_feels_colder) else stringResource(R.string.wx_feels_similar))
    }
}

@Composable
private fun HumidityTile(report: WeatherReport, gaps: Set<WeatherGap>, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_water_drop, stringResource(R.string.wx_humidity)) {
        BigValue(if (WeatherGap.Humidity in gaps) Missing else "${report.humidity} %")
        Spacer(Modifier.weight(1f))
        if (WeatherGap.DewPoint !in gaps) Note(stringResource(R.string.wx_dew_point, report.dewPoint))
    }
}

@Composable
private fun VisibilityTile(report: WeatherReport, missing: Boolean, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_visibility, stringResource(R.string.wx_visibility)) {
        BigValue(if (missing) Missing else "${report.visibilityKm} km")
        Spacer(Modifier.weight(1f))
        Note(
            when {
                missing -> stringResource(R.string.wx_no_visibility)
                report.visibilityKm >= 20 -> stringResource(R.string.wx_vis_clear)
                report.visibilityKm >= 5 -> stringResource(R.string.wx_vis_good)
                else -> stringResource(R.string.wx_vis_limited)
            },
        )
    }
}

/** Luftdruck als Halbkreis-Skala von 960 bis 1060 hPa mit Zeiger, Tendenz als Pfeil. */
@Composable
private fun PressureTile(report: WeatherReport, missing: Boolean, sky: Sky, modifier: Modifier) {
    WeatherCard(sky, modifier, R.drawable.ic_compress, stringResource(R.string.wx_pressure)) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val r = size.minDimension / 2f
                val c = center
                val sweep = 270f
                val ticks = 54
                val fraction = ((report.pressure - 960f) / 100f).coerceIn(0f, 1f)
                repeat(ticks + 1) { i ->
                    rotate(-135f + sweep * i / ticks, c) {
                        drawLine(Color.White.copy(alpha = 0.35f), Offset(c.x, c.y - r), Offset(c.x, c.y - r + 10.dp.toPx()), 1.2.dp.toPx())
                    }
                }
                if (!missing) rotate(-135f + sweep * fraction, c) {
                    drawLine(Color.White, Offset(c.x, c.y - r - 2.dp.toPx()), Offset(c.x, c.y - r + 16.dp.toPx()), 3.5.dp.toPx(), StrokeCap.Round)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!missing) Text(if (report.pressureRising) "↑" else "↓", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(if (missing) Missing else "%,d".format(Locale.getDefault(), report.pressure), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text("hPa", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Secondary)
            }
        }
    }
}

/** Mondphase aus dem Datum berechnet (synodischer Monat ab einem bekannten Neumond). */
@Composable
private fun MoonTile(date: LocalDate, sky: Sky, modifier: Modifier) {
    val knownNewMoon = LocalDateTime.of(2000, 1, 6, 18, 14)
    val days = ChronoUnit.MINUTES.between(knownNewMoon, date.atTime(12, 0)) / 1440.0
    val synodic = 29.530588
    val age = ((days % synodic) + synodic) % synodic
    val phase = (age / synodic).toFloat()
    val illumination = ((1 - cos(2 * PI * phase)) / 2 * 100).toInt()
    val name = when {
        age < 1.84 -> AppText.get(R.string.wx_moon_new)
        age < 5.53 -> AppText.get(R.string.wx_moon_waxing_crescent)
        age < 9.22 -> AppText.get(R.string.wx_moon_first_quarter)
        age < 12.91 -> AppText.get(R.string.wx_moon_waxing_gibbous)
        age < 16.61 -> AppText.get(R.string.wx_moon_full)
        age < 20.30 -> AppText.get(R.string.wx_moon_waning_gibbous)
        age < 23.99 -> AppText.get(R.string.wx_moon_last_quarter)
        age < 27.68 -> AppText.get(R.string.wx_moon_waning_crescent)
        else -> AppText.get(R.string.wx_moon_new)
    }
    WeatherCard(sky, modifier, R.drawable.ic_bedtime, stringResource(R.string.wx_moon)) {
        Text(name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.wx_illumination, illumination), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Secondary)
        Canvas(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) { moonPhase(phase) }
    }
}

private fun DrawScope.moonPhase(phase: Float) {
    val r = min(size.width, size.height) / 2f
    val c = center
    val disc = Rect(c, r)
    drawCircle(Color.White.copy(alpha = 0.14f), r, c)
    val waxing = phase < 0.5f
    val half = Path().apply {
        arcTo(disc, if (waxing) -90f else 90f, 180f, true)
        close()
    }
    val rx = r * abs(cos(2 * PI.toFloat() * phase))
    val terminator = Path().apply { addOval(Rect(c.x - rx, c.y - r, c.x + rx, c.y + r)) }
    val gibbous = phase in 0.25f..0.75f
    val lit = Path.combine(if (gibbous) PathOperation.Union else PathOperation.Difference, half, terminator)
    drawPath(lit, Color(0xFFF4F1E4))
}

@Preview(name = "Wetter", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun WeatherAppPreview() {
    HeimDashTheme { WeatherApp() }
}

@Preview(name = "Wetter hochkant", device = "spec:width=800dp,height=1280dp,dpi=320")
@Composable
private fun WeatherAppPortraitPreview() {
    HeimDashTheme { WeatherApp() }
}

/** Quellenangabe; Open-Meteo verlangt sie (CC BY 4.0). */
@Composable
private fun SourceNote() {
    val uriHandler = LocalUriHandler.current
    val text = when {
        WeatherService.isDemo -> stringResource(R.string.wx_demo)
        WeatherService.provider == WeatherSource.OpenMeteo -> stringResource(R.string.wx_data_openmeteo)
        else -> stringResource(R.string.wx_data_ha)
    }
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .then(if (WeatherService.provider == WeatherSource.OpenMeteo && !WeatherService.isDemo) Modifier.clickable { uriHandler.openUri("https://open-meteo.com/") } else Modifier),
        fontSize = 14.sp,
        color = Color.White.copy(alpha = 0.7f),
        textAlign = TextAlign.Center,
    )
}
