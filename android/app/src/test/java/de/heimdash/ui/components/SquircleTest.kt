package de.heimdash.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.pow

class SquircleTest {

    @Test
    fun smallRadiusFollowsApplesCorner() {
        val (e, n) = squircleCorner(r = 20f, halfMin = 100f)
        assertEquals(24.4f, e, 0.01f)
        assertEquals(2.56f, n, 0.001f)
    }

    @Test
    fun fullRadiusIsCapsule() {
        val (e, n) = squircleCorner(r = 50f, halfMin = 50f)
        assertEquals(50f, e, 0f)
        assertEquals(2f, n, 0f)
    }

    @Test
    fun cornerNeverReachesPastHalfSide() {
        for (r in 1..50) { // Radien sind vorher auf die halbe kurze Seite begrenzt.
            val (e, _) = squircleCorner(r.toFloat(), halfMin = 50f)
            assert(e <= 50f + 1e-3f) { "r=$r e=$e" }
        }
    }

    @Test
    fun noRadiusIsSquare() {
        assertEquals(0f, squircleCorner(0f, 50f).first, 0f)
    }

    /** Der Shader nutzt die Superellipse, gezeichnet wird Apples Kurve: Beide liegen weniger als 0,5 % von r auseinander. */
    @Test
    fun superellipseMatchesApplesCurve() {
        val (e, n) = squircleCorner(1f, 100f)
        var start = AppleCornerExtent to 0f
        for (c in AppleCorner) {
            for (i in 0..50) {
                val t = i / 50f
                val w = floatArrayOf((1 - t).pow(3), 3 * t * (1 - t).pow(2), 3 * t * t * (1 - t), t.pow(3))
                val x = w[0] * start.first + w[1] * c[0] + w[2] * c[2] + w[3] * c[4]
                val y = w[0] * start.second + w[1] * c[1] + w[2] * c[3] + w[3] * c[5]
                val qx = e - x
                val qy = e - y
                val d = if (qx > 0 && qy > 0) (qx.pow(n) + qy.pow(n)).pow(1 / n) - e else maxOf(qx, qy) - e
                assert(kotlin.math.abs(d) < 0.005f) { "x=$x y=$y d=$d" }
            }
            start = c[4] to c[5]
        }
    }
}
