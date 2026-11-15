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

    /**
     * Großes Bild zur Antwort, z. B. das Foto aus einem Wikipedia-Artikel. Die KI liefert eine Bild-Adresse
     * ([imageUrl]) oder eine Seite ([pageUrl]), deren Vorschaubild die Oberfläche lädt (Wikipedia-Zusammenfassung,
     * sonst `og:image`). Nur öffentliche https-Adressen; geladen wird erst beim Anzeigen (siehe `AnswerImages`).
     */
    data class Image(
        val imageUrl: String? = null,
        val pageUrl: String? = null,
        /** Was zu sehen ist; für Screenreader und als Titel, wenn die KI keinen Satz sagt. */
        val caption: String? = null,
    ) : AnswerCard {
        override val label get() = caption ?: "Bild"
        /** Kurzname der Quelle für die Pille unter dem Bild („Wikipedia“). */
        val sourceName get() = (pageUrl ?: imageUrl)?.let(::siteName)
    }
}

/**
 * Kurzer Name einer Website für die graue Quellen-Pille: „Wikipedia“ statt „de.wikipedia.org“, sonst der Host ohne
 * „www.“. `null` bei ungültigen Adressen.
 */
fun siteName(url: String): String? {
    val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
    if (host.isBlank()) return null
    KnownSites.entries.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.let { return it.value }
    return host
}

private val KnownSites = linkedMapOf(
    "wikipedia.org" to "Wikipedia",
    "wikimedia.org" to "Wikimedia",
    "wikidata.org" to "Wikidata",
    "youtube.com" to "YouTube",
    "youtu.be" to "YouTube",
    "tagesschau.de" to "tagesschau",
    "chefkoch.de" to "Chefkoch",
    "dwd.de" to "DWD",
)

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
    // Das Bild öffnet die Oberfläche selbst (Seite im Browser); hier gibt es nichts nach vorn zu holen.
    is AnswerCard.Image -> false
}
