package de.heimdash.data.recipes

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Speicherformat (JSON) für Rezepte; tolerant beim Lesen, damit alte Stände nach Updates weiter laden. */
object RecipeCodec {
    fun encode(r: Recipe): JSONObject = JSONObject()
        .put("id", r.id).put("title", r.title).putOpt("summary", r.summary)
        .put("servings", r.servings).put("difficulty", r.difficulty).put("tags", JSONArray(r.tags))
        .put("ingredients", JSONArray(r.ingredients.map { i ->
            JSONObject().put("id", i.id).put("name", i.name).putOpt("amount", i.amount).putOpt("unit", i.unit)
                .putOpt("group", i.group).putOpt("note", i.note)
        }))
        .put("steps", JSONArray(r.steps.map { s ->
            JSONObject().put("id", s.id).put("text", s.text).put("minutes", s.minutes)
                .put("attention", s.attention.name).putOpt("resource", s.resource?.key)
                .put("after", JSONArray(s.after)).put("ingredients", JSONArray(s.ingredients))
                .apply { s.timer?.let { put("timer", JSONObject().put("name", it.name).put("seconds", it.seconds)) } }
        }))
        .put("source", JSONObject().put("kind", r.source.kind.name).putOpt("url", r.source.url).putOpt("name", r.source.name))
        .putOpt("imageUrl", r.imageUrl).putOpt("imageFile", r.imageFile).put("imageGenerated", r.imageGenerated)
        .putOpt("notes", r.notes).putOpt("rating", r.rating).putOpt("lastCooked", r.lastCooked?.toString())
        .put("cookedCount", r.cookedCount).put("saved", r.saved).put("favorite", r.favorite)

    fun decode(o: JSONObject): Recipe = Recipe(
        id = o.getString("id"),
        title = o.getString("title"),
        summary = o.str("summary"),
        servings = o.optInt("servings", 2),
        difficulty = o.optInt("difficulty", 1),
        tags = o.optJSONArray("tags").strings(),
        ingredients = o.optJSONArray("ingredients").objects().map { i ->
            Ingredient(i.getString("id"), i.getString("name"), i.num("amount"), i.str("unit"), i.str("group"), i.str("note"))
        },
        steps = o.optJSONArray("steps").objects().map { s ->
            Step(
                id = s.getString("id"), text = s.getString("text"), minutes = s.optInt("minutes"),
                attention = runCatching { Attention.valueOf(s.optString("attention")) }.getOrDefault(Attention.Active),
                resource = Resource.of(s.str("resource")),
                after = s.optJSONArray("after").strings(),
                timer = s.optJSONObject("timer")?.let { StepTimer(it.getString("name"), it.getInt("seconds")) },
                ingredients = s.optJSONArray("ingredients").strings(),
            )
        },
        source = o.optJSONObject("source")?.let {
            RecipeSource(runCatching { SourceKind.valueOf(it.optString("kind")) }.getOrDefault(SourceKind.Ai), it.str("url"), it.str("name"))
        } ?: RecipeSource(SourceKind.Ai),
        imageUrl = o.str("imageUrl"),
        imageFile = o.str("imageFile"),
        imageGenerated = o.optBoolean("imageGenerated"),
        notes = o.str("notes"),
        rating = if (o.has("rating") && !o.isNull("rating")) o.getInt("rating") else null,
        lastCooked = o.str("lastCooked")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        cookedCount = o.optInt("cookedCount"),
        saved = o.optBoolean("saved"),
        favorite = o.optBoolean("favorite"),
    )
}

/** Ergebnis beim Einlesen eines Rezepts von der KI. */
sealed interface RecipeParse {
    data class Ok(val recipe: Recipe, val notes: List<String> = emptyList()) : RecipeParse
    data class Bad(val problems: List<String>) : RecipeParse
}

/**
 * Liest ein Rezept, wie die KI es über `recipe_show` schickt. Zutaten und Schritte werden dort per Nummer
 * (ab 1) verknüpft; hier werden daraus feste IDs. Fehlt `after`, hängt ein Schritt am vorherigen. Kleinigkeiten
 * (unbekannte Nummern, Ausreißer) werden still bereinigt, echte Fehler gehen an die KI zurück.
 */
object AiRecipeReader {
    fun read(o: JSONObject, id: String): RecipeParse {
        val problems = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val title = o.optString("title").trim()
        if (title.isEmpty()) problems += "title fehlt"
        val rawIngredients = o.optJSONArray("ingredients").objects()
        val rawSteps = o.optJSONArray("steps").objects()
        if (rawIngredients.isEmpty()) problems += "ingredients ist leer"
        if (rawSteps.isEmpty()) problems += "steps ist leer"
        if (problems.isNotEmpty()) return RecipeParse.Bad(problems)

        val ingredients = rawIngredients.mapIndexedNotNull { i, x ->
            val name = x.optString("name").trim()
            if (name.isEmpty()) null
            else Ingredient(
                "i${i + 1}", name,
                amount = x.num("amount")?.takeIf { it > 0 && it < 100_000 },
                unit = x.str("unit")?.trim()?.takeIf { it.isNotEmpty() },
                group = x.str("group")?.trim()?.takeIf { it.isNotEmpty() },
                note = x.str("note")?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        val ingredientIds = ingredients.map { it.id }.toSet()
        val steps = rawSteps.mapIndexed { i, x ->
            val number = i + 1
            val text = x.optString("text").trim()
            if (text.isEmpty()) problems += "Schritt $number ohne text"
            val minutes = x.optInt("minutes", -1).let { if (it < 0) { notes += "Schritt $number ohne minutes, 5 angenommen"; 5 } else it.coerceAtMost(24 * 60) }
            val passive = x.has("active") && !x.optBoolean("active")
            val after = if (x.has("after")) x.optJSONArray("after").ints().filter { it in 1 until number }.map { "s$it" }
            else listOfNotNull(if (number > 1) "s${number - 1}" else null)
            if (x.has("after") && x.optJSONArray("after").ints().any { it >= number }) notes += "Schritt $number: after darf nur frühere Schritte nennen, spätere entfernt"
            val timerMinutes = x.num("timer_minutes")?.takeIf { it > 0 && it <= 24 * 60 }
            Step(
                id = "s$number",
                text = text,
                minutes = minutes,
                attention = if (passive) Attention.Passive else Attention.Active,
                resource = Resource.of(x.str("resource")),
                after = after.distinct(),
                timer = timerMinutes?.let { StepTimer(x.str("timer_name")?.trim()?.takeIf { n -> n.isNotEmpty() }?.take(24) ?: shortName(text), (it * 60).toInt()) }
                    ?: if (passive && minutes >= 3) StepTimer(x.str("timer_name")?.trim()?.takeIf { n -> n.isNotEmpty() }?.take(24) ?: shortName(text), minutes * 60) else null,
                ingredients = x.optJSONArray("ingredients").ints().map { "i$it" }.filter { it in ingredientIds },
            )
        }
        if (problems.isNotEmpty()) return RecipeParse.Bad(problems)
        val source = o.optString("source").lowercase()
        val url = o.str("source_url")?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        return RecipeParse.Ok(
            Recipe(
                id = id,
                title = title.take(80),
                summary = o.str("summary")?.trim()?.take(200),
                servings = o.optInt("servings", 2).coerceIn(1, 20),
                difficulty = o.optInt("difficulty", 2).coerceIn(1, 3),
                tags = o.optJSONArray("tags").strings().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().take(8),
                ingredients = ingredients,
                steps = steps,
                source = when {
                    source == "web" || url != null -> RecipeSource(SourceKind.Web, url, o.str("source_name")?.trim())
                    source == "own" -> RecipeSource(SourceKind.Own)
                    else -> RecipeSource(SourceKind.Ai)
                },
                imageUrl = o.str("image_url")?.trim()?.takeIf { it.startsWith("https://") },
            ),
            notes,
        )
    }

    /** Erstes Hauptwort als Timer-Name: „Kartoffeln im Ofen backen“ → „Kartoffeln“. */
    internal fun shortName(text: String): String {
        val skip = setOf("den", "die", "das", "der", "dem", "im", "in", "auf", "mit", "und", "bei", "zum", "zur")
        return text.split(' ', ',', '.').map { it.trim() }.firstOrNull { it.length > 2 && it.first().isUpperCase() && it.lowercase() !in skip }?.take(24)
            ?: text.split(' ').firstOrNull { it.length > 2 }?.replaceFirstChar { it.uppercase() }?.take(24) ?: "Kochen"
    }
}

internal fun JSONObject.str(key: String): String? = if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotEmpty() } else null
internal fun JSONObject.num(key: String): Double? = if (has(key) && !isNull(key)) optDouble(key).takeIf { !it.isNaN() } else null
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }
internal fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else (0 until length()).mapNotNull { i ->
    val v = opt(i)
    when (v) {
        is Number -> v.toInt()
        is String -> v.trim().removePrefix("s").removePrefix("i").toIntOrNull()
        else -> null
    }
}
internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
