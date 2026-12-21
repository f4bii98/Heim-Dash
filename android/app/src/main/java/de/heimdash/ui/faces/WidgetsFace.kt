package de.heimdash.ui.faces

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.squirclePath
import de.heimdash.ui.components.SquircleShape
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
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.weather.WeatherGlyph
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

private val DefaultAccent = Color(0xFFFFD60A)
private val hm = DateTimeFormatter.ofPattern("HH:mm")
private val SlotRadius = 34.dp
private val SlotInset = 16.dp
private val SlotShape = SquircleShape(SlotRadius)

/**
 * Face aus sechs Plätzen im 3×2-Raster, ohne Kästen: die Widgets stehen frei auf dem Hintergrundbild,
 * mit einer einstellbaren Akzentfarbe (Standard Gelb). Leere Plätze sind auf dem Face unsichtbar.
 * Belegt werden sie wie bei Apple über langes Drücken → Anpassen → Widgets: dort sind alle Plätze
 * umrandet, leere mit Plus, [selected] ist der gewählte und [onSlot] macht sie antippbar.
 * Außerhalb des Editors öffnet Antippen eines Widgets die passende App über [onOpenApp].
 */
@Composable
fun WidgetsFace(
    home: HomeState,
    widgets: List<WidgetKind?>,
    color: FaceColor?,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSlot: ((Int) -> Unit)? = null,
    onOpenApp: (AppId) -> Unit = {},
) {
    val accent = color?.base ?: DefaultAccent
    val editing = onSlot != null
    Column(
        modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 32.dp).padding(bottom = LocalFaceSnowInset.current),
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
                            .then(
                                when {
                                    onSlot != null -> Modifier.pressable(pressedScale = 0.97f) { onSlot(slot) }
                                    kind?.app != null -> Modifier.pressable(pressedScale = 0.97f) { onOpenApp(kind.app!!) }
                                    else -> Modifier
                                },
                            )
                            .then(
                                if (!editing) Modifier
                                else if (kind == null) Modifier.dashed(outline)
                                else Modifier.border(3.dp, outline, SlotShape),
                            )
                            .padding(if (editing) SlotInset else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            kind != null -> FaceWidget(kind, home, accent, Modifier.fillMaxSize(), editing)
                            editing -> Icon(painterResource(R.drawable.ic_add), stringResource(R.string.face_add_widget), tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(56.dp))
                        }
                    }
                }
            }
        }
    }
}

/** App, die ein Widget beim Antippen öffnet. */
private val WidgetKind.app: AppId? get() = when (this) {
    WidgetKind.Date, WidgetKind.Events, WidgetKind.Pickup -> AppId.Calendar
    WidgetKind.Parcels -> AppId.Parcels
    WidgetKind.Clock, WidgetKind.WorldClock -> AppId.WorldClock
    WidgetKind.Music -> AppId.Music
    WidgetKind.Weather -> AppId.Weather
    WidgetKind.Home -> AppId.Home
    WidgetKind.Timer -> AppId.Timer
    WidgetKind.Plex -> null
}

/** Gestrichelter Rahmen für leere Plätze im Editor. */
private fun Modifier.dashed(color: Color) = drawBehind {
    val r = SlotRadius.toPx()
    drawPath(
        squirclePath(size, r, r, r, r),
        color,
        style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16.dp.toPx(), 10.dp.toPx()))),
    )
}

/** Ein Widget ohne eigene Fläche, groß und gut lesbar; die Schriftgrößen folgen der Platzhöhe. */
@Composable
fun FaceWidget(kind: WidgetKind, home: HomeState, accent: Color, modifier: Modifier = Modifier, editing: Boolean = false) {
    BoxWithConstraints(modifier) {
        val h = maxHeight.value
        when (kind) {
            WidgetKind.Date -> DateWidget(accent, h)
            WidgetKind.Clock -> NumberedClock(Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.Center), accent)
            WidgetKind.Music -> MusicWidget(h, editing)
            WidgetKind.Weather -> WeatherWidget(accent, h)
            WidgetKind.Events -> EventsWidget(accent, h)
            WidgetKind.Home -> HomeWidget(home, accent, h)
            WidgetKind.Timer -> TimerWidget(home, accent, h)
            WidgetKind.WorldClock -> WorldWidget(accent, h)
            WidgetKind.Pickup -> PickupWidget(accent, h)
            WidgetKind.Parcels -> ParcelWidget(accent, h)
            WidgetKind.Plex -> PlexWidget(accent, h)
        }
    }
}

@Composable
private fun DateWidget(accent: Color, h: Float) {
    val now by rememberNow()
    Column {
        Row {
            Text(now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).removeSuffix("."), fontSize = (h * 0.15f).sp, fontWeight = FontWeight.Bold, color = accent)
            Spacer(Modifier.width((h * 0.04f).dp))
            Text(now.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).removeSuffix("."), fontSize = (h * 0.15f).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f))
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

/**
 * Dieselbe Musikkachel wie auf dem Startbildschirm, mit Spotify oder YouTube Music. Als einziges Widget
 * mit eigener Fläche: gerundet wie die Platzrahmen im Editor, dort konzentrisch innerhalb des Rahmens.
 */
@Composable
private fun MusicWidget(h: Float, editing: Boolean) {
    val shape = if (editing) SquircleShape(SlotRadius - SlotInset) else SlotShape
    de.heimdash.ui.music.NowPlayingCard(Modifier.fillMaxSize().clip(shape), scale = (h / 300f).coerceIn(0.85f, 1.35f))
}

@Composable
private fun WeatherWidget(accent: Color, h: Float) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(weather.location, fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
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
        Text(stringResource(R.string.face_events), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        events.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(6.dp).height((h * 0.18f).dp).clip(SquircleShape(3.dp)).background(e.calendar.color))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(e.title, fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val day = when (e.date) {
                        now.toLocalDate() -> AppText.get(R.string.face_today)
                        now.toLocalDate().plusDays(1) -> AppText.get(R.string.face_tomorrow)
                        else -> e.date.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault())
                    }
                    Text(
                        if (e.allDay) AppText.get(R.string.face_day_all_day, day) else "$day · ${e.start!!.format(hm)}",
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
        Text(stringResource(R.string.face_home), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent)
        if (thermostat != null) {
            Text(formatTemp(thermostat.target), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = (h * 0.38f).sp, lineHeight = (h * 0.42f).sp)
            Text(stringResource(R.string.face_heating, home.roomName(thermostat.roomId)), fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.75f))
        }
        Spacer(Modifier.weight(1f))
        Text(if (lights == 1) stringResource(R.string.face_one_light_on) else stringResource(R.string.face_n_lights_on, lights), fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold)
        door?.let { Text(if (it.isOn) stringResource(R.string.face_locked_name, it.name) else stringResource(R.string.face_open_name, it.name), fontSize = (h * 0.09f).sp, fontWeight = FontWeight.SemiBold, color = if (it.isOn) Color.White else Color(0xFFFF9F0A)) }
    }
}

@Composable
private fun TimerWidget(home: HomeState, accent: Color, h: Float) {
    // Der Timer, der als nächstes abläuft; klingelnde zuerst.
    val timer = home.timers.entries.minByOrNull { if (it.phase == TimerPhase.Ringing) Long.MIN_VALUE else it.remaining(Instant.now()).toMillis() }
    val now by rememberNow(everySecond = timer?.phase == TimerPhase.Running)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(timer?.name?.let(de.heimdash.data.TimerEmoji::label) ?: stringResource(R.string.face_timer), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
        if (timer == null) {
            Text(stringResource(R.string.face_no_timer), fontSize = (h * 0.11f).sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f))
        } else {
            Text(
                timer.remaining(now.atZone(ZoneId.systemDefault()).toInstant()).clockText(), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold,
                fontSize = (h * 0.36f).sp, style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"), color = Color(0xFFFF9F0A),
            )
            when (timer.phase) {
                TimerPhase.Paused -> Text(stringResource(R.string.face_paused), fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.7f))
                TimerPhase.Ringing -> Text(stringResource(R.string.face_expired), fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.7f))
                TimerPhase.Running -> if (home.timers.entries.size > 1) {
                    Text(stringResource(R.string.face_plus_more_nospace, home.timers.entries.size - 1), fontSize = (h * 0.08f).sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
    }
}

private val widgetCities get() = listOf(AppText.get(R.string.city_new_york) to "America/New_York", AppText.get(R.string.city_london) to "Europe/London", AppText.get(R.string.city_tokyo) to "Asia/Tokyo")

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
