package de.heimdash.assistant.tts

import android.media.AudioAttributes

/**
 * Natürliche Stimme vor Androids Sprachausgabe: die gewählte Piper-Stimme auf dem Gerät oder die Cloud-Stimme von
 * OpenAI. Ist OpenAI nicht erreichbar, spricht Piper; fehlt auch die, gibt [speak] `false` zurück und Android spricht.
 * So bleibt HeimDash nie stumm, nur weil eine Stimme noch lädt oder das Netz weg ist.
 */
class NaturalVoice(
    private val settings: () -> TtsSettings,
    private val piper: PiperTts,
    private val openAi: OpenAiTts,
    attributes: AudioAttributes,
    /** Sobald hörbar gesprochen wird. */
    onAudioStart: () -> Unit = {},
) {
    private val player = PcmPlayer(attributes, onAudioStart)

    /** `true`, wenn gesprochen wurde. */
    suspend fun speak(text: String, started: () -> Unit = {}): Boolean {
        val s = settings()
        val tempo = s.tempo.factor
        return when (s.engine) {
            VoiceEngine.Android -> false
            VoiceEngine.HeimDash -> piper.speak(text, player, tempo, started)
            VoiceEngine.OpenAi -> openAi.speak(text, s.openAi, player, tempo, started) || piper.speak(text, player, tempo, started)
        }
    }

    /** Beim Zuhören: die Verbindung zur Cloud-Stimme schon aufbauen. */
    fun warmUp() {
        if (settings().engine == VoiceEngine.OpenAi) openAi.warmUp()
    }

    /** Nächsten Satz schon erzeugen lassen, solange der vorige spricht; nur die Cloud-Stimme braucht das. */
    fun prepare(text: String) {
        val s = settings()
        if (s.engine == VoiceEngine.OpenAi) openAi.prepare(text, s.openAi, s.tempo.factor)
    }

    fun stop() {
        openAi.cancelPrepared()
        player.stop()
    }
}
