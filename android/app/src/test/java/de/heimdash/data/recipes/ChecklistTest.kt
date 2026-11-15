package de.heimdash.data.recipes

import de.heimdash.data.Aisle
import de.heimdash.data.ShoppingAisles
import de.heimdash.data.ShoppingList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistTest {
    private val recipe = Recipe(
        id = "r1", title = "Ofen-Lachs mit Kartoffeln", servings = 2,
        ingredients = listOf(
            Ingredient("i1", "Lachsfilet", 300.0, "g"),
            Ingredient("i2", "Kartoffeln", 600.0, "g"),
            Ingredient("i3", "Schlagsahne", 200.0, "ml"),
            Ingredient("i4", "Salz und Pfeffer"),
            Ingredient("i5", "Olivenöl", 2.0, "EL"),
            Ingredient("i6", "Kokosmilch", 400.0, "ml"),
        ),
        steps = emptyList(),
    )

    @Test fun staples() {
        listOf("Salz", "Salz und Pfeffer", "Pfeffer, schwarz", "Olivenöl", "Mehl", "Salz, Pfeffer").forEach { assertTrue(it, Checklist.isStaple(it)) }
        listOf("Kräutersalz", "Butter", "Sahne", "Salz und Zitrone", "").forEach { assertFalse(it, Checklist.isStaple(it)) }
    }

    @Test fun defaultsAreStaplesAndNamedThings() {
        assertEquals(setOf("i4", "i5"), Checklist.defaults(recipe, emptyList()))
        // „Milch“ zählt nicht für „Kokosmilch“.
        assertEquals(setOf("i2", "i4", "i5"), Checklist.defaults(recipe, listOf("Kartoffeln", "Milch")))
    }

    @Test fun findsSpokenNames() {
        assertEquals(listOf("i3"), Checklist.find(recipe, listOf("sahne")).map { it.id })
        assertEquals(listOf("i1", "i2"), Checklist.find(recipe, listOf("lachs", "kartoffeln")).map { it.id })
        assertTrue(Checklist.find(recipe, listOf("parmesan")).isEmpty())
    }

    @Test fun entryCarriesAmountAndRecipe() {
        assertEquals("400 ml Schlagsahne (Ofen-Lachs mit Kartoffeln)", Checklist.entry(recipe.ingredients[2], 2.0, recipe.title))
        val entry = "200 ml Sahne (Ofen-Lachs)"
        assertEquals("200 ml Sahne", ShoppingList.plain(entry))
        assertEquals("Ofen-Lachs", ShoppingList.note(entry))
        assertNull(ShoppingList.note("Milch"))
        // Der Vermerk verfälscht den Laden-Bereich nicht („Lachs“ im Rezeptnamen).
        assertEquals(Aisle.Dairy, ShoppingAisles.of(entry))
    }

    @Test fun voiceCommands() {
        assertEquals(CheckCommand.HaveAll, CheckVoice.interpret("Hab ich alles"))
        assertEquals(CheckCommand.HaveAll, CheckVoice.interpret("Ist alles da."))
        assertEquals(CheckCommand.AddMissing, CheckVoice.interpret("Setz den Rest auf die Einkaufsliste"))
        assertEquals(CheckCommand.AddMissing, CheckVoice.interpret("Die fehlenden auf die Liste bitte"))
        assertEquals(CheckCommand.ReadMissing, CheckVoice.interpret("Was fehlt noch?"))
        assertEquals(CheckCommand.StartCooking, CheckVoice.interpret("Fang an zu kochen"))
        assertEquals(CheckCommand.Missing(listOf("sahne")), CheckVoice.interpret("Sahne fehlt"))
        assertEquals(CheckCommand.Missing(listOf("sahne", "parmesan")), CheckVoice.interpret("Sahne und Parmesan hab ich nicht"))
        assertEquals(CheckCommand.Missing(listOf("sahne")), CheckVoice.interpret("Ich hab keine Sahne"))
        assertEquals(CheckCommand.Have(listOf("kartoffeln")), CheckVoice.interpret("Kartoffeln hab ich"))
        assertEquals(CheckCommand.Have(listOf("zucchini", "feta")), CheckVoice.interpret("Ich hab noch Zucchini und Feta"))
        assertEquals(CheckCommand.Servings(4), CheckVoice.interpret("Für vier Personen"))
        assertEquals(CheckCommand.Servings(3), CheckVoice.interpret("Mach es für 3"))
        assertNull(CheckVoice.interpret("Mach das Licht an"))
        assertNull(CheckVoice.interpret("Ich hab Hunger"))
    }
}
