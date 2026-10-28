package de.heimdash.identity.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class SpeakerFeaturesTest {
    /** Dasselbe Signal wie im Referenzskript: zwei Sinustöne plus deterministisches Rauschen, als Int16. */
    private fun signal() = ShortArray(SpeakerFeatures.Samples) { n ->
        val x = 0.3 * sin(2 * PI * 440 * n / 16000) + 0.1 * sin(2 * PI * 1234.5 * n / 16000) +
            0.05 * (((n.toLong() * 7919) % 1000) / 1000.0 - 0.5)
        (x * 32767).roundToInt().toShort()
    }

    @Test
    fun shapeMatchesSherpaOnnx() {
        assertEquals(200, SpeakerFeatures.Frames)
        assertEquals(80, SpeakerFeatures.Bins)
    }

    @Test
    fun matchesKaldiNativeFbank() {
        // Referenz: kaldi-native-fbank (dither 0, snip_edges false, 80 Bänder, 20 Hz bis −400 Hz), danach Mittelwert
        // je Band abgezogen, wie sherpa-onnx es für 3D-Speaker-Modelle tut.
        val f = SpeakerFeatures()
        f.compute(signal())
        val expected = listOf(
            Triple(0, 0, 6.462671279907227f),
            Triple(0, 13, 0.1615900993347168f),
            Triple(57, 40, -0.24172353744506836f),
            Triple(100, 5, -0.05118560791015625f),
            Triple(199, 79, -0.07217836380004883f),
            Triple(150, 60, -0.010991603136062622f),
        )
        for ((frame, bin, value) in expected) {
            assertEquals("Zeile $frame, Band $bin", value, f.features[frame * SpeakerFeatures.Bins + bin], 2e-3f)
        }
    }

    @Test
    fun meanIsRemovedPerBand() {
        val f = SpeakerFeatures()
        f.compute(signal())
        for (b in listOf(0, 40, 79)) {
            var sum = 0.0
            for (t in 0 until SpeakerFeatures.Frames) sum += f.features[t * SpeakerFeatures.Bins + b]
            assertEquals(0.0, sum / SpeakerFeatures.Frames, 1e-4)
        }
    }

    @Test
    fun offsetReadsLaterSamples() {
        val long = ShortArray(SpeakerFeatures.Samples + 1000)
        signal().copyInto(long, 1000)
        val a = SpeakerFeatures().apply { compute(long, 1000) }
        val b = SpeakerFeatures().apply { compute(signal()) }
        assertEquals(b.features[57 * 80 + 40], a.features[57 * 80 + 40], 0f)
    }
}
