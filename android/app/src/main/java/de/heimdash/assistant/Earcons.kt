package de.heimdash.assistant

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Kurze Töne statt Sprache: Zuhören beginnt, erledigt, hat nicht geklappt. */
enum class Earcon(internal val notes: List<Double>) {
    /** Aufsteigend, leise: Mikrofon ist offen. */
    Listen(listOf(659.25, 880.0)),
    /** Hell aufsteigend: ausgeführt. */
    Done(listOf(880.0, 1318.5)),
    /** Absteigend: nicht verstanden oder fehlgeschlagen. */
    Problem(listOf(587.33, 440.0)),
}

/** Erzeugt die Töne als 16-Bit-Mono-PCM; ohne Android, damit es testbar bleibt. */
object EarconSynth {
    const val SampleRate = 44_100
    private const val NoteMs = 110
    private const val Overlap = 0.35
    private const val Volume = 0.28

    /**
     * Zwei weiche Glockentöne, leicht überlappend: Grundton plus leiser Oberton, schneller Einschwung und
     * exponentielles Ausklingen, damit nichts knackt.
     */
    fun render(earcon: Earcon): ShortArray {
        val noteLength = SampleRate * NoteMs / 1000
        val step = (noteLength * (1 - Overlap)).toInt()
        val tail = noteLength * 2
        val total = step * (earcon.notes.size - 1) + noteLength + tail
        val mix = DoubleArray(total)
        earcon.notes.forEachIndexed { n, freq ->
            val start = n * step
            for (i in 0 until noteLength + tail) {
                val t = i.toDouble() / SampleRate
                val attack = min(1.0, i / (SampleRate * 0.004))
                val decay = exp(-t * 9.0)
                val tone = sin(2 * PI * freq * t) + 0.25 * sin(2 * PI * freq * 2 * t)
                mix[start + i] += tone * attack * decay
            }
        }
        val peak = mix.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-9)
        // Die letzten Millisekunden auf null führen, damit das Ende nicht knackt.
        val fade = SampleRate / 200
        return ShortArray(total) { i ->
            val end = min(1.0, (total - 1 - i).toDouble() / fade)
            (mix[i] / peak * Volume * end * Short.MAX_VALUE).toInt().toShort()
        }
    }

    fun durationMs(samples: ShortArray) = samples.size * 1000L / SampleRate
}
