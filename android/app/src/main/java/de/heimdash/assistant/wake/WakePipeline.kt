package de.heimdash.assistant.wake

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Die drei Modelle von openWakeWord. Alle Arrays gehören dem Aufrufer und werden wiederverwendet; die Methoden
 * schreiben ihr Ergebnis hinein, statt neue anzulegen.
 */
interface WakeModels : AutoCloseable {
    /** Wie viele Embeddings das Wortmodell auf einmal sieht; bei den offiziellen Modellen 16 (1,28 s). */
    val windowEmbeddings: Int

    /** [audio]: [WakeFeatures.MelInputSamples] Samples im Int16-Wertebereich → [mel]: 8 × 32 Rohwerte. */
    fun melspectrogram(audio: FloatArray, mel: FloatArray)

    /** [mel]: 76 × 32 → [embedding]: 96 Werte. */
    fun embed(mel: FloatArray, embedding: FloatArray)

    /** [embeddings]: [windowEmbeddings] × 96 → Sicherheit 0..1, dass gerade das Wort fiel. */
    fun score(embeddings: FloatArray): Float
}

/**
 * Streaming-Vorverarbeitung wie in openWakeWord: 16 kHz Mono in 80-ms-Frames (1280 Samples). Je Frame entstehen
 * aus den letzten 1760 Samples 8 Melspektrogramm-Zeilen, aus den letzten 76 Zeilen ein Embedding und aus den letzten
 * [WakeModels.windowEmbeddings] Embeddings ein Wert. Alle Puffer werden einmal angelegt; pro Frame wird nur kopiert.
 */
class WakeFeatures(private val models: WakeModels) {
    private val pending = ShortArray(FrameSamples)
    private var filled = 0
    private val audio = FloatArray(MelInputSamples)
    private val melOut = FloatArray(MelPerFrame * MelBins)
    private val mel = FloatArray(MelWindow * MelBins)
    private val embedding = FloatArray(EmbeddingSize)
    private val embeddings = FloatArray(models.windowEmbeddings * EmbeddingSize)
    private var frames = 0

    init { reset() }

    /**
     * Nimmt [count] Samples beliebiger Stückelung. Gibt den höchsten Wert der dabei fertig gewordenen Frames zurück,
     * oder [NoScore], solange kein Frame fertig wurde oder das Fenster noch nicht voll ist (erste 1,28 s).
     */
    fun accept(samples: ShortArray, count: Int = samples.size): Float {
        var best = NoScore
        var i = 0
        while (i < count) {
            val n = minOf(count - i, FrameSamples - filled)
            System.arraycopy(samples, i, pending, filled, n)
            filled += n
            i += n
            if (filled == FrameSamples) {
                filled = 0
                val score = frame()
                if (score > best) best = score
            }
        }
        return best
    }

    /** Vergisst alles Gehörte, etwa nach einer Pause; das Fenster muss sich danach neu füllen. */
    fun reset() {
        filled = 0
        frames = 0
        audio.fill(0f)
        // Wie openWakeWord: Das Melspektrogramm beginnt mit Einsen, nicht mit Stille.
        mel.fill(1f)
        embeddings.fill(0f)
    }

    private fun frame(): Float {
        shiftIn(audio, FrameSamples)
        for (k in 0 until FrameSamples) audio[MelInputSamples - FrameSamples + k] = pending[k].toFloat()

        models.melspectrogram(audio, melOut)
        // Angleichung an Googles TensorFlow-Original, wie openWakeWord sie vornimmt.
        for (k in melOut.indices) melOut[k] = melOut[k] / 10f + 2f
        shiftIn(mel, melOut.size)
        System.arraycopy(melOut, 0, mel, mel.size - melOut.size, melOut.size)

        models.embed(mel, embedding)
        shiftIn(embeddings, EmbeddingSize)
        System.arraycopy(embedding, 0, embeddings, embeddings.size - EmbeddingSize, EmbeddingSize)

        frames++
        return if (frames < models.windowEmbeddings) NoScore else models.score(embeddings)
    }

    /** Schiebt den Inhalt um [count] nach vorn; die letzten [count] Plätze werden danach überschrieben. */
    private fun shiftIn(buffer: FloatArray, count: Int) = System.arraycopy(buffer, count, buffer, 0, buffer.size - count)

    companion object {
        const val SampleRate = 16_000
        /** 80 ms */
        const val FrameSamples = 1_280
        /** Ein Frame plus drei Hops à 10 ms Überlappung ergibt genau 8 neue Melspektrogramm-Zeilen. */
        const val MelInputSamples = FrameSamples + 160 * 3
        const val MelPerFrame = 8
        const val MelBins = 32
        const val MelWindow = 76
        const val EmbeddingSize = 96
        const val NoScore = -1f
    }
}

/**
 * Schwelle, Folge und Sperrzeit: Erst [patience] Werte in Folge ab [threshold] lösen aus, danach zählt [cooldownMs]
 * lang nichts, damit ein gedehntes „Hey Jaaarvis“ nicht zweimal startet.
 */
class WakeTrigger(var threshold: Float, var patience: Int = 1, private val cooldownMs: Long = CooldownMs) {
    private var blockedUntil = Long.MIN_VALUE
    private var above = 0

    /** Wie viele Werte in Folge zuletzt über der Schwelle lagen; für das Log. */
    val streak get() = above

    fun offer(score: Float, nowMs: Long): Boolean {
        if (nowMs < blockedUntil || score < threshold) {
            above = 0
            return false
        }
        if (++above < patience) return false
        above = 0
        blockedUntil = nowMs + cooldownMs
        return true
    }

    fun reset() {
        blockedUntil = Long.MIN_VALUE
        above = 0
    }

    companion object {
        const val CooldownMs = 2_000L
    }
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
