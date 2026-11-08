package de.heimdash.assistant.tts

import android.media.AudioAttributes

/**
 * Natürliche Stimme vor Androids Sprachausgabe: die gewählte Piper-Stimme auf dem Gerät. Fehlt sie noch (lädt
 * gerade), gibt [speak] `false` zurück und Android spricht. So bleibt HeimDash nie stumm.
 */
class NaturalVoice(
    private val settings: () -> TtsSettings,
    private val piper: PiperTts,
    attributes: AudioAttributes,
    /** Sobald hörbar gesprochen wird. */
    onAudioStart: () -> Unit = {},
) {
    private val player = PcmPlayer(attributes, onAudioStart)

    /** `true`, wenn gesprochen wurde. */
    suspend fun speak(text: String, started: () -> Unit = {}): Boolean = piper.speak(text, player, settings().tempo.factor, started)

    fun stop() = player.stop()
}
