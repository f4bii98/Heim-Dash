package de.heimdash.assistant.wake

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Die Vorverarbeitung muss die Werte von TensorFlow Lite Micro treffen, auf die die Modelle trainiert sind. Die
 * erwarteten Zahlen stammen aus pymicro-features 2.0.2 (dem C-Original) für dasselbe Testsignal.
 */
class MicroFrontendTest {
    /** Sweep 200 → 4000 Hz mit Pseudo-Rauschen, 0,6 s; genauso in Python erzeugt. */
    private fun signal(): ShortArray {
        val n = 9_600
        var seed = 12_345L
        var phase = 0.0
        return ShortArray(n) { i ->
            val f = 200 + 3800.0 * i / n
            phase += 2 * PI * f / 16_000
            seed = (seed * 1_103_515_245 + 12_345) and 0x7fffffff
            val noise = ((seed shr 16) % 2001 - 1000).toInt()
            ((8000 * sin(phase)).toInt() + noise).coerceIn(-32768, 32767).toShort()
        }
    }

    private fun frames(samples: ShortArray, chunk: Int): List<IntArray> {
        val fe = MicroFrontend()
        val out = mutableListOf<IntArray>()
        var i = 0
        while (i < samples.size) {
            val n = minOf(chunk, samples.size - i)
            var j = 0
            while (j < n) {
                j += fe.process(samples, i + j, n - j)
                if (fe.ready) out += fe.output.copyOf()
            }
            i += n
        }
        return out
    }

    @Test fun matchesTensorFlowMicroFrontend() {
        val f = frames(signal(), MicroFrontend.StepSamples)
        assertEquals(58, f.size)
        assertEquals(Sums, f.map { it.sum() })
        assertArrayEquals(Frame5, f[5])
        assertArrayEquals(Frame20, f[20])
        assertArrayEquals(Frame45, f[45])
    }

    @Test fun chunkSizeDoesNotMatter() {
        val s = signal()
        val reference = frames(s, MicroFrontend.StepSamples)
        for (chunk in listOf(1, 97, 1280, s.size)) {
            assertEquals("Stücke zu $chunk", reference.map { it.toList() }, frames(s, chunk).map { it.toList() })
        }
    }

    @Test fun tuningGetsStricter() {
        MicroWakeWord.entries.forEach { w ->
            val levels = WakeSensitivity.entries.map { w.tuning(it) }
            levels.zipWithNext().forEach { (a, b) ->
                assertEquals(true, a.first >= b.first)
                assertEquals(true, a.second >= b.second)
            }
            assertEquals(w.cutoff to w.window, w.tuning(WakeSensitivity.Normal))
        }
    }

    @Test fun labelFollowsEngine() {
        assertEquals("Okay Nabu", WakeSettings(engine = WakeEngine.Micro, microWord = MicroWakeWord.OkayNabu).label)
        assertEquals("Alexa", WakeSettings(engine = WakeEngine.Tablet, word = WakeWord.Alexa).label)
        assertEquals("mach das Licht an", stripWakeWord("Okay Nabu, mach das Licht an", "Okay Nabu"))
    }

    private companion object {
        val Sums = listOf(
            24695, 22730, 20910, 19589, 18233, 17363, 16347, 14983, 15036, 14411, 13579, 12882, 11919, 11765, 10946, 10500,
            10095, 9639, 8944, 7992, 8468, 8205, 8214, 6778, 6986, 5927, 5728, 5272, 5516, 6004, 5791, 5016, 4903, 4427, 4592,
            3982, 4091, 4038, 3556, 3548, 3886, 3061, 3212, 3432, 3193, 3548, 3256, 3417, 2596, 2490, 3550, 2903, 2484, 3436,
            2479, 3055, 2023, 1496,
        )
        val Frame5 = intArrayOf(
            509, 0, 0, 0, 0, 0, 522, 556, 646, 581, 542, 447, 518, 477, 558, 381, 485, 418, 536, 401,
            543, 469, 538, 433, 540, 469, 538, 469, 512, 431, 509, 435, 546, 458, 496, 465, 537, 471, 498, 429,
        )
        val Frame20 = intArrayOf(
            368, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 500, 554, 621, 287,
            454, 331, 437, 133, 417, 274, 450, 377, 468, 203, 425, 258, 438, 266, 436, 0, 388, 0, 383, 0,
        )
        val Frame45 = intArrayOf(
            349, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 544, 554, 314, 177, 266, 0, 292, 0, 274, 236, 306, 0, 236, 0,
        )
    }
}
