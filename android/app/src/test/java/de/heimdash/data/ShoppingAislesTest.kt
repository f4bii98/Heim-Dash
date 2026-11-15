package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingAislesTest {
    private fun check(aisle: Aisle, vararg items: String) = items.forEach { assertEquals(it, aisle, ShoppingAisles.of(it)) }

    @Test fun produce() = check(Aisle.Produce, "Tomaten", "3 Zwiebeln", "Kartoffeln festkochend", "Schnittlauch", "Rote Bete", "Salatgurke")

    @Test fun dairy() = check(Aisle.Dairy, "2 Liter Milch", "Schlagsahne", "Eier", "Feta", "Crème fraîche", "Butter")

    @Test fun meatAndFish() = check(Aisle.MeatFish, "Hähnchenbrust", "500 g Hackfleisch", "Lachsfilet", "Huhn", "Speck")

    /** Längster Wortteil gewinnt, sonst landete „Kokosmilch“ im Kühlregal und „Tomatenmark“ beim Gemüse. */
    @Test fun longestPartWins() {
        check(Aisle.Pantry, "Kokosmilch", "Tomatenmark", "Gehackte Tomaten", "Thunfisch", "Paprikapulver", "Hühnerbrühe", "Milchreis")
        check(Aisle.Drinks, "Hafermilch", "Mineralwasser")
        check(Aisle.Frozen, "Fischstäbchen", "Vanilleeis")
    }

    @Test fun shortWordsOnlyAtWordEnd() {
        check(Aisle.Pantry, "Rapsöl", "Reis")
        check(Aisle.Breakfast, "Pfefferminztee")
    }

    @Test fun frozenMarkerWins() = check(Aisle.Frozen, "TK Brokkoli", "Spinat tiefgekühlt", "Erbsen gefroren")

    @Test fun householdAndUnknown() {
        check(Aisle.Household, "Klopapier", "Spülmaschinentabs", "Backpapier")
        check(Aisle.Other, "Geschenk für Oma", "")
    }
}
