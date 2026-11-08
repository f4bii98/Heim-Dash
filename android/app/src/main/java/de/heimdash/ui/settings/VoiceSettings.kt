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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.heimdash.assistant.ai.AiPrefs
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.FeedbackMode
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.SherpaModel
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.stt.SpeechEngine
import de.heimdash.assistant.stt.SpeechSettings
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.AssistPipeline
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.satellite.HaSatellite
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch

/** Sprache: Mikrofon und Erkennung, Wakeword, dann Raum und Rückmeldung, zuletzt die Stimme. */
@Composable
internal fun VoiceSettings(home: HomeState, assistant: AssistantCoordinator, wake: WakeWordEngine, onOpenBench: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Nach Rückkehr aus den Android-Einstellungen (Sprachpaket, Stimme, Mikrofon) neu prüfen.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    // Ein Test aus dieser Seite endet, wenn man sie verlässt.
    DisposableEffect(assistant) { onDispose { assistant.cancel() } }

    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var askedForMic by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }
    val voices by produceState<List<String>?>(null, checks) { value = assistant.germanVoices() }

    val sherpa = remember { SherpaSpeechToText.of(context) }
    var speech by remember { mutableStateOf(VoicePrefs.speech(context)) }
    fun updateSpeech(settings: SpeechSettings) {
        speech = settings
        VoicePrefs.setSpeech(context, settings)
        // Gewählte HeimDash-Erkennung gleich vorladen, sonst den Speicher freigeben.
        if (settings.engine == SpeechEngine.HeimDash) sherpa.prepare() else sherpa.release()
        checks++
    }

    val mic = remember(checks) { micAllowed() }

    // Als Satellit führt Home Assistant das Gespräch: Hier bleibt nur, was ein ESPHome-Satellit selbst einstellt
    // (Wakeword, Empfindlichkeit, Stummschalten). Pipeline, Stimme und Sprechpausen wählt man in Home Assistant.
    val satellite = HaSatellite.enabled
    SatelliteSettings(wake, home, checks = checks)

    // 1. Dieses Tablet: Raum, und nur wenn etwas fehlt, das Mikrofon.
    if (!mic || !satellite) RowSection("Dieses Tablet", footnote = if (mic) null else "Ohne Mikrofon funktionieren weder Wakeword noch Spracherkennung.") {
        if (!mic) {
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
            if (!satellite) RowDivider()
        }
        if (!satellite) RoomRow(home)
    }

    // 2. Starten ohne Berühren.
    WakeWordSettings(wake, micAllowed = mic, checks = checks, satellite = satellite)
    if (satellite) return

    VoiceAssistantSettings(assistant, speech, sherpa, voices, ::updateSpeech, onOpenBench)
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

/** Der eigene Assistent: Erkennung, Rückmeldung, Stimme, Testlabor. Im Satellitenmodus ausgeblendet. */
@Composable
private fun VoiceAssistantSettings(
    assistant: AssistantCoordinator,
    speech: SpeechSettings,
    sherpa: SherpaSpeechToText,
    voices: List<String>?,
    updateSpeech: (SpeechSettings) -> Unit,
    onOpenBench: () -> Unit,
) {
    val context = LocalContext.current
    // 3. Zuhören: wer die Sprache in Text umwandelt, und ob ein Ton den Beginn anzeigt.
    RowSection(
        "Zuhören",
        footnote = when (speech.engine) {
            SpeechEngine.HeimDash -> "${speech.model.description} Modell: ${speech.model.license}. Audio bleibt auf dem Gerät."
            SpeechEngine.OpenAi -> "Die Sprachaufnahme geht an OpenAI. Benötigt Internet und API-Guthaben. Das Wakeword bleibt lokal."
            SpeechEngine.HomeAssistant -> "Die Sprachaufnahme geht an Home Assistant im Heimnetz, etwa an Whisper auf dem Rechner. " +
                "Dort wird nur der Text erkannt; ausgeführt wird wie gewohnt hier. Das Wakeword bleibt lokal."
            SpeechEngine.Android -> null
        },
    ) {
        val engines = listOf(SpeechEngine.HeimDash, SpeechEngine.HomeAssistant, SpeechEngine.OpenAi)
        PickerRow("Spracherkennung", engines.map { it.label }, engines.indexOf(speech.engine), onSelect = {
            if (engines[it] != speech.engine) updateSpeech(speech.copy(engine = engines[it]))
        }, optionIcons = engines.map(Sym::of))
        RowDivider()
        when (speech.engine) {
            SpeechEngine.OpenAi -> OpenAiSpeechRows()
            SpeechEngine.HomeAssistant -> HaSpeechRows(speech, updateSpeech)
            else -> SherpaModelRows(sherpa, speech.model)
        }
        RowDivider()
        var tone by remember { mutableStateOf(VoicePrefs.startTone(context)) }
        ToggleRow("Startton", tone, {
            tone = it
            VoicePrefs.setStartTone(context, it)
        }, icon = Sym.StartTone)
    }

    // 4. Antworten: Ton oder Sprache, dann die Stimme.
    var mode by remember { mutableStateOf(VoicePrefs.feedback(context)) }
    VoiceOutputSettings(
        assistant, voices,
        note = if (mode == FeedbackMode.Auto) "Automatisch: Ton bei Befehlen, Sprache bei Antworten und Rückfragen." else null,
    ) {
        val modes = FeedbackMode.entries
        SegmentedRow("Rückmeldung", modes.map { it.label }, modes.indexOf(mode), onSelect = {
            mode = modes[it]
            VoicePrefs.setFeedback(context, mode)
        }, icon = Sym.Feedback)
        RowDivider()
    }

    // 5. Testlabor: Erkennung, KI und Stimme vergleichen, mit Zeiten und Log.
    RowSection("Ausprobieren") {
        LinkRow("Testlabor", value = "Erkennung, KI und Stimme", icon = Sym.Lab, onClick = onOpenBench)
    }
}

/** HeimDash-Erkennung (Kroko): Status mit Download; geladen wird nur auf Tippen, das Modell ist gut 70 MB groß. */
@Composable
private fun SherpaModelRows(sherpa: SherpaSpeechToText, model: SherpaModel) {
    val store = sherpa.store
    val progress = store.progress[model]
    val ready = store.isReady(model)
    val failed = model in store.failed
    val supported = SherpaSpeechToText.nativeReady
    val (text, error) = when {
        !supported -> "Auf diesem Gerät nicht verfügbar" to true
        progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to false
        ready -> "Deutsch, offline · ${megabytes(store.storedBytes(model))}" to false
        failed -> "Laden fehlgeschlagen" to true
        else -> "Fehlt (${megabytes(store.missingBytes(model))})" to true
    }
    ValueRow("Sprachmodell", text, error, icon = Sym.Download) {
        when {
            !supported || progress != null -> Unit
            ready -> CheckBadge(size = 24.dp)
            else -> PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = { store.download(model) { sherpa.prepare() } })
        }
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

/** Erkennung in Home Assistant: Verbindung und Pipeline, deren Spracherkennung (Whisper o. Ä.) zuhört. */
@Composable
private fun HaSpeechRows(speech: SpeechSettings, onChange: (SpeechSettings) -> Unit) {
    val connected = HomeAssistant.status == HaStatus.Connected
    val pipelines by produceState<List<AssistPipeline>?>(null, connected) {
        value = if (connected) runCatching { HomeAssistant.assistPipelines() }.getOrElse { emptyList() } else null
    }
    if (!connected) {
        ValueRow("Home Assistant", if (HomeAssistant.configured) HomeAssistant.status.label else "Nicht eingerichtet", error = true, icon = Sym.HomeAssistant)
        return
    }
    val list = pipelines
    when {
        list == null -> ValueRow("Pipeline", "Wird geladen …", icon = Sym.HomeAssistant)
        list.isEmpty() -> ValueRow("Pipeline", "Keine Assist-Pipeline gefunden", error = true, icon = Sym.HomeAssistant)
        else -> {
            val selected = list.indexOfFirst { it.id == speech.haPipeline }.takeIf { it >= 0 }
                ?: list.indexOfFirst { it.preferred }.coerceAtLeast(0)
            PickerRow(
                "Pipeline",
                list.map { it.name + if (it.preferred) " (bevorzugt)" else "" },
                selected = selected,
                onSelect = { i -> onChange(speech.copy(haPipeline = list[i].id.takeUnless { list[i].preferred })) },
                icon = Sym.HomeAssistant,
            )
            val stt = list[selected].stt
            RowDivider()
            ValueRow("Erkennt mit", stt ?: "In der Pipeline fehlt eine Spracherkennung", error = stt == null, icon = Sym.Speaker)
        }
    }
}

@Composable
private fun OpenAiSpeechRows() {
    val context = LocalContext.current
    var hasKey by remember { mutableStateOf(!AiPrefs.openAiKey(context).isNullOrBlank()) }
    if (!hasKey) {
        KeyEntry(label = "OpenAI-Schlüssel", prefix = "sk-", onSave = {
            AiPrefs.setOpenAiKey(context, it)
            hasKey = true
        })
    } else {
        ValueRow("OpenAI-Schlüssel", "Gespeichert", icon = Sym.Key) {
            PillButton(null, "Entfernen", onClick = { AiPrefs.setOpenAiKey(context, null); hasKey = false })
        }
    }
}
