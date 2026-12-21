package de.heimdash.ui.intercom

import de.heimdash.tr
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.heimdash.R
import de.heimdash.data.HaMusic
import de.heimdash.data.HomeState
import de.heimdash.data.TabletAudio
import de.heimdash.intercom.Intercom
import de.heimdash.intercom.IntercomChoices
import de.heimdash.intercom.IntercomRecorder
import de.heimdash.intercom.IntercomSender
import de.heimdash.intercom.IntercomTarget
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.theme.Inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ganzer Bildschirm in Orange wie beim HomeView-Gegensprechen. */
private val IntercomOrange = Color(0xFFFF9500)
private val UndoYellow = Color(0xFFFFD60A)
private val SendRed = Color(0xFFFF3B30)
private val Ink = Color(0xFF1C1C1E)
private val ButtonSize = 96.dp

/**
 * Gegensprechen als Vollbild über allem, sichtbar solange [Intercom.visible]. In `HeimDashApp` einmal einhängen;
 * geöffnet wird es von überall mit [Intercom.open].
 */
@Composable
fun IntercomOverlay(home: HomeState) {
    AnimatedVisibility(
        visible = Intercom.visible,
        enter = fadeIn(tween(200)) + scaleIn(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.96f),
        exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.98f),
    ) {
        key(Intercom.session) { IntercomScreen(home, onClose = Intercom::close) }
    }
}

private enum class Step { Recording, Sending, Sent, Failed }

/**
 * Schritt 1 von 2: Aufnahme läuft sofort, mittig die weiße Wellenform mit dem Live-Pegel. Oben das Ziel („An alle ⌄“),
 * unten links Rückgängig (gelb, neu aufnehmen), unten rechts Senden (rot). Schritt 2 von 2: Senden und Bestätigung,
 * danach schließt die Ansicht von selbst.
 */
@Composable
private fun IntercomScreen(home: HomeState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    val recorder = remember { IntercomRecorder() }
    val choices = remember(HaMusic.players, home.devices.toList(), home.rooms.toList()) {
        IntercomChoices.from(HaMusic.players, home.devices, home.rooms, runCatching { TabletAudio.id }.getOrNull())
    }
    var target by remember { mutableStateOf(choices.target(Intercom.preset)) }
    var picking by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(Step.Recording) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var mic by remember { mutableStateOf(micAllowed()) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        mic = granted
        if (granted) recorder.start()
    }
    LaunchedEffect(Unit) { if (mic) recorder.start() else askMic.launch(Manifest.permission.RECORD_AUDIO) }
    DisposableEffect(Unit) { onDispose { recorder.stop() } }
    BackHandler { if (picking) picking = false else onClose() }

    fun send() {
        val speakers = choices.resolve(target)
        recorder.stop()
        val wav = recorder.wav()
        if (wav == null) {
            problem = tr(R.string.ic_nothing_recorded)
            return
        }
        step = Step.Sending
        scope.launch {
            when (val result = IntercomSender.send(wav, speakers)) {
                IntercomSender.Result.Sent -> {
                    step = Step.Sent
                    delay(1_600)
                    onClose()
                }
                is IntercomSender.Result.Failed -> {
                    problem = result.message
                    step = Step.Failed
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(IntercomOrange)
            // Berührungen gehen nicht an die Fläche darunter.
            .pointerInput(Unit) { detectTapGestures { picking = false } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 40.dp, vertical = 28.dp),
    ) {
        CircleButton(
            fill = Color.White.copy(alpha = 0.22f),
            size = 52.dp,
            label = tr(R.string.cmn_close),
            modifier = Modifier.align(Alignment.TopStart),
            onClick = onClose,
        ) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }

        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                if (step == Step.Recording) tr(R.string.ic_step1) else tr(R.string.ic_step2),
                fontFamily = Inter,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = step == Step.Recording && choices.targets.isNotEmpty(), role = Role.Button) { picking = !picking }
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(target.label, fontFamily = Inter, fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (choices.targets.size > 1) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right), contentDescription = tr(R.string.ic_choose_target), tint = Color.White,
                        modifier = Modifier.size(34.dp).rotate(90f),
                    )
                }
            }
        }

        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            when (step) {
                Step.Recording -> {
                    Waveform(recorder, Modifier.fillMaxWidth(0.72f).height(220.dp))
                    val text = when {
                        !mic -> tr(R.string.wake_mic_not_allowed)
                        choices.speakers.isEmpty() -> tr(R.string.ic_no_speakers)
                        problem != null -> problem!!
                        recorder.recording -> clock(recorder.seconds)
                        else -> tr(R.string.ic_recorded, clock(recorder.seconds))
                    }
                    Text(text, fontFamily = Inter, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f))
                }
                Step.Sending -> Status(tr(R.string.ic_sending))
                Step.Sent -> {
                    CheckMark(Modifier.size(120.dp))
                    Status(tr(R.string.ic_sent))
                }
                Step.Failed -> Status(problem ?: tr(R.string.ic_send_failed))
            }
        }

        if (step == Step.Recording || step == Step.Failed) {
            CircleButton(
                fill = UndoYellow,
                size = ButtonSize,
                label = tr(R.string.ic_record_again),
                modifier = Modifier.align(Alignment.BottomStart),
                onClick = {
                    problem = null
                    step = Step.Recording
                    if (mic) recorder.start() else askMic.launch(Manifest.permission.RECORD_AUDIO)
                },
            ) { UndoGlyph(Modifier.size(40.dp)) }
            CircleButton(
                fill = SendRed,
                size = ButtonSize,
                label = tr(R.string.ic_send),
                enabled = choices.speakers.isNotEmpty() && mic,
                modifier = Modifier.align(Alignment.BottomEnd),
                onClick = ::send,
            ) { SendGlyph(Modifier.size(40.dp)) }
        }

        if (picking) {
            TargetMenu(
                choices.targets,
                selected = target,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 124.dp),
            ) {
                target = it
                picking = false
            }
        }
    }
}

@Composable
private fun Status(text: String) {
    Text(text, fontFamily = Inter, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
}

/** „0:07“ */
private fun clock(seconds: Float): String {
    val s = seconds.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * Große weiße Wellenform: [IntercomRecorder.Bars] abgerundete Balken, die neuesten rechts, symmetrisch um die Mitte.
 * Liest nur [IntercomRecorder.tick] im Zeichnen, damit pro neuem Pegel ausschließlich diese Fläche neu gezeichnet wird.
 */
@Composable
private fun Waveform(recorder: IntercomRecorder, modifier: Modifier) {
    androidx.compose.foundation.layout.Spacer(
        modifier
            .semantics { contentDescription = tr(R.string.ic_level) }
            .drawWithCache {
                val bars = IntercomRecorder.Bars
                val slot = size.width / bars
                val bw = slot * 0.55f
                val cy = size.height / 2f
                val radius = CornerRadius(bw / 2f)
                onDrawBehind {
                    val tick = recorder.tick
                    val live = recorder.recording
                    for (i in 0 until bars) {
                        // Ältester Pegel links, neuester rechts.
                        val level = recorder.levels[((tick + i) % bars + bars) % bars]
                        val h = maxOf(bw, (0.06f + 0.94f * level) * size.height)
                        val x = i * slot + (slot - bw) / 2f
                        drawRoundRect(Color.White, Offset(x, cy - h / 2f), Size(bw, h), radius, alpha = if (live) 1f else 0.75f)
                    }
                }
            },
    )
}

/** Auswahl des Ziels: an alle, Räume, einzelne Lautsprecher und Tablets. */
@Composable
private fun TargetMenu(targets: List<IntercomTarget>, selected: IntercomTarget, modifier: Modifier, onPick: (IntercomTarget) -> Unit) {
    Column(
        modifier
            .widthIn(min = 320.dp, max = 460.dp)
            .heightIn(max = 460.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
    ) {
        targets.forEachIndexed { i, t ->
            val header = when {
                i == 1 && t is IntercomTarget.Room -> tr(R.string.ic_rooms)
                t is IntercomTarget.Speaker && targets.getOrNull(i - 1) !is IntercomTarget.Speaker -> tr(R.string.ic_speakers)
                else -> null
            }
            if (header != null) {
                Text(header, fontFamily = Inter, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF8E8E93), modifier = Modifier.padding(start = 22.dp, top = 12.dp, bottom = 4.dp))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(t) }
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val suffix = (t as? IntercomTarget.Speaker)?.speaker?.takeIf { it.tablet }?.let { tr(R.string.ic_tablet_suffix) }.orEmpty()
                Text(t.label + suffix, fontFamily = Inter, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                if (t == selected) Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.cmn_selected), tint = IntercomOrange, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun CircleButton(
    fill: Color,
    size: Dp,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) fill else fill.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Eigener Rückgängig-Pfeil: Bogen gegen den Uhrzeigersinn mit Spitze. */
@Composable
private fun UndoGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val line = w * 0.11f
        drawArc(Ink, startAngle = 200f, sweepAngle = 250f, useCenter = false, topLeft = Offset(w * 0.2f, w * 0.18f), size = Size(w * 0.62f, w * 0.62f), style = Stroke(line, cap = StrokeCap.Round))
        // Pfeilspitze am Anfang des Bogens (links oben).
        val tip = Offset(w * 0.16f, w * 0.34f)
        drawLine(Ink, tip, Offset(w * 0.14f, w * 0.10f), line, cap = StrokeCap.Round)
        drawLine(Ink, tip, Offset(w * 0.38f, w * 0.34f), line, cap = StrokeCap.Round)
    }
}

/** Eigener Pfeil nach oben für Senden. */
@Composable
private fun SendGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val line = w * 0.12f
        drawLine(Color.White, Offset(w / 2f, w * 0.86f), Offset(w / 2f, w * 0.16f), line, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w / 2f, w * 0.14f), Offset(w * 0.2f, w * 0.44f), line, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w / 2f, w * 0.14f), Offset(w * 0.8f, w * 0.44f), line, cap = StrokeCap.Round)
    }
}

@Composable
private fun CheckMark(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        drawCircle(Color.White.copy(alpha = 0.22f))
        val line = w * 0.07f
        drawLine(Color.White, Offset(w * 0.3f, w * 0.52f), Offset(w * 0.45f, w * 0.66f), line, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.45f, w * 0.66f), Offset(w * 0.72f, w * 0.36f), line, cap = StrokeCap.Round)
    }
}
