package de.heimdash.data.recipes

import de.heimdash.data.recipes.Attention.Active
import de.heimdash.data.recipes.Attention.Passive
import de.heimdash.data.recipes.Resource.Oven
import de.heimdash.data.recipes.Resource.Stove

/** Drei Beispielrezepte für den ersten Start: Ofen, Herd und beides parallel, damit der Kochmodus etwas zu zeigen hat. */
object SampleRecipes {
    private val example = RecipeSource(SourceKind.Own, name = "Beispielrezept")

    private fun i(n: Int, name: String, amount: Double? = null, unit: String? = null, note: String? = null) = Ingredient("i$n", name, amount, unit, note = note)
    private fun s(n: Int, text: String, minutes: Int, attention: Attention = Active, resource: Resource? = null, after: List<Int> = emptyList(), ingredients: List<Int> = emptyList(), timer: String? = null) =
        Step("s$n", text, minutes, attention, resource, after.map { "s$it" }, timer?.let { StepTimer(it, minutes * 60) }, ingredients.map { "i$it" })

    val salmon = Recipe(
        id = "sample_lachs",
        title = "Ofen-Lachs mit Zitronen-Kartoffeln",
        summary = "Alles auf einem Blech: knusprige Kartoffeln, saftiger Lachs, Tomaten und Zitrone.",
        servings = 2, difficulty = 1, tags = listOf("fisch", "ofen", "einfach"),
        ingredients = listOf(
            i(1, "Kartoffeln, festkochend", 600.0, "g"), i(2, "Lachsfilet", 2.0, "Stück", "à 150 g"), i(3, "Zitrone", 1.0, "Stück"),
            i(4, "Olivenöl", 3.0, "EL"), i(5, "Knoblauch", 2.0, "Zehen"), i(6, "Rosmarin", 2.0, "Zweige"),
            i(7, "Salz"), i(8, "Pfeffer"), i(9, "Kirschtomaten", 250.0, "g"),
        ),
        steps = listOf(
            s(1, "Ofen auf 220 °C Ober- und Unterhitze vorheizen.", 10, Passive, Oven, timer = "Ofen"),
            s(2, "Kartoffeln waschen und in Spalten schneiden.", 10, ingredients = listOf(1)),
            s(3, "Kartoffeln auf dem Blech mit 2 EL Öl, Rosmarin, Salz und Pfeffer mischen.", 3, after = listOf(2), ingredients = listOf(1, 4, 6, 7, 8)),
            s(4, "Kartoffeln in den Ofen schieben und backen.", 40, Passive, Oven, after = listOf(1, 3), timer = "Kartoffeln"),
            s(5, "Knoblauch fein hacken, Zitrone in Scheiben schneiden.", 5, ingredients = listOf(3, 5)),
            s(6, "Lachs salzen und pfeffern, mit Knoblauch, Zitronenscheiben und 1 EL Öl belegen.", 3, after = listOf(5), ingredients = listOf(2, 4, 7, 8)),
            s(7, "Lachs und Tomaten zu den Kartoffeln aufs Blech legen und mitbacken.", 15, Passive, Oven, after = listOf(1, 6), ingredients = listOf(2, 9), timer = "Lachs"),
            s(8, "Alles aus dem Ofen nehmen, mit Zitronensaft beträufeln und servieren.", 2, after = listOf(4, 7), ingredients = listOf(3)),
        ),
        source = example,
    )

    val aglio = Recipe(
        id = "sample_aglio",
        title = "Spaghetti Aglio e Olio",
        summary = "Der Klassiker für wenig Zeit: Knoblauch, Chili, gutes Olivenöl.",
        servings = 2, difficulty = 1, tags = listOf("pasta", "vegetarisch", "schnell"),
        ingredients = listOf(
            i(1, "Spaghetti", 250.0, "g"), i(2, "Knoblauch", 4.0, "Zehen"), i(3, "Olivenöl", 6.0, "EL"),
            i(4, "Chiliflocken", 0.5, "TL"), i(5, "Petersilie", 0.5, "Bund"), i(6, "Parmesan", 40.0, "g"), i(7, "Salz"),
        ),
        steps = listOf(
            s(1, "Reichlich Salzwasser in einem großen Topf aufkochen.", 10, Passive, Stove, ingredients = listOf(7), timer = "Wasser"),
            s(2, "Knoblauch in dünne Scheiben schneiden, Petersilie hacken.", 5, ingredients = listOf(2, 5)),
            s(3, "Spaghetti ins kochende Wasser geben und bissfest garen.", 9, Passive, Stove, after = listOf(1), ingredients = listOf(1), timer = "Spaghetti"),
            s(4, "Öl in einer Pfanne erhitzen, Knoblauch und Chili darin goldgelb braten.", 4, resource = Stove, after = listOf(2), ingredients = listOf(2, 3, 4)),
            s(5, "Spaghetti abgießen, dabei eine Tasse Nudelwasser auffangen.", 2, after = listOf(3)),
            s(6, "Nudeln mit etwas Nudelwasser in der Pfanne schwenken, Petersilie und Parmesan darüber.", 2, after = listOf(4, 5), ingredients = listOf(5, 6)),
        ),
        source = example,
    )

    val curry = Recipe(
        id = "sample_curry",
        title = "Rotes Gemüse-Curry mit Reis",
        summary = "Cremig, leicht scharf, mit Süßkartoffel und Kokosmilch.",
        servings = 4, difficulty = 2, tags = listOf("vegetarisch", "curry", "herd"),
        ingredients = listOf(
            i(1, "Basmatireis", 300.0, "g"), i(2, "Süßkartoffel", 1.0, "Stück"), i(3, "Paprika, rot", 1.0, "Stück"),
            i(4, "Zucchini", 1.0, "Stück"), i(5, "Zwiebel", 1.0, "Stück"), i(6, "Rote Currypaste", 2.0, "EL"),
            i(7, "Kokosmilch", 400.0, "ml"), i(8, "Limette", 1.0, "Stück"), i(9, "Koriander", 0.5, "Bund"),
            i(10, "Öl", 2.0, "EL"), i(11, "Salz"),
        ),
        steps = listOf(
            s(1, "Süßkartoffel, Paprika, Zucchini und Zwiebel in mundgerechte Stücke schneiden.", 12, ingredients = listOf(2, 3, 4, 5)),
            s(2, "Reis waschen und mit der doppelten Menge Wasser aufsetzen.", 2, resource = Stove, ingredients = listOf(1)),
            s(3, "Reis zugedeckt bei kleiner Hitze garen.", 15, Passive, Stove, after = listOf(2), timer = "Reis"),
            s(4, "Zwiebel in Öl andünsten, Currypaste kurz mitrösten.", 4, resource = Stove, after = listOf(1), ingredients = listOf(5, 6, 10)),
            s(5, "Süßkartoffel und Paprika dazugeben, mit Kokosmilch ablöschen.", 2, resource = Stove, after = listOf(4), ingredients = listOf(2, 3, 7)),
            s(6, "Curry offen köcheln lassen.", 12, Passive, Stove, after = listOf(5), timer = "Curry"),
            s(7, "Zucchini zugeben und weiter köcheln lassen.", 5, Passive, Stove, after = listOf(6), ingredients = listOf(4), timer = "Zucchini"),
            s(8, "Mit Limettensaft und Salz abschmecken, mit Koriander und Reis servieren.", 2, after = listOf(3, 7), ingredients = listOf(8, 9, 11)),
        ),
        source = example,
    )

    val all = listOf(salmon, aglio, curry).map { it.copy(saved = true) }

    /**
     * Mitgelieferte Bilder (Titel → Pfad in `assets/`), eigene Illustrationen ohne fremde Rechte; Herkunft in
     * `docs/RECIPES.md`. Über den Titel, damit auch schon gespeicherte Beispielrezepte sie bekommen.
     */
    val images = mapOf(
        salmon.title to "recipes/sample_lachs.webp",
        aglio.title to "recipes/sample_aglio.webp",
        curry.title to "recipes/sample_curry.webp",
    )
}
