package de.heimdash.assistant.stt

import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.wake.audioLevel

/** Ein Erkenner für genau eine Aufnahme. Bekommt Audio als −1..1 bei 16 kHz und darf das Array nicht behalten. */
internal interface SttDecoder {
    fun accept(samples: FloatArray)
    /** Neuer Zwischenstand, oder `null`, wenn gerade keiner berechnet wurde. */
    fun partial(): String?
    /** Endergebnis; danach nimmt der Erkenner nichts mehr an. */
    fun finish(): String
}

/** Sprache ja oder nein für genau [RecognitionLoop.WindowSamples] Samples. */
internal fun interface VoiceActivity {
    fun isSpeech(window: FloatArray): Boolean
}

/**
 * Satzende: erst nach mindestens [minSpeechMs] Sprache, dann [trailingSilenceMs] Stille am Stück. Vorher endet nichts;
 * wer gar nicht spricht, wird vom Zeitlimit des Assistenten beendet. Die ersten [ignoreMs] zählen weder als Sprache
 * noch als Stille: Nach dem Wakeword ist das der Vorlauf mit dem Wakeword selbst, sonst endete die Aufnahme schon in
 * der kurzen Pause nach „Hey Jarvis“.
 */
internal class Endpointer(
    private val trailingSilenceMs: Int = TrailingSilenceMs,
    private val minSpeechMs: Int = MinSpeechMs,
    private val ignoreMs: Int = 0,
) {
    private var speechMs = 0
    private var silenceMs = 0
    private var skippedMs = 0

    val heardSpeech get() = speechMs >= minSpeechMs

    /** Meldet [ms] Audio; `true`, sobald das Satzende erreicht ist. */
    fun offer(speech: Boolean, ms: Int): Boolean {
        if (skippedMs < ignoreMs) {
            skippedMs += ms
            return false
        }
        if (speech) {
            speechMs += ms
            silenceMs = 0
            return false
        }
        if (!heardSpeech) return false
        silenceMs += ms
        return silenceMs >= trailingSilenceMs
    }

    companion object {
        /** Wie bei Androids Erkenner (`EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS`). */
        const val TrailingSilenceMs = 1_000
        const val MinSpeechMs = 250

        /**
         * Nach dem Wakeword: Wer „Hey Jarvis“ sagt, setzt oft kurz ab und überlegt; eine längere Pause gehört dann noch
         * zum Befehl. Etwas mehr Sprache, damit ein Räuspern nicht als ganzer Befehl gilt.
         */
        const val AfterWakeSilenceMs = 1_400
        const val AfterWakeMinSpeechMs = 400

        /** Für Audio ab dem Wakeword mit [preRollMs] Vorlauf. */
        fun afterWake(preRollMs: Int) = Endpointer(AfterWakeSilenceMs, AfterWakeMinSpeechMs, ignoreMs = preRollMs)
    }
}

/**
 * Verbindet Audio, Sprachaktivität und Erkenner: zerlegt beliebig große Blöcke in VAD-Fenster, meldet Pegel und neue
 * Zwischenstände und am Satzende das Ergebnis. Ein Objekt pro Aufnahme, nicht threadsicher.
 */
internal class RecognitionLoop(
    private val decoder: SttDecoder,
    private val vad: VoiceActivity,
    private val endpointer: Endpointer = Endpointer(),
) {
    private val window = FloatArray(WindowSamples)
    private var filled = 0
    private var lastPartial = ""

    /** Nach dem Endergebnis; weiteres Audio wird ignoriert. */
    var finished = false
        private set

    fun accept(samples: ShortArray, count: Int): List<Hearing> {
        if (finished) return emptyList()
        val out = mutableListOf<Hearing>(Hearing.Level(audioLevel(samples, count)))
        var end = false
        for (i in 0 until count) {
            window[filled++] = samples[i] / 32_768f
            if (filled == WindowSamples) {
                filled = 0
                val speech = vad.isSpeech(window)
                decoder.accept(window)
                if (endpointer.offer(speech, WindowMs)) {
                    end = true
                    break
                }
            }
        }
        decoder.partial()?.let(::tidy)?.let { text ->
            if (text.isNotEmpty() && text != lastPartial) {
                lastPartial = text
                out += Hearing.Partial(text)
            }
        }
        if (end) out += finish()
        return out
    }

    /** Endet sofort, etwa weil die Audioquelle versiegt ist. */
    fun finish(): Hearing {
        finished = true
        if (filled > 0) decoder.accept(window.copyOf(filled))
        filled = 0
        val text = tidy(decoder.finish())
        return if (text.isEmpty()) Hearing.Error(HearingError.NothingHeard) else Hearing.Final(text)
    }

    companion object {
        /** Fenstergröße von Silero VAD bei 16 kHz. */
        const val SampleRate = 16_000
        const val WindowSamples = 512
        const val WindowMs = WindowSamples * 1_000 / SampleRate
    }
}

/**
 * Wann der nicht streamende Erkenner den bisherigen Satz neu rechnet: alle [minStepSamples], aber nie öfter, als es
 * die letzte Rechenzeit erlaubt. So bleibt bei langsamer CPU Zeit zum Lesen des Audios und die Anzeige hinkt nur nach.
 */
internal class PartialSchedule(private val minStepSamples: Int = MinStepSamples) {
    private var pending = 0
    private var step = minStepSamples

    fun add(samples: Int) { pending += samples }

    val due get() = pending >= step

    /** Nach einer Neuberechnung, die [decodeMs] gedauert hat. */
    fun decoded(decodeMs: Long) {
        pending = 0
        val budget = (decodeMs * 2 * RecognitionLoop.SampleRate / 1_000).toInt()
        step = maxOf(minStepSamples, budget)
    }

    companion object {
        /** 0,7 s: genug, dass sich der Text meist geändert hat. */
        const val MinStepSamples = 11_200
    }
}

/** Leerzeichen bereinigen, erstes Zeichen groß; die NeMo-Modelle beginnen Sätze klein. */
internal fun tidy(text: String): String {
    val clean = text.trim().replace(Regex("\\s+"), " ")
    return clean.replaceFirstChar { it.titlecase() }
}

/** Setzt 16-Bit-PCM (Little Endian) aus beliebig zerteilten Bytes wieder zu Samples zusammen. */
internal class PcmAssembler {
    private var carry = -1

    /** Schreibt die vollständigen Samples aus [bytes] nach [out] und gibt ihre Anzahl zurück. [out] braucht `count / 2 + 1` Platz. */
    fun assemble(bytes: ByteArray, count: Int, out: ShortArray): Int {
        var n = 0
        var i = 0
        if (carry >= 0 && count > 0) {
            out[n++] = ((bytes[0].toInt() shl 8) or carry).toShort()
            carry = -1
            i = 1
        }
        while (i + 1 < count) {
            out[n++] = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort()
            i += 2
        }
        if (i < count) carry = bytes[i].toInt() and 0xFF
        return n
    }
}
