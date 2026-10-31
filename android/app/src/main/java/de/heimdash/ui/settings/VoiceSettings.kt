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
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.FeedbackMode
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.SherpaModel
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.stt.SpeechEngine
import de.heimdash.assistant.stt.SpeechSettings
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.ui.panels.lines
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch

/** Sprache: Mikrofon und Erkennung, Wakeword, dann Raum, Rückmeldung und Stimme. */
@Composable
internal fun VoiceSettings(home: HomeState, assistant: AssistantCoordinator, wake: WakeWordEngine) {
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
    val availability by produceState<SpeechAvailability?>(null, checks) { value = assistant.speechAvailability() }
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

    RowSection(
        "Sprachsteuerung",
        footnote = if (speech.engine == SpeechEngine.HeimDash) "${speech.model.description} Modell: ${speech.model.license}. Audio bleibt auf dem Gerät." else null,
    ) {
        val mic = remember(checks) { micAllowed() }
        ValueRow("Mikrofon", if (mic) null else "Nicht erlaubt", error = !mic) {
            if (mic) CheckBadge(size = 24.dp)
            else PillButton(null, "Erlauben", highlighted = true, onClick = {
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
        RowDivider()
        val engines = SpeechEngine.entries
        SegmentedRow("Spracherkennung", engines.map { it.label }, engines.indexOf(speech.engine), onSelect = {
            if (engines[it] != speech.engine) updateSpeech(speech.copy(engine = engines[it]))
        })
        RowDivider()
        if (speech.engine == SpeechEngine.HeimDash) {
            SherpaModelRows(sherpa, speech.model, onModel = { updateSpeech(speech.copy(model = it)) })
        } else {
            AndroidSpeechRow(availability, onDownload = assistant::downloadLanguage)
        }
        RowDivider()
        val state = assistant.state
        ActionRow(
            "Ausprobieren",
            value = if (state != AssistantState.Idle) state.lines().first else null,
            onClick = { assistant.start(micAllowed()) },
        )
    }

    WakeWordSettings(wake, micAllowed = remember(checks) { micAllowed() }, checks = checks)

    var mode by remember { mutableStateOf(VoicePrefs.feedback(context)) }
    RowSection(
        "Verhalten",
        footnote = if (mode == FeedbackMode.Auto) "Automatisch: Ton bei Befehlen, Sprache bei Antworten und Rückfragen." else null,
    ) {
        var here by remember { mutableStateOf(VoicePrefs.hereRoom(context)) }
        val rooms = home.rooms.filter { it.id != HomeAssistant.NO_ROOM }
        PickerRow(
            "Raum dieses Tablets",
            listOf("Keiner") + rooms.map { it.name },
            selected = rooms.indexOfFirst { it.id == here } + 1,
            onSelect = { i ->
                here = rooms.getOrNull(i - 1)?.id
                VoicePrefs.setHereRoom(context, here)
            },
        )
        RowDivider()
        val modes = FeedbackMode.entries
        SegmentedRow("Rückmeldung", modes.map { it.label }, modes.indexOf(mode), onSelect = {
            mode = modes[it]
            VoicePrefs.setFeedback(context, mode)
        })
        RowDivider()
        var tone by remember { mutableStateOf(VoicePrefs.startTone(context)) }
        ToggleRow("Startton beim Zuhören", tone, {
            tone = it
            VoicePrefs.setStartTone(context, it)
        })
        RowDivider()
        val list = voices
        when {
            list == null -> ValueRow("Stimme", "Wird geprüft …")
            // Ohne deutsche Offline-Stimme gibt es Töne statt Sprache.
            list.isEmpty() -> ValueRow("Stimme", "Keine installiert", error = true) {
                PillButton(null, "Installieren", onClick = {
                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                })
            }
            else -> {
                var chosen by remember { mutableStateOf(VoicePrefs.voice(context)) }
                val current = chosen?.takeIf { it in list } ?: list.first()
                PickerRow(
                    "Stimme",
                    list.mapIndexed { i, name -> "Stimme ${i + 1} · ${voiceLabel(name)}" },
                    selected = list.indexOf(current),
                    onSelect = { i ->
                        chosen = list[i]
                        VoicePrefs.setVoice(context, list[i])
                        scope.launch { assistant.previewVoice() }
                    },
                )
                RowDivider()
                ActionRow("Hörprobe", onClick = { scope.launch { assistant.previewVoice() } })
            }
        }
    }
}

/** Status von Androids eingebauter Erkennung; fehlt das Sprachpaket, lässt es sich hier laden. */
@Composable
private fun AndroidSpeechRow(availability: SpeechAvailability?, onDownload: () -> Unit) {
    val (text, ok) = when (availability) {
        null -> "Wird geprüft …" to null
        SpeechAvailability.Ready -> "Deutsch, offline" to true
        SpeechAvailability.NeedsDownload -> "Sprachpaket fehlt" to false
        SpeechAvailability.Unsupported -> "Nicht verfügbar" to false
        SpeechAvailability.Unknown -> "Nicht geprüft" to null
    }
    ValueRow("Status", text, error = ok == false) {
        if (ok == true) CheckBadge(size = 24.dp)
        if (availability == SpeechAvailability.NeedsDownload) PillButton(null, "Laden", highlighted = true, onClick = onDownload)
    }
}

/**
 * HeimDash-Erkennung: Modellwahl, Status mit Download und, falls noch das andere Modell Platz belegt, dessen Entfernen.
 * Geladen wird nur auf Tippen, die Modelle sind 70–140 MB groß.
 */
@Composable
private fun SherpaModelRows(sherpa: SherpaSpeechToText, model: SherpaModel, onModel: (SherpaModel) -> Unit) {
    val store = sherpa.store
    val models = SherpaModel.entries
    SegmentedRow("Modell", models.map { it.label }, models.indexOf(model), onSelect = { if (models[it] != model) onModel(models[it]) })
    RowDivider()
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
    ValueRow("Status", text, error) {
        when {
            !supported || progress != null -> Unit
            ready -> CheckBadge(size = 24.dp)
            else -> PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = { store.download(model) { sherpa.prepare() } })
        }
    }
    for (other in models) {
        if (other == model || other in store.progress) continue
        val bytes = store.storedBytes(other)
        if (bytes == 0L) continue
        RowDivider()
        ValueRow(other.label, "Gespeichert · ${megabytes(bytes)}") {
            PillButton(null, "Entfernen", onClick = { store.delete(other) })
        }
    }
}

/** „de-DE-x-deb-local“ → „Deutschland“; Google-Platzhalter → „Standardstimme“. */
private fun voiceLabel(name: String): String {
    val region = when (name.lowercase().substringAfter("de-", "").take(2)) {
        "at" -> "Österreich"
        "ch" -> "Schweiz"
        else -> "Deutschland"
    }
    return if (name.endsWith("-language")) "Standardstimme · $region" else region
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
