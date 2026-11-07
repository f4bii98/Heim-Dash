package de.heimdash.data.recipes

import de.heimdash.data.recipes.ImageSource.Own
import de.heimdash.data.recipes.ImageSource.Page
import de.heimdash.data.recipes.ImageSource.PhotoSearch
import de.heimdash.data.recipes.ImageSource.Stored
import de.heimdash.data.recipes.ImageSource.Url
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeImagesTest {
    @Test fun planFollowsTheDocumentedOrder() {
        val full = ImageRequest("Gericht", file = "photo.jpg", url = "https://a/b.jpg", sourceUrl = "https://a/rezept")
        assertEquals(listOf(Own, Stored, Url, Page, PhotoSearch), imagePlan(full, lookupAllowed = true))
    }

    @Test fun savedRecipeWithoutAnythingSearchesForAPhoto() {
        assertEquals(listOf(Stored, PhotoSearch), imagePlan(ImageRequest("Rotes Gemüse-Curry mit Reis"), lookupAllowed = true))
    }

    @Test fun duringTheWaitOnlyLocalSources() {
        assertEquals(listOf(Stored), imagePlan(ImageRequest("Gericht", url = "https://a/b.jpg"), lookupAllowed = false))
    }

    @Test fun queriesForSalmonGoFromExactToEnglishButNeverJustSalmon() {
        val q = photoQueries("Ofen-Lachs mit Zitronen-Kartoffeln").map { it.text }
        assertEquals(listOf("Ofen-Lachs mit Zitronen-Kartoffeln", "Lachs Kartoffeln", "salmon potatoes"), q)
        assertFalse("lachs" in q.map { it.lowercase() })
    }

    @Test fun queriesForCurryUseAllWordsInEnglish() {
        val q = photoQueries("Rotes Gemüse-Curry mit Reis").map { it.text }
        assertEquals(listOf("Rotes Gemüse-Curry mit Reis", "Curry Reis", "curry rice"), q)
    }

    @Test fun queriesForASingleDishName() {
        assertEquals(listOf("Spaghetti Aglio e Olio"), photoQueries("Spaghetti Aglio e Olio").map { it.text })
        assertEquals(listOf("Rotes Gemüse-Curry", "Rotes Gemüse Curry", "red vegetable curry"), photoQueries("Rotes Gemüse-Curry").map { it.text })
    }

    private fun query(text: String) = PhotoQuery(text, significantWords(text))
    private fun hit(title: String, w: Int = 1024, h: Int = 683, mime: String? = "image/jpeg", url: String = "https://upload.example/a.jpg") = PhotoHit(url, w, h, title, mime)

    @Test fun fittingDishPhotoIsAccepted() {
        assertTrue(photoFits(hit("Salmon served with mashed potatoes"), query("salmon potatoes")))
        assertTrue(photoFits(hit("Lachs mit Kartoffelkruste 3"), query("Lachs Kartoffeln")))
        assertTrue(photoFits(hit("Spaghetti aglio e olio KB"), query("Spaghetti Aglio e Olio")))
    }

    @Test fun offTopicTitlesAreRejected() {
        assertFalse(photoFits(hit("Atlantic salmon jumping"), query("salmon potatoes")))
        assertFalse(photoFits(hit("Einkauf auf dem Osnabrücker Samstagsmarkt"), query("Lachs Kartoffeln")))
    }

    @Test fun badImagesAreRejected() {
        val q = query("curry rice")
        assertFalse("zu klein", photoFits(hit("Vegetable curry rice", w = 335, h = 364), q))
        assertFalse("zu schmal", photoFits(hit("Vegetable curry rice", w = 400, h = 1600), q))
        assertFalse("kein Foto", photoFits(hit("Vegetable curry rice", mime = "image/svg+xml"), q))
        assertFalse("kein https", photoFits(hit("Vegetable curry rice", url = "http://a/b.jpg"), q))
        assertTrue("Mime unbekannt ist ok", photoFits(hit("Vegetable curry rice", mime = null), q))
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
}
