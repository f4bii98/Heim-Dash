package de.heimdash.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.FeedbackMode
import de.heimdash.assistant.VoiceMode
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.tts.PiperTts
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.satellite.HaSatellite
import de.heimdash.ui.theme.HdColors

/**
 * Sprache: oben die eine Frage, wie das Tablet zuhört (aus, als Satellit, alles auf dem Tablet). Darunter steht nur,
 * was zum gewählten Modus gehört.
 */
@Composable
internal fun VoiceSettings(home: HomeState, assistant: AssistantCoordinator, wake: WakeWordEngine, onOpenBench: () -> Unit) {
    val context = LocalContext.current
    // Nach Rückkehr aus den Android-Einstellungen (Mikrofon) neu prüfen.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    // Ein Test aus dieser Seite endet, wenn man sie verlässt.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }

    val sherpa = remember { SherpaSpeechToText.of(context) }
    val piper = remember { PiperTts.of(context) }
    val mic = remember(checks) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val mode = VoicePrefs.mode(context)

    fun choose(next: VoiceMode) {
        if (next == mode) return
        assistant.cancel()
        wake.test(false)
        VoicePrefs.setMode(context, next)
        HaSatellite.setEnabled(context, next == VoiceMode.Satellite)
        // Erkennung und Stimme brauchen viel Speicher; geladen nur, wenn das Tablet selbst versteht und spricht.
        if (next == VoiceMode.Local) {
            sherpa.prepare()
            piper.prepare()
        } else {
            sherpa.release()
            piper.release()
        }
        wake.refresh()
    }

    ModeSection(mode, ::choose)
    when (mode) {
        VoiceMode.Off -> Unit
        VoiceMode.Satellite -> {
            if (!mic) MicSection(onChanged = { checks++ })
            SatelliteSettings(home, checks = checks)
            WakeWordSettings(wake, micAllowed = mic, checks = checks, satellite = true)
        }
        VoiceMode.Local -> {
            LocalSetup(mic, sherpa, piper, onMicChanged = { checks++ })
            WakeWordSettings(wake, micAllowed = mic, checks = checks)
            RowSection("Dieses Tablet", footnote = "Ziel von Befehlen ohne Ort, etwa „Licht an“.") { RoomRow(home) }
            ResponseSettings(assistant)
            AdvancedSettings(onOpenBench)
        }
    }
}

/** Die drei Modi als Liste mit Haken; jede Zeile sagt in einem Satz, was passiert. */
@Composable
private fun ModeSection(mode: VoiceMode, onChoose: (VoiceMode) -> Unit) {
    RowSection(
        "Sprachsteuerung",
        footnote = when (mode) {
            VoiceMode.Off -> "Von oben herunterziehen öffnet dann überall das Kontrollzentrum."
            VoiceMode.Satellite -> "Passt, wenn du in Home Assistant schon Assist mit eigener Pipeline nutzt. HeimDashs eigener Assistent ist dann aus."
            VoiceMode.Local -> "Wakeword, Spracherkennung und Stimme laufen auf dem Tablet, ohne Internet. Nur Fragen, die HeimDash nicht selbst beantworten kann, gehen an den KI-Anbieter."
        },
    ) {
        ChoiceRow(
            VoiceMode.Off.label, "Keine Sprachsteuerung. Das Mikrofon bleibt aus, bedient wird per Tippen.",
            selected = mode == VoiceMode.Off, icon = Sym.MicOff, onClick = { onChoose(VoiceMode.Off) },
        )
        RowDivider()
        ChoiceRow(
            VoiceMode.Satellite.label, "Das Tablet ist Mikrofon und Lautsprecher. Home Assistant versteht und antwortet.",
            selected = mode == VoiceMode.Satellite, icon = Sym.HomeAssistant, onClick = { onChoose(VoiceMode.Satellite) },
        )
        RowDivider()
        ChoiceRow(
            VoiceMode.Local.label, "HeimDash hört, versteht und antwortet selbst.",
            selected = mode == VoiceMode.Local, icon = Sym.Tablet, onClick = { onChoose(VoiceMode.Local) },
        )
    }
}

/**
 * Einrichten für „Auf dem Tablet“: Mikrofon und ein Sprachpaket aus Erkennung (Kroko) und Stimme (Piper), mit einem
 * Knopf geladen. Steht nur da, solange etwas fehlt.
 */
@Composable
private fun LocalSetup(mic: Boolean, sherpa: SherpaSpeechToText, piper: PiperTts, onMicChanged: () -> Unit) {
    val context = LocalContext.current
    val model = VoicePrefs.speech(context).model
    val voice = VoicePrefs.tts(context).piper
    val sttReady = sherpa.store.isReady(model)
    val ttsReady = piper.store.isReady(voice)
    if (mic && sttReady && ttsReady) return

    val supported = SherpaSpeechToText.nativeReady
    val parts = listOfNotNull(sherpa.store.progress[model], piper.store.progress[voice])
    val loading = parts.isNotEmpty()
    val failed = model in sherpa.store.failed || voice in piper.store.failed
    val missing = (if (sttReady) 0L else sherpa.store.missingBytes(model)) + (if (ttsReady) 0L else piper.store.missingBytes(voice))

    RowSection("Einrichten", footnote = "Einmalig laden, danach läuft alles ohne Internet. Bis die Stimme da ist, spricht Androids Stimme.") {
        if (!mic) {
            MicRow(onMicChanged)
            if (!sttReady || !ttsReady) RowDivider()
        }
        if (!sttReady || !ttsReady) {
            val (text, error) = when {
                !supported -> "Auf diesem Gerät nicht verfügbar" to true
                loading -> "Wird geladen … ${(parts.average() * 100).toInt()} %" to false
                failed -> "Laden fehlgeschlagen" to true
                else -> "Erkennung und Stimme · ${megabytes(missing)}" to true
            }
            ValueRow("Sprachpaket", text, error, icon = Sym.Download) {
                if (supported && !loading) PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = {
                    if (!sttReady) sherpa.store.download(model) { sherpa.prepare() }
                    if (!ttsReady) piper.store.download(voice) { piper.prepare() }
                })
            }
        }
    }
}

/** Im Satellitenmodus: Ohne Mikrofon hört das Tablet nichts, also gleich oben fragen. */
@Composable
private fun MicSection(onChanged: () -> Unit) {
    RowSection("Dieses Tablet", footnote = "Ohne Mikrofon funktionieren weder Wakeword noch Spracherkennung.") { MicRow(onChanged) }
}

@Composable
private fun MicRow(onChanged: () -> Unit) {
    val context = LocalContext.current
    var askedForMic by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    ValueRow("Mikrofon", "Nicht erlaubt", error = true, icon = Sym.Mic) {
        PillButton(null, "Erlauben", highlighted = true, onClick = {
            // Nach einer Ablehnung zeigt Android keinen Dialog mehr; dann zu den App-Einstellungen.
            if (!askedForMic) {
                askedForMic = true
                requestMic.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        })
    }
}

@Composable
private fun RoomRow(home: HomeState) {
    val context = LocalContext.current
    var here by remember { mutableStateOf(VoicePrefs.hereRoom(context)) }
    val rooms = home.rooms.filter { it.id != HomeAssistant.NO_ROOM }
    PickerRow(
        "Raum",
        listOf("Keiner") + rooms.map { it.name },
        selected = rooms.indexOfFirst { it.id == here } + 1,
        onSelect = { i ->
            here = rooms.getOrNull(i - 1)?.id
            VoicePrefs.setHereRoom(context, here)
        },
        icon = Sym.Room,
    )
}

/** Antworten: Ton oder Sprache, dann die Stimme. */
@Composable
private fun ResponseSettings(assistant: AssistantCoordinator) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(VoicePrefs.feedback(context)) }
    VoiceOutputSettings(
        assistant,
        note = if (mode == FeedbackMode.Auto) "Automatisch: Ton bei Befehlen, Sprache bei Antworten und Rückfragen." else null,
    ) {
        val modes = FeedbackMode.entries
        SegmentedRow("Rückmeldung", modes.map { it.label }, modes.indexOf(mode), onSelect = {
            mode = modes[it]
            VoicePrefs.setFeedback(context, mode)
        }, icon = Sym.Feedback)
        RowDivider()
    }
}

/** Selten gebraucht: Startton und das Testlabor. */
@Composable
private fun AdvancedSettings(onOpenBench: () -> Unit) {
    val context = LocalContext.current
    RowSection("Erweitert") {
        var tone by remember { mutableStateOf(VoicePrefs.startTone(context)) }
        ToggleRow("Startton", tone, {
            tone = it
            VoicePrefs.setStartTone(context, it)
        }, icon = Sym.StartTone)
        RowDivider()
        LinkRow("Testlabor", value = "Erkennung, KI und Stimme", icon = Sym.Lab, onClick = onOpenBench)
    }
}

/** Zeile mit Zustand: Haken wenn [ok], sonst [action]; `null` = noch offen, ohne Zeichen. */
@Composable
internal fun StatusRow(title: String, value: String, ok: Boolean?, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(value, fontSize = 15.sp, color = if (ok == false) HdColors.Accent else HdColors.TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        when (ok) {
            true -> CheckBadge(size = 26.dp)
            false -> action()
            null -> Unit
        }
    }
}
