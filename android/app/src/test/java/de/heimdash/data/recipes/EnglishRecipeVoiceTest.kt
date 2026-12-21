package de.heimdash.data.recipes

import de.heimdash.assistant.AssistantLanguageRule
import de.heimdash.assistant.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Englische Prüflisten- und Kochmodus-Befehle; sie liefern dieselben Kommandos wie die deutschen. */
class EnglishRecipeVoiceTest {
    @get:Rule val language = AssistantLanguageRule(Lang.En)

    private val recipe = SampleRecipes.salmon

    @Test fun checklist() {
        assertEquals(CheckCommand.HaveAll, CheckVoice.interpret("I have everything"))
        assertEquals(CheckCommand.HaveAll, CheckVoice.interpret("Everything's here."))
        assertEquals(CheckCommand.AddMissing, CheckVoice.interpret("Put the rest on the shopping list"))
        assertEquals(CheckCommand.AddMissing, CheckVoice.interpret("Add the missing ones to the list please"))
        assertEquals(CheckCommand.ReadMissing, CheckVoice.interpret("What's missing?"))
        assertEquals(CheckCommand.StartCooking, CheckVoice.interpret("Let's start cooking"))
        assertEquals(CheckCommand.Missing(listOf("cream")), CheckVoice.interpret("Cream is missing"))
        assertEquals(CheckCommand.Missing(listOf("cream", "parmesan")), CheckVoice.interpret("Cream and parmesan I don't have"))
        assertEquals(CheckCommand.Missing(listOf("cream")), CheckVoice.interpret("I have no cream"))
        assertEquals(CheckCommand.Have(listOf("potatoes")), CheckVoice.interpret("Potatoes I have"))
        assertEquals(CheckCommand.Have(listOf("zucchini", "feta")), CheckVoice.interpret("I still have zucchini and feta"))
        assertEquals(CheckCommand.Servings(4), CheckVoice.interpret("For four people"))
        assertEquals(CheckCommand.Servings(3), CheckVoice.interpret("Make it for 3"))
        assertNull(CheckVoice.interpret("Turn on the light"))
        assertNull(CheckVoice.interpret("I am hungry"))
    }

    @Test fun cooking() {
        assertEquals(CookingCommand.Next, CookingVoice.interpret("Next", recipe))
        assertEquals(CookingCommand.Next, CookingVoice.interpret("Okay, next step", recipe))
        assertEquals(CookingCommand.Back, CookingVoice.interpret("Go back", recipe))
        assertEquals(CookingCommand.Repeat, CookingVoice.interpret("Repeat that", recipe))
        assertEquals(CookingCommand.WhatNext, CookingVoice.interpret("What's next?", recipe))
        assertEquals(CookingCommand.FinishTime, CookingVoice.interpret("When is it done", recipe))
        assertEquals(CookingCommand.StartTimer, CookingVoice.interpret("Start the timer", recipe))
        assertEquals(CookingCommand.StepIngredients, CookingVoice.interpret("Which ingredients", recipe))
        assertEquals(CookingCommand.Stop, CookingVoice.interpret("End cooking mode", recipe))
        assertTrue(CookingVoice.interpret("How much butter do I need", recipe) is CookingCommand.Amount)
        assertNull(CookingVoice.interpret("Timer 5 minutes", recipe))
    }

    @Test fun convertPhrases() {
        assertTrue(RecipeVoice.isConvert("Open as recipe please"))
        assertTrue(RecipeVoice.isConvert("Take it"))
        assertFalse(RecipeVoice.isConvert("Take the light"))
    }
}
