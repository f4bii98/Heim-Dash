package de.heimdash.identity.voice

import de.heimdash.AppLanguage

import kotlin.math.log10
import kotlin.math.sqrt

/** Einfache Sprachaktivität über den Pegel; reicht, um Stille aus kurzen Aufnahmen herauszuhalten. */
object VoiceActivity {
    /** 20-ms-Abschnitte. */
    const val ChunkSamples = 320
    /** Ab diesem Pegel gilt ein Abschnitt als gesprochen. */
    const val VoicedDbfs = -42.0

    /** Anteil gesprochener 20-ms-Abschnitte in [length] Samples ab [offset]. */
    fun voicedRatio(samples: ShortArray, offset: Int, length: Int): Float {
        val chunks = length / ChunkSamples
        if (chunks == 0) return 0f
        var voiced = 0
        for (c in 0 until chunks) {
            var sum = 0.0
            val start = offset + c * ChunkSamples
            for (i in start until start + ChunkSamples) {
                val s = samples[i] / 32_768.0
                sum += s * s
            }
            val rms = sqrt(sum / ChunkSamples)
            if (rms > 1e-9 && 20 * log10(rms) >= VoicedDbfs) voiced++
        }
        return voiced.toFloat() / chunks
    }

    /**
     * Anfänge der 2-s-Fenster in einer Aufnahme von [length] Samples, alle 0,5 s, die mindestens [minVoiced]
     * gesprochen sind. So passen eingelernte Vorlagen zur kurzen Äußerung beim Wakeword.
     */
    fun windows(samples: ShortArray, length: Int, minVoiced: Float = 0.5f): List<Int> {
        val size = SpeakerFeatures.Samples
        val hop = SpeakerFeatures.SampleRate / 2
        if (length < size) return emptyList()
        return (0..(length - size) step hop).filter { voicedRatio(samples, it, size) >= minVoiced }
    }
}

/**
 * Einlernen der Stimme: [sentences] nacheinander vorlesen, je Satz eine Aufnahme. Aus jeder Aufnahme zählen die
 * gesprochenen 2-s-Fenster; nur ihre Embeddings werden gemittelt, Audio wird nie gespeichert. Reine Logik ohne Android.
 */
class VoiceEnrollmentSession(val profileId: String, val sentences: List<String> = Sentences) {
    private val embeddings = ArrayList<FloatArray>()
    var sentence = 0
        private set

    val done get() = sentence >= sentences.size
    val current get() = sentences.getOrNull(sentence)
    val samples get() = embeddings.size

    /**
     * Ergebnis einer Aufnahme zum aktuellen Satz: die Embeddings ihrer gesprochenen Fenster. Leer heißt zu leise oder
     * zu kurz; dann bleibt es beim selben Satz.
     */
    fun offer(windowEmbeddings: List<FloatArray>): Boolean {
        if (done || windowEmbeddings.isEmpty()) return false
        windowEmbeddings.forEach { embeddings += it.copyOf() }
        sentence++
        return true
    }

    fun embeddings(): List<FloatArray> = embeddings.toList()

    companion object {
        /** Längste Aufnahme je Satz. */
        const val MaxSeconds = 6
        /** Zusammen etwa 15 s; der erste Satz enthält das Wakeword, das auch beim Erkennen zu hören ist. */
        val Sentences: List<String> get() = if (AppLanguage.isGerman) German else English

        private val English = listOf(
            "Hey Jarvis, please turn on the living room light.",
            "What will the weather be like tomorrow morning, and will I need an umbrella?",
            "Set a timer for ten minutes and then play some calm music.",
            "What appointments do I have in my calendar this afternoon?",
        )

        private val German = listOf(
            "Hey Jarvis, mach bitte das Licht im Wohnzimmer an.",
            "Wie wird das Wetter morgen früh, und brauche ich einen Schirm?",
            "Stell einen Timer auf zehn Minuten und spiel danach ruhige Musik.",
            "Welche Termine habe ich heute Nachmittag im Kalender?",
        )
    }
}

/**
 * Satzende beim Einlernen: Erst muss eine Weile gesprochen worden sein ([minSpeechMs]), dann beendet anhaltende
 * Stille ([silenceMs]) die Aufnahme. Atempausen mitten im Satz sind kürzer.
 */
class EndOfSpeech(
    private val sampleRate: Int = SpeakerFeatures.SampleRate,
    private val minSpeechMs: Int = 900,
    private val silenceMs: Int = 1_000,
    private val voicedDbfs: Double = VoiceActivity.VoicedDbfs,
) {
    private var speechMs = 0
    private var quietMs = 0

    /** Nächster Abschnitt mit [count] Samples; `true`, sobald der Satz zu Ende gesprochen ist. */
    fun offer(samples: ShortArray, count: Int): Boolean {
        if (count <= 0) return false
        var sum = 0.0
        for (i in 0 until count) {
            val s = samples[i] / 32_768.0
            sum += s * s
        }
        val dbfs = 10 * log10(sum / count + 1e-12)
        val ms = count * 1_000 / sampleRate
        if (dbfs >= voicedDbfs) {
            speechMs += ms
            quietMs = 0
        } else if (speechMs > 0) {
            quietMs += ms
        }
        return speechMs >= minSpeechMs && quietMs >= silenceMs
    }
}
