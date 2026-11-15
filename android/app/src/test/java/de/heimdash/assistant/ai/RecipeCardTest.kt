package de.heimdash.assistant.ai

import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.data.HomeState
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Ein Rezeptwunsch öffnet das Rezept hinter der Antwort und legt eine Karte in die Sprachblase. */
class RecipeCardTest {
    private val tools = RecipeTools()
    private var peeks = 0
    private var opens = 0
    private fun call(name: String, json: String) = runBlocking { tools.execute(AiEvent.ToolCall("c1", name, JSONObject(json))) } as ToolOutcome.Result

    private val carbonara = """{"title": "Spaghetti Carbonara", "servings": 2, "source": "web", "source_url": "https://example.org/carbonara",
        "image_url": "https://example.org/carbonara.jpg",
        "ingredients": [{"name": "Spaghetti", "amount": 200, "unit": "g"}, {"name": "Eigelb", "amount": 3, "unit": "Stück"}, {"name": "Guanciale", "amount": 100, "unit": "g"}],
        "steps": [{"text": "Nudeln kochen", "minutes": 10, "active": false, "resource": "stove", "after": [], "ingredients": [1]},
                  {"text": "Guanciale anbraten", "minutes": 5, "active": true, "resource": "stove", "after": [], "ingredients": [3]},
                  {"text": "Mit Eigelb vermengen", "minutes": 2, "active": true, "after": [1, 2], "ingredients": [2]}]}"""

    @Before fun setUp() {
        RecipeHub.saved.clear()
        RecipeHub.ideas.clear()
        RecipeHub.cancelCooking()
        // Sonst gälte ein gleichnamiges Rezept aus dem vorigen Test als Änderung des offenen.
        RecipeHub.screen = RecipeScreen.Library
        RecipeHub.peek = { peeks++ }
        RecipeHub.open = { opens++ }
    }

    @After fun tearDown() {
        RecipeHub.peek = {}
        RecipeHub.open = {}
    }

    @Test fun showingARecipePeeksAndReturnsACard() {
        val r = call("recipe_show", carbonara)
        assertFalse(r.content, r.isError)
        assertEquals(1, peeks)
        assertEquals("Die App kommt nicht ungefragt nach vorn", 0, opens)
        assertNull("Statt Marke eine Karte", r.shown)
        val card = r.card as AnswerCard.Recipe
        assertEquals("Spaghetti Carbonara", card.title)
        assertEquals(RecipeHub.shown!!.id, card.recipeId)
        assertEquals(3, card.ingredientCount)
        assertEquals(2, card.servings)
        assertEquals("https://example.org/carbonara.jpg", card.imageUrl)
        assertEquals(RecipeHub.shown!!.totalMinutes, card.minutes)
        assertEquals(RecipeScreen.Detail, RecipeHub.screen)
        assertTrue("Nur ein kurzer Satz", r.content.contains("genau einem kurzen Satz"))
    }

    @Test fun savedRecipeByIdAlsoGivesACard() {
        call("recipe_show", carbonara)
        call("recipe_save", "{}")
        val id = RecipeHub.saved.single().id
        RecipeHub.closeDetail()
        val r = call("recipe_show", """{"saved_id": "$id", "servings": 4}""")
        assertFalse(r.isError)
        assertEquals(4, (r.card as AnswerCard.Recipe).servings)
        assertEquals(2, peeks)
    }

    @Test fun tappingTheCardBringsTheRecipeToTheFront() {
        val card = call("recipe_show", carbonara).card!!
        // Inzwischen woanders in der App gewesen: der Tipp holt genau dieses Rezept zurück.
        RecipeHub.screen = RecipeScreen.Shopping
        assertTrue(card.open())
        assertEquals(RecipeScreen.Detail, RecipeHub.screen)
        assertEquals(1, opens)
    }

    @Test fun tappingASavedRecipeAfterAnotherWasShownReopensIt() {
        call("recipe_show", carbonara)
        call("recipe_save", "{}")
        val saved = RecipeHub.saved.single()
        val card = call("recipe_show", """{"saved_id": "${saved.id}"}""").card!!
        call("recipe_show", carbonara.replace("Spaghetti Carbonara", "Pasta Gricia"))
        assertEquals("Pasta Gricia", RecipeHub.shown!!.title)
        assertTrue(card.open())
        assertEquals(saved.id, RecipeHub.shown!!.id)
    }

    @Test fun cardOfADiscardedRecipeOpensNothing() {
        val card = call("recipe_show", carbonara).card!!
        call("recipe_show", carbonara.replace("Spaghetti Carbonara", "Pasta Gricia"))
        assertFalse(card.open())
        assertEquals(0, opens)
    }

    @Test fun factsLine() {
        assertEquals("25 min · 8 Zutaten · 2 Portionen", AnswerCard.Recipe("r", "X", 25, 8, 2).facts())
        assertEquals("1 h 5 min · 1 Zutat · 1 Portion", AnswerCard.Recipe("r", "X", 65, 1, 1).facts())
        assertEquals("", AnswerCard.Recipe("r", "X", 0, 0, 0).facts())
    }

    @Test fun rulesSendSpecificDishesToARealRecipePage() {
        assertTrue(RecipeTools.Rules.contains("Spaghetti Carbonara"))
        assertTrue(RecipeTools.Rules.contains("mit recipe_web (url) öffnen"))
        assertTrue(RecipeTools.Rules.contains("recipe_show mit dessen saved_id"))
        val ideas = tools.tools.first { it.name == "recipe_ideas" }
        assertTrue(ideas.description.contains("Nicht für ein bestimmtes Gericht"))
    }

    private class Speech(private val text: String) : SpeechToText {
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen() = flowOf(Hearing.Final(text))
    }

    @Test fun answerCarriesTheCard() = runBlocking {
        var rounds = 0
        val provider = object : AiProvider {
            override fun turn(request: AiRequest) = flow {
                if (++rounds == 1) {
                    emit(AiEvent.ToolCall("r1", "recipe_show", JSONObject(carbonara)))
                    emit(AiEvent.Finished(AiStop.ToolUse, AiUsage(), "raw"))
                } else {
                    emit(AiEvent.Text("Hier ist Spaghetti Carbonara."))
                    emit(AiEvent.Finished(AiStop.Done, AiUsage()))
                }
            }
        }
        val home = HomeState()
        val c = AssistantCoordinator(home, Speech("Mach mir Spaghetti Carbonara"), this,
            ai = { AiAssistant(provider, AiToolbox(home, recipes = RecipeTools())) })
        c.start(true)
        withTimeout(2000) { while (c.active) delay(5) }
        val answer = c.state as AssistantState.Answer
        assertEquals("Hier ist Spaghetti Carbonara.", answer.text)
        assertEquals("Spaghetti Carbonara", (answer.cards.single() as AnswerCard.Recipe).title)
        assertTrue(answer.actions.isEmpty())
    }

    @Test fun cardStaysWhenTheModelSaysNothing() = runBlocking {
        var rounds = 0
        val provider = object : AiProvider {
            override fun turn(request: AiRequest) = flow {
                if (++rounds == 1) {
                    emit(AiEvent.ToolCall("r1", "recipe_show", JSONObject(carbonara)))
                    emit(AiEvent.Finished(AiStop.ToolUse, AiUsage(), "raw"))
                } else emit(AiEvent.Finished(AiStop.Done, AiUsage()))
            }
        }
        val home = HomeState()
        val c = AssistantCoordinator(home, Speech("Mach mir Spaghetti Carbonara"), this,
            ai = { AiAssistant(provider, AiToolbox(home, recipes = RecipeTools())) })
        c.start(true)
        withTimeout(2000) { while (c.active) delay(5) }
        val answer = c.state as AssistantState.Answer
        assertEquals("Spaghetti Carbonara", answer.text)
        assertEquals(1, answer.cards.size)
    }
}
