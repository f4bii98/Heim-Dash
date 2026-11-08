package de.heimdash.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SquircleTest {

    @Test
    fun smallRadiusIsContinuousCorner() {
        val (e, n) = squircleCorner(r = 20f, halfMin = 100f)
        assertEquals(30.56f, e, 0.01f)
        assertEquals(4f, n, 0f)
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
}
