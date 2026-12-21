package de.heimdash.assistant.ai

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import de.heimdash.data.recipes.CookingReplies
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeScreen
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeToolsTest {
    @get:Rule val language = AssistantLanguageRule()

    private val tools = RecipeTools()
    private fun call(name: String, json: String) = runBlocking { tools.execute(AiEvent.ToolCall("c1", name, JSONObject(json))) } as ToolOutcome.Result

    @Test fun ideasThenRecipeThenCooking() {
        RecipeHub.saved.clear()
        val ideas = call("recipe_ideas", """{"cards": [
            {"title": "Shakshuka", "minutes": 30, "difficulty": 1, "origin": "new", "main_ingredients": ["Eier", "Tomaten"]},
            {"title": "Ofengemüse", "minutes": 45, "origin": "web", "source_url": "https://example.org/r"},
            {"title": ""}], "question": "Eher mit Ei oder ohne?"}""")
        assertFalse(ideas.isError)
        assertEquals(2, RecipeHub.ideas.size)
        assertEquals(RecipeScreen.Library, RecipeHub.screen)
        assertEquals("Eher mit Ei oder ohne?", RecipeHub.ideaQuestion)
        assertTrue(RecipeHub.contextLine()!!.contains("1. Shakshuka"))

        val shown = call("recipe_show", """{"title": "Shakshuka", "servings": 2,
            "ingredients": [{"name": "Eier", "amount": 4, "unit": "Stück"}, {"name": "Tomaten, gehackt", "amount": 400, "unit": "g"}],
            "steps": [{"text": "Tomaten köcheln", "minutes": 10, "active": false, "resource": "stove", "after": [], "ingredients": [2]},
                      {"text": "Eier hineinschlagen und stocken lassen", "minutes": 6, "active": false, "resource": "stove", "ingredients": [1]}]}""")
        assertFalse(shown.content, shown.isError)
        assertEquals(RecipeScreen.Detail, RecipeHub.screen)
        assertEquals("Shakshuka", RecipeHub.shown!!.title)

        assertFalse(call("recipe_save", "{}").isError)
        assertEquals(1, RecipeHub.saved.size)

        assertFalse(call("cooking", """{"action": "start", "servings": 4}""").isError)
        assertNotNull(RecipeHub.session)
        assertEquals(2.0, RecipeHub.session!!.factor, 0.0)
        assertEquals("8 Stück Eier", CookingReplies.handle("Wie viel Eier?"))
        assertTrue(CookingReplies.handle("weiter")!!.startsWith("Timer"))
        RecipeHub.cancelCooking()
    }

    @Test fun rejectsBrokenRecipe() {
        val r = call("recipe_show", """{"title": "Leer", "ingredients": [], "steps": []}""")
        assertTrue(r.isError)
    }

    @Test fun namedIngredientsSortIdeasAndShowWhatIsMissing() {
        RecipeHub.saved.clear()
        val r = call("recipe_ideas", """{"have": ["Zucchini", "Feta"], "cards": [
            {"title": "Lachs mit Sahne", "main_ingredients": ["Lachs", "Sahne", "Zitrone"]},
            {"title": "Zucchini-Feta-Pfanne", "main_ingredients": ["Zucchini", "Feta", "Olivenöl", "Salz"]}]}""")
        assertFalse(r.isError)
        assertEquals("Zucchini-Feta-Pfanne", RecipeHub.ideas.first().title)
        assertEquals(emptyList<String>(), RecipeHub.missingFor(RecipeHub.ideas.first()))
        assertEquals(listOf("Lachs", "Sahne", "Zitrone"), RecipeHub.missingFor(RecipeHub.ideas[1]))
        assertTrue(r.content, r.content.contains("Zucchini-Feta-Pfanne (alles da)"))
        assertTrue(RecipeHub.contextLine()!!.contains("Genannt, ist da: Zucchini, Feta"))
        RecipeHub.setHave(emptyList())
        assertEquals(null, RecipeHub.missingFor(RecipeHub.ideas.first()))
    }

    @Test fun todayPlanEndsWhenCooked() {
        RecipeHub.saved.clear()
        call("recipe_show", """{"title": "Rührei", "servings": 1, "ingredients": [{"name": "Eier", "amount": 3, "unit": "Stück"}],
            "steps": [{"text": "Eier verquirlen und stocken lassen", "minutes": 5, "active": true}]}""")
        val recipe = RecipeHub.shown!!
        RecipeHub.planToday(recipe, 1)
        assertEquals("Rührei", RecipeHub.todayPlan()!!.recipe.title)
        assertTrue(RecipeHub.contextLine()!!.contains("Für heute vorgemerkt: Rührei"))
        assertEquals(null, RecipeHub.todayPlan(java.time.LocalDate.now().plusDays(1)))
        RecipeHub.startCooking(recipe, 1)
        RecipeHub.finishCooking()
        RecipeHub.completeFinish(null, null, null, keep = false)
        assertEquals(null, RecipeHub.todayPlan())
    }
}
