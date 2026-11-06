package de.heimdash.data.recipes

import de.heimdash.data.recipes.ImageSource.Bundled
import de.heimdash.data.recipes.ImageSource.Generated
import de.heimdash.data.recipes.ImageSource.Own
import de.heimdash.data.recipes.ImageSource.Page
import de.heimdash.data.recipes.ImageSource.Stored
import de.heimdash.data.recipes.ImageSource.Url
import de.heimdash.data.recipes.ImageSource.Wiki
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeImagesTest {
    private val full = ImageRequest("Gericht", file = "photo.jpg", url = "https://a/b.jpg", sourceUrl = "https://a/rezept", generate = true)

    @Test fun planFollowsTheDocumentedOrder() {
        assertEquals(listOf(Own, Bundled, Stored, Url, Page, Wiki, Generated), imagePlan(full, bundled = true, lookupAllowed = true, canGenerate = true))
    }

    @Test fun savedRecipeWithoutAnythingStillGetsWikiAndSymbol() {
        val saved = ImageRequest("Rotes Gemüse-Curry mit Reis", generate = true)
        assertEquals(listOf(Stored, Wiki, Generated), imagePlan(saved, bundled = false, lookupAllowed = true, canGenerate = true))
    }

    @Test fun bundledImageComesBeforeStoredAndWiki() {
        val plan = imagePlan(ImageRequest("Spaghetti Aglio e Olio", generate = true), bundled = true, lookupAllowed = true, canGenerate = true)
        assertEquals(Bundled, plan.first())
        assertTrue(plan.indexOf(Bundled) < plan.indexOf(Wiki))
    }

    @Test fun noProviderOrNoPermissionMeansNoSymbol() {
        val request = ImageRequest("Gericht", generate = true)
        assertFalse(Generated in imagePlan(request, bundled = false, lookupAllowed = true, canGenerate = false))
        assertFalse(Generated in imagePlan(request.copy(generate = false), bundled = false, lookupAllowed = true, canGenerate = true))
    }

    @Test fun blockedLookupStillAllowsGenerating() {
        assertEquals(listOf(Stored, Generated), imagePlan(full.copy(file = null), bundled = false, lookupAllowed = false, canGenerate = true))
    }

    @Test fun retryGateBlocksOnlyForTheWaitingTime() {
        var now = 0L
        val gate = RetryGate(listOf(100, 1000), now = { now })
        assertTrue(gate.allowed("a"))
        gate.failed("a")
        assertFalse(gate.allowed("a"))
        assertTrue(gate.allowed("b"))
        now = 99
        assertFalse(gate.allowed("a"))
        now = 100
        assertTrue(gate.allowed("a"))
    }

    @Test fun retryGateWaitsLongerAfterRepeatedFailuresButNeverForever() {
        var now = 0L
        val gate = RetryGate(listOf(100, 1000), now = { now })
        gate.failed("a")
        now = 100
        gate.failed("a")
        now = 1099
        assertFalse(gate.allowed("a"))
        now = 1100
        assertTrue(gate.allowed("a"))
        gate.failed("a") // dritter Fehler: bleibt bei der längsten Wartezeit
        now = 2100
        assertTrue(gate.allowed("a"))
    }

    @Test fun retryGateResetsAfterSuccess() {
        var now = 0L
        val gate = RetryGate(listOf(100, 1000), now = { now })
        gate.failed("a")
        now = 100
        gate.failed("a")
        gate.succeeded("a")
        assertTrue(gate.allowed("a"))
        gate.failed("a")
        now = 200
        assertTrue(gate.allowed("a"))
    }

    @Test fun everySampleRecipeHasABundledImage() {
        SampleRecipes.all.forEach { assertTrue(it.title, SampleRecipes.images.containsKey(it.title)) }
    }
}
