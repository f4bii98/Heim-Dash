package de.heimdash.data.recipes

import org.json.JSONObject

/** Woher eine Idee auf dem Moodboard stammt. */
enum class IdeaOrigin(val key: String, val label: String) {
    Saved("saved", "Meine Rezepte"),
    Web("web", "Aus dem Netz"),
    New("new", "Neue Idee"),
}

/**
 * Eine Karte auf dem Moodboard: nur das, was man zum Aussuchen braucht. Das vollständige Rezept entsteht erst,
 * wenn man sich entscheidet.
 */
data class IdeaCard(
    val id: String,
    val title: String,
    val summary: String? = null,
    val minutes: Int? = null,
    val activeMinutes: Int? = null,
    val difficulty: Int = 2,
    val ingredientCount: Int? = null,
    /** Hauptzutaten, um sie mit dem Vorrat abzugleichen. */
    val mainIngredients: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val origin: IdeaOrigin = IdeaOrigin.New,
    /** Bei [IdeaOrigin.Saved]: das gespeicherte Rezept. */
    val savedId: String? = null,
    val sourceUrl: String? = null,
    val imageUrl: String? = null,
    /** Datei eines erzeugten oder geladenen Bilds. */
    val imageFile: String? = null,
    val imageGenerated: Boolean = false,
    /** Kurze englische Bildbeschreibung für ein Symbolbild. */
    val imagePrompt: String? = null,
)

object IdeaReader {
    /** Liest eine Karte der KI; `null`, wenn kein Titel da ist. Gespeicherte Rezepte ergänzen fehlende Werte. */
    fun read(o: JSONObject, id: String, saved: (String) -> Recipe?): IdeaCard? {
        val savedRecipe = o.str("saved_id")?.let(saved)
        val title = o.optString("title").trim().ifEmpty { savedRecipe?.title.orEmpty() }
        if (title.isEmpty()) return null
        val origin = when {
            savedRecipe != null -> IdeaOrigin.Saved
            else -> IdeaOrigin.entries.firstOrNull { it.key == o.optString("origin").lowercase() }?.takeIf { it != IdeaOrigin.Saved } ?: IdeaOrigin.New
        }
        return IdeaCard(
            id = id,
            title = title.take(60),
            summary = o.str("summary")?.trim()?.take(140) ?: savedRecipe?.summary,
            minutes = o.optInt("minutes", 0).takeIf { it > 0 } ?: savedRecipe?.totalMinutes,
            activeMinutes = o.optInt("active_minutes", 0).takeIf { it > 0 } ?: savedRecipe?.activeMinutes,
            difficulty = (o.optInt("difficulty", 0).takeIf { it in 1..3 } ?: savedRecipe?.difficulty ?: 2),
            ingredientCount = o.optInt("ingredient_count", 0).takeIf { it > 0 } ?: savedRecipe?.ingredients?.size,
            mainIngredients = o.optJSONArray("main_ingredients").strings().map { it.trim() }.filter { it.isNotEmpty() }.take(8)
                .ifEmpty { savedRecipe?.ingredients?.take(6)?.map { it.name }.orEmpty() },
            tags = o.optJSONArray("tags").strings().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.take(5),
            origin = origin,
            savedId = savedRecipe?.id,
            sourceUrl = o.str("source_url")?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            imageUrl = o.str("image_url")?.trim()?.takeIf { it.startsWith("https://") } ?: savedRecipe?.imageUrl,
            imageFile = savedRecipe?.imageFile,
            imageGenerated = savedRecipe?.imageGenerated ?: false,
            imagePrompt = o.str("image_prompt")?.trim()?.take(200),
        )
    }
}
