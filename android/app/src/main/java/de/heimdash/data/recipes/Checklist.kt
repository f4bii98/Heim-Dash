package de.heimdash.data.recipes

import de.heimdash.assistant.intent.Normalizer

/**
 * Prüfliste nach der Wahl eines Rezepts: welche Zutaten da sind und welche fehlen. Anfangs gelten Grundzutaten und
 * im Gespräch genannte Zutaten als da; alles andere fehlt, bis man es abhakt.
 */
object Checklist {
    /** Was praktisch jeder Haushalt da hat. Steht nie von selbst auf der Einkaufsliste, lässt sich aber abwählen. */
    val Staples = listOf(
        "Salz", "Pfeffer", "Wasser", "Öl", "Olivenöl", "Rapsöl", "Sonnenblumenöl", "Speiseöl", "Pflanzenöl", "Zucker",
        "Mehl", "Essig", "Paprikapulver", "Oregano", "Muskat", "Muskatnuss", "Chiliflocken", "Lorbeerblatt", "Lorbeer",
        "Kreuzkümmel", "Zimt", "Currypulver", "Backpulver", "Speisestärke", "Stärke",
    )

    /**
     * Ist die Zutat eine Grundzutat? Auch zusammengesetzt („Salz und Pfeffer“, „Salz, Pfeffer“), aber nicht, wenn
     * mehr drinsteckt („Meersalz-Butter“, „Kräutersalz“ zählen nicht).
     */
    fun isStaple(name: String): Boolean {
        val parts = name.split(Regex(",|/|\\bund\\b|\\boder\\b|&")).map { clean(it) }.filter { it.isNotEmpty() }
        return parts.isNotEmpty() && parts.all { part -> StapleKeys.any { part == it } }
    }

    /** Was anfangs als da gilt: Grundzutaten und alles, was zu [have] passt („Milch“ zählt nicht für „Kokosmilch“). */
    fun defaults(recipe: Recipe, have: List<String>): Set<String> = recipe.ingredients.filter { i ->
        isStaple(i.name) || have.any { FoodNames.matches(it, i.name) }
    }.map { it.id }.toSet()

    /**
     * Zutaten des Rezepts zu gesprochenen Namen („Sahne“, „Tomaten“). Erst genau in Leserichtung; trifft das nichts,
     * auch umgekehrt, damit „Sahne fehlt“ die „Schlagsahne“ findet.
     */
    fun find(recipe: Recipe, names: List<String>): List<Ingredient> = names.flatMap { n ->
        recipe.ingredients.filter { FoodNames.matches(n, it.name) }.ifEmpty { recipe.ingredients.filter { FoodNames.matches(it.name, n) } }
    }.distinct()

    /**
     * Eintrag für die Einkaufsliste: Menge, Name und kurz, wofür („200 ml Sahne (Ofen-Lachs)“). Home Assistants
     * „Shopping List“ kennt kein Beschreibungsfeld, deshalb steht der Vermerk in Klammern im Namen.
     */
    fun entry(ingredient: Ingredient, factor: Double, recipeTitle: String): String {
        val label = ingredient.label(factor).replaceFirstChar { it.uppercase() }
        val title = recipeTitle.trim().let { if (it.length > 28) it.take(27).trimEnd() + "…" else it }
        return if (title.isEmpty()) label else "$label ($title)"
    }

    private fun clean(text: String) = Normalizer.fold(text.lowercase()).replace(Regex("[^a-z ]"), " ")
        .split(' ').filter { it.isNotEmpty() && it !in Fillers }.joinToString(" ")

    private val Fillers = setOf("etwas", "evtl", "ggf", "nach", "geschmack", "frisch", "gemahlen", "gemahlener", "schwarzer", "schwarz", "weisser", "fein", "grob", "zum", "braten", "bestreuen", "prise", "msp")
    // Nach [Fillers], weil [clean] sie braucht.
    private val StapleKeys = Staples.map { clean(it) }.toSet()
}
