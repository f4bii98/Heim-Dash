package de.heimdash.data.recipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRecipeTest {
    /** So wie Chefkoch: ein Objekt, Anweisungen als ein Text mit Zeilenumbrüchen. */
    private val chefkoch = """
        {"@context": "http://schema.org", "@type": "Recipe", "name": "Spaghetti Carbonara",
         "image": "https://img.chefkoch-cdn.de/rezepte/1/bilder/1/crop-960x640/carbonara.jpg",
         "recipeYield": "4 Portion(en)", "publisher": {"@type": "Organization", "name": "Chefkoch.de"},
         "description": "Das Original &amp; ohne Sahne",
         "recipeIngredient": ["400 g Spaghetti", "150 g Guanciale", "4 Eigelb", "100 g Pecorino, frisch gerieben", "½ TL Pfeffer", "Salz"],
         "recipeInstructions": "Die Spaghetti in Salzwasser 9 Minuten kochen.\nGuanciale in der Pfanne 5 Min. knusprig braten.\nEigelb mit Pecorino verrühren und alles vermengen."}
    """.trimIndent()

    /** So wie BBC Good Food: im @graph, HowToStep-Objekte, Bild als Objekt, englische Zeiten. */
    private val goodFood = """
        {"@context": "https://schema.org", "@graph": [
          {"@type": "WebPage", "name": "Leftover turkey curry"},
          {"@type": ["Recipe"], "name": "Leftover turkey curry", "recipeYield": 4,
           "image": {"@type": "ImageObject", "url": "https://images.immediate.co.uk/turkey-curry.jpg"},
           "author": [{"@type": "Person", "name": "Barney Desmazery"}],
           "recipeIngredient": ["2 onions, finely chopped", "1 tbsp vegetable oil", "1-2 garlic cloves"],
           "recipeInstructions": [
             {"@type": "HowToSection", "name": "Curry", "itemListElement": [
               {"@type": "HowToStep", "text": "Heat the oil in a casserole dish and fry the onions for 10-12 mins until golden."},
               {"@type": "HowToStep", "text": "<p>Stir in the garlic and simmer for 20 mins.</p>"}]}]}]}
    """.trimIndent()

    @Test fun readsChefkoch() {
        val r = WebRecipe.read(listOf("""{"@type": "BreadcrumbList"}""", chefkoch), "https://www.chefkoch.de/rezepte/1/carbonara.html", "r1")!!
        assertEquals("Spaghetti Carbonara", r.title)
        assertEquals(4, r.servings)
        assertEquals("Das Original & ohne Sahne", r.summary)
        assertEquals("Chefkoch.de", r.source.name)
        assertEquals(SourceKind.Web, r.source.kind)
        assertTrue(r.imageUrl!!.startsWith("https://img.chefkoch-cdn.de"))
        assertEquals(6, r.ingredients.size)
        assertEquals(Ingredient("i1", "Spaghetti", 400.0, "g"), r.ingredients[0])
        assertEquals(Ingredient("i4", "Pecorino", 100.0, "g", note = "frisch gerieben"), r.ingredients[3])
        assertEquals(0.5, r.ingredients[4].amount!!, 0.001)
        assertEquals("TL", r.ingredients[4].unit)
        assertEquals("Salz", r.ingredients[5].name)
        assertEquals(3, r.steps.size)
        assertEquals(9, r.steps[0].minutes)
        assertEquals(Resource.Stove, r.steps[0].resource)
        assertEquals(listOf("s1"), r.steps[1].after)
    }

    @Test fun readsGoodFoodGraph() {
        val r = WebRecipe.read(listOf(goodFood), "https://www.bbcgoodfood.com/recipes/leftover-turkey-curry", "r2")!!
        assertEquals("Leftover turkey curry", r.title)
        assertEquals("Barney Desmazery", r.source.name)
        assertEquals("https://images.immediate.co.uk/turkey-curry.jpg", r.imageUrl)
        assertEquals(Ingredient("i1", "Onions", 2.0, note = "finely chopped"), r.ingredients[0])
        assertEquals("tbsp", r.ingredients[1].unit)
        assertEquals(1.0, r.ingredients[2].amount!!, 0.001)
        assertEquals("Garlic cloves", r.ingredients[2].name)
        assertEquals(2, r.steps.size)
        assertEquals(12, r.steps[0].minutes)
        assertEquals("Stir in the garlic and simmer for 20 mins.", r.steps[1].text)
        assertEquals(Attention.Passive, r.steps[1].attention)
        assertNotNull(r.steps[1].timer)
    }

    @Test fun noRecipeNoResult() {
        assertNull(WebRecipe.read(listOf("""{"@type": "Article", "name": "News"}""", "kein json"), "https://example.org", "r3"))
        assertNull(WebRecipe.read(emptyList(), "https://example.org", "r3"))
    }

    @Test fun englishTimesBecomeTimers() {
        assertEquals(listOf(720), StepTimes.find("fry the onions for 10-12 mins until golden").map { it.seconds })
        assertEquals(listOf(7200), StepTimes.find("bake for 2 hours").map { it.seconds })
        assertEquals(listOf(600), StepTimes.find("10 Minuten köcheln").map { it.seconds })
    }

    @Test fun convertPhrases() {
        assertTrue(RecipeVoice.isConvert("Übernehmen"))
        assertTrue(RecipeVoice.isConvert("Als Rezept öffnen bitte"))
        assertTrue(!RecipeVoice.isConvert("Übernehmen wir das Licht"))
    }
}
