package de.heimdash.ui.components

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class RubberBandOverscrollTest {

    /** Spielt Frames im 60-Hz-Takt ab und merkt sich dabei den größten Versatz. */
    private class Clock(private val effect: RubberBandOverscroll) : MonotonicFrameClock {
        var time = 0L
        var maxOffset = 0f
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            time += 16_000_000L
            return onFrame(time).also { maxOffset = max(maxOffset, abs(effect.offset.y)) }
        }
    }

    private fun fling(effect: RubberBandOverscroll, velocity: Velocity, consumed: Velocity): Clock {
        val clock = Clock(effect)
        runBlocking(clock) { withContext(clock) { effect.applyToFling(velocity) { consumed } } }
        return clock
    }

    @Test
    fun flingThatRunsOutMidListDoesNotWobble() {
        val effect = RubberBandOverscroll()
        // Der Schwung läuft mitten in der Liste aus: Die Liste verbraucht ihn (fast) ganz.
        val clock = fling(effect, Velocity(0f, -3000f), consumed = Velocity(0f, -2990f))
        assertEquals(0f, clock.maxOffset, 0f)
        assertEquals(Offset.Zero, effect.offset)
    }

    @Test
    fun flingThatHitsTheEndOvershootsAndSettles() {
        val effect = RubberBandOverscroll()
        // Die Liste schlägt am Ende an und verbraucht nur einen Teil.
        val clock = fling(effect, Velocity(0f, -3000f), consumed = Velocity(0f, -1000f))
        assertTrue("überzieht am Ende", clock.maxOffset > 1f)
        assertEquals(Offset.Zero, effect.offset)
    }
}
