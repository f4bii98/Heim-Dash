package de.heimdash.identity

import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** 2D-Abbildung `x' = a·x + b·y + c`, `y' = d·x + e·y + f`. */
class Affine(var a: Float = 1f, var b: Float = 0f, var c: Float = 0f, var d: Float = 0f, var e: Float = 1f, var f: Float = 0f) {
    fun x(x: Float, y: Float) = a * x + b * y + c
    fun y(x: Float, y: Float) = d * x + e * y + f

    /** this = outer ∘ inner, also erst [inner], dann [outer]. */
    fun setConcat(outer: Affine, inner: Affine): Affine {
        val na = outer.a * inner.a + outer.b * inner.d
        val nb = outer.a * inner.b + outer.b * inner.e
        val nc = outer.a * inner.c + outer.b * inner.f + outer.c
        val nd = outer.d * inner.a + outer.e * inner.d
        val ne = outer.d * inner.b + outer.e * inner.e
        val nf = outer.d * inner.c + outer.e * inner.f + outer.f
        a = na; b = nb; c = nc; d = nd; e = ne; f = nf
        return this
    }
}

/** Zugriff auf ein YUV_420_888-Bild; auf dem Gerät die Ebenen von `android.media.Image`, im Test eigene Puffer. */
class YuvFrame {
    var width = 0
    var height = 0
    lateinit var y: ByteBuffer
    var yRowStride = 0
    var yPixelStride = 1
    lateinit var u: ByteBuffer
    lateinit var v: ByteBuffer
    var uvRowStride = 0
    var uvPixelStride = 1
}

/**
 * Richtet ein Gesicht auf das übliche 112×112-Raster von MobileFaceNet/ArcFace aus und schreibt es als RGB-Tensor
 * (CHW, 0..255, wie OpenCVs `FaceRecognizerSF`). Die Augen (und, falls vorhanden, Nase und Mundwinkel) werden per
 * Ähnlichkeitstransformation auf feste Zielpunkte gelegt. Es wird nur das Zielraster abgetastet, das Kamerabild wird
 * weder gedreht noch umgewandelt. Alle Puffer liegen fest im Objekt; nur von einem Thread zur Zeit benutzen.
 */
class FaceAligner {
    /** Eingabe fürs Modell: 3 × 112 × 112. */
    val tensor = FloatArray(3 * Size * Size)
    /** Helligkeit des ausgerichteten Gesichts für die Qualitätsprüfung. */
    private val luma = FloatArray(Size * Size)

    private val toUpright = Affine()
    private val fromTemplate = Affine()
    private val sample = Affine()

    /**
     * Schätzt die Abbildung vom aufrechten Bild auf das Zielraster. [points] enthält x/y-Paare in der Reihenfolge
     * linkes Auge, rechtes Auge, Nase, linker Mundwinkel, rechter Mundwinkel, jeweils im Bild links/rechts gesehen;
     * [count] ist 2 (nur Augen) oder 5.
     */
    fun estimate(points: FloatArray, count: Int): Boolean {
        require(count == 2 || count == 5)
        // Kleinste Quadrate für x' = s·R·x + t in komplexer Schreibweise (Umeyama ohne Spiegelung).
        var mx = 0f; var my = 0f; var tx = 0f; var ty = 0f
        for (i in 0 until count) {
            mx += points[2 * i]; my += points[2 * i + 1]
            tx += Template[2 * i]; ty += Template[2 * i + 1]
        }
        mx /= count; my /= count; tx /= count; ty /= count
        var num1 = 0f; var num2 = 0f; var den = 0f
        for (i in 0 until count) {
            val px = points[2 * i] - mx
            val py = points[2 * i + 1] - my
            val qx = Template[2 * i] - tx
            val qy = Template[2 * i + 1] - ty
            num1 += px * qx + py * qy
            num2 += px * qy - py * qx
            den += px * px + py * py
        }
        if (den < 1e-3f) return false
        val ca = num1 / den
        val cb = num2 / den
        val scale2 = ca * ca + cb * cb
        if (scale2 < 1e-8f) return false
        // Umkehrung: vom Zielraster zurück ins aufrechte Bild.
        val ia = ca / scale2
        val ib = cb / scale2
        fromTemplate.a = ia; fromTemplate.b = ib
        fromTemplate.d = -ib; fromTemplate.e = ia
        fromTemplate.c = mx - (ia * tx + ib * ty)
        fromTemplate.f = my - (-ib * tx + ia * ty)
        return true
    }

    /** Augenabstand im Zielraster geteilt durch den im Bild; über 1 heißt hochskaliert. */
    fun upscale(): Float = 1f / kotlin.math.sqrt(fromTemplate.a * fromTemplate.a + fromTemplate.d * fromTemplate.d)

    /**
     * Tastet [frame] ab. [rotation] (0/90/180/270) ist die Drehung, mit der das Kamerabild aufrecht steht; die Punkte
     * aus [estimate] beziehen sich auf das aufrechte Bild.
     */
    fun warp(frame: YuvFrame, rotation: Int) {
        uprightToRaw(rotation, frame.width, frame.height, toUpright)
        sample.setConcat(toUpright, fromTemplate)
        val w = frame.width
        val h = frame.height
        val plane = Size * Size
        for (oy in 0 until Size) {
            for (ox in 0 until Size) {
                val fx = ox.toFloat()
                val fy = oy.toFloat()
                val rx = sample.x(fx, fy)
                val ry = sample.y(fx, fy)
                val i = oy * Size + ox
                if (rx < 0f || ry < 0f || rx > w - 1 || ry > h - 1) {
                    tensor[i] = 0f; tensor[plane + i] = 0f; tensor[2 * plane + i] = 0f
                    luma[i] = 0f
                    continue
                }
                val yv = bilinearY(frame, rx, ry)
                val ux = (rx / 2f).roundToInt().coerceIn(0, (w - 1) / 2)
                val uy = (ry / 2f).roundToInt().coerceIn(0, (h - 1) / 2)
                val uvIndex = uy * frame.uvRowStride + ux * frame.uvPixelStride
                val cu = (frame.u.get(uvIndex).toInt() and 0xFF) - 128f
                val cv = (frame.v.get(uvIndex).toInt() and 0xFF) - 128f
                // BT.601 Vollbereich, wie ihn Kameras für YUV_420_888 liefern.
                tensor[i] = (yv + 1.402f * cv).coerceIn(0f, 255f)
                tensor[plane + i] = (yv - 0.344136f * cu - 0.714136f * cv).coerceIn(0f, 255f)
                tensor[2 * plane + i] = (yv + 1.772f * cu).coerceIn(0f, 255f)
                luma[i] = yv
            }
        }
    }

    /** Mittlere Helligkeit 0..255 des ausgerichteten Gesichts. */
    fun brightness(): Float {
        var sum = 0f
        for (x in luma) sum += x
        return sum / luma.size
    }

    /** Varianz des Laplace-Filters im inneren Gesichtsbereich; klein heißt unscharf oder verwackelt. */
    fun sharpness(): Float {
        var sum = 0.0
        var sum2 = 0.0
        var n = 0
        for (yy in 24 until Size - 16) {
            for (xx in 16 until Size - 16) {
                val i = yy * Size + xx
                val lap = 4 * luma[i] - luma[i - 1] - luma[i + 1] - luma[i - Size] - luma[i + Size]
                sum += lap
                sum2 += lap * lap
                n++
            }
        }
        val mean = sum / n
        return (sum2 / n - mean * mean).toFloat()
    }

    private fun bilinearY(frame: YuvFrame, x: Float, y: Float): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = minOf(x0 + 1, frame.width - 1)
        val y1 = minOf(y0 + 1, frame.height - 1)
        val fx = x - x0
        val fy = y - y0
        val row0 = y0 * frame.yRowStride
        val row1 = y1 * frame.yRowStride
        val ps = frame.yPixelStride
        val p00 = frame.y.get(row0 + x0 * ps).toInt() and 0xFF
        val p01 = frame.y.get(row0 + x1 * ps).toInt() and 0xFF
        val p10 = frame.y.get(row1 + x0 * ps).toInt() and 0xFF
        val p11 = frame.y.get(row1 + x1 * ps).toInt() and 0xFF
        val top = p00 + (p01 - p00) * fx
        val bottom = p10 + (p11 - p10) * fx
        return top + (bottom - top) * fy
    }

    companion object {
        const val Size = 112

        /** Zielpunkte des 112×112-Rasters (InsightFace/OpenCV), in Bildrichtung links nach rechts. */
        private val Template = floatArrayOf(
            38.2946f, 51.6963f,
            73.5318f, 51.5014f,
            56.0252f, 71.7366f,
            41.5493f, 92.3655f,
            70.7299f, 92.2041f,
        )

        /**
         * Abbildung vom aufrechten Bild (wie ML Kit die Punkte liefert) zurück auf die Pixel des Sensorbilds der Größe
         * [w]×[h]. [rotation] ist die Drehung im Uhrzeigersinn, die das Sensorbild aufrecht stellt. Koordinaten sind
         * Pixelindizes (Mitte des ersten Pixels bei 0).
         */
        fun uprightToRaw(rotation: Int, width: Int, height: Int, out: Affine): Affine {
            val w = width - 1
            val h = height - 1
            when (rotation) {
                90 -> { out.a = 0f; out.b = 1f; out.c = 0f; out.d = -1f; out.e = 0f; out.f = h.toFloat() }
                180 -> { out.a = -1f; out.b = 0f; out.c = w.toFloat(); out.d = 0f; out.e = -1f; out.f = h.toFloat() }
                270 -> { out.a = 0f; out.b = -1f; out.c = w.toFloat(); out.d = 1f; out.e = 0f; out.f = 0f }
                else -> { out.a = 1f; out.b = 0f; out.c = 0f; out.d = 0f; out.e = 1f; out.f = 0f }
            }
            return out
        }
    }
}
