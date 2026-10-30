package de.heimdash.ui.timer

import de.heimdash.ui.components.AppScaffold
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.RecentTimer
import de.heimdash.data.TimerEntry
import de.heimdash.data.TimerPhase
import de.heimdash.data.Timers
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.TimerDial
import de.heimdash.ui.faces.TimerOrange
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import java.time.Duration

private val quickMinutes = listOf(1L, 3L, 5L, 10L, 15L, 30L)
private val StopGray = Color(0xFF3A3A3C)

/**
 * Timer-App: links Drehräder für Stunden, Minuten und Sekunden, ein optionaler Name, Schnellwahl und Start;
 * rechts die laufenden Timer und die zuletzt benutzten. Klingelt ein Timer, zeigt die App das selbst groß.
 */
@Composable
fun TimerApp(timers: Timers, modifier: Modifier = Modifier) {
    val clock = rememberTimerClock()
    val ringing = timers.entries.firstOrNull { it.phase == TimerPhase.Ringing }
    Box(modifier.fillMaxSize()) {
        AppScaffold("Timer") { padding ->
            Row(Modifier.fillMaxSize().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                TimerSetup(timers, Modifier.weight(1f).fillMaxHeight().padding(padding))
                TimerList(timers, clock, padding, Modifier.weight(1f).fillMaxHeight())
            }
        }
        AnimatedVisibility(
            visible = ringing != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(350), initialScale = 0.92f),
            exit = fadeOut(tween(250)),
        ) {
            var shown by remember { mutableStateOf<TimerEntry?>(null) }
            if (ringing != null) shown = ringing
            shown?.let { RingingView(it, timers, clock, extra = timers.ringing.size - 1) }
        }
    }
}

@Composable
private fun TimerSetup(timers: Timers, modifier: Modifier) {
    var hours by rememberSaveable { mutableIntStateOf(0) }
    var minutes by rememberSaveable { mutableIntStateOf(5) }
    var seconds by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val length = Duration.ofSeconds(hours * 3600L + minutes * 60L + seconds)

    fun start() {
        if (length.isZero) return
        focus.clearFocus()
        timers.start(length, name)
        name = ""
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WheelPicker(24, hours, { hours = it }, "Std")
            WheelPicker(60, minutes, { minutes = it }, "Min")
            WheelPicker(60, seconds, { seconds = it }, "Sek")
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            quickMinutes.forEach { m ->
                val selected = hours == 0 && seconds == 0 && minutes.toLong() == m
                Box(
                    Modifier
                        .pressable(pressedScale = 0.9f) {
                            hours = 0; minutes = m.toInt(); seconds = 0
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) TimerOrange.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.1f))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text("$m Min", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                Modifier
                    .width(300.dp)
                    .glass(RoundedCornerShape(26.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            ) {
                if (name.isEmpty()) Text("Name (optional)", fontSize = 20.sp, color = Color.White.copy(alpha = 0.45f))
                BasicTextField(
                    name,
                    { name = it.take(24) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 20.sp, color = Color.White),
                    cursorBrush = SolidColor(TimerOrange),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { start() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier
                    .size(96.dp)
                    .pressable(pressedScale = 0.9f, onClick = ::start)
                    .clip(CircleShape)
                    .background(if (length.isZero) StopGray else Color(0xFF30D158).copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("Start", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = if (length.isZero) Color.White.copy(alpha = 0.4f) else Color(0xFF30D158))
            }
        }
    }
}

@Composable
private fun TimerList(timers: Timers, clock: State<Long>, padding: PaddingValues, modifier: Modifier) {
    LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val active = timers.entries.filter { it.phase != TimerPhase.Ringing }
        if (active.isNotEmpty()) {
            item(key = "aktiv") { SectionTitle("Aktiv") }
            items(active, key = { it.id }) { entry -> ActiveRow(entry, timers, clock, Modifier.animateItem()) }
        }
        if (timers.recents.isNotEmpty()) {
            item(key = "zuletzt") { SectionTitle("Zuletzt") }
            items(timers.recents, key = { "r-${it.name}-${it.duration.seconds}" }) { recent ->
                RecentRow(recent, Modifier.animateItem()) { timers.start(recent.duration, recent.name) }
            }
        }
        if (active.isEmpty() && timers.recents.isEmpty()) {
            item { Text("Noch keine Timer", fontSize = 20.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(top = 60.dp)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(top = 6.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
}

@Composable
private fun ActiveRow(entry: TimerEntry, timers: Timers, clock: State<Long>, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TimerDial(entry, clock, Modifier.size(96.dp))
        Column(Modifier.weight(1f)) {
            LiveTime(
                entry, clock,
                TextStyle(fontFamily = InterDisplay, fontSize = 40.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", color = Color.White),
            )
            Text(
                entry.name ?: "Timer",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TimerOrange,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RoundButton("+1", StopGray, onClick = { timers.addMinute(entry.id) })
        if (entry.phase == TimerPhase.Running) {
            RoundButton(null, TimerOrange.copy(alpha = 0.3f), R.drawable.ic_pause) { timers.pause(entry.id) }
        } else {
            RoundButton(null, TimerOrange.copy(alpha = 0.3f), R.drawable.ic_play_arrow) { timers.resume(entry.id) }
        }
        RoundButton(null, StopGray, R.drawable.ic_close) { timers.cancel(entry.id) }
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
            Text(recent.duration.spokenShort(), fontFamily = InterDisplay, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            recent.name?.let { Text(it, fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f)) }
        }
        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF30D158).copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_play_arrow), "Starten", tint = Color(0xFF30D158), modifier = Modifier.size(28.dp))
        }
    }
}

/** Der Ablauf, groß in der App: Zifferblatt pulsiert, darunter Stopp, +1 Min und Wiederholen. */
@Composable
private fun RingingView(entry: TimerEntry, timers: Timers, clock: State<Long>, extra: Int) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        1f, 1.04f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "pulse",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            // Tippen daneben nicht an die Liste darunter durchreichen.
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TimerDial(entry, clock, Modifier.size(360.dp).graphicsLayer { scaleX = pulse; scaleY = pulse })
            Text(entry.name ?: "Timer", fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(
                if (extra > 0) "Timer abgelaufen · $extra weitere" else "Timer abgelaufen",
                fontSize = 22.sp,
                color = TimerOrange,
                letterSpacing = 0.02.em,
            )
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                PillButton("Wiederholen", StopGray) { timers.repeat(entry.id) }
                PillButton("+1 Min", StopGray) { timers.addMinute(entry.id) }
                PillButton("Stopp", TimerOrange) { timers.cancel(entry.id) }
            }
        }
    }
}

@Composable
internal fun RoundButton(text: String?, fill: Color, icon: Int? = null, size: androidx.compose.ui.unit.Dp = 56.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressable(pressedScale = 0.88f, onClick = onClick).clip(CircleShape).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(painterResource(icon), text, tint = Color.White, modifier = Modifier.size(size * 0.45f))
        else if (text != null) Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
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
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (fill == TimerOrange) Color.Black else Color.White)
    }
}

/** „10 Min“, „1 Std 30 Min“, „45 Sek“ */
internal fun Duration.spokenShort(): String = buildList {
    if (toHours() > 0) add("${toHours()} Std")
    if (toMinutesPart() > 0) add("${toMinutesPart()} Min")
    if (toSecondsPart() > 0) add("${toSecondsPart()} Sek")
}.ifEmpty { listOf("0 Sek") }.joinToString(" ")

@Preview(name = "Timer-App", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun TimerAppPreview() {
    HeimDashTheme {
        TimerApp(Timers().apply { start(Duration.ofMinutes(10), "Pizza"); start(Duration.ofMinutes(7), "Eier") })
    }
}
