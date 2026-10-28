package de.heimdash.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.sqrt

class FaceMatcherTest {
    private fun template(id: String, vararg v: Float) = FaceTemplate(id, FaceVectors.normalize(v), 5)

    @Test
    fun cosineOfSameDirectionIsOne() {
        assertEquals(1f, FaceVectors.cosine(floatArrayOf(1f, 2f, 3f), floatArrayOf(2f, 4f, 6f)), 1e-5f)
        assertEquals(0f, FaceVectors.cosine(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-5f)
        assertEquals(-1f, FaceVectors.cosine(floatArrayOf(1f, 0f), floatArrayOf(-3f, 0f)), 1e-5f)
        assertEquals(0f, FaceVectors.cosine(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f)), 1e-5f)
    }

    @Test
    fun meanIsNormalizedAverageOfNormalizedSamples() {
        // Die Länge einzelner Aufnahmen darf das Ergebnis nicht verzerren.
        val mean = FaceVectors.mean(listOf(floatArrayOf(10f, 0f), floatArrayOf(0f, 1f)))
        assertEquals(1f / sqrt(2f), mean[0], 1e-5f)
        assertEquals(1f / sqrt(2f), mean[1], 1e-5f)
    }

    @Test
    fun matchesBestProfileAboveThreshold() {
        val templates = listOf(template("anna", 1f, 0f, 0f), template("jonas", 0f, 1f, 0f))
        val match = FaceMatcher(threshold = 0.42f).match(floatArrayOf(0.9f, 0.2f, 0.1f), templates)
        assertEquals("anna", match.profileId)
    }

    @Test
    fun belowThresholdStaysUnknownEvenIfClosest() {
        val templates = listOf(template("anna", 1f, 0f, 0f), template("jonas", 0f, 1f, 0f))
        // Am ähnlichsten zu Anna, aber nur ~0,3: unbekannt.
        val match = FaceMatcher(threshold = 0.42f).match(floatArrayOf(0.3f, 0f, 0.95f), templates)
        assertNull(match.profileId)
        assertEquals(0.3f, match.score, 0.02f)
    }

    @Test
    fun thresholdIsInclusive() {
        val templates = listOf(template("anna", 1f, 0f))
        val v = floatArrayOf(0.5f, sqrt(0.75f)) // Kosinus genau 0,5
        assertEquals("anna", FaceMatcher(threshold = 0.5f, margin = 0f).match(v, templates).profileId)
        assertNull(FaceMatcher(threshold = 0.51f, margin = 0f).match(v, templates).profileId)
    }

    @Test
    fun tooCloseToSecondProfileStaysUnknown() {
        val templates = listOf(template("anna", 1f, 0.05f), template("jonas", 1f, -0.05f))
        val match = FaceMatcher(threshold = 0.4f, margin = 0.06f).match(floatArrayOf(1f, 0.01f), templates)
        assertNull(match.profileId)
        assertEquals("anna", FaceMatcher(threshold = 0.4f, margin = 0f).match(floatArrayOf(1f, 0.01f), templates).profileId)
    }

    @Test
    fun ignoresTemplatesOfOtherLengthAndEmptyList() {
        assertNull(FaceMatcher(0.4f).match(floatArrayOf(1f, 0f), emptyList()).profileId)
        val templates = listOf(template("alt", 1f, 0f, 0f), template("anna", 1f, 0f))
        assertEquals("anna", FaceMatcher(0.4f).match(floatArrayOf(1f, 0f), templates).profileId)
    }

    @Test
    fun strictnessLevelsAreOrdered() {
        val t = FaceStrictness.entries.map { it.threshold }
        assertEquals(t.sorted(), t)
    }
}
