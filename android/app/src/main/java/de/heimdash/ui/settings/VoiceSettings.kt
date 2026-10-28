package de.heimdash.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.ui.panels.lines
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.launch

/** Sprachsteuerung: Mikrofon und Erkennung prüfen, Wakeword, Raum des Tablets, Art der Rückmeldung, Stimme. */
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

    Section("Mikrofon und Erkennung") {
        val mic = remember(checks) { micAllowed() }
        StatusRow("Mikrofon", if (mic) "Erlaubt" else "Nicht erlaubt", ok = mic) {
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
        val (text, ok) = when (availability) {
            null -> "Wird geprüft …" to null
            SpeechAvailability.Ready -> "Deutsch offline bereit" to true
            SpeechAvailability.NeedsDownload -> "Deutsches Sprachpaket fehlt" to false
            SpeechAvailability.Unsupported -> "Auf diesem Gerät nicht verfügbar" to false
            SpeechAvailability.Unknown -> "Zeigt sich beim ersten Versuch" to null
        }
        StatusRow("Spracherkennung", text, ok) {
            if (availability == SpeechAvailability.NeedsDownload) PillButton(null, "Laden", highlighted = true, onClick = assistant::downloadLanguage)
        }
        Text(
            "Erkannt wird nur auf dem Tablet, es geht kein Audio ins Internet.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        val state = assistant.state
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PillButton(null, "Ausprobieren", onClick = { assistant.start(micAllowed()) })
            if (state != AssistantState.Idle) {
                val (title, subtitle) = state.lines()
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(subtitle, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1)
                }
            }
        }
    }

    WakeWordSettings(wake, micAllowed = remember(checks) { micAllowed() }, checks = checks)

    Section("Raum dieses Tablets") {
        var here by remember { mutableStateOf(VoicePrefs.hereRoom(context)) }
        fun select(id: String?) {
            here = id
            VoicePrefs.setHereRoom(context, id)
        }
        Text("Gilt, wenn kein Raum genannt wird: „Licht an“, „heller“.", fontSize = 15.sp, color = HdColors.TextSecondary)
        InsetGroup {
            ChoiceRow("Kein fester Raum", "HeimDash fragt nach dem Raum", selected = here == null, onClick = { select(null) })
            home.rooms.filter { it.id != HomeAssistant.NO_ROOM }.forEach { room ->
                GroupDivider()
                ChoiceRow(room.name, "", selected = here == room.id, onClick = { select(room.id) })
            }
        }
    }

    Section("Rückmeldung") {
        var mode by remember { mutableStateOf(VoicePrefs.feedback(context)) }
        val modes = FeedbackMode.entries
        Segmented(modes.map { it.label }, modes.indexOf(mode), onSelect = {
            mode = modes[it]
            VoicePrefs.setFeedback(context, mode)
        })
        Text(
            when (mode) {
                FeedbackMode.Auto -> "Ein Ton, wenn etwas erledigt ist. Antworten, Rückfragen und Probleme werden gesprochen."
                FeedbackMode.Speech -> "Jedes Ergebnis wird vorgelesen."
                FeedbackMode.Tone -> "Nur kurze Töne, der Text steht in der Blase."
                FeedbackMode.Silent -> "Kein Ton, nur der Text in der Blase."
            },
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Stimme") {
        val list = voices
        when {
            list == null -> Text("Wird geprüft …", fontSize = 15.sp, color = HdColors.TextSecondary)
            list.isEmpty() -> {
                Text(
                    "Keine deutsche Stimme installiert, die ohne Internet spricht. Bis dahin gibt es Töne statt Sprache.",
                    fontSize = 15.sp, color = HdColors.TextSecondary,
                )
                PillButton(null, "Sprachausgabe öffnen", onClick = {
                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                })
            }
            else -> {
                var chosen by remember { mutableStateOf(VoicePrefs.voice(context)) }
                val current = chosen?.takeIf { it in list } ?: list.first()
                InsetGroup {
                    list.forEachIndexed { i, name ->
                        if (i > 0) GroupDivider()
                        ChoiceRow("Stimme ${i + 1}", voiceLabel(name), selected = name == current, onClick = {
                            chosen = name
                            VoicePrefs.setVoice(context, name)
                            scope.launch { assistant.previewVoice() }
                        })
                    }
                }
                PillButton(null, "Hörprobe", onClick = { scope.launch { assistant.previewVoice() } })
            }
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
