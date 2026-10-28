package de.heimdash.identity.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Kaldi-Fbank wie in sherpa-onnx (kaldi-native-fbank) für das Sprechermodell: 16 kHz, 25-ms-Fenster alle 10 ms,
 * Povey-Fenster, Preemphase 0,97, 80 Mel-Bänder von 20 Hz bis 7,6 kHz, ohne abgeschnittene Ränder (gespiegelt), danach
 * Mittelwert über die Zeit abgezogen. Eingabe sind Samples im Int16-Bereich, die wie bei `normalize_samples=1` auf
 * −1..1 skaliert werden. Gegen sherpa-onnx 1.12 mit Python geprüft (Kosinus der Embeddings 0,99999999).
 *
 * Feste Länge [Samples] (2 s, [Frames] Zeilen): so liegen alle Puffer fest im Objekt. Nur von einem Thread benutzen.
 */
class SpeakerFeatures {
    /** Ergebnis: [Frames] × [Bins], zeilenweise. */
    val features = FloatArray(Frames * Bins)

    private val signal = DoubleArray(Samples)
    private val frame = DoubleArray(FrameLength)
    private val re = DoubleArray(FftSize)
    private val im = DoubleArray(FftSize)
    private val power = DoubleArray(FftSize / 2)

    /** Rechnet die Merkmale für [Samples] Werte ab [offset] in [samples]. */
    fun compute(samples: ShortArray, offset: Int = 0) {
        require(offset + Samples <= samples.size)
        for (i in 0 until Samples) signal[i] = samples[offset + i] / 32_768.0
        for (f in 0 until Frames) {
            // Fenstermitte bei f·160 + 80; außerhalb gespiegelt wie Kaldi mit snip_edges=false.
            val start = f * FrameShift + FrameShift / 2 - FrameLength / 2
            var mean = 0.0
            for (k in 0 until FrameLength) {
                var idx = start + k
                if (idx < 0) idx = -idx - 1
                if (idx >= Samples) idx = 2 * Samples - idx - 1
                frame[k] = signal[idx]
                mean += frame[k]
            }
            mean /= FrameLength
            for (k in 0 until FrameLength) frame[k] -= mean
            for (k in FrameLength - 1 downTo 1) frame[k] -= Preemphasis * frame[k - 1]
            frame[0] -= Preemphasis * frame[0]
            for (k in 0 until FftSize) {
                re[k] = if (k < FrameLength) frame[k] * Window[k] else 0.0
                im[k] = 0.0
            }
            fft(re, im)
            for (k in 0 until FftSize / 2) power[k] = re[k] * re[k] + im[k] * im[k]
            val row = f * Bins
            for (b in 0 until Bins) {
                var e = 0.0
                val from = BankStart[b]
                val weights = Banks[b]
                for (j in weights.indices) e += weights[j] * power[from + j]
                features[row + b] = ln(max(e, Epsilon)).toFloat()
            }
        }
        // Mittelwert je Band über die Zeit abziehen (feature_normalize_type = global-mean).
        for (b in 0 until Bins) {
            var sum = 0.0
            for (f in 0 until Frames) sum += features[f * Bins + b]
            val mean = (sum / Frames).toFloat()
            for (f in 0 until Frames) features[f * Bins + b] -= mean
        }
    }

    companion object {
        const val SampleRate = 16_000
        const val Samples = 2 * SampleRate
        const val FrameLength = 400
        const val FrameShift = 160
        const val Frames = (Samples + FrameShift / 2) / FrameShift
        const val Bins = 80
        private const val FftSize = 512
        private const val Preemphasis = 0.97
        private val Epsilon = Math.ulp(1.0f).toDouble()

        private val Window = DoubleArray(FrameLength) { (0.5 - 0.5 * cos(2 * PI * it / (FrameLength - 1))).pow(0.85) }

        private fun mel(hz: Double) = 1127.0 * ln(1.0 + hz / 700.0)

        /** Dreiecksfilter im Mel-Bereich, je Band nur die Gewichte ungleich null ab [BankStart]. */
        private val BankStart = IntArray(Bins)
        private val Banks: Array<DoubleArray> = run {
            val low = mel(20.0)
            val high = mel(SampleRate / 2.0 - 400.0)
            val delta = (high - low) / (Bins + 1)
            Array(Bins) { b ->
                val left = low + b * delta
                val center = left + delta
                val right = center + delta
                val weights = DoubleArray(FftSize / 2) { k ->
                    val m = mel(k * SampleRate.toDouble() / FftSize)
                    when {
                        m <= left || m >= right -> 0.0
                        m <= center -> (m - left) / (center - left)
                        else -> (right - m) / (right - center)
                    }
                }
                val first = weights.indexOfFirst { it > 0.0 }.coerceAtLeast(0)
                val last = weights.indexOfLast { it > 0.0 }.coerceAtLeast(first)
                BankStart[b] = first
                weights.copyOfRange(first, last + 1)
            }
        }

        private val Cos = DoubleArray(FftSize / 2) { cos(-2 * PI * it / FftSize) }
        private val Sin = DoubleArray(FftSize / 2) { sin(-2 * PI * it / FftSize) }

        /** Iterative Radix-2-FFT in place, [FftSize] Punkte. */
        private fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val step = n / len
                for (i in 0 until n step len) {
                    for (k in 0 until len / 2) {
                        val wr = Cos[k * step]
                        val wi = Sin[k * step]
                        val a = i + k
                        val b = a + len / 2
                        val xr = re[b] * wr - im[b] * wi
                        val xi = re[b] * wi + im[b] * wr
                        re[b] = re[a] - xr
                        im[b] = im[a] - xi
                        re[a] += xr
                        im[a] += xi
                    }
                }
                len = len shl 1
            }
        }
    }
}
