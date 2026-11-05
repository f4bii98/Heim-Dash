package de.heimdash.data.recipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class RecipeEditingTest {
    private val salmon = SampleRecipes.salmon

    @Test fun wikipediaArticleMustBeTheDish() {
        assertTrue(wikiMatches("spaghettiaglioeolio", "spaghettiaglioeolio"))
        assertTrue(wikiMatches("spaghettibolognese", "spaghettibolognesesauce"))
        // Ein Artikel über eine einzelne Zutat ist nicht das Gericht.
        assertFalse(wikiMatches("ofenlachsmitzitronenkartoffeln", "lachs"))
        assertFalse(wikiMatches("rotesgemusecurrymitreis", "curry"))
        assertFalse(wikiMatches("ei", "ei"))
    }

    @Test fun removingAStepKeepsDependencies() {
        // Schritt 6 (Lachs würzen) hängt an 5; ohne 5 hängt er an dessen Vorgängern (keine).
        val r = salmon.withoutStep("s5")
        assertNull(r.step("s5"))
        assertEquals(emptyList<String>(), r.step("s6")!!.after)
        // Schritt 7 hängt weiter an 1 und 6.
        assertEquals(listOf("s1", "s6"), r.step("s7")!!.after)
        assertEquals("s9", salmon.nextStepId())
        assertEquals("i10", salmon.nextIngredientId())
    }

    @Test fun removingAnIngredientClearsSteps() {
        val r = salmon.withoutIngredient("i4")
        assertNull(r.ingredient("i4"))
        assertTrue(r.steps.none { "i4" in it.ingredients })
    }

    @Test fun editingWhileCookingKeepsProgress() {
        val start = Instant.parse("2026-11-04T18:00:00Z")
        var s = CookingSession(salmon, 2, start)
        s = s.complete(salmon.step("s2")!!, start.plusSeconds(600))
        val edited = salmon.copy(steps = salmon.steps.map { if (it.id == "s4") it.copy(minutes = 45) else it }).withoutStep("s5")
        val next = s.withRecipe(edited)
        assertTrue(next.progress["s2"] is StepProgress.Done)
        assertEquals(45, next.recipe.step("s4")!!.minutes)
        assertNull(next.recipe.step("s5"))
    }

    @Test fun cookLogsRoundTripAndGroup() {
        val today = LocalDate.of(2026, 11, 4)
        val logs = listOf(
            CookLog("c1", salmon.id, salmon.title, today, 2, 5),
            CookLog("c2", "x", "Gulasch", today.minusDays(1), 4, null, recipe = salmon),
            CookLog("c3", salmon.id, salmon.title, today.minusDays(40), 2),
        )
        val back = CookLogCodec.decode(CookLogCodec.encode(logs))
        assertEquals(logs.map { it.copy(recipe = null) }, back.map { it.copy(recipe = null) })
        assertEquals(salmon.title, back[1].recipe?.title)
        assertEquals(listOf("Heute", "Gestern", "September 2026"), historyGroups(back, today).map { it.first })
    }

    @Test fun favoriteSurvivesCodec() {
        val r = salmon.copy(favorite = true)
        assertTrue(RecipeCodec.decode(RecipeCodec.encode(r)).favorite)
    }

    @Test fun timerKindsFromNames() {
        assertEquals(RecipeHub.TimerKind.Oven, RecipeHub.timerKind("Pizza"))
        assertEquals(RecipeHub.TimerKind.Pot, RecipeHub.timerKind("Spaghetti"))
        assertEquals(RecipeHub.TimerKind.Stove, RecipeHub.timerKind("Zwiebeln anbraten"))
        assertEquals(RecipeHub.TimerKind.Rest, RecipeHub.timerKind("Teig"))
        assertNull(RecipeHub.timerKind("Tee"))
        assertNull(RecipeHub.timerKind(null))
    }
}
