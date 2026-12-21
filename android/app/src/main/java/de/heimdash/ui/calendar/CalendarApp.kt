package de.heimdash.ui.calendar

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.softEdges
import de.heimdash.ui.components.slidingHighlight
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.AppChromeInsets
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.theme.HdColors
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.CalEvent
import de.heimdash.data.Calendars
import de.heimdash.data.ProfileStore
import de.heimdash.ui.launcher.ProfileAvatar
import androidx.compose.ui.platform.LocalContext
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HeimDashTheme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private val Paper = Color(0xFFEEF4FA)
private val Ink = Color(0xFF1C2433)
private val Muted = Color(0xFF8A93A3)
private val Red = HdColors.SystemRed
private const val CenterPage = 1200
private val hm = DateTimeFormatter.ofPattern("HH:mm")
private val dayTitle get() = de.heimdash.ui.AppFormat.date("dMMMM")
private val weekdays = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

/**
 * Kalender wie bei HomeView: hell, ein Monat pro Seite, senkrecht zum nächsten Monat wischen.
 * In jedem Tag stehen die Termine als farbige Streifen; Antippen zeigt rechts den Tag im Detail.
 * [trailing] steht oben rechts vor der Uhr, z. B. für wen der Kalender gerade angezeigt wird.
 */
@Composable
fun CalendarApp(modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val thisMonth = YearMonth.from(today)
    val pager = rememberPagerState(initialPage = CenterPage) { CenterPage * 2 }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(today) }
    val shown = thisMonth.plusMonths((pager.currentPage - CenterPage).toLong())
    val context = LocalContext.current
    val people = remember { ProfileStore.of(context) }
    // Nach dem Wechsel in einen anderen Monat folgt die Seitenleiste: heute im aktuellen Monat, sonst der Erste.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val month = thisMonth.plusMonths((page - CenterPage).toLong())
            if (YearMonth.from(selected) != month) selected = if (month == YearMonth.from(today)) today else month.atDay(1)
        }
    }

    Column(modifier.fillMaxSize().background(Paper).padding(start = 28.dp, end = 28.dp, top = 20.dp).navigationBarsPadding().padding(bottom = 26.dp)) {
        // Links bleibt Platz für das Schließen-Kreuz, rechts für die Uhrzeit.
        Row(Modifier.padding(start = AppChromeInsets.Start - 28.dp, end = AppChromeInsets.End - 28.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(shown, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "month", modifier = Modifier.weight(1f)) { m ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(m.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.width(12.dp))
                    Text("${m.year}", Modifier.padding(bottom = 5.dp), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Red)
                }
            }
            NavButton(R.drawable.ic_expand_less, stringResource(R.string.cal_prev_month)) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
            Spacer(Modifier.width(10.dp))
            NavButton(R.drawable.ic_expand_more, stringResource(R.string.cal_next_month)) { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
            Spacer(Modifier.width(14.dp))
            Text(
                stringResource(R.string.cal_today),
                Modifier
                    .clip(CircleShape)
                    .background(Red)
                    .pressable(pressedScale = 0.92f) {
                        selected = today
                        scope.launch { pager.animateScrollToPage(CenterPage) }
                    }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
            trailing()
            // Für wen die persönlichen Kalender gerade gelten; das Haus steht für alle zusammen.
            if (people.profiles.isNotEmpty()) {
                Spacer(Modifier.width(14.dp))
                ProfileAvatar(people.active, 48.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth()) {
                    weekdays.forEachIndexed { i, d ->
                        Text(d, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (i >= 5) Muted else Ink.copy(alpha = 0.7f))
                    }
                }
                Spacer(Modifier.height(6.dp))
                VerticalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1) { page ->
                    MonthGrid(
                        month = thisMonth.plusMonths((page - CenterPage).toLong()),
                        today = today,
                        selected = selected,
                        onSelect = { selected = it },
                    )
                }
            }
            Spacer(Modifier.width(22.dp))
            DayPanel(selected, today, Modifier.width(340.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun NavButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color.White).pressable(pressedScale = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = Ink, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val weeks = ((ChronoUnit.DAYS.between(start, month.atEndOfMonth()) / 7) + 1).toInt()
    val index = ChronoUnit.DAYS.between(start, selected).toInt().takeIf { it in 0 until weeks * 7 }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rowH = maxHeight / weeks
        // Die Auswahl gleitet als helle Fläche von Tag zu Tag, statt in jeder Zelle neu aufzublenden.
        Column(
            Modifier.fillMaxSize().drawBehind {
                // Wochenenden dezent als hellere Spalte, unter der gleitenden Auswahl.
                val inset = 3.dp.toPx()
                val cellW = size.width / 7f
                drawRoundRect(
                    Ink.copy(alpha = 0.035f),
                    Offset(5 * cellW + inset, inset),
                    Size(2 * cellW - 2 * inset, size.height - 2 * inset),
                    CornerRadius(14.dp.toPx()),
                )
            }.slidingHighlight(index, Color.White.copy(alpha = 0.9f), radius = 14.dp) { size ->
                val i = index ?: return@slidingHighlight null
                val line = 1.dp.toPx()
                val cellW = size.width / 7f
                val cellH = (size.height - weeks * line) / weeks
                val inset = 3.dp.toPx()
                val left = (i % 7) * cellW + inset
                val top = (i / 7) * (cellH + line) + line + inset
                Rect(left, top, left + cellW - 2 * inset, top + cellH - 2 * inset)
            },
        ) {
            for (w in 0 until weeks) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.copy(alpha = 0.08f)))
                Row(Modifier.weight(1f)) {
                    for (d in 0 until 7) {
                        val day = start.plusDays((w * 7 + d).toLong())
                        DayCell(day, day.month == month.month, day == today, rowH, Modifier.weight(1f)) { onSelect(day) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, inMonth: Boolean, isToday: Boolean, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val events = if (inMonth) Calendars.eventsOn(day) else emptyList()
    // Platz für Streifen: Zeilenhöhe minus Trennlinie, Ränder (2 × 3 dp außen und innen) und Kopf (24 + 2 dp);
    // je Streifen 18 dp. Auf dem Tablet (Zeilen ab etwa 95 dp) passen so mindestens drei. „+n“ steht im Kopf
    // neben der Tageszahl und kostet keinen Streifen.
    val fits = ((height.value - 1f - 12f - 26f) / ChipStep).toInt().coerceAtLeast(0)
    val visible = minOf(events.size, fits)
    Column(
        modifier
            .fillMaxHeight()
            .padding(3.dp)
            .clip(SquircleShape(14.dp))
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(if (isToday) Red else Color.Transparent), contentAlignment = Alignment.Center) {
                Text(
                    "${day.dayOfMonth}",
                    fontSize = 16.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        isToday -> Color.White
                        !inMonth -> Muted.copy(alpha = 0.6f)
                        else -> Ink
                    },
                    maxLines = 1,
                )
            }
            if (events.size > visible) {
                Text(
                    "+${events.size - visible}",
                    Modifier.align(Alignment.CenterEnd).padding(end = 2.dp),
                    fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = Muted, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        events.take(visible).forEach { EventChip(it) }
    }
}

/** Höhe eines Streifens samt Abstand darunter (14 sp Zeile + 2 dp Innenrand + 2 dp Abstand). */
private const val ChipStep = 18f

/** Termin als Streifen in Kalenderfarbe; ganztägige mit kräftigerer Fläche. */
@Composable
private fun EventChip(e: CalEvent) {
    val c = e.calendar.color
    Text(
        e.title,
        Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
            .clip(SquircleShape(6.dp))
            .background(if (e.allDay) c.copy(alpha = 0.5f) else c.copy(alpha = 0.22f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = lerp(c, Ink, 0.62f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DayPanel(day: LocalDate, today: LocalDate, modifier: Modifier) {
    Column(
        modifier
            .shadow(16.dp, SquircleShape(30.dp), ambientColor = Ink.copy(alpha = 0.2f), spotColor = Ink.copy(alpha = 0.2f))
            .clip(SquircleShape(30.dp))
            .background(Color.White)
            .padding(24.dp),
    ) {
        // Oben rot der Wochentag (bei heute, morgen, gestern davor das Wort), darunter das Datum ohne Wochentag,
        // damit es auch in der schmalen Spalte in eine Zeile passt.
        val weekday = day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        Text(
            when (day) {
                today -> AppText.get(R.string.cal_today_weekday, weekday)
                today.plusDays(1) -> AppText.get(R.string.cal_tomorrow_weekday, weekday)
                today.minusDays(1) -> AppText.get(R.string.cal_yesterday_weekday, weekday)
                else -> weekday
            },
            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Red, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(day.format(dayTitle), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        AnimatedContent(day, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "events", modifier = Modifier.weight(1f)) { d ->
            val list = Calendars.eventsOn(d)
            if (list.isEmpty()) {
                Text(stringResource(R.string.cal_no_events), fontSize = 18.sp, color = Muted)
            } else {
                val scroll = rememberScrollState()
                // Jeder Termin nennt seinen Kalender selbst, eine Legende darunter braucht es nicht.
                Column(
                    Modifier
                        .softEdges(top = { 0f }, background = EdgeBackground.Solid(Color.White), bottom = 24.dp, strength = { if (scroll.canScrollForward) 1f else 0f })
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    list.forEach { EventRow(it) }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: CalEvent) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(66.dp), horizontalAlignment = Alignment.End) {
            if (e.allDay) {
                Text(stringResource(R.string.cal_all_day), fontSize = 13.sp, color = Muted, maxLines = 1, softWrap = false)
            } else {
                Text(e.start!!.format(hm), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                e.end?.let { Text(it.format(hm), fontSize = 13.sp, color = Muted) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier
                .weight(1f)
                .clip(SquircleShape(12.dp))
                .background(e.calendar.color.copy(alpha = 0.16f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(5.dp).height(50.dp).background(e.calendar.color))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(e.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(e.calendar.color))
                    Spacer(Modifier.width(5.dp))
                    Text(e.calendar.label, fontSize = 13.sp, color = lerp(e.calendar.color, Ink, 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Preview(name = "Kalender-App", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CalendarAppPreview() {
    HeimDashTheme { CalendarApp() }
}
