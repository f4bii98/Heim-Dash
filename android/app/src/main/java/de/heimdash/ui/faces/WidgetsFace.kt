package de.heimdash.ui.faces

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Calendars
import de.heimdash.data.DefaultWidgets
import de.heimdash.data.DeviceKind
import de.heimdash.data.FaceColor
import de.heimdash.data.HomeState
import de.heimdash.data.TimerPhase
import de.heimdash.data.WidgetKind
import de.heimdash.data.clockText
import de.heimdash.data.WeatherService
import de.heimdash.data.formatTemp
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.weather.WeatherGlyph
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val DefaultAccent = Color(0xFFFFD60A)
private val hm = DateTimeFormatter.ofPattern("HH:mm")
private val SlotShape = RoundedCornerShape(34.dp)

/**
 * Face aus sechs Plätzen im 3×2-Raster, ohne Kästen: die Widgets stehen frei auf dem Hintergrundbild,
 * mit einer einstellbaren Akzentfarbe (Standard Gelb). Leere Plätze sind auf dem Face unsichtbar.
 * Belegt werden sie wie bei Apple über langes Drücken → Anpassen → Widgets: dort sind alle Plätze
 * umrandet, leere mit Plus, [selected] ist der gewählte und [onSlot] macht sie antippbar.
 */
@Composable
fun WidgetsFace(
    home: HomeState,
    widgets: List<WidgetKind?>,
    color: FaceColor?,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSlot: ((Int) -> Unit)? = null,
) {
    val accent = color?.base ?: DefaultAccent
    val editing = onSlot != null
    Column(
        modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        for (row in 0..1) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                for (col in 0..2) {
                    val slot = row * 3 + col
                    val kind = widgets.getOrNull(slot)
                    val outline by animateColorAsState(
                        when {
                            !editing -> Color.Transparent
                            selected == slot -> Color.White
                            else -> Color.White.copy(alpha = 0.3f)
                        },
                        tween(200), label = "slot",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (onSlot != null) Modifier.pressable(pressedScale = 0.97f) { onSlot(slot) } else Modifier)
                            .then(
                                if (!editing) Modifier
                                else if (kind == null) Modifier.dashed(outline)
                                else Modifier.border(3.dp, outline, SlotShape),
                            )
                            .padding(if (editing) 16.dp else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            kind != null -> FaceWidget(kind, home, accent, Modifier.fillMaxSize())
                            editing -> Icon(painterResource(R.drawable.ic_add), "Widget hinzufügen", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(56.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Gestrichelter Rahmen für leere Plätze im Editor. */
private fun Modifier.dashed(color: Color) = drawBehind {
    drawRoundRect(
        color,
        cornerRadius = CornerRadius(34.dp.toPx()),
        style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16.dp.toPx(), 10.dp.toPx()))),
    )
}

/** Ein Widget ohne eigene Fläche, groß und gut lesbar; die Schriftgrößen folgen der Platzhöhe. */
@Composable
fun FaceWidget(kind: WidgetKind, home: HomeState, accent: Color, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val h = maxHeight.value
        when (kind) {
            WidgetKind.Date -> DateWidget(accent, h)
            WidgetKind.Clock -> NumberedClock(Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.Center), accent)
            WidgetKind.Music -> MusicWidget(home, accent, h)
            WidgetKind.Weather -> WeatherWidget(accent, h)
            WidgetKind.Events -> EventsWidget(accent, h)
            WidgetKind.Home -> HomeWidget(home, accent, h)
            WidgetKind.Timer -> TimerWidget(home, accent, h)
            WidgetKind.WorldClock -> WorldWidget(accent, h)
        }
    }
}

@Composable
private fun DateWidget(accent: Color, h: Float) {
    val now by rememberNow()
    Column {
        Row {
            Text(now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = (h * 0.15f).sp, fontWeight = FontWeight.Bold, color = accent)
            Spacer(Modifier.width((h * 0.04f).dp))
            Text(now.month.getDisplayName(DateTextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = (h * 0.15f).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f))
        }
        Text(
            "${now.dayOfMonth}", fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
            fontSize = (h * 0.62f).sp, lineHeight = (h * 0.66f).sp, letterSpacing = (-0.03).em,
        )
    }
}

/** Analoguhr mit Minutenteilung und allen zwölf Ziffern. */
@Composable
private fun NumberedClock(modifier: Modifier, accent: Color) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Innerhalb der langen Striche (ab 78 % des Radius), damit sich Ziffern und Teilung nicht kreuzen.
        val r = maxWidth / 2 * 0.6f
        val size = (maxWidth.value * 0.085f).sp
        for (n in 1..12) {
            val a = 2 * PI * n / 12 - PI / 2
            Text(
                "$n",
                Modifier.offset(r * cos(a).toFloat(), r * sin(a).toFloat()),
                fontSize = size, fontWeight = FontWeight.SemiBold, fontFamily = InterDisplay,
            )
        }
        ClockDial(Modifier.fillMaxSize(), style = DialStyle.Minutes, secondColor = accent)
    }
}

@Composable
private fun MusicWidget(home: HomeState, accent: Color, h: Float) {
    if (de.heimdash.data.HaMusic.dashboardMode) {
        de.heimdash.ui.music.HomeAssistantMusicWidget(Modifier.fillMaxSize())
        return
    }
    val playback = de.heimdash.ui.music.rememberDevicePlayback()
    val info = playback.current
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Box(Modifier.size((h * 0.5f).dp).clip(RoundedCornerShape((h * 0.04f).dp)).background(accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                val art = info?.art
                if (art != null) androidx.compose.foundation.Image(art, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Icon(painterResource(R.drawable.ic_music_note), null, tint = accent)
            }
            Spacer(Modifier.height((h * 0.04f).dp))
            Text((info?.title ?: "Musik").uppercase(Locale.GERMAN), fontSize = (h * 0.085f).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(info?.artist ?: "YouTube Music · Spotify", fontSize = (h * 0.075f).sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
            Spacer(Modifier.height((h * 0.04f).dp))
            Row(
                Modifier
                    .height((h * 0.15f).dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .pressable(pressedScale = 0.92f, onClick = { if (!playback.hasAccess) playback.requestAccess() else playback.toggle() })
                    .padding(horizontal = (h * 0.06f).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(if (info?.playing == true) R.drawable.ic_pause else R.drawable.ic_play_arrow), null, tint = Color.White, modifier = Modifier.size((h * 0.09f).dp))
                Spacer(Modifier.width(6.dp))
                Text(if (info?.playing == true) "Pause" else "Abspielen", fontSize = (h * 0.07f).sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Icon(painterResource(R.drawable.ic_music_note), null, tint = accent, modifier = Modifier.align(Alignment.Top).size((h * 0.16f).dp))
    }
}

@Composable
private fun WeatherWidget(accent: Color, h: Float) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Zuhause", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
            Icon(painterResource(R.drawable.ic_near_me), null, tint = accent, modifier = Modifier.size((h * 0.08f).dp))
        }
        Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = (h * 0.44f).sp, lineHeight = (h * 0.48f).sp)
        WeatherGlyph(weather.condition, weather.night, Modifier.size((h * 0.13f).dp))
        Text(weather.condition.label, fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold)
        Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = (h * 0.085f).sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EventsWidget(accent: Color, h: Float) {
    val now by rememberNow()
    val events = Calendars.upcoming(now, 3)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy((h * 0.04f).dp)) {
        Text("Termine", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        events.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(6.dp).height((h * 0.18f).dp).clip(RoundedCornerShape(3.dp)).background(e.calendar.color))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(e.title, fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val day = when (e.date) {
                        now.toLocalDate() -> "Heute"
                        now.toLocalDate().plusDays(1) -> "Morgen"
                        else -> e.date.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.GERMAN)
                    }
                    Text(
                        if (e.allDay) "$day · ganztägig" else "$day · ${e.start!!.format(hm)}",
                        fontSize = (h * 0.07f).sp, color = Color.White.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeWidget(home: HomeState, accent: Color, h: Float) {
    val thermostat = home.devices.firstOrNull { it.kind == DeviceKind.Climate && it.favorite }
    val lights = home.devices.count { it.kind == DeviceKind.Light && it.isOn }
    val door = home.devices.firstOrNull { it.kind == DeviceKind.Lock }
    Column(Modifier.fillMaxSize()) {
        Text("Zuhause", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        if (thermostat != null) {
            Text(formatTemp(thermostat.target), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = (h * 0.38f).sp, lineHeight = (h * 0.42f).sp)
            Text("Heizung · ${home.roomName(thermostat.roomId)}", fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.75f))
        }
        Spacer(Modifier.weight(1f))
        Text(if (lights == 1) "1 Licht an" else "$lights Lichter an", fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold)
        door?.let { Text(if (it.isOn) "${it.name} verriegelt" else "${it.name} offen", fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold, color = if (it.isOn) Color.White else Color(0xFFFF9F0A)) }
    }
}

@Composable
private fun TimerWidget(home: HomeState, accent: Color, h: Float) {
    val timer = home.timer
    val now by rememberNow(everySecond = timer.phase == TimerPhase.Active)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text("Timer", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        if (timer.phase == TimerPhase.Idle) {
            Text("Kein Timer aktiv", fontSize = (h * 0.11f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f))
        } else {
            Text(
                timer.remaining(now.atZone(ZoneId.systemDefault()).toInstant()).clockText(), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
                fontSize = (h * 0.36f).sp, style = TextStyle(fontFeatureSettings = "tnum"), color = Color(0xFFFF9F0A),
            )
            if (timer.phase == TimerPhase.Paused) Text("Pausiert", fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.7f))
        }
    }
}

private val widgetCities = listOf("New York" to "America/New_York", "London" to "Europe/London", "Tokio" to "Asia/Tokyo")

@Composable
private fun WorldWidget(accent: Color, h: Float) {
    val now by rememberNow()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        widgetCities.forEach { (name, zone) ->
            val local = now.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of(zone))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontSize = (h * 0.1f).sp, fontWeight = FontWeight.Bold, color = accent)
                Text(local.format(hm), fontFamily = InterDisplay, fontSize = (h * 0.17f).sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Preview(name = "Widgets", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun WidgetsFacePreview() {
    HeimDashTheme { WidgetsFace(HomeState(), DefaultWidgets, null) }
}
