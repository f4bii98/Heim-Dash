package de.heimdash.assistant.wake

import kotlin.math.log10
import kotlin.math.sqrt

/** Audioformat des Wakeword-Recorders, das auch die Spracherkennung bekommt: 16 kHz Mono, PCM 16 Bit. */
object WakeAudio {
    const val SampleRate = 16_000
    /** 80 ms je Lesevorgang. */
    const val FrameSamples = 1_280
}

/** Wann das Mikrofon für das Wakeword offen sein darf. Ein Recorder zur Zeit: Läuft der Assistent, ruht es. */
object WakeGate {
    fun shouldListen(
        enabled: Boolean,
        testing: Boolean,
        micAllowed: Boolean,
        modelsReady: Boolean,
        visible: Boolean,
        assistantBusy: Boolean,
        nowMs: Long,
        holdUntilMs: Long,
    ): Boolean = (enabled || testing) && micAllowed && modelsReady && visible && !assistantBusy && nowMs >= holdUntilMs
}

/** Pegel 0..1 für die Anzeige: −60 dBFS (still) bis 0 dBFS. */
fun audioLevel(samples: ShortArray, count: Int): Float {
    if (count <= 0) return 0f
    var sum = 0.0
    for (i in 0 until count) {
        val s = samples[i] / 32_768.0
        sum += s * s
    }
    val rms = sqrt(sum / count)
    if (rms <= 1e-6) return 0f
    return ((20 * log10(rms) + 60) / 60).toFloat().coerceIn(0f, 1f)
}
