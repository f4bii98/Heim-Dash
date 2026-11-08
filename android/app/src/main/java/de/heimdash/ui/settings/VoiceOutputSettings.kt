package de.heimdash.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.tts.PiperTts
import de.heimdash.assistant.tts.PiperVoice
import de.heimdash.assistant.tts.SpeechTempo
import de.heimdash.assistant.tts.TtsSettings
import kotlinx.coroutines.launch

/**
 * Antworten: Sprecher, Tempo und Hörprobe der Piper-Stimme auf dem Gerät. Geladen wird sie in „Einrichten“; bis
 * dahin spricht Androids Stimme. [leading] steht oben in derselben Karte (Rückmeldung).
 */
@Composable
internal fun VoiceOutputSettings(
    assistant: AssistantCoordinator,
    note: String? = null,
    leading: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val piper = remember { PiperTts.of(context) }
    var tts by remember { mutableStateOf(VoicePrefs.tts(context)) }
    fun preview() { scope.launch { assistant.previewVoice() } }
    fun update(settings: TtsSettings, listen: Boolean) {
        tts = settings
        VoicePrefs.setTts(context, settings)
        piper.prepare()
        if (listen) preview()
    }

    val footnote = "${tts.piper.description} Stimme: ${tts.piper.license}. Gesprochen wird auf dem Gerät, ohne Internet."
    RowSection("Antworten", footnote = listOfNotNull(note, footnote).joinToString(" ")) {
        leading()
        val voices = PiperVoice.entries
        PickerRow("Sprecher", voices.map { it.label }, voices.indexOf(tts.piper), onSelect = {
            if (voices[it] != tts.piper) update(tts.copy(piper = voices[it]), listen = piper.store.isReady(voices[it]))
        }, icon = Sym.Speaker)
        RowDivider()
        val tempos = SpeechTempo.entries
        SegmentedRow("Tempo", tempos.map { it.label }, tempos.indexOf(tts.tempo), onSelect = {
            if (tempos[it] != tts.tempo) update(tts.copy(tempo = tempos[it]), listen = true)
        }, icon = Sym.Tempo)
        RowDivider()
        ActionRow("Hörprobe", icon = Sym.Preview, onClick = ::preview)
        // Früher gewählte Sprecher belegen Platz; hier lassen sie sich entfernen.
        for (other in voices) {
            if (other == tts.piper || other in piper.store.progress) continue
            val bytes = piper.store.storedBytes(other)
            if (bytes == 0L) continue
            RowDivider()
            ValueRow(other.label, "Gespeichert · ${megabytes(bytes)}") {
                PillButton(null, "Entfernen", onClick = { piper.store.delete(other) })
            }
        }
    }
}
