package de.heimdash.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class FaceAlignerTest {
    private val template = floatArrayOf(38.2946f, 51.6963f, 73.5318f, 51.5014f, 56.0252f, 71.7366f, 41.5493f, 92.3655f, 70.7299f, 92.2041f)

    /** Graustufenbild (U = V = 128) mit Helligkeit [luma] je Pixel. */
    private fun frame(w: Int, h: Int, luma: (x: Int, y: Int) -> Int) = YuvFrame().apply {
        width = w
        height = h
        y = ByteBuffer.allocate(w * h).also { b -> for (yy in 0 until h) for (xx in 0 until w) b.put(yy * w + xx, luma(xx, yy).toByte()) }
        yRowStride = w
        val chroma = ByteBuffer.allocate((w / 2) * (h / 2)).also { b -> for (i in 0 until b.capacity()) b.put(i, 128.toByte()) }
        u = chroma
        v = chroma
        uvRowStride = w / 2
        uvPixelStride = 1
    }

    private fun red(a: FaceAligner, x: Int, y: Int) = a.tensor[y * FaceAligner.Size + x]

    @Test
    fun templatePointsGiveIdentity() {
        val a = FaceAligner()
        assertTrue(a.estimate(template, 5))
        assertEquals(1f, a.upscale(), 1e-4f)
        a.warp(frame(112, 112) { x, y -> (x + y) % 256 }, 0)
        assertEquals(40f, red(a, 10, 30), 0.5f)
        assertEquals(150f, red(a, 100, 50), 0.5f)
        // Grau bleibt grau: alle drei Kanäle gleich.
        val plane = FaceAligner.Size * FaceAligner.Size
        assertEquals(a.tensor[5], a.tensor[plane + 5], 0.01f)
        assertEquals(a.tensor[5], a.tensor[2 * plane + 5], 0.01f)
    }

    @Test
    fun scaledAndShiftedFaceIsMappedBack() {
        // Gesicht doppelt so groß und verschoben; Helligkeit = x-Koordinate.
        val points = FloatArray(10) { i -> template[i] * 2f + if (i % 2 == 0) 10f else 20f }
        val a = FaceAligner()
        assertTrue(a.estimate(points, 5))
        assertEquals(0.5f, a.upscale(), 1e-4f)
        a.warp(frame(256, 256) { x, _ -> x }, 0)
        for (ox in listOf(0, 30, 60, 110)) assertEquals(2f * ox + 10f, red(a, ox, 56), 0.5f)
    }

    @Test
    fun eyesAloneAreEnough() {
        val a = FaceAligner()
        assertTrue(a.estimate(template.copyOf(4), 2))
        assertEquals(1f, a.upscale(), 1e-4f)
    }

    @Test
    fun rollIsRemoved() {
        // Kopf um 90° gekippt: Punkte gedreht, Helligkeit folgt der gedrehten Achse.
        val c = 56f
        val rotated = FloatArray(10) { i ->
            val x = template[i - i % 2]
            val y = template[i - i % 2 + 1]
            if (i % 2 == 0) c - (y - c) + 60f else c + (x - c) + 60f
        }
        val a = FaceAligner()
        assertTrue(a.estimate(rotated, 5))
        a.warp(frame(240, 240) { _, y -> y }, 0)
        // Bild-y = c + (ox − c) + 60, also steigt die Helligkeit nach rechts im ausgerichteten Gesicht.
        for (ox in listOf(10, 50, 100)) assertEquals(ox + 60f, red(a, ox, 40), 0.6f)
    }

    @Test
    fun rotatedSensorImageIsSampledInRawCoordinates() {
        val out = Affine()
        // 90°: Der Sensor liegt quer (640×480); oben rechts im aufrechten Bild ist oben links im Sensorbild.
        FaceAligner.uprightToRaw(90, 640, 480, out)
        assertEquals(0f, out.x(479f, 0f), 0f); assertEquals(0f, out.y(479f, 0f), 0f)
        assertEquals(639f, out.x(0f, 639f), 0f); assertEquals(479f, out.y(0f, 639f), 0f)
        FaceAligner.uprightToRaw(270, 640, 480, out)
        assertEquals(639f, out.x(0f, 0f), 0f); assertEquals(0f, out.y(0f, 0f), 0f)
        FaceAligner.uprightToRaw(180, 640, 480, out)
        assertEquals(639f, out.x(0f, 0f), 0f); assertEquals(479f, out.y(0f, 0f), 0f)

        // Ende zu Ende: Gesicht aufrecht an den Zielpunkten, Sensorbild um 90° gedreht abgelegt.
        val w = 160
        val h = 120
        val raw = frame(w, h) { x, _ -> x } // Helligkeit = Sensor-x = aufrechtes y
        val a = FaceAligner()
        assertTrue(a.estimate(template, 5))
        a.warp(raw, 90)
        for (oy in listOf(5, 60, 110)) assertEquals(oy.toFloat(), red(a, 30, oy), 0.5f)
    }

    @Test
    fun outsideOfImageIsBlack() {
        val points = FloatArray(10) { template[it] - 80f }
        val a = FaceAligner()
        a.estimate(points, 5)
        a.warp(frame(112, 112) { _, _ -> 200 }, 0)
        assertEquals(0f, red(a, 5, 5), 0f)
        assertEquals(200f, red(a, 111, 111), 0.5f)
    }

    @Test
    fun sharpnessSeparatesFlatFromDetailedAndBrightnessIsMean() {
        val a = FaceAligner()
        a.estimate(template, 5)
        a.warp(frame(112, 112) { _, _ -> 100 }, 0)
        assertEquals(0f, a.sharpness(), 1e-3f)
        assertEquals(100f, a.brightness(), 0.01f)
        a.warp(frame(112, 112) { x, y -> if ((x + y) % 2 == 0) 60 else 180 }, 0)
        assertTrue(a.sharpness() > 1_000f)
    }

    @Test
    fun degeneratePointsAreRejected() {
        assertTrue(!FaceAligner().estimate(FloatArray(10) { 5f }, 5))
    }
}
