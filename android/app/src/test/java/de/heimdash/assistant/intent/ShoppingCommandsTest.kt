package de.heimdash.assistant.intent

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingCommandsTest {
    @get:Rule val language = AssistantLanguageRule()


    private fun items(text: String) = ShoppingCommands.parse(text)

    @Test fun typischeSaetze() {
        assertEquals(listOf("Milch"), items("Setz Milch auf die Einkaufsliste"))
        assertEquals(listOf("Eier", "Butter"), items("Schreib Eier und Butter auf die Liste"))
        assertEquals(listOf("Klopapier"), items("Wir brauchen Klopapier"))
        assertEquals(listOf("Kaffee"), items("Füg Kaffee zur Einkaufsliste hinzu"))
        assertEquals(listOf("Milch"), items("Milch auf die Einkaufsliste"))
    }

    @Test fun mehrereArtikelArtikelUndFuellwoerter() {
        assertEquals(listOf("Milch", "Eier", "Butter"), items("Setz bitte die Milch, Eier und eine Butter auf die Einkaufsliste."))
        assertEquals(listOf("Milch", "Eier"), items("Wir brauchen noch Milch und Eier"))
        assertEquals(listOf("Zahnpasta"), items("Kannst du Zahnpasta auf die Einkaufsliste setzen?"))
        assertEquals(listOf("Äpfel"), items("Hey, pack äpfel auf meine Einkaufsliste"))
        assertEquals(listOf("2 Liter Milch"), items("Setz 2 Liter Milch auf die Einkaufsliste"))
        assertEquals(listOf("Milch"), items("Füg Milch zu der Einkaufsliste hinzu"))
        assertEquals(listOf("Milch"), items("Trag Milch in die Einkaufsliste ein"))
        assertEquals(listOf("Milch"), items("Die Milch ist alle"))
        assertEquals(listOf("Milch"), items("Setz Milch und milch auf die Liste"))
    }

    @Test fun zusammengezogenesVerb() {
        assertEquals(listOf("Hühnchen"), items("Schreibhühnchen auf die Einkaufsliste"))
        assertEquals(listOf("Milch", "Eier"), items("Setzmilch und Eier auf die Liste"))
        // Echte Zusammensetzungen bleiben.
        assertEquals(listOf("Schreibpapier"), items("Schreibpapier auf die Einkaufsliste"))
        assertEquals(listOf("Packband"), items("Packband auf die Einkaufsliste"))
    }

    @Test fun nichtsFalschAbfangen() {
        assertNull(items("Mach das Licht in der Küche an"))
        assertNull(items("Stell einen Timer auf 5 Minuten"))
        assertNull(items("Stell einen Timer auf fünf Minuten"))
        assertNull(items("Licht im Wohnzimmer auf 50 Prozent"))
        assertNull(items("Wir brauchen mehr Licht"))
        assertNull(items("Wir brauchen einen Timer für zehn Minuten"))
        assertNull(items("Ich brauche eine Idee fürs Abendessen"))
        // Lesen, abhaken und streichen gehen an die KI.
        assertNull(items("Was steht auf der Einkaufsliste?"))
        assertNull(items("Was kommt auf die Liste"))
        assertNull(items("Ist Milch auf der Einkaufsliste?"))
        assertNull(items("Hak Milch ab"))
        assertNull(items("Streich Milch von der Liste"))
        assertNull(items("Nimm Milch von der Einkaufsliste"))
        // „Liste“ ohne Verb ist zu vage.
        assertNull(items("Milch auf die Liste"))
        assertNull(items("Setz Milch auf die Einkaufsliste für morgen früh"))
    }

    @Test fun antwort() {
        assertEquals("Milch steht auf der Einkaufsliste.", ShoppingCommands.reply(listOf("Milch")))
        assertEquals("Milch und Eier stehen auf der Einkaufsliste.", ShoppingCommands.reply(listOf("Milch", "Eier")))
        assertEquals("Milch, Eier und Butter stehen auf der Einkaufsliste.", ShoppingCommands.reply(listOf("Milch", "Eier", "Butter")))
    }

    @Test fun listeZeigenUndVorlesen() {
        val show = ShoppingCommands.Query.Show
        val read = ShoppingCommands.Query.Read
        assertEquals(show, ShoppingCommands.query("Zeig die Einkaufsliste"))
        assertEquals(show, ShoppingCommands.query("Zeig mir mal unsere Einkaufsliste"))
        assertEquals(show, ShoppingCommands.query("Öffne die Einkaufsliste."))
        assertEquals(show, ShoppingCommands.query("Einkaufsliste"))
        assertEquals(read, ShoppingCommands.query("Was steht auf der Einkaufsliste?"))
        assertEquals(read, ShoppingCommands.query("Was steht alles auf der Liste?"))
        assertEquals(read, ShoppingCommands.query("Was müssen wir noch einkaufen?"))
        assertEquals(read, ShoppingCommands.query("Lies mir die Einkaufsliste vor"))
        assertNull(ShoppingCommands.query("Setz Milch auf die Einkaufsliste"))
        assertNull(ShoppingCommands.query("Zeig mir ein Rezept"))
        assertNull(ShoppingCommands.query("Was steht heute im Kalender?"))
        assertNull(items("Was steht auf der Einkaufsliste?"))
    }

    @Test fun antwortenZurListe() {
        assertEquals("Die Einkaufsliste ist leer.", ShoppingCommands.readReply(emptyList()))
        assertEquals("Auf der Einkaufsliste: Milch, Eier und Butter.", ShoppingCommands.readReply(listOf("Milch", "Eier", "Butter")))
        assertEquals(
            "Auf der Einkaufsliste stehen 9 Sachen, unter anderem A, B, C, D, E, F.",
            ShoppingCommands.readReply(listOf("A", "B", "C", "D", "E", "F", "G", "H", "I")),
        )
        assertEquals("3 Sachen stehen drauf.", ShoppingCommands.showReply(3))
    }
}
