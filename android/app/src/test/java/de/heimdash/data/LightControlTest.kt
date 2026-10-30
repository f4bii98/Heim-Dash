package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LightControlTest {
    private var now = 0L
    private val clock = { now }

    private fun light(on: Boolean, level: Int = 80) = Device("light.a", "A", "living", DeviceKind.Light, isOn = on, level = level)

    @Test fun throttleSendsFirstValueAndOnlyTheNewestAfterwards() {
        val t = CommandThrottle<Int>(200, clock)
        assertEquals(10, t.offer(10))
        // Viele Werte innerhalb des Intervalls: keiner geht sofort raus, nur der neueste wartet.
        now = 50; assertNull(t.offer(20))
        now = 90; assertNull(t.offer(30))
        now = 120; assertNull(t.offer(40))
        assertEquals(80L, t.delayMs())
        now = 150; assertNull(t.poll())
        now = 200; assertEquals(40, t.poll())
        assertNull(t.poll())
        assertNull(t.delayMs())
    }

    @Test fun hundredsOfDragStepsBecomeAFewCommands() {
        val t = CommandThrottle<Int>(200, clock)
        val sent = mutableListOf<Int>()
        // Eine Sekunde ziehen von 100 auf 50, alle 4 ms ein Schritt.
        for (step in 0..250) {
            now = step * 4L
            t.offer(100 - step / 5)?.let(sent::add)
            t.poll()?.let(sent::add)
        }
        t.finish(50)?.let(sent::add)
        assertTrue("${sent.size} Befehle", sent.size <= 7)
        assertEquals(50, sent.last())
    }

    @Test fun finishSendsTheFinalValueImmediatelyButNotTwice() {
        val t = CommandThrottle<Int>(200, clock)
        t.offer(10)
        now = 20; t.offer(30)
        now = 40; assertEquals(35, t.finish(35))
        // Der wartende Wert ist verfallen.
        now = 1_000; assertNull(t.poll())
        assertNull(t.finish(35))
    }

    @Test fun turnedOffLightStaysOffWhileItDimsDown() {
        val p = PendingStates(clock, holdMs = 5_000)
        p.expect(listOf("light.a"), on = false)
        // Die Lampe dimmt aus und meldet noch „on“ mit sinkender Helligkeit.
        now = 300; assertFalse(p.reconcile(light(on = true, level = 40)).isOn)
        now = 900; assertFalse(p.reconcile(light(on = true, level = 5)).isOn)
        // Bestätigt: ab jetzt gilt wieder, was Home Assistant meldet.
        now = 1_200; assertFalse(p.reconcile(light(on = false)).isOn)
        assertFalse(p.isPending("light.a"))
        now = 1_300; assertTrue(p.reconcile(light(on = true)).isOn)
    }

    @Test fun expectedStateExpiresWhenNothingConfirms() {
        val p = PendingStates(clock, holdMs = 5_000)
        p.expect(listOf("light.a"), on = true, level = 50)
        now = 1_000; assertEquals(50, p.reconcile(light(on = false)).level)
        assertTrue(p.reconcile(light(on = false)).isOn)
        now = 5_001; assertFalse(p.reconcile(light(on = false)).isOn)
    }

    @Test fun clearGivesTheRealStateBackAfterAnError() {
        val p = PendingStates(clock)
        p.expect(listOf("light.a"), on = false)
        p.clear(listOf("light.a"))
        assertTrue(p.reconcile(light(on = true)).isOn)
    }

    @Test fun levelCountsAsConfirmedWithinRounding() {
        val p = PendingStates(clock)
        p.expect(listOf("light.a"), on = true, level = 50)
        assertEquals(51, p.reconcile(light(on = true, level = 51)).level)
        assertFalse(p.isPending("light.a"))
    }

    @Test fun homeStateHoldsOptimisticRoomSwitch() {
        val home = HomeState()
        val ids = home.devices.filter { it.roomId == "living" && it.kind == DeviceKind.Light }.map { it.id }
        kotlinx.coroutines.runBlocking { home.setLights(ids, on = false) }
        // Zwischenstand aus Home Assistant: Deckenlicht noch an.
        home.updateDevice(home.device("l1")!!.copy(isOn = true, level = 30))
        assertFalse(home.device("l1")!!.isOn)
    }

    @Test fun colorSupportAndCommonDenominator() {
        assertEquals(ColorSupport.Full, ColorSupport.of(listOf("color_temp", "xy")))
        assertEquals(ColorSupport.Temperature, ColorSupport.of(listOf("color_temp")))
        assertEquals(ColorSupport.None, ColorSupport.of(listOf("brightness")))
        val full = light(true).copy(colorSupport = ColorSupport.Full)
        val warm = light(true).copy(colorSupport = ColorSupport.Temperature)
        assertEquals(ColorSupport.Temperature, commonColorSupport(listOf(full, warm)))
        assertEquals(ColorSupport.None, commonColorSupport(listOf(full, light(true))))
        assertEquals(ColorSupport.Full, commonColorSupport(listOf(full, full)))
    }
}
