package de.heimdash.assistant.wake

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Audio-Vorverarbeitung von microWakeWord: die „micro frontend“ aus TensorFlow Lite Micro, Zeile für Zeile in Kotlin
 * nachgebaut, mit derselben Ganzzahl-Arithmetik wie das Original (pymicro-features, ESPHome). Die Modelle sind auf
 * genau diese Werte trainiert; deshalb auch die Festkomma-FFT von KISS FFT statt einer Gleitkomma-FFT.
 *
 * 16 kHz Mono. Fenster 30 ms, Schritt 10 ms, 40 Kanäle von 125 bis 7500 Hz, Rauschminderung, PCAN und Log-Skala.
 * [accept] nimmt beliebig gestückeltes Audio und liefert je 10 ms einen Merkmalsvektor (0 bis etwa 670).
 */
class MicroFrontend {
    // ---------------------------------------------------------------- Fenster
    private val windowSize = WindowMs * SampleRate / 1000
    private val step = StepMs * SampleRate / 1000
    private val coefficients = ShortArray(windowSize) { i ->
        val arg = Math.PI.toFloat() * 2f / windowSize.toFloat()
        val v = 0.5f - 0.5f * cos(arg * (i + 0.5f))
        floor(v * (1 shl WindowBits) + 0.5f).toInt().toShort()
    }
    private val input = ShortArray(windowSize)
    private var inputUsed = 0
    private val windowed = ShortArray(windowSize)
    private var maxAbs = 0

    // ---------------------------------------------------------------- FFT
    private val fftSize = Integer.highestOneBit(windowSize - 1) shl 1
    private val fft = KissFftr16(fftSize)
    private val fftInput = ShortArray(fftSize)
    private val spectrumRe = ShortArray(fftSize / 2 + 1)
    private val spectrumIm = ShortArray(fftSize / 2 + 1)

    // ---------------------------------------------------------------- Filterbank
    private val spectrumSize = fftSize / 2 + 1
    private val channelFrequencyStarts = IntArray(Channels + 1)
    private val channelWeightStarts = IntArray(Channels + 1)
    private val channelWidths = IntArray(Channels + 1)
    private lateinit var weights: ShortArray
    private lateinit var unweights: ShortArray
    private var startIndex = 0
    private var endIndex = 0
    private val energy = LongArray(spectrumSize)
    private val work = LongArray(Channels + 1)
    private val signal = LongArray(Channels)

    // ---------------------------------------------------------------- Rauschminderung, PCAN
    private val evenSmoothing = (0.025f * (1 shl NoiseReductionBits)).toInt()
    private val oddSmoothing = (0.06f * (1 shl NoiseReductionBits)).toInt()
    private val minSignalRemaining = (0.05f * (1 shl NoiseReductionBits)).toInt()
    private val estimate = LongArray(Channels)
    private val correctionBits = msb32(fftSize.toLong()) - 1 - (FilterbankBits / 2)
    private val snrShift = PcanGainBits - correctionBits - PcanSnrBits
    private val gainLut = ShortArray(WideDynamicLutSize)

    /** Ausgabe des letzten Frames, 40 Werte. */
    val output = IntArray(Channels)

    init {
        populateFilterbank()
        populatePcan()
    }

    /**
     * Liest aus [samples] ab [offset] höchstens bis zum nächsten fertigen Frame. Gibt die Zahl gelesener Samples
     * zurück; [ready] sagt danach, ob [output] einen neuen Frame enthält.
     */
    fun process(samples: ShortArray, offset: Int, count: Int): Int {
        ready = false
        val n = minOf(windowSize - inputUsed, count)
        System.arraycopy(samples, offset, input, inputUsed, n)
        inputUsed += n
        if (inputUsed < windowSize) return n
        applyWindow()
        val inputShift = 15 - msb32(maxAbs.toLong())
        computeFft(inputShift)
        filterbank(inputShift)
        noiseReduction()
        pcan()
        logScale()
        ready = true
        return n
    }

    var ready = false
        private set

    /** Wie ein neuer Zustand, etwa nach einer Pause. */
    fun reset() {
        input.fill(0)
        windowed.fill(0)
        inputUsed = 0
        maxAbs = 0
        estimate.fill(0)
        work.fill(0)
    }

    private fun applyWindow() {
        var max = 0
        for (i in 0 until windowSize) {
            val v = ((input[i].toInt() * coefficients[i]) shr WindowBits).toShort()
            windowed[i] = v
            var a = v
            if (a < 0) a = (-a).toShort()
            if (a > max) max = a.toInt()
        }
        System.arraycopy(input, step, input, 0, windowSize - step)
        inputUsed -= step
        maxAbs = max
    }

    private fun computeFft(shift: Int) {
        for (i in 0 until windowSize) fftInput[i] = ((windowed[i].toInt() and 0xFFFF) shl shift).toShort()
        for (i in windowSize until fftSize) fftInput[i] = 0
        fft.transform(fftInput, spectrumRe, spectrumIm)
    }

    private fun populateFilterbank() {
        val numPlus1 = Channels + 1
        val indexAlignment = 2 // kFilterbankIndexAlignment / sizeof(int16_t)
        val centers = FloatArray(numPlus1)
        val melLow = freqToMel(LowerBand)
        val melHi = freqToMel(UpperBand)
        val melSpacing = (melHi - melLow) / numPlus1.toFloat()
        for (i in 0 until numPlus1) centers[i] = melLow + melSpacing * (i + 1)
        val hzPerSbin = 0.5f * SampleRate / (spectrumSize.toFloat() - 1)
        startIndex = (1.5f + LowerBand / hzPerSbin).toInt()
        endIndex = 0
        val actualStarts = IntArray(numPlus1)
        val actualWidths = IntArray(numPlus1)
        var chanFreqIndexStart = startIndex
        var weightIndexStart = 0
        var needsZeros = false
        for (chan in 0 until numPlus1) {
            var freqIndex = chanFreqIndexStart
            while (freqToMel(freqIndex * hzPerSbin) <= centers[chan]) freqIndex++
            val width = freqIndex - chanFreqIndexStart
            actualStarts[chan] = chanFreqIndexStart
            actualWidths[chan] = width
            if (width == 0) {
                channelFrequencyStarts[chan] = 0
                channelWeightStarts[chan] = 0
                channelWidths[chan] = BlockSize
                if (!needsZeros) {
                    needsZeros = true
                    for (j in 0 until chan) channelWeightStarts[j] += BlockSize
                    weightIndexStart += BlockSize
                }
            } else {
                val alignedStart = (chanFreqIndexStart / indexAlignment) * indexAlignment
                val alignedWidth = chanFreqIndexStart - alignedStart + width
                val paddedWidth = ((alignedWidth - 1) / BlockSize + 1) * BlockSize
                channelFrequencyStarts[chan] = alignedStart
                channelWeightStarts[chan] = weightIndexStart
                channelWidths[chan] = paddedWidth
                weightIndexStart += paddedWidth
            }
            chanFreqIndexStart = freqIndex
        }
        weights = ShortArray(weightIndexStart)
        unweights = ShortArray(weightIndexStart)
        for (chan in 0 until numPlus1) {
            var frequency = actualStarts[chan]
            val frequencyOffset = frequency - channelFrequencyStarts[chan]
            val weightStart = channelWeightStarts[chan]
            val denom = if (chan == 0) melLow else centers[chan - 1]
            for (j in 0 until actualWidths[chan]) {
                val w = (centers[chan] - freqToMel(frequency * hzPerSbin)) / (centers[chan] - denom)
                val idx = weightStart + frequencyOffset + j
                weights[idx] = floor(w * (1 shl FilterbankBits) + 0.5f).toInt().toShort()
                unweights[idx] = floor((1f - w) * (1 shl FilterbankBits) + 0.5f).toInt().toShort()
                frequency++
            }
            if (frequency > endIndex) endIndex = frequency
        }
        check(endIndex < spectrumSize)
    }

    private fun filterbank(shift: Int) {
        // Betragsquadrat; außerhalb [startIndex, endIndex) stehen nur Gewichte 0.
        energy.fill(0)
        for (i in startIndex until endIndex) {
            val re = spectrumRe[i].toInt()
            val im = spectrumIm[i].toInt()
            // Wie im Original: als uint32 berechnet, als int32 abgelegt, dann vorzeichenbehaftet auf 64 Bit erweitert.
            energy[i] = (re * re + im * im).toLong()
        }
        var weightAcc = 0L
        var unweightAcc = 0L
        for (i in 0..Channels) {
            val start = channelFrequencyStarts[i]
            val ws = channelWeightStarts[i]
            for (j in 0 until channelWidths[i]) {
                val m = energy.getOrElse(start + j) { 0L }
                weightAcc += weights[ws + j] * m
                unweightAcc += unweights[ws + j] * m
            }
            work[i] = weightAcc
            weightAcc = unweightAcc
            unweightAcc = 0
        }
        for (i in 0 until Channels) signal[i] = (sqrt64(work[i + 1].toULong()).toLong() ushr shift) and 0xFFFFFFFFL
    }

    private fun noiseReduction() {
        for (i in 0 until Channels) {
            val smoothing = if (i and 1 == 0) evenSmoothing else oddSmoothing
            val oneMinus = (1 shl NoiseReductionBits) - smoothing
            val scaledUp = (signal[i] shl SmoothingBits) and 0xFFFFFFFFL
            var est = ((scaledUp * smoothing + estimate[i] * oneMinus) ushr NoiseReductionBits) and 0xFFFFFFFFL
            estimate[i] = est
            if (est > scaledUp) est = scaledUp
            val floor = ((signal[i] * minSignalRemaining) ushr NoiseReductionBits) and 0xFFFFFFFFL
            val subtracted = ((scaledUp - est) and 0xFFFFFFFFL) ushr SmoothingBits
            signal[i] = if (subtracted > floor) subtracted else floor
        }
    }

    private fun populatePcan() {
        val inputBits = SmoothingBits - correctionBits
        fun lookup(x: Long): Short {
            val xf = x.toFloat() / (1L shl inputBits).toFloat()
            val gain = (1L shl PcanGainBits).toFloat() * (xf + PcanOffset).toDouble().pow(-PcanStrength.toDouble()).toFloat()
            if (gain > Short.MAX_VALUE) return Short.MAX_VALUE
            return (gain + 0.5f).toInt().toShort()
        }
        gainLut[0] = lookup(0)
        gainLut[1] = lookup(1)
        for (interval in 2..WideDynamicBits) {
            val x0 = 1L shl (interval - 1)
            val x1 = x0 + (x0 shr 1)
            val x2 = if (interval == WideDynamicBits) x0 + (x0 - 1) else 2 * x0
            val y0 = lookup(x0)
            val y1 = lookup(x1)
            val y2 = lookup(x2)
            val diff1 = y1 - y0
            val diff2 = y2 - y0
            val a1 = 4 * diff1 - diff2
            val a2 = diff2 - a1
            val base = 4 * interval - 6
            gainLut[base] = y0
            gainLut[base + 1] = a1.toShort()
            gainLut[base + 2] = a2.toShort()
        }
    }

    private fun wideDynamic(x: Long): Int {
        if (x <= 2) return gainLut[x.toInt()].toInt()
        val interval = msb32(x)
        val base = 4 * interval - 6
        val frac = (if (interval < 11) (x shl (11 - interval)) else (x ushr (interval - 11))).toInt() and 0x3FF
        var result = (gainLut[base + 2] * frac) shr 5
        result += (gainLut[base + 1].toInt() shl 5)
        result *= frac
        result = (result + (1 shl 14)) shr 15
        result += gainLut[base]
        return result.toShort().toInt()
    }

    private fun pcan() {
        for (i in 0 until Channels) {
            val gain = wideDynamic(estimate[i]).toLong() and 0xFFFFFFFFL
            val snr = ((signal[i] * gain) ushr snrShift) and 0xFFFFFFFFL
            signal[i] = if (snr < (2L shl PcanSnrBits)) {
                ((snr * snr) and 0xFFFFFFFFL) ushr (2 + 2 * PcanSnrBits - PcanOutputBits)
            } else {
                ((snr ushr (PcanSnrBits - PcanOutputBits)) - (1L shl PcanOutputBits)) and 0xFFFFFFFFL
            }
        }
    }

    private fun logScale() {
        for (i in 0 until Channels) {
            var value = signal[i]
            value = if (correctionBits < 0) value ushr -correctionBits else (value shl correctionBits) and 0xFFFFFFFFL
            value = if (value > 1) log(value) else 0
            output[i] = if (value < 0xFFFF) value.toInt() else 0xFFFF
        }
    }

    private fun log(x: Long): Long {
        val integer = msb32(x) - 1
        val fraction = log2Fraction(x, integer)
        val log2 = ((integer.toLong() shl LogScaleLog2) + fraction) and 0xFFFFFFFFL
        val round = (LogScale / 2).toLong()
        val loge = ((LogCoeff.toLong() * log2 + round) ushr LogScaleLog2) and 0xFFFFFFFFL
        return (((loge shl LogScaleShift) + round) and 0xFFFFFFFFL) ushr LogScaleLog2
    }

    private fun log2Fraction(x: Long, log2x: Int): Long {
        var frac = (x - (1L shl log2x)).toInt()
        frac = if (log2x < LogScaleLog2) frac shl (LogScaleLog2 - log2x) else frac shr (log2x - LogScaleLog2)
        val baseSeg = (frac.toLong() and 0xFFFFFFFFL) ushr (LogScaleLog2 - LogSegmentsLog2)
        val segUnit = (1 shl LogScaleLog2) shr LogSegmentsLog2
        val c0 = LogLut[baseSeg.toInt()]
        val c1 = LogLut[baseSeg.toInt() + 1]
        val segBase = segUnit * baseSeg.toInt()
        val relPos = ((c1 - c0) * (frac - segBase)) shr LogScaleLog2
        return (frac + c0 + relPos).toLong() and 0xFFFFFFFFL
    }

    companion object {
        const val SampleRate = 16_000
        const val WindowMs = 30
        const val StepMs = 10
        const val Channels = 40
        /** Samples je Merkmalsvektor. */
        const val StepSamples = StepMs * SampleRate / 1000
        private const val LowerBand = 125f
        private const val UpperBand = 7500f
        private const val WindowBits = 12
        private const val FilterbankBits = 12
        private const val BlockSize = 4
        private const val NoiseReductionBits = 14
        private const val SmoothingBits = 10
        private const val PcanSnrBits = 12
        private const val PcanOutputBits = 6
        private const val PcanGainBits = 21
        private const val PcanStrength = 0.95f
        private const val PcanOffset = 80f
        private const val WideDynamicBits = 32
        private const val WideDynamicLutSize = 4 * WideDynamicBits - 3
        private const val LogScaleLog2 = 16
        private const val LogScale = 65_536
        private const val LogSegmentsLog2 = 7
        private const val LogCoeff = 45_426
        private const val LogScaleShift = 6

        private fun freqToMel(freq: Float): Float = 1127f * ln1p((freq / 700f).toDouble()).toFloat()

        /** Höchstes gesetztes Bit, 1-basiert; 0 für 0. Für Werte bis 2^32. */
        internal fun msb32(n: Long): Int = if (n == 0L) 0 else 64 - java.lang.Long.numberOfLeadingZeros(n and 0xFFFFFFFFL)

        private fun sqrt32(value: Long): Long {
            var num = value
            if (num == 0L) return 0
            var res = 0L
            var maxBit = 32 - msb32(num)
            maxBit = maxBit or 1
            var bit = 1L shl (31 - maxBit)
            var iterations = (31 - maxBit) / 2 + 1
            while (iterations-- > 0) {
                if (num >= res + bit) {
                    num -= res + bit
                    res = (res ushr 1) + bit
                } else {
                    res = res ushr 1
                }
                bit = bit ushr 2
            }
            if (num > res && res != 0xFFFFL) res++
            return res
        }

        internal fun sqrt64(value: ULong): ULong {
            if (value shr 32 == 0uL) return sqrt32(value.toLong()).toULong()
            var num = value
            var res = 0uL
            var maxBit = 64 - java.lang.Long.numberOfLeadingZeros(num.toLong())
            maxBit = (64 - maxBit) or 1
            var bit = 1uL shl (63 - maxBit)
            var iterations = (63 - maxBit) / 2 + 1
            while (iterations-- > 0) {
                if (num >= res + bit) {
                    num -= res + bit
                    res = (res shr 1) + bit
                } else {
                    res = res shr 1
                }
                bit = bit shr 2
            }
            if (num > res && res != 0xFFFFFFFFuL) res++
            return res
        }

        private val LogLut = intArrayOf(
            0, 224, 442, 654, 861, 1063, 1259, 1450, 1636, 1817, 1992, 2163,
            2329, 2490, 2646, 2797, 2944, 3087, 3224, 3358, 3487, 3611, 3732, 3848,
            3960, 4068, 4172, 4272, 4368, 4460, 4549, 4633, 4714, 4791, 4864, 4934,
            5001, 5063, 5123, 5178, 5231, 5280, 5326, 5368, 5408, 5444, 5477, 5507,
            5533, 5557, 5578, 5595, 5610, 5622, 5631, 5637, 5640, 5641, 5638, 5633,
            5626, 5615, 5602, 5586, 5568, 5547, 5524, 5498, 5470, 5439, 5406, 5370,
            5332, 5291, 5249, 5203, 5156, 5106, 5054, 5000, 4944, 4885, 4825, 4762,
            4697, 4630, 4561, 4490, 4416, 4341, 4264, 4184, 4103, 4020, 3935, 3848,
            3759, 3668, 3575, 3481, 3384, 3286, 3186, 3084, 2981, 2875, 2768, 2659,
            2549, 2437, 2323, 2207, 2090, 1971, 1851, 1729, 1605, 1480, 1353, 1224,
            1094, 963, 830, 695, 559, 421, 282, 142, 0, 0,
        )
    }
}

/**
 * Reelle FFT von KISS FFT in 16-Bit-Festkomma (FIXED_POINT 16), wie TensorFlow Lite Micro sie nutzt. Jede Stufe teilt
 * durch ihre Basis, damit nichts überläuft; Rundung und Abschneiden auf 16 Bit entsprechen dem C-Original.
 */
internal class KissFftr16(nfft: Int) {
    private val ncfft = nfft / 2
    private val twRe = ShortArray(ncfft)
    private val twIm = ShortArray(ncfft)
    private val superRe = ShortArray(ncfft / 2)
    private val superIm = ShortArray(ncfft / 2)
    private val factors = IntArray(64)
    private val bufRe = ShortArray(ncfft)
    private val bufIm = ShortArray(ncfft)
    private val inRe = ShortArray(ncfft)
    private val inIm = ShortArray(ncfft)

    init {
        require(nfft % 2 == 0)
        for (i in 0 until ncfft) {
            val phase = -2 * Math.PI * i / ncfft
            twRe[i] = floor(0.5 + SampMax * kotlin.math.cos(phase)).toInt().toShort()
            twIm[i] = floor(0.5 + SampMax * kotlin.math.sin(phase)).toInt().toShort()
        }
        for (i in 0 until ncfft / 2) {
            val phase = -Math.PI * ((i + 1).toDouble() / ncfft + 0.5)
            superRe[i] = floor(0.5 + SampMax * kotlin.math.cos(phase)).toInt().toShort()
            superIm[i] = floor(0.5 + SampMax * kotlin.math.sin(phase)).toInt().toShort()
        }
        // Faktoren: erst Vierer, dann Zweier, dann Primzahlen.
        var n = ncfft
        var p = 4
        val floorSqrt = floor(sqrt(n.toDouble()))
        var k = 0
        do {
            while (n % p != 0) {
                p = when (p) { 4 -> 2; 2 -> 3; else -> p + 2 }
                if (p > floorSqrt) p = n
            }
            n /= p
            factors[k++] = p
            factors[k++] = n
        } while (n > 1)
    }

    /** [time]: nfft reelle Samples → [re]/[im]: nfft/2 + 1 Frequenzen. */
    fun transform(time: ShortArray, re: ShortArray, im: ShortArray) {
        for (i in 0 until ncfft) {
            inRe[i] = time[2 * i]
            inIm[i] = time[2 * i + 1]
        }
        work(0, 0, 1, 0)
        var tdcR = bufRe[0]
        var tdcI = bufIm[0]
        tdcR = divScalar(tdcR, 2)
        tdcI = divScalar(tdcI, 2)
        re[0] = (tdcR + tdcI).toShort()
        re[ncfft] = (tdcR - tdcI).toShort()
        im[0] = 0
        im[ncfft] = 0
        for (k in 1..ncfft / 2) {
            val fpkR = divScalar(bufRe[k], 2)
            val fpkI = divScalar(bufIm[k], 2)
            val fpnkR = divScalar(bufRe[ncfft - k], 2)
            val fpnkI = divScalar((-bufIm[ncfft - k]).toShort(), 2)
            val f1kR = (fpkR + fpnkR).toShort()
            val f1kI = (fpkI + fpnkI).toShort()
            val f2kR = (fpkR - fpnkR).toShort()
            val f2kI = (fpkI - fpnkI).toShort()
            val twR = sround(f2kR * superRe[k - 1] - f2kI * superIm[k - 1])
            val twI = sround(f2kR * superIm[k - 1] + f2kI * superRe[k - 1])
            re[k] = ((f1kR + twR) shr 1).toShort()
            im[k] = ((f1kI + twI) shr 1).toShort()
            re[ncfft - k] = ((f1kR - twR) shr 1).toShort()
            im[ncfft - k] = ((twI - f1kI) shr 1).toShort()
        }
    }

    /** kf_work: Ausgabe ab [out] in [bufRe]/[bufIm], Eingabe ab [inp] mit Schrittweite [fstride]. */
    private fun work(out: Int, inp: Int, fstride: Int, factorIndex: Int) {
        val p = factors[factorIndex]
        val m = factors[factorIndex + 1]
        val end = out + p * m
        var o = out
        var f = inp
        if (m == 1) {
            do {
                bufRe[o] = inRe[f]
                bufIm[o] = inIm[f]
                f += fstride
            } while (++o != end)
        } else {
            do {
                work(o, f, fstride * p, factorIndex + 2)
                f += fstride
                o += m
            } while (o != end)
        }
        when (p) {
            2 -> bfly2(out, fstride, m)
            4 -> bfly4(out, fstride, m)
            else -> error("FFT-Größe mit Faktor $p wird nicht gebraucht")
        }
    }

    private fun bfly2(out: Int, fstride: Int, m: Int) {
        var a = out
        var b = out + m
        var tw = 0
        repeat(m) {
            bufRe[a] = divScalar(bufRe[a], 2); bufIm[a] = divScalar(bufIm[a], 2)
            bufRe[b] = divScalar(bufRe[b], 2); bufIm[b] = divScalar(bufIm[b], 2)
            val tR = sround(bufRe[b] * twRe[tw] - bufIm[b] * twIm[tw])
            val tI = sround(bufRe[b] * twIm[tw] + bufIm[b] * twRe[tw])
            tw += fstride
            bufRe[b] = (bufRe[a] - tR).toShort(); bufIm[b] = (bufIm[a] - tI).toShort()
            bufRe[a] = (bufRe[a] + tR).toShort(); bufIm[a] = (bufIm[a] + tI).toShort()
            a++; b++
        }
    }

    private fun bfly4(out: Int, fstride: Int, m: Int) {
        var tw1 = 0
        var tw2 = 0
        var tw3 = 0
        var f = out
        repeat(m) {
            val i0 = f
            val i1 = f + m
            val i2 = f + 2 * m
            val i3 = f + 3 * m
            for (i in intArrayOf(i0, i1, i2, i3)) {
                bufRe[i] = divScalar(bufRe[i], 4)
                bufIm[i] = divScalar(bufIm[i], 4)
            }
            val s0R = sround(bufRe[i1] * twRe[tw1] - bufIm[i1] * twIm[tw1])
            val s0I = sround(bufRe[i1] * twIm[tw1] + bufIm[i1] * twRe[tw1])
            val s1R = sround(bufRe[i2] * twRe[tw2] - bufIm[i2] * twIm[tw2])
            val s1I = sround(bufRe[i2] * twIm[tw2] + bufIm[i2] * twRe[tw2])
            val s2R = sround(bufRe[i3] * twRe[tw3] - bufIm[i3] * twIm[tw3])
            val s2I = sround(bufRe[i3] * twIm[tw3] + bufIm[i3] * twRe[tw3])
            val s5R = (bufRe[i0] - s1R).toShort()
            val s5I = (bufIm[i0] - s1I).toShort()
            bufRe[i0] = (bufRe[i0] + s1R).toShort()
            bufIm[i0] = (bufIm[i0] + s1I).toShort()
            val s3R = (s0R + s2R).toShort()
            val s3I = (s0I + s2I).toShort()
            val s4R = (s0R - s2R).toShort()
            val s4I = (s0I - s2I).toShort()
            bufRe[i2] = (bufRe[i0] - s3R).toShort()
            bufIm[i2] = (bufIm[i0] - s3I).toShort()
            tw1 += fstride
            tw2 += fstride * 2
            tw3 += fstride * 3
            bufRe[i0] = (bufRe[i0] + s3R).toShort()
            bufIm[i0] = (bufIm[i0] + s3I).toShort()
            bufRe[i1] = (s5R + s4I).toShort()
            bufIm[i1] = (s5I - s4R).toShort()
            bufRe[i3] = (s5R - s4I).toShort()
            bufIm[i3] = (s5I + s4R).toShort()
            f++
        }
    }

    private companion object {
        const val SampMax = 32767
        const val FracBits = 15

        fun sround(x: Int): Short = ((x + (1 shl (FracBits - 1))) shr FracBits).toShort()

        fun divScalar(x: Short, k: Int): Short = sround(x * (SampMax / k))
    }
}
