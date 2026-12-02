package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientLightTest {
    private val noon = 12 * 60
    private val night = 2 * 60

    // Kurve

    @Test fun darkRoomAtNightIsVeryLowButNotOff() {
        val level = BrightnessCurve.level(BrightnessCurve.luxAmbient(0f), night)
        assertEquals(BrightnessCurve.MinNight, level, 0.001f)
        assertTrue(level > 0f)
    }

    @Test fun nightIsDarkerThanBefore() {
        // Bisher galten 0,03 als Minimum.
        assertTrue(BrightnessCurve.level(0f, night) < 0.03f)
    }

    @Test fun darkRoomAtDayStaysAboveTheNightMinimum() {
        assertEquals(BrightnessCurve.MinDay, BrightnessCurve.level(0f, noon), 0.001f)
    }

    @Test fun ordinaryDaylightInTheRoomIsClearlyBright() {
        // So misst der Sensor des Tablets tagsüber im Wohnzimmer.
        assertTrue(BrightnessCurve.level(BrightnessCurve.luxAmbient(18f), noon) > 0.55f)
    }

    @Test fun brightDaylightIsFull() {
        assertEquals(1f, BrightnessCurve.level(BrightnessCurve.luxAmbient(200f), noon), 0.001f)
    }

    @Test fun sameLightIsSomewhatDimmerAtNight() {
        val a = BrightnessCurve.luxAmbient(30f)
        assertTrue(BrightnessCurve.level(a, night) < BrightnessCurve.level(a, noon))
    }

    @Test fun curveRisesWithLight() {
        var last = -1f
        for (lux in listOf(0f, 2f, 5f, 10f, 30f, 80f, 150f)) {
            val level = BrightnessCurve.level(BrightnessCurve.luxAmbient(lux), noon)
            assertTrue("bei $lux lx", level >= last)
            last = level
        }
    }

    @Test fun nightnessRampsInTheEveningAndMorning() {
        assertEquals(0f, BrightnessCurve.nightness(noon), 0f)
        assertEquals(0.5f, BrightnessCurve.nightness(22 * 60), 0.01f)
        assertEquals(1f, BrightnessCurve.nightness(0), 0f)
        assertEquals(1f, BrightnessCurve.nightness(5 * 60), 0f)
        assertEquals(0f, BrightnessCurve.nightness(7 * 60), 0f)
    }

    @Test fun cameraCompensatesForAutoExposure() {
        // Gleiche Bildhelligkeit, aber viermal so lange belichtet: die Szene ist dunkler.
        val bright = BrightnessCurve.cameraAmbient(120f, 0.01f, 100)!!
        val dark = BrightnessCurve.cameraAmbient(120f, 0.04f, 100)!!
        assertTrue(dark < bright)
        assertNull(BrightnessCurve.cameraAmbient(120f, 0f, 100))
    }

    @Test fun withoutMeasurementTheClockDecides() {
        assertTrue(BrightnessCurve.level(BrightnessCurve.clockAmbient(noon), noon) > 0.4f)
        assertEquals(BrightnessCurve.MinNight, BrightnessCurve.level(BrightnessCurve.clockAmbient(night), night), 0.001f)
    }

    // Versatz

    @Test fun offsetReproducesTheChosenLevel() {
        val auto = 0.4f
        val offset = BrightnessCurve.offsetFor(auto, 0.7f)
        assertEquals(0.7f, BrightnessCurve.withOffset(auto, offset), 0.001f)
    }

    @Test fun noOffsetKeepsTheAutomatic() {
        assertEquals(0.4f, BrightnessCurve.withOffset(0.4f, 0f), 0.0001f)
    }

    @Test fun offsetFollowsTheAutomaticInsteadOfFixingTheLevel() {
        // Tagsüber etwas heller gezogen …
        val offset = BrightnessCurve.offsetFor(0.6f, 0.8f)
        // … nachts im Dunkeln wird es trotzdem dunkel, nur ein wenig heller als ohne Versatz.
        val dark = BrightnessCurve.withOffset(BrightnessCurve.MinNight, offset)
        assertTrue(dark > BrightnessCurve.MinNight)
        assertTrue(dark < 0.15f)
    }

    @Test fun offsetStaysWithinLimits() {
        assertEquals(BrightnessCurve.Floor, BrightnessCurve.withOffset(0.05f, -BrightnessCurve.MaxOffset), 0.0001f)
        assertEquals(1f, BrightnessCurve.withOffset(0.9f, BrightnessCurve.MaxOffset), 0.0001f)
        assertEquals(BrightnessCurve.MaxOffset, BrightnessCurve.offsetFor(0f, 1f), 0.0001f)
    }

    // Glättung

    /** Gibt jede Sekunde [value] in den Filter, [seconds] lang ab [from] (Sekunden), und liefert die letzte Änderung. */
    private fun AmbientFilter.feed(value: Float, from: Int, seconds: Int): Float? {
        var changed: Float? = null
        for (s in from until from + seconds) offer(value, s * 1_000L)?.let { changed = it }
        return changed
    }

    @Test fun firstMeasurementCountsRightAway() {
        val f = AmbientFilter()
        assertEquals(0.5f, f.offer(0.5f, 0L))
    }

    @Test fun shortShadowIsNotDarkness() {
        val f = AmbientFilter()
        f.feed(0.6f, 0, 10)
        // Eine Person steht zwanzig Sekunden vor dem Tablet.
        assertNull(f.feed(0.1f, 10, 20))
        assertEquals(0.6f, f.value!!, 0f)
        f.feed(0.6f, 30, 5)
        assertEquals(0.6f, f.value!!, 0f)
    }

    @Test fun lastingDarknessDarkens() {
        val f = AmbientFilter()
        f.feed(0.6f, 0, 10)
        // Licht aus: nach etwa 30 Sekunden folgt der Filter.
        f.feed(0.1f, 10, 29)
        assertEquals(0.6f, f.value!!, 0f)
        f.feed(0.1f, 39, 3)
        assertEquals(0.1f, f.value!!, 0f)
    }

    @Test fun flashIsNotBrightness() {
        val f = AmbientFilter()
        f.feed(0.2f, 0, 10)
        assertNull(f.feed(0.9f, 10, 2))
        f.feed(0.2f, 12, 10)
        assertEquals(0.2f, f.value!!, 0f)
    }

    @Test fun brighteningFollowsWithinSeconds() {
        val f = AmbientFilter()
        f.feed(0.2f, 0, 10)
        assertNotNull(f.feed(0.7f, 10, 6))
        assertEquals(0.7f, f.value!!, 0f)
    }

    @Test fun smallFluctuationsAreIgnored() {
        val f = AmbientFilter()
        f.offer(0.5f, 0L)
        for (s in 1..120) assertNull(f.offer(if (s % 2 == 0) 0.53f else 0.47f, s * 1_000L))
        assertEquals(0.5f, f.value!!, 0f)
    }

    @Test fun onChangeSensorWithSparseSamplesStillDarkens() {
        // Ein Wert, dann lange nichts, dann noch einer: der alte Wert gilt bis zum neuen weiter.
        val f = AmbientFilter()
        f.offer(0.6f, 0L)
        f.offer(0.1f, 1_000L)
        assertNull(f.offer(0.1f, 20_000L))
        assertEquals(0.1f, f.offer(0.1f, 32_000L))
    }

    @Test fun flickeringInputGivesNoChanges() {
        val f = AmbientFilter()
        f.feed(0.5f, 0, 5)
        var changes = 0
        for (s in 5 until 200) if (f.offer(if (s % 3 == 0) 0.2f else 0.8f, s * 1_000L) != null) changes++
        assertTrue("$changes Änderungen", changes <= 1)
    }
}
