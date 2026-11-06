package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingListTest {
    private val apple = TodoList("todo.einkaufsliste", "Einkaufsliste", allowed = true)
    private val google = TodoList("todo.anna_example_com_einkaufsliste", "anna@example.com Einkaufsliste", allowed = true)
    private val chores = TodoList("todo.haushalt", "Haushalt", allowed = true)

    @Test fun exakterNameVorTeiltreffer() {
        // Reihenfolge wie in Home Assistant: die Google-Liste käme alphabetisch zuerst.
        assertEquals(apple, ShoppingList.pick(listOf(google, chores, apple), selected = null))
        // Auch über die ID `todo.einkaufsliste`, wenn der Name anders lautet.
        val renamed = apple.copy(name = "Einkäufe")
        assertEquals(renamed, ShoppingList.pick(listOf(google, renamed), selected = null))
    }

    @Test fun exakterNameGewinntAuchOhneFreigabe() {
        // Sonst würde still die falsche Liste beschrieben; der Aufrufer meldet die fehlende Freigabe.
        val locked = apple.copy(allowed = false)
        assertEquals(locked, ShoppingList.pick(listOf(google, locked), selected = null))
    }

    @Test fun auswahlHatVorrang() {
        assertEquals(google, ShoppingList.pick(listOf(google, apple, chores), selected = google.id))
        assertEquals(chores, ShoppingList.pick(listOf(google, apple, chores), selected = chores.id))
        // Gewählte Liste gibt es nicht mehr: wieder automatisch.
        assertEquals(apple, ShoppingList.pick(listOf(google, apple), selected = "todo.weg"))
    }

    @Test fun teiltrefferUndNichts() {
        assertEquals(google, ShoppingList.pick(listOf(chores, google), selected = null))
        assertEquals(TodoList("todo.shopping_list", "Shopping List", true), ShoppingList.pick(listOf(chores, TodoList("todo.shopping_list", "Shopping List", true)), null))
        assertNull(ShoppingList.pick(listOf(chores), selected = null))
        assertNull(ShoppingList.pick(emptyList(), selected = null))
    }

    @Test fun eintragFinden() {
        val entries = listOf(TodoEntry("1", "Huhn", false), TodoEntry("2", "Milch", false), TodoEntry("3", "Hafermilch", false), TodoEntry("4", "Eier", false))
        assertEquals("2", ShoppingList.match(entries, "milch")?.uid)
        assertEquals("1", ShoppingList.match(entries, "Huhn")?.uid)
        assertEquals("4", ShoppingList.match(entries, "die Eier")?.uid)
        assertNull(ShoppingList.match(entries, "Butter"))
        // Mehrdeutig ohne exakten Treffer: lieber nichts.
        assertNull(ShoppingList.match(listOf(TodoEntry("1", "Vollmilch", false), TodoEntry("2", "Hafermilch", false)), "milch"))
    }

    @Test fun einmaligeFreigabeNurFuerDieEindeutigeEinkaufsliste() {
        val locked = apple.copy(allowed = false)
        assertTrue(ShoppingList.autoAllow(locked, selected = null, alreadyDone = false))
        // Schon einmal freigegeben und wieder gesperrt: bleibt gesperrt.
        assertFalse(ShoppingList.autoAllow(locked, selected = null, alreadyDone = true))
        // Selbst gewählte oder nur ähnlich heißende Listen nie von selbst.
        assertFalse(ShoppingList.autoAllow(locked, selected = locked.id, alreadyDone = false))
        assertFalse(ShoppingList.autoAllow(google.copy(allowed = false), selected = null, alreadyDone = false))
        assertFalse(ShoppingList.autoAllow(apple, selected = null, alreadyDone = false))
    }
}
