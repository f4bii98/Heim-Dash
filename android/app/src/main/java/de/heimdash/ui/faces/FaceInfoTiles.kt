package de.heimdash.ui.faces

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
import androidx.compose.runtime.remember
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
import de.heimdash.ui.weather.tempColor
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
    date == today -> "Heute"
    farAway(date, today) -> date.format(farDate)
    else -> date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.GERMAN).removeSuffix(".")
}

/** Ab sieben Tagen ist ein bloßer Wochentag mehrdeutig (dieser oder nächster Montag?). */
private fun farAway(date: LocalDate, today: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(today, date) >= 7
private val farDate = DateTimeFormatter.ofPattern("EEE, d. MMM", Locale.GERMAN)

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
 * daneben die nächsten Tage mit senkrechtem Temperaturbalken; groß (2×2) oben die Lage, darunter die Tage als
 * Zeilen mit waagrechtem Balken wie in der Wetter-App.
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

/** Linker Teil: Ort und Temperatur oben, unten Symbol, Zustand und Höchst-/Tiefstwert. */
@Composable
private fun WeatherSummary(weather: WeatherReport, unit: Float, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(weather.location, fontSize = (17 * unit).sp, lineHeight = (22 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height((4 * unit).dp))
            BigTemp(weather.temp, (52 * unit).sp)
        }
        Column {
            WeatherGlyph(weather.condition, weather.night, Modifier.size((26 * unit).dp))
            Spacer(Modifier.height((4 * unit).dp))
            Text(weather.condition.label, fontSize = (15 * unit).sp, lineHeight = (19 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        val days = weather.daily.take(count)
        val lowest = days.minOfOrNull { it.low } ?: 0
        val highest = days.maxOfOrNull { it.high } ?: 0
        Row(Modifier.weight(0.58f).fillMaxHeight()) {
            days.forEach { d -> DayColumn(d, today, lowest, highest, unit, Modifier.weight(1f)) }
        }
    }
}

/** Ein Tag als Spalte: Wochentag, Symbol, Höchstwert, senkrechter Balken der Tagesspanne, Tiefstwert. */
@Composable
private fun DayColumn(day: DayForecast, today: LocalDate, lowest: Int, highest: Int, unit: Float, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(dayName(day.date, today), fontSize = (14 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1)
        Spacer(Modifier.height((6 * unit).dp))
        WeatherGlyph(day.condition, night = false, modifier = Modifier.size((26 * unit).dp))
        Spacer(Modifier.height((6 * unit).dp))
        Text("${day.high}°", fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        TempRange(day.low, day.high, lowest, highest, vertical = true, modifier = Modifier.weight(1f).width((6 * unit).dp).padding(vertical = (5 * unit).dp))
        Text("${day.low}°", fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
    }
}

@Composable
private fun WeatherLarge(weather: WeatherReport, today: LocalDate, unit: Float, height: Float) {
    Column(Modifier.fillMaxSize().padding(horizontal = (22 * unit).dp, vertical = (20 * unit).dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(weather.location, fontSize = (19 * unit).sp, lineHeight = (24 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        val days = weather.daily.take(count)
        val lowest = days.minOfOrNull { it.low } ?: 0
        val highest = days.maxOfOrNull { it.high } ?: 0
        days.forEach { d ->
            Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(dayName(d.date, today), Modifier.width((62 * unit).dp), fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                WeatherGlyph(d.condition, night = false, modifier = Modifier.size((28 * unit).dp))
                Text("${d.low}°", Modifier.width((48 * unit).dp), textAlign = TextAlign.End, fontSize = (17 * unit).sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary, maxLines = 1)
                TempRange(
                    d.low, d.high, lowest, highest, vertical = false,
                    current = weather.temp.takeIf { d.date == today },
                    modifier = Modifier.weight(1f).height((6 * unit).dp).padding(horizontal = (12 * unit).dp),
                )
                Text("${d.high}°", Modifier.width((40 * unit).dp), fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/**
 * Tagesspanne als Balken innerhalb der Spanne aller gezeigten Tage, von kalt (blau) nach warm (rot) eingefärbt wie in
 * der Wetter-App; [current] als weißer Punkt.
 */
@Composable
private fun TempRange(low: Int, high: Int, lowest: Int, highest: Int, vertical: Boolean, modifier: Modifier, current: Int? = null) {
    Canvas(modifier) {
        val span = max(1, highest - lowest).toFloat()
        val thick = if (vertical) size.width else size.height
        val length = if (vertical) size.height else size.width
        val r = thick / 2f
        // Entlang des Balkens: waagrecht von links (kalt) nach rechts, senkrecht von unten (kalt) nach oben.
        fun at(t: Float): Offset {
            val p = r + (t - lowest) / span * (length - 2 * r)
            return if (vertical) Offset(r, length - p) else Offset(p, r)
        }
        drawLine(Color.Black.copy(alpha = 0.22f), at(lowest.toFloat()), at(highest.toFloat()), thick, StrokeCap.Round)
        val a = at(low.toFloat())
        val b = at(high.toFloat())
        val stops = (0..3).map { i -> tempColor(low + (high - low) * i / 3f) }
        val brush = if (vertical) Brush.verticalGradient(stops.reversed(), startY = b.y, endY = max(a.y, b.y + 1f))
        else Brush.horizontalGradient(stops, startX = a.x, endX = max(b.x, a.x + 1f))
        drawLine(brush, a, b, thick, StrokeCap.Round)
        if (current != null) {
            val c = at(current.coerceIn(low, high).toFloat())
            drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.9f, c)
            drawCircle(Color.White, r * 1.25f, c)
        }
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
internal fun FaceCalendarTile(wide: Boolean, privacy: CalendarPrivacy, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val identity = remember { FaceIdentity.of(context) }
    val people = remember { ProfileStore.of(context) }
    // Nur eine von der Kamera erkannte Person, die noch vor dem Tablet steht; eine Profilwahl von Hand reicht nicht.
    val active = people.active
    val viewer = active.takeIf { it.id != HouseholdProfile.id && people.source == SignInSource.Face && identity.present == it.id }
    BoxWithConstraints(modifier.pressable(pressedScale = liquidPressScale(0.96f), onClick = onClick).liquidGlass(LocalDimens.current.tileRadius)) {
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
            now.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.GERMAN).uppercase(Locale.GERMAN),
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
    0 -> "Heute frei"
    1 -> "1 Termin heute"
    else -> "$n Termine heute"
}

@Composable
private fun LockedCalendar(wide: Boolean, privacy: CalendarPrivacy, unit: Float) {
    val now by rememberNow()
    // Ohne erkannte Person nie Inhalte; bei „Anzahl“ nur, wie viele Termine heute noch anstehen.
    val line = if (privacy == CalendarPrivacy.Count) countLabel(remainingToday(now)) else "Gesicht zeigen"
    if (!wide) {
        Column(Modifier.fillMaxSize().padding((18 * unit).dp), verticalArrangement = Arrangement.SpaceBetween) {
            DateBlock(now, unit, big = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = "Gesperrt", tint = HdColors.TextSecondary, modifier = Modifier.size((17 * unit).dp))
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
                Icon(painterResource(R.drawable.ic_lock), contentDescription = "Gesperrt", tint = Color.White, modifier = Modifier.size((26 * unit).dp))
            }
            Spacer(Modifier.height((10 * unit).dp))
            Text(line, fontSize = (18 * unit).sp, lineHeight = (22 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (privacy == CalendarPrivacy.Count) "Gesicht zeigen für Details" else "für deine Termine",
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
                if (events.isEmpty()) Text("Keine Termine", fontSize = (15 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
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
                Text("Keine Termine", fontSize = (17 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("in den nächsten zwei Wochen", fontSize = (14 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
            }
            var lastDay: LocalDate? = null
            events.forEach { e ->
                if (e.date != lastDay) {
                    lastDay = e.date
                    // Ab dem zweiten Tag eine kleine Überschrift, heute steht schon links.
                    if (e.date != today || events.first().date != today) {
                        Text(
                            when (e.date) {
                                today -> "HEUTE"
                                today.plusDays(1) -> "MORGEN"
                                else -> if (farAway(e.date, today)) e.date.format(farDate).uppercase(Locale.GERMAN)
                                else e.date.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.GERMAN).uppercase(Locale.GERMAN)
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
                e.allDay -> "ganztägig"
                e.end != null -> "${e.start!!.format(hm)}–${e.end.format(hm)}"
                else -> e.start!!.format(hm)
            }
            val day = when {
                !withDay || e.date == today -> null
                e.date == today.plusDays(1) -> "Morgen"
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
        modifier.size((26 * unit).dp).clip(CircleShape).background(person.color).semantics { contentDescription = "Kalender von ${person.displayName}" },
        contentAlignment = Alignment.Center,
    ) {
        Text(person.initials.take(1), fontSize = (13 * unit).sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}
