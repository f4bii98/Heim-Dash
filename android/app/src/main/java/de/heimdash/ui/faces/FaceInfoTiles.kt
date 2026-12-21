package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.CalEvent
import de.heimdash.data.CalendarPrivacy
import de.heimdash.data.Calendars
import de.heimdash.data.DayForecast
import de.heimdash.data.HouseholdProfile
import de.heimdash.data.Profile
import de.heimdash.data.ProfileStore
import de.heimdash.data.SignInSource
import de.heimdash.data.WeatherReport
import de.heimdash.data.WeatherService
import de.heimdash.identity.FaceIdentity
import de.heimdash.ui.components.liquidGlass
import de.heimdash.ui.components.liquidPressScale
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import de.heimdash.ui.weather.WeatherGlyph
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.max

// Wetter- und Kalenderkachel des Home-Faces im Stil der Apple-Widgets. Alle Maße hängen an [unit]: der Höhe einer
// Rasterzelle geteilt durch 200 dp, damit die Kacheln im Editor (verkleinerte Vorschau) genauso aussehen wie auf dem Face.
// Gezeichnet wird nur bei neuen Daten oder zum Minutentakt; nichts läuft pro Frame.

private val hm = DateTimeFormatter.ofPattern("HH:mm")

/** Kurzer Wochentag ohne Punkt, „Heute“ für [today]; ab einer Woche Abstand mit Datum („Mo., 14. Dez.“). */
private fun dayName(date: LocalDate, today: LocalDate): String = when {
    date == today -> AppText.get(R.string.face_today)
    farAway(date, today) -> date.format(farDate)
    else -> date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).removeSuffix(".")
}

/** Ab sieben Tagen ist ein bloßer Wochentag mehrdeutig (dieser oder nächster Montag?). */
private fun farAway(date: LocalDate, today: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(today, date) >= 7
private val farDate get() = de.heimdash.ui.AppFormat.date("EEEdMMM")

/** Große Zahl ohne Luft über und unter der Schrift, damit sie den Text daneben nie berührt. */
private fun numberStyle(tabular: Boolean = false) = TextStyle(
    fontFamily = Inter,
    fontFeatureSettings = if (tabular) "tnum" else null,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
private fun BigTemp(value: Int, size: TextUnit) {
    Text(
        "$value°", fontFamily = InterDisplay, fontWeight = FontWeight.Light, fontSize = size, lineHeight = size,
        letterSpacing = (-0.02).em, maxLines = 1, style = numberStyle(),
    )
}

// ---------------------------------------------------------------- Wetter

/**
 * Wetter in drei Größen wie bei Apple: klein (1×1) Ort, Temperatur, Symbol und Höchst-/Tiefstwert; breit (2×1)
 * daneben die nächsten Tage mit senkrechtem Regenbalken; groß (2×2) oben die Lage, darunter die Tage als Zeilen mit
 * Höchst-/Tiefstwert und waagrechtem Regenbalken.
 */
@Composable
internal fun FaceWeatherTile(w: Int, h: Int, modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
    BoxWithConstraints(modifier.pressable(pressedScale = liquidPressScale(0.96f), onClick = onClick).liquidGlass(LocalDimens.current.tileRadius)) {
        val unit = maxHeight.value / h / 200f
        when {
            h >= 2 -> WeatherLarge(weather, now.toLocalDate(), unit, maxHeight.value)
            w >= 2 -> WeatherMedium(weather, now.toLocalDate(), unit, maxWidth.value)
            else -> WeatherSummary(weather, unit, Modifier.fillMaxSize().padding((18 * unit).dp))
        }
    }
}

/**
 * Linker Teil: Ort und Temperatur oben, unten Symbol, Zustand und Höchst-/Tiefstwert. Ein langer Ort („Schwäbisch
 * Gmünd“) bricht auf zwei Zeilen um; dafür entfällt unten der Zustand als Wort, das Symbol zeigt ihn weiter.
 */
@Composable
private fun WeatherSummary(weather: WeatherReport, unit: Float, modifier: Modifier) {
    var wrapped by remember(weather.location) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(
                weather.location, fontSize = (17 * unit).sp, lineHeight = (20 * unit).sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = { wrapped = it.lineCount > 1 },
            )
            Spacer(Modifier.height(((if (wrapped) 0 else 4) * unit).dp))
            BigTemp(weather.temp, (52 * unit).sp)
        }
        Column {
            WeatherGlyph(weather.condition, weather.night, Modifier.size((26 * unit).dp))
            Spacer(Modifier.height((4 * unit).dp))
            if (!wrapped) Text(weather.condition.label, fontSize = (15 * unit).sp, lineHeight = (19 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = (15 * unit).sp, lineHeight = (19 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun WeatherMedium(weather: WeatherReport, today: LocalDate, unit: Float, width: Float) {
    Row(Modifier.fillMaxSize().padding((18 * unit).dp)) {
        WeatherSummary(weather, unit, Modifier.weight(0.42f).fillMaxHeight())
        Spacer(Modifier.width((10 * unit).dp))
        // So viele Tage, wie bei etwa 46 dp je Spalte nebeneinander passen.
        val count = ((width * 0.58f - 36 * unit) / (46 * unit)).toInt().coerceIn(3, 6)
        Row(Modifier.weight(0.58f).fillMaxHeight()) {
            weather.daily.take(count).forEach { d -> DayColumn(d, today, unit, Modifier.weight(1f)) }
        }
    }
}

/** Ein Tag als Spalte: Wochentag, Symbol, Höchst- und Tiefstwert, darunter die Regenwahrscheinlichkeit als Balken. */
@Composable
private fun DayColumn(day: DayForecast, today: LocalDate, unit: Float, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(dayName(day.date, today), fontSize = (14 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1)
        Spacer(Modifier.height((6 * unit).dp))
        WeatherGlyph(day.condition, night = false, modifier = Modifier.size((26 * unit).dp))
        Spacer(Modifier.height((6 * unit).dp))
        Text("${day.high}°", fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text("${day.low}°", fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
        RainBar(day.precipChance, vertical = true, modifier = Modifier.weight(1f).width((6 * unit).dp).padding(vertical = (6 * unit).dp))
        RainLabel(day.precipChance, unit, 13f)
    }
}

@Composable
private fun WeatherLarge(weather: WeatherReport, today: LocalDate, unit: Float, height: Float) {
    Column(Modifier.fillMaxSize().padding(horizontal = (22 * unit).dp, vertical = (20 * unit).dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(weather.location, fontSize = (19 * unit).sp, lineHeight = (23 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height((6 * unit).dp))
                BigTemp(weather.temp, (68 * unit).sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                WeatherGlyph(weather.condition, weather.night, Modifier.size((40 * unit).dp))
                Spacer(Modifier.height((6 * unit).dp))
                Text(weather.condition.label, fontSize = (16 * unit).sp, lineHeight = (20 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = (16 * unit).sp, lineHeight = (20 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
            }
        }
        Spacer(Modifier.height((14 * unit).dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.16f)))
        Spacer(Modifier.height((4 * unit).dp))
        // Zeilen von etwa 46 dp, so viele wie unter die Kopfzeile passen.
        val count = ((height - 170 * unit) / (46 * unit)).toInt().coerceIn(3, 7)
        weather.daily.take(count).forEach { d ->
            Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(dayName(d.date, today), Modifier.width((62 * unit).dp), fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                WeatherGlyph(d.condition, night = false, modifier = Modifier.size((28 * unit).dp))
                Text("${d.high}°", Modifier.width((44 * unit).dp), textAlign = TextAlign.End, fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${d.low}°", Modifier.width((44 * unit).dp), textAlign = TextAlign.End, fontSize = (17 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
                RainBar(d.precipChance, vertical = false, modifier = Modifier.weight(1f).height((6 * unit).dp).padding(horizontal = (14 * unit).dp))
                Box(Modifier.width((52 * unit).dp), contentAlignment = Alignment.CenterEnd) { RainLabel(d.precipChance, unit, 15f) }
            }
        }
    }
}

/** Regen sichtbar machen: unter 10 % nur gedämpft, darüber kräftiger blau. */
private val RainBlue = Color(0xFF4FA8F5)

/** Regenwahrscheinlichkeit als Balken von 0 bis 100 %; senkrecht füllt er sich von unten. */
@Composable
private fun RainBar(chance: Int, vertical: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val thick = if (vertical) size.width else size.height
        val length = if (vertical) size.height else size.width
        val r = thick / 2f
        fun at(t: Float) = if (vertical) Offset(r, length - r - t * (length - 2 * r)) else Offset(r + t * (length - 2 * r), r)
        drawLine(Color.White.copy(alpha = 0.12f), at(0f), at(1f), thick, StrokeCap.Round)
        val t = chance.coerceIn(0, 100) / 100f
        if (t > 0f) drawLine(RainBlue.copy(alpha = if (chance < 10) 0.45f else 1f), at(0f), at(t), thick, StrokeCap.Round)
    }
}

/** „40 %“ mit Tropfen; ohne nennenswerten Regen gedämpft. */
@Composable
private fun RainLabel(chance: Int, unit: Float, size: Float) {
    val wet = chance >= 30
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_water_drop), null, tint = if (wet) RainBlue else HdColors.TextSecondary, modifier = Modifier.size((size * 0.85f * unit).dp))
        Text("$chance %", fontSize = (size * unit).sp, lineHeight = ((size + 3) * unit).sp, fontWeight = FontWeight.SemiBold, color = if (wet) RainBlue else HdColors.TextSecondary, maxLines = 1)
    }
}

// ---------------------------------------------------------------- Kalender

/**
 * Kalender wie das Apple-Widget: Wochentag rot, Tag groß, daneben bzw. darunter die nächsten Termine mit
 * Kalenderfarbe. Gesperrt, solange die Kamera niemanden erkannt hat: dann je nach [privacy] nur ein Schloss oder die
 * Zahl der heutigen Termine, nie Titel oder Uhrzeiten. Erkennt sie eine Person, zeigt die Kachel genau deren Termine
 * (gemeinsame und ihre persönlichen Kalender); geht sie weg, sperrt sie sich wieder.
 */
@Composable
internal fun FaceCalendarTile(wide: Boolean, privacy: CalendarPrivacy, modifier: Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    val people = remember { ProfileStore.of(context) }
    // Nur eine von der Kamera erkannte Person, die noch vor dem Tablet steht; eine Profilwahl von Hand reicht nicht.
    val active = people.active
    val viewer = active.takeIf { it.id != HouseholdProfile.id && people.source == SignInSource.Face && identity.present == it.id }
    BoxWithConstraints(modifier.pressable(pressedScale = liquidPressScale(0.96f), onLongClick = onLongClick, onClick = onClick).liquidGlass(LocalDimens.current.tileRadius)) {
        val unit = maxHeight.value / 200f
        Crossfade(viewer, animationSpec = tween(320), label = "calendar") { person ->
            if (person == null) LockedCalendar(wide, privacy, unit) else PersonCalendar(person, wide, unit)
        }
    }
}

/** Wochentag in Rot und darunter groß der Tag, wie im Apple-Kalender. */
@Composable
private fun DateBlock(now: LocalDateTime, unit: Float, big: Boolean) {
    Column {
        Text(
            now.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault()).uppercase(Locale.getDefault()),
            fontSize = (14 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.Bold, color = HdColors.Accent, letterSpacing = 0.04.em, maxLines = 1,
        )
        Spacer(Modifier.height((4 * unit).dp))
        val size = ((if (big) 56 else 40) * unit).sp
        Text("${now.dayOfMonth}", fontFamily = InterDisplay, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size, maxLines = 1, style = numberStyle(tabular = true))
    }
}

/** Heute noch anstehende Termine (ganztägige zählen mit). */
private fun remainingToday(now: LocalDateTime): Int =
    Calendars.eventsOn(now.toLocalDate()).count { it.allDay || (it.end ?: it.start!!) > now.toLocalTime() }

private fun countLabel(n: Int) = when (n) {
    0 -> AppText.get(R.string.face_free_today)
    1 -> AppText.get(R.string.face_one_event_today)
    else -> AppText.get(R.string.face_n_events_today, n)
}

@Composable
private fun LockedCalendar(wide: Boolean, privacy: CalendarPrivacy, unit: Float) {
    val now by rememberNow()
    // Ohne erkannte Person nie Inhalte; bei „Anzahl“ nur, wie viele Termine heute noch anstehen.
    val line = if (privacy == CalendarPrivacy.Count) countLabel(remainingToday(now)) else AppText.get(R.string.face_show_face)
    if (!wide) {
        Column(Modifier.fillMaxSize().padding((18 * unit).dp), verticalArrangement = Arrangement.SpaceBetween) {
            DateBlock(now, unit, big = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = stringResource(R.string.face_locked), tint = HdColors.TextSecondary, modifier = Modifier.size((17 * unit).dp))
                Spacer(Modifier.width((6 * unit).dp))
                Text(line, fontSize = (15 * unit).sp, lineHeight = (19 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().padding((18 * unit).dp)) {
        Column(Modifier.weight(0.4f).fillMaxHeight()) { DateBlock(now, unit, big = true) }
        Column(Modifier.weight(0.6f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size((52 * unit).dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = stringResource(R.string.face_locked), tint = Color.White, modifier = Modifier.size((26 * unit).dp))
            }
            Spacer(Modifier.height((10 * unit).dp))
            Text(line, fontSize = (18 * unit).sp, lineHeight = (22 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (privacy == CalendarPrivacy.Count) AppText.get(R.string.face_show_face_details) else AppText.get(R.string.face_for_your_events),
                fontSize = (14 * unit).sp, lineHeight = (18 * unit).sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PersonCalendar(person: Profile, wide: Boolean, unit: Float) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val events = Calendars.upcoming(now, if (wide) 3 else 2)
    if (!wide) {
        Box(Modifier.fillMaxSize().padding((18 * unit).dp)) {
            Column(Modifier.fillMaxSize()) {
                DateBlock(now, unit, big = false)
                Spacer(Modifier.height((8 * unit).dp))
                if (events.isEmpty()) Text(stringResource(R.string.face_no_events), fontSize = (15 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
                events.forEach { e ->
                    EventRow(e, today, unit, withDay = true)
                    Spacer(Modifier.height((6 * unit).dp))
                }
            }
            PersonDot(person, unit, Modifier.align(Alignment.TopEnd))
        }
        return
    }
    Row(Modifier.fillMaxSize().padding((18 * unit).dp)) {
        Column(Modifier.weight(0.34f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            DateBlock(now, unit, big = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonDot(person, unit, Modifier)
                Spacer(Modifier.width((6 * unit).dp))
                Text(person.displayName, fontSize = (14 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width((12 * unit).dp))
        Column(Modifier.weight(0.66f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            if (events.isEmpty()) {
                Text(stringResource(R.string.face_no_events), fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(stringResource(R.string.face_next_two_weeks), fontSize = (14 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
            }
            var lastDay: LocalDate? = null
            events.forEach { e ->
                if (e.date != lastDay) {
                    lastDay = e.date
                    // Ab dem zweiten Tag eine kleine Überschrift, heute steht schon links.
                    if (e.date != today || events.first().date != today) {
                        Text(
                            when (e.date) {
                                today -> AppText.get(R.string.face_today).uppercase(Locale.getDefault())
                                today.plusDays(1) -> AppText.get(R.string.face_tomorrow).uppercase(Locale.getDefault())
                                else -> if (farAway(e.date, today)) e.date.format(farDate).uppercase(Locale.getDefault())
                                else e.date.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault()).uppercase(Locale.getDefault())
                            },
                            Modifier.padding(top = (2 * unit).dp, bottom = (2 * unit).dp),
                            fontSize = (12 * unit).sp, lineHeight = (15 * unit).sp, fontWeight = FontWeight.Bold, color = HdColors.TextSecondary, letterSpacing = 0.06.em,
                        )
                    }
                }
                EventRow(e, today, unit, withDay = false)
                Spacer(Modifier.height((6 * unit).dp))
            }
        }
    }
}

/** Ein Termin: Farbbalken des Kalenders, Titel, Uhrzeit (bei [withDay] mit „Morgen“ oder Wochentag davor). */
@Composable
private fun EventRow(e: CalEvent, today: LocalDate, unit: Float, withDay: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width((4 * unit).dp).height((32 * unit).dp).clip(CircleShape).background(e.calendar.color))
        Spacer(Modifier.width((8 * unit).dp))
        Column {
            Text(e.title, fontSize = (15 * unit).sp, lineHeight = (19 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val time = when {
                e.allDay -> AppText.get(R.string.face_all_day)
                e.end != null -> "${e.start!!.format(hm)}–${e.end.format(hm)}"
                else -> e.start!!.format(hm)
            }
            val day = when {
                !withDay || e.date == today -> null
                e.date == today.plusDays(1) -> AppText.get(R.string.face_tomorrow)
                else -> dayName(e.date, today)
            }
            Text(listOfNotNull(day, time).joinToString(" · "), fontSize = (13 * unit).sp, lineHeight = (17 * unit).sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Kleiner Kreis in der Farbe der erkannten Person mit ihren Initialen: wessen Kalender gerade zu sehen ist. */
@Composable
private fun PersonDot(person: Profile, unit: Float, modifier: Modifier) {
    Box(
        modifier.size((26 * unit).dp).clip(CircleShape).background(person.color).semantics { contentDescription = AppText.get(R.string.face_calendar_of, person.displayName) },
        contentAlignment = Alignment.Center,
    ) {
        Text(person.initials.take(1), fontSize = (13 * unit).sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}
