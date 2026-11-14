package de.heimdash.assistant.ai

import de.heimdash.assistant.AnswerApp
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.minutesLabel

/**
 * Inhalt, den ein Werkzeug neben der gesprochenen Antwort als Karte in die Sprachblase legt. Die Blase rendert
 * jede Art mit einer festen Vorlage; die KI liefert nur Daten (siehe docs/AI-VIEWS.md).
 */
sealed interface AnswerCard {
    /** Kurztitel, falls die KI keinen Satz dazu sagt und nur das Ergebnis stehen bleibt. */
    val label: String

    /** Ein Rezept, das die Rezepte-App gerade geöffnet hat. Antippen holt es nach vorn. */
    data class Recipe(
        val recipeId: String,
        val title: String,
        val minutes: Int,
        val ingredientCount: Int,
        val servings: Int,
        val imageFile: String? = null,
        val imageUrl: String? = null,
        val sourceUrl: String? = null,
        val sourceName: String? = null,
    ) : AnswerCard {
        override val label get() = title
    }

    /** Die App zum Thema der Antwort (Wetter, Timer, Kalender …), die hinter der Blase aufgegangen ist. */
    data class App(val app: AnswerApp) : AnswerCard {
        override val label get() = app.label
    }
}

/** Von der Oberfläche gesetzt: holt eine App aus einer Antwort-Karte nach vorn. */
object AnswerCardActions {
    var openApp: (AnswerApp) -> Unit = {}
}

/** Kennzahlen unter dem Titel der Rezept-Karte: „25 min · 8 Zutaten · 2 Portionen“. */
fun AnswerCard.Recipe.facts(): String = listOfNotNull(
    minutes.takeIf { it > 0 }?.let(::minutesLabel),
    ingredientCount.takeIf { it > 0 }?.let { if (it == 1) "1 Zutat" else "$it Zutaten" },
    servings.takeIf { it > 0 }?.let { if (it == 1) "1 Portion" else "$it Portionen" },
).joinToString(" · ")

/**
 * Tipp auf eine Karte in der Sprachblase: holt den Inhalt nach vorn. Liefert `false`, wenn es nichts mehr zu
 * öffnen gibt (Rezept inzwischen verworfen); dann bleibt nur die Blase zu schließen.
 */
fun AnswerCard.open(hub: RecipeHub = RecipeHub): Boolean = when (this) {
    is AnswerCard.Recipe -> hub.reveal(recipeId).also { if (it) hub.open() }
    is AnswerCard.App -> {
        AnswerCardActions.openApp(app)
        true
    }
}
