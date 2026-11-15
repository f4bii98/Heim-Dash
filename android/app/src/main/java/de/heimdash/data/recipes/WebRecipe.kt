package de.heimdash.data.recipes

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Macht aus einer Rezeptseite ohne KI ein [Recipe]: Fast alle Rezeptseiten (Chefkoch, BBC Good Food, Lecker,
 * Kitchen Stories …) tragen ein schema.org-`Recipe` als JSON-LD im HTML. Daraus kommen Titel, Bild, Portionen,
 * Zutaten und Schritte; Zeiten, Herd/Ofen und Timer schätzt die App aus dem Schritttext. Fehlt das JSON-LD, ist das
 * Ergebnis `null`, dann muss die KI den Seitentext lesen.
 */
object WebRecipe {
    /** [blocks]: Inhalte aller `<script type="application/ld+json">` der Seite. */
    fun read(blocks: List<String>, url: String, id: String): Recipe? {
        val node = blocks.asSequence().mapNotNull { parse(it) }.flatMap { nodes(it) }.firstOrNull { isRecipe(it) } ?: return null
        val title = text(node.opt("name"))?.take(80) ?: return null
        val ingredients = strings(node.opt("recipeIngredient") ?: node.opt("ingredients"))
            .map { clean(it) }.filter { it.isNotEmpty() }
            .mapIndexed { i, line -> ingredient("i${i + 1}", line) }
        val texts = instructions(node.opt("recipeInstructions")).map { clean(it) }.filter { it.isNotEmpty() }
        if (ingredients.isEmpty() || texts.isEmpty()) return null
        val steps = texts.mapIndexed { i, t -> step("s${i + 1}", t, if (i > 0) "s$i" else null) }
        return Recipe(
            id = id,
            title = title,
            summary = text(node.opt("description"))?.let { clean(it) }?.take(200)?.takeIf { it.isNotEmpty() },
            servings = servings(node.opt("recipeYield")) ?: 2,
            difficulty = when {
                steps.size <= 4 && ingredients.size <= 8 -> 1
                steps.size >= 10 || ingredients.size >= 16 -> 3
                else -> 2
            },
            tags = (strings(node.opt("recipeCategory")) + strings(node.opt("recipeCuisine")) + strings(node.opt("keywords")).flatMap { it.split(',') })
                .map { it.trim().lowercase() }.filter { it.isNotEmpty() && it.length <= 24 }.distinct().take(6),
            ingredients = ingredients,
            steps = steps,
            source = RecipeSource(SourceKind.Web, url, publisher(node) ?: hostOf(url)),
            imageUrl = image(node.opt("image"))?.takeIf { it.startsWith("https://") },
        )
    }

    /** „200 g Mehl“, „1 EL Öl“, „½ Zwiebel, fein gehackt“, „2 onions, finely chopped“. */
    internal fun ingredient(id: String, line: String): Ingredient {
        val m = Line.matchEntire(line.trim())
        if (m == null) return Ingredient(id, line.trim().replaceFirstChar { it.uppercase() })
        val amount = m.groupValues[1].takeIf { it.isNotBlank() }?.let { amount(it) }
        val unit = m.groupValues[2].takeIf { it.isNotBlank() }?.trim()
        val rest = m.groupValues[3].trim().removePrefix("of ").trim()
        val name = rest.substringBefore(',').trim().ifEmpty { rest }
        val note = rest.substringAfter(',', "").trim().takeIf { it.isNotEmpty() }
        return Ingredient(id, name.replaceFirstChar { it.uppercase() }, amount = amount, unit = unit, note = note)
    }

    /** Ein Schritt mit geschätzter Dauer: die längste Zeitangabe im Text, sonst wenige Minuten je nach Länge. */
    internal fun step(id: String, text: String, after: String?): Step {
        val times = StepTimes.find(text)
        val longest = times.maxOfOrNull { it.seconds }
        val lower = text.lowercase()
        val passive = longest != null && longest >= 180 && Passive.any { it in lower }
        val resource = when {
            Oven.any { it in lower } -> Resource.Oven
            Stove.any { it in lower } -> Resource.Stove
            Fridge.any { it in lower } -> Resource.Fridge
            else -> null
        }
        val minutes = longest?.let { (it + 59) / 60 } ?: (text.length / 90 + 2).coerceIn(2, 8)
        return Step(
            id = id,
            text = text,
            minutes = minutes.coerceIn(1, 24 * 60),
            attention = if (passive) Attention.Passive else Attention.Active,
            resource = resource,
            after = listOfNotNull(after),
            timer = if (passive && longest != null) StepTimer(AiRecipeReader.shortName(text), longest) else null,
        )
    }

    private fun parse(block: String): Any? = runCatching { JSONTokener(block.trim()).nextValue() }.getOrNull()

    /** Alle Objekte, auch in Arrays und `@graph`. */
    private fun nodes(value: Any?): Sequence<JSONObject> = when (value) {
        is JSONArray -> (0 until value.length()).asSequence().flatMap { nodes(value.opt(it)) }
        is JSONObject -> sequenceOf(value) + nodes(value.opt("@graph"))
        else -> emptySequence()
    }

    private fun isRecipe(o: JSONObject): Boolean = when (val type = o.opt("@type")) {
        is String -> type.equals("Recipe", true) || type.endsWith("/Recipe")
        is JSONArray -> (0 until type.length()).any { type.optString(it).equals("Recipe", true) }
        else -> false
    }

    /** Anweisungen: Text, Liste von Texten, HowToStep oder HowToSection mit Schritten darin. */
    private fun instructions(value: Any?): List<String> = when (value) {
        is String -> value.split(Regex("\\r?\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        is JSONArray -> (0 until value.length()).flatMap { instructions(value.opt(it)) }
        is JSONObject -> when {
            value.has("itemListElement") -> instructions(value.opt("itemListElement"))
            else -> listOfNotNull(text(value.opt("text")) ?: text(value.opt("name")))
        }
        else -> emptyList()
    }

    private fun servings(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> Regex("\\d+").find(value)?.value?.toIntOrNull()
        is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { servings(value.opt(it)) }
        else -> null
    }?.takeIf { it in 1..40 }?.coerceAtMost(20)

    private fun image(value: Any?): String? = when (value) {
        is String -> value
        is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { image(value.opt(it)) }
        is JSONObject -> text(value.opt("url")) ?: text(value.opt("contentUrl"))
        else -> null
    }

    private fun publisher(o: JSONObject): String? =
        (o.optJSONObject("publisher")?.let { text(it.opt("name")) })
            ?: (o.opt("author") as? JSONObject)?.let { text(it.opt("name")) }
            ?: (o.opt("author") as? JSONArray)?.optJSONObject(0)?.let { text(it.opt("name")) }

    private fun text(value: Any?): String? = (value as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private fun strings(value: Any?): List<String> = when (value) {
        is String -> listOf(value)
        is JSONArray -> (0 until value.length()).mapNotNull { (value.opt(it) as? String) ?: (value.opt(it) as? JSONObject)?.let { o -> text(o.opt("name")) } }
        else -> emptyList()
    }

    /** HTML-Reste und Entitäten weg, Leerraum zusammen. */
    internal fun clean(text: String): String = text
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&frac12;", "½").replace("&frac14;", "¼").replace("&frac34;", "¾")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }
        .replace(Regex("\\s+"), " ").trim()

    private fun amount(raw: String): Double? {
        val first = raw.trim().split(Regex("\\s*(?:-|–|bis|to)\\s*")).first().trim()
        Fractions[first]?.let { return it }
        // „1 ½“, „1½“
        Regex("^(\\d+)\\s*([½¼¾⅓⅔])$").matchEntire(first)?.let { m -> return m.groupValues[1].toDouble() + (Fractions[m.groupValues[2]] ?: 0.0) }
        Regex("^(\\d+)/(\\d+)$").matchEntire(first)?.let { m -> return m.groupValues[1].toDouble() / m.groupValues[2].toDouble().coerceAtLeast(1.0) }
        return first.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 100_000 }
    }

    private val Fractions = mapOf("½" to 0.5, "¼" to 0.25, "¾" to 0.75, "⅓" to 1.0 / 3, "⅔" to 2.0 / 3)
    private const val Number = "(?:\\d+(?:[.,]\\d+)?(?:\\s*[½¼¾⅓⅔])?|\\d+/\\d+|[½¼¾⅓⅔])"
    private const val Units =
        "kg|g|mg|ml|l|cl|dl|EL|TL|el|tl|Gramm|Kilogramm|Liter|Milliliter|Esslöffel|Teelöffel|Prisen?|Pck\\.?|Päckchen|Packung(?:en)?|Stück|Stk\\.?|Bund|Zehen?|Dosen?|Becher|Tassen?|" +
            "Msp\\.?|Scheiben?|Handvoll|Zweige?|Blätter|Blatt|Würfel|Gläser|Glas|Spritzer|Schuss|" +
            "tbsp|tsp|tablespoons?|teaspoons?|cups?|oz|lb|lbs|cloves?|cans?|tins?|pinch(?:es)?|handfuls?|bunch(?:es)?|sprigs?|slices?"
    private val Line = Regex("^($Number(?:\\s*(?:-|–|bis|to)\\s*$Number)?)?\\s*(?:($Units)(?![\\p{L}])\\.?)?\\s*(.+)$")

    private val Passive = listOf(
        "backen", "köcheln", "garen", "ruhen", "ziehen lassen", "kochen lassen", "schmoren", "marinieren", "gehen lassen", "abkühlen",
        "simmer", "bake", "roast", "rest", "marinate", "chill", "leave to", "cook for", "boil for",
    )
    private val Oven = listOf("ofen", "backofen", "backen", "oven", "bake", "roast")
    private val Stove = listOf("pfanne", "topf", "anbraten", "braten", "köcheln", "kochen", "pan", "pot", "fry", "simmer", "boil", "saucepan", "wok")
    private val Fridge = listOf("kühlschrank", "fridge", "chill", "refrigerat")
}
