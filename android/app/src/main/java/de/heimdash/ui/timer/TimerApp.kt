package de.heimdash.ui.timer

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.AppScaffold
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.RecentTimer
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import de.heimdash.ui.components.EmptyState
import de.heimdash.ui.components.glass
import de.heimdash.ui.theme.HdColors
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.TimerDial
import de.heimdash.ui.faces.TimerOrange
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import java.time.Duration
import de.heimdash.ui.theme.Inter

private val StopGray = Color(0xFF3A3A3C)

/**
 * Ein Startknopf für die gewählte Dauer. Gestartete Timer öffnen das große Zifferblatt;
 * die Übersicht bietet laufende Timer und frühere Zeiten zum erneuten Auswählen.
 */
@Composable
fun TimerApp(timers: Timers, modifier: Modifier = Modifier) {
    val clock = rememberTimerClock()
    var expandedId by rememberSaveable { mutableStateOf(timers.entries.firstOrNull()?.id) }
    val ringing = timers.entries.firstOrNull { it.phase == TimerPhase.Ringing }
    val expanded = ringing ?: expandedId?.let(timers::get)
    if (expanded != null) {
        BackHandler { expandedId = null }
        TimerFullScreen(expanded, timers, clock, onOverview = { expandedId = null }, modifier)
    } else {
        AppScaffold(stringResource(R.string.timer_title), modifier) { padding ->
            Row(Modifier.fillMaxSize().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                TimerSetup(timers, { expandedId = it.id }, Modifier.weight(1.2f).fillMaxHeight().padding(padding))
                TimerList(timers, clock, padding, { expandedId = it.id }, Modifier.weight(0.8f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun TimerSetup(timers: Timers, onStarted: (TimerEntry) -> Unit, modifier: Modifier) {
    var hours by rememberSaveable { mutableIntStateOf(0) }
    var minutes by rememberSaveable { mutableIntStateOf(1) }
    var seconds by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val length = Duration.ofSeconds(hours * 3600L + minutes * 60L + seconds)

    fun start() {
        // Beim Antippen die Zustände lesen: ein gemerkter Funktionsverweis darf keine alte Dauer starten.
        val selected = Duration.ofSeconds(hours * 3600L + minutes * 60L + seconds)
        if (selected.isZero) return
        focus.clearFocus()
        onStarted(timers.start(selected, name))
        name = ""
    }

    BoxWithConstraints(modifier) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.timer_duration), fontSize = 18.sp, color = Color.White.copy(alpha = 0.55f))
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WheelPicker(24, hours, { hours = it }, stringResource(R.string.timer_unit_h), Modifier.weight(1f), rowHeight = 68.dp, visibleRows = 3)
                WheelPicker(60, minutes, { minutes = it }, stringResource(R.string.timer_unit_min), Modifier.weight(1f), rowHeight = 68.dp, visibleRows = 3)
                WheelPicker(60, seconds, { seconds = it }, stringResource(R.string.timer_unit_sec), Modifier.weight(1f), rowHeight = 68.dp, visibleRows = 3)
            }
            Spacer(Modifier.height(28.dp))
            Box(Modifier.width(300.dp).glass(RoundedCornerShape(22.dp)).padding(horizontal = 20.dp, vertical = 14.dp)) {
                if (name.isEmpty()) Text(stringResource(R.string.timer_name_optional), fontSize = 18.sp, color = Color.White.copy(alpha = 0.45f))
                BasicTextField(
                    name, { name = it.take(24) }, singleLine = true,
                    textStyle = TextStyle(fontFamily = Inter, fontSize = 18.sp, color = Color.White), cursorBrush = SolidColor(TimerOrange),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }), modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.size(100.dp).pressable(pressedScale = 0.9f) { start() }.clip(CircleShape)
                    .background(if (length.isZero) StopGray else HdColors.SystemGreen.copy(alpha = 0.25f))
                    .semantics(mergeDescendants = true) { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.timer_start), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = if (length.isZero) Color.White.copy(alpha = 0.4f) else HdColors.SystemGreen)
            }
        }
    }
}

@Composable
private fun TimerList(timers: Timers, clock: State<Long>, padding: PaddingValues, onOpen: (TimerEntry) -> Unit, modifier: Modifier) {
    LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val active = timers.entries.filter { it.phase != TimerPhase.Ringing }
        if (active.isNotEmpty()) {
            item(key = "aktiv") { SectionTitle("Aktiv") }
            items(active, key = { it.id }) { entry -> ActiveRow(entry, timers, clock, Modifier.animateItem()) { onOpen(entry) } }
        }
        if (timers.recents.isNotEmpty()) {
            item(key = "zuletzt") { SectionTitle("Zuletzt") }
            items(timers.recents, key = { "r-${it.name}-${it.duration.seconds}" }) { recent ->
                RecentRow(recent, Modifier.animateItem()) { onOpen(timers.start(recent.duration, recent.name)) }
            }
        }
        if (active.isEmpty() && timers.recents.isEmpty()) {
            item { EmptyState(R.drawable.ic_timer, stringResource(R.string.timer_none), Modifier.fillMaxWidth().padding(top = 36.dp), hint = stringResource(R.string.timer_none_hint)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(top = 6.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
}

@Composable
private fun ActiveRow(entry: TimerEntry, timers: Timers, clock: State<Long>, modifier: Modifier, onOpen: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TimerDial(entry, clock, Modifier.size(72.dp).pressable(onClick = onOpen), compact = true)
        Column(Modifier.weight(1f).pressable(onClick = onOpen)) {
            LiveTime(
                entry, clock,
                TextStyle(fontFamily = InterDisplay, fontSize = 40.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", color = Color.White),
            )
            Text(
                if (entry.kind == de.heimdash.data.TimerKind.Timer) entry.name?.let(de.heimdash.data.TimerEmoji::label) ?: stringResource(R.string.timer_title) else entry.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TimerOrange,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RoundButton("+1", StopGray, label = "Eine Minute mehr", onClick = { timers.addMinute(entry.id) })
        if (entry.phase == TimerPhase.Running) {
            RoundButton(null, TimerOrange.copy(alpha = 0.3f), R.drawable.ic_pause, label = stringResource(R.string.timer_pause)) { timers.pause(entry.id) }
        } else {
            RoundButton(null, TimerOrange.copy(alpha = 0.3f), R.drawable.ic_play_arrow, label = "Fortsetzen") { timers.resume(entry.id) }
        }
        RoundButton(null, StopGray, R.drawable.ic_close, label = "Timer abbrechen") { timers.cancel(entry.id) }
    }
}

@Composable
private fun RecentRow(recent: RecentTimer, modifier: Modifier, onStart: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.97f, onClick = onStart)
            .glass(RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(recent.duration.spokenShort(), fontFamily = InterDisplay, fontSize = 26.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            recent.name?.let { Text(de.heimdash.data.TimerEmoji.label(it), fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Box(Modifier.size(52.dp).clip(CircleShape).background(HdColors.SystemGreen.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_play_arrow), stringResource(R.string.timer_start_a11y), tint = HdColors.SystemGreen, modifier = Modifier.size(28.dp))
        }
    }
}

/** Ein gestarteter Timer füllt die Ansicht; der Strichring bleibt auch vor dem Ablauf sichtbar. */
@Composable
private fun TimerFullScreen(entry: TimerEntry, timers: Timers, clock: State<Long>, onOverview: () -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val dialSize = minOf(maxWidth - 48.dp, maxHeight - 190.dp).coerceAtLeast(160.dp)
        Column(Modifier.fillMaxSize().padding(top = 76.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            TimerDial(entry, clock, Modifier.size(dialSize))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (entry.phase == TimerPhase.Ringing) {
                    PillButton(stringResource(R.string.timer_stop), TimerOrange) { timers.cancel(entry.id) }
                    PillButton(stringResource(R.string.timer_plus_minute), StopGray) { timers.addMinute(entry.id) }
                    PillButton(stringResource(R.string.timer_repeat), StopGray) { timers.repeat(entry.id) }
                } else {
                    PillButton(stringResource(R.string.timer_cancel), StopGray) { timers.cancel(entry.id) }
                    PillButton(if (entry.phase == TimerPhase.Running) stringResource(R.string.timer_pause) else stringResource(R.string.timer_resume), TimerOrange) {
                        if (entry.phase == TimerPhase.Running) timers.pause(entry.id) else timers.resume(entry.id)
                    }
                }
                PillButton(stringResource(R.string.timer_overview), StopGray, onOverview)
            }
        }
    }
}

@Composable
/** Runder Knopf in Timer-Farben; [label] sagt der Screenreader an. Mindestens 48 dp groß. */
internal fun RoundButton(
    text: String?,
    fill: Color,
    icon: Int? = null,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    label: String? = text,
    onClick: () -> Unit,
) {
    val s = size.coerceAtLeast(48.dp)
    Box(
        Modifier
            .size(s)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .clip(CircleShape)
            .background(fill)
            .semantics(mergeDescendants = true) { role = Role.Button; if (label != null) contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(s * 0.45f))
        else if (text != null) Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun PillButton(label: String, fill: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(32.dp))
            .background(fill)
            .padding(horizontal = 32.dp, vertical = 18.dp),
    ) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (fill == TimerOrange) Color.Black else Color.White, maxLines = 1)
    }
}

/** „10 Min“, „1 Std 30 Min“, „45 Sek“ */
internal fun Duration.spokenShort(): String = buildList {
    if (toHours() > 0) add(AppText.plural(R.plurals.timer_spoken_h, toHours().toInt(), toHours().toInt()))
    if (toMinutesPart() > 0) add(AppText.plural(R.plurals.timer_spoken_min, toMinutesPart(), toMinutesPart()))
    if (toSecondsPart() > 0) add(AppText.plural(R.plurals.timer_spoken_sec, toSecondsPart(), toSecondsPart()))
}.ifEmpty { listOf(AppText.plural(R.plurals.timer_spoken_sec, 0, 0)) }.joinToString(" ")

@Preview(name = "Timer-App", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun TimerAppPreview() {
    HeimDashTheme {
        TimerApp(Timers().apply { start(Duration.ofMinutes(10), "Pizza"); start(Duration.ofMinutes(7), "Eier") })
    }
}
