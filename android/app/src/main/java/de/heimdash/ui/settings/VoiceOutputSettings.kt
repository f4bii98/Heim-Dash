package de.heimdash.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.ai.AiPrefs
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.tts.OpenAiVoice
import de.heimdash.assistant.tts.PiperTts
import de.heimdash.assistant.tts.PiperVoice
import de.heimdash.assistant.tts.SpeechTempo
import de.heimdash.assistant.tts.TtsSettings
import de.heimdash.assistant.tts.VoiceEngine
import kotlinx.coroutines.launch

/**
 * Stimme: HeimDash (Piper auf dem Gerät, Standard), OpenAI aus der Cloud oder Androids Sprachausgabe, jeweils mit
 * Hörprobe. Fehlt die gewählte Stimme noch, spricht so lange Android.
 */
@Composable
internal fun VoiceOutputSettings(
    assistant: AssistantCoordinator,
    androidVoices: List<String>?,
    note: String? = null,
    leading: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val piper = remember { PiperTts.of(context) }
    var tts by remember { mutableStateOf(VoicePrefs.tts(context)) }
    fun update(settings: TtsSettings) {
        tts = settings
        VoicePrefs.setTts(context, settings)
        if (settings.engine == VoiceEngine.Android) piper.release() else piper.prepare()
    }
    fun preview() { scope.launch { assistant.previewVoice() } }

    val footnote = when (tts.engine) {
        VoiceEngine.HeimDash -> "${tts.piper.description} Stimme: ${tts.piper.license}. Gesprochen wird auf dem Gerät, ohne Internet."
        VoiceEngine.OpenAi -> "Für die Cloud-Stimme geht der Antworttext an OpenAI, keine Aufnahme. Ohne Verbindung spricht die HeimDash-Stimme, falls geladen."
        VoiceEngine.Android -> null
    }
    RowSection("Antworten", footnote = listOfNotNull(note, footnote).joinToString(" ").ifEmpty { null }) {
        leading()
        val engines = VoiceEngine.entries
        PickerRow("Stimme", engines.map { it.label }, engines.indexOf(tts.engine), onSelect = {
            if (engines[it] != tts.engine) update(tts.copy(engine = engines[it]))
        }, optionIcons = engines.map(Sym::of))
        RowDivider()
        when (tts.engine) {
            VoiceEngine.HeimDash -> PiperRows(piper, tts.piper, onVoice = { update(tts.copy(piper = it)) })
            VoiceEngine.OpenAi -> OpenAiRows(tts.openAi, onVoice = {
                update(tts.copy(openAi = it))
                preview()
            })
            VoiceEngine.Android -> AndroidVoiceRows(androidVoices, onChosen = ::preview)
        }
        RowDivider()
        val tempos = SpeechTempo.entries
        SegmentedRow("Tempo", tempos.map { it.label }, tempos.indexOf(tts.tempo), onSelect = {
            if (tempos[it] != tts.tempo) {
                update(tts.copy(tempo = tempos[it]))
                preview()
            }
        }, icon = Sym.Tempo)
        RowDivider()
        ActionRow("Hörprobe", icon = Sym.Preview, onClick = ::preview)
    }
}

/** Piper-Stimme wählen, laden und alte Stimmen entfernen; wie bei den Spracherkennungsmodellen. */
@Composable
private fun PiperRows(piper: PiperTts, voice: PiperVoice, onVoice: (PiperVoice) -> Unit) {
    val store = piper.store
    val voices = PiperVoice.entries
    PickerRow("Sprecher", voices.map { it.label }, voices.indexOf(voice), onSelect = { if (voices[it] != voice) onVoice(voices[it]) }, icon = Sym.Speaker)
    RowDivider()
    val progress = store.progress[voice]
    val ready = store.isReady(voice)
    val failed = voice in store.failed
    val supported = SherpaSpeechToText.nativeReady
    val (text, error) = when {
        !supported -> "Auf diesem Gerät nicht verfügbar" to true
        progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to false
        ready -> "Deutsch, offline · ${megabytes(store.storedBytes(voice))}" to false
        failed -> "Laden fehlgeschlagen" to true
        else -> "Fehlt (${megabytes(store.missingBytes(voice))}), bis dahin spricht Android" to true
    }
    ValueRow("Stimme laden", text, error, icon = Sym.Download) {
        when {
            !supported || progress != null -> Unit
            ready -> CheckBadge(size = 24.dp)
            else -> PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = { store.download(voice) { piper.prepare() } })
        }
    }
    for (other in voices) {
        if (other == voice || other in store.progress) continue
        val bytes = store.storedBytes(other)
        if (bytes == 0L) continue
        RowDivider()
        ValueRow(other.label, "Gespeichert · ${megabytes(bytes)}") {
            PillButton(null, "Entfernen", onClick = { store.delete(other) })
        }
    }
}

/** OpenAI-Schlüssel und Stimme. */
@Composable
private fun OpenAiRows(voice: OpenAiVoice, onVoice: (OpenAiVoice) -> Unit) {
    val context = LocalContext.current
    var hasKey by remember { mutableStateOf(AiPrefs.openAiKey(context) != null) }
    if (!hasKey) {
        KeyEntry(label = "OpenAI-Schlüssel", prefix = "sk-", onSave = { key ->
            AiPrefs.setOpenAiKey(context, key)
            hasKey = true
        })
        return
    }
    ValueRow("OpenAI-Schlüssel", "Gespeichert", icon = Sym.Key) {
        PillButton(null, "Entfernen", onClick = {
            AiPrefs.setOpenAiKey(context, null)
            hasKey = false
        })
    }
    RowDivider()
    val voices = OpenAiVoice.entries
    PickerRow("Sprecher", voices.map { it.label }, voices.indexOf(voice), onSelect = { if (voices[it] != voice) onVoice(voices[it]) }, icon = Sym.Speaker)
}

/** Androids Sprachausgabe: deutsche Offline-Stimme wählen oder installieren. */
@Composable
private fun AndroidVoiceRows(list: List<String>?, onChosen: () -> Unit) {
    val context = LocalContext.current
    when {
        list == null -> ValueRow("Sprecher", "Wird geprüft …", icon = Sym.Speaker)
        // Ohne deutsche Offline-Stimme gibt es Töne statt Sprache.
        list.isEmpty() -> ValueRow("Sprecher", "Keine installiert", error = true, icon = Sym.Speaker) {
            PillButton(null, "Installieren", onClick = {
                context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            })
        }
        else -> {
            var chosen by remember { mutableStateOf(VoicePrefs.voice(context)) }
            val current = chosen?.takeIf { it in list } ?: list.first()
            PickerRow(
                "Sprecher",
                list.mapIndexed { i, name -> "Stimme ${i + 1} · ${androidVoiceLabel(name)}" },
                selected = list.indexOf(current),
                onSelect = { i ->
                    chosen = list[i]
                    VoicePrefs.setVoice(context, list[i])
                    onChosen()
                },
                icon = Sym.Speaker,
            )
        }
    }
}

/** „de-DE-x-deb-local“ → „Deutschland“; Google-Platzhalter → „Standardstimme“. */
private fun androidVoiceLabel(name: String): String {
    val region = when (name.lowercase().substringAfter("de-", "").take(2)) {
        "at" -> "Österreich"
        "ch" -> "Schweiz"
        else -> "Deutschland"
    }
    return if (name.endsWith("-language")) "Standardstimme · $region" else region
}
