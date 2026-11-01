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
    suspend fun speak(text: String): Boolean {
        val s = settings()
        return when (s.engine) {
            VoiceEngine.Android -> false
            VoiceEngine.HeimDash -> piper.speak(text, player)
            VoiceEngine.OpenAi -> openAi.speak(text, s.openAi, player) || piper.speak(text, player)
        }
    }

    fun stop() = player.stop()
}
