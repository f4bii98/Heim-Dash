package de.heimdash.ui.music

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Hintergrundfarben im Stil von Apple Music aus einem winzigen Cover (z. B. 24 × 24 Pixel).
 * Reines Kotlin ohne Android-Klassen, damit es im Unit-Test läuft. Ergebnis: zwei ARGB-Farben,
 * oben die tragende Farbe des Covers, unten eine zweite, beide so dunkel, dass weiße Schrift lesbar bleibt.
 */
internal object CoverColors {
    private const val BUCKETS = 12

    fun background(pixels: IntArray): Pair<Int, Int> {
        val sums = Array(BUCKETS + 1) { DoubleArray(4) } // r, g, b, Gewicht; letzter Eimer: Grautöne
        for (argb in pixels) {
            if ((argb ushr 24) < 128) continue
            val r = (argb shr 16 and 0xFF) / 255f
            val g = (argb shr 8 and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val (h, s, v) = hsv(r, g, b)
            val chromatic = s > 0.22f && v > 0.18f
            val bucket = if (chromatic) (h / 360f * BUCKETS).toInt().coerceIn(0, BUCKETS - 1) else BUCKETS
            // Kräftige, helle Pixel prägen den Eindruck stärker als dunkle Flächen.
            val weight = if (chromatic) (0.35f + s) * (0.35f + v) else 0.25f * (0.4f + v)
            sums[bucket].let { it[0] += r * weight; it[1] += g * weight; it[2] += b * weight; it[3] += weight.toDouble() }
        }
        val total = sums.sumOf { it[3] }
        if (total <= 0.0) return FALLBACK
        val ranked = (0 until BUCKETS).filter { sums[it][3] > 0 }.sortedByDescending { sums[it][3] }
        val first = ranked.firstOrNull()?.takeIf { sums[it][3] >= total * 0.12 } ?: BUCKETS
        val second = ranked.firstOrNull { it != first && hueDistance(it, first) >= 2 && sums[it][3] >= total * 0.05 }
        val top = average(sums[first])
        val bottom = second?.let { average(sums[it]) } ?: top
        return tone(top, value = 0.46f, maxSaturation = 0.62f) to tone(bottom, value = 0.2f, maxSaturation = 0.7f)
    }

    /** Ruhiges Dunkelblau-Violett, wenn ein Cover nur aus Transparenz besteht. */
    private val FALLBACK = 0xFF3A2F5C.toInt() to 0xFF141824.toInt()

    private fun hueDistance(a: Int, b: Int) = if (a == BUCKETS || b == BUCKETS) BUCKETS else min(abs(a - b), BUCKETS - abs(a - b))

    private fun average(sum: DoubleArray): FloatArray =
        floatArrayOf((sum[0] / sum[3]).toFloat(), (sum[1] / sum[3]).toFloat(), (sum[2] / sum[3]).toFloat())

    /** Behält den Farbton, setzt die Helligkeit fest und dämpft grelle Sättigung. */
    internal fun tone(rgb: FloatArray, value: Float, maxSaturation: Float): Int {
        val (h, s, _) = hsv(rgb[0], rgb[1], rgb[2])
        return rgbOf(h, min(s, maxSaturation), value)
    }

    internal fun hsv(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return Triple(h, if (mx == 0f) 0f else d / mx, mx)
    }

    private fun rgbOf(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2f - 1))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun channel(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
