package de.heimdash.data.recipes

import de.heimdash.assistant.intent.Normalizer
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Warengruppe mit grober Haltbarkeit ab Einkauf; nur eine Schätzung, im Vorrat änderbar. */
enum class FoodCategory(val key: String, val label: String, val days: Int) {
    Salad("salad", "Salat & Kräuter", 3),
    Vegetables("vegetables", "Gemüse", 7),
    Fruit("fruit", "Obst", 6),
    Meat("meat", "Fleisch", 2),
    Fish("fish", "Fisch", 1),
    Dairy("dairy", "Milchprodukte", 7),
    Cheese("cheese", "Käse", 14),
    Eggs("eggs", "Eier", 21),
    Bread("bread", "Brot & Backwaren", 3),
    Frozen("frozen", "Tiefkühl", 90),
    Staples("staples", "Vorrat", 180),
    Other("other", "Sonstiges", 14),
    ;

    companion object {
        fun of(key: String?): FoodCategory = entries.firstOrNull { it.key == key?.trim()?.lowercase() } ?: Other
    }
}

data class PantryItem(
    val id: String,
    val name: String,
    /** „500 g“, „2 Stück“ */
    val quantity: String? = null,
    val category: FoodCategory = FoodCategory.Other,
    val bought: LocalDate,
    val bestBefore: LocalDate,
    val store: String? = null,
) {
    fun daysLeft(today: LocalDate): Long = ChronoUnit.DAYS.between(today, bestBefore)
}

/** Wie dringend etwas weg muss. */
enum class Urgency(val label: String) { Today("Muss heute weg"), Soon("In den nächsten Tagen"), Later("Hält noch") }

object Pantry {
    fun urgency(item: PantryItem, today: LocalDate): Urgency = when (item.daysLeft(today)) {
        in Long.MIN_VALUE..0L -> Urgency.Today
        in 1L..3L -> Urgency.Soon
        else -> Urgency.Later
    }

    /**
     * Passt eine Zutat zu einem Vorratsartikel? Großzügig, weil Kassenbons abkürzen: „Speisekartoffeln festk.“ passt
     * zu „Kartoffeln“, „Lachs Filet 2x125g“ zu „Lachsfilet“.
     */
    fun matches(itemName: String, ingredientName: String): Boolean {
        val item = squash(itemName)
        val wanted = words(ingredientName)
        if (wanted.isEmpty() || item.isEmpty()) return false
        if (item.contains(squash(ingredientName))) return true
        return wanted.any { w -> w.length >= 4 && item.contains(stem(w)) } ||
            // „Hähnchen“ im Vorrat passt zu „Hähnchenbrust“, aber „Milch“ nicht zu „Kokosmilch“: nur am Wortanfang.
            words(itemName).any { w -> w.length >= 5 && words(ingredientName).any { it.startsWith(stem(w)) } }
    }

    /** Welche der [ingredients] im Vorrat sind. */
    fun available(ingredients: List<String>, items: List<PantryItem>): List<String> =
        ingredients.filter { name -> items.any { matches(it.name, name) } }

    /** Bald ablaufende Artikel zuerst. */
    fun sorted(items: List<PantryItem>): List<PantryItem> = items.sortedWith(compareBy({ it.bestBefore }, { it.name }))

    private fun words(text: String) = Normalizer.fold(text.lowercase()).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && !it.any(Char::isDigit) && it !in Filler }
    private fun squash(text: String) = Normalizer.fold(text.lowercase()).filter { it.isLetter() }
    private fun stem(word: String) = word.removeSuffix("en").removeSuffix("n").removeSuffix("e").removeSuffix("s").let { if (it.length >= 4) it else word }

    private val Filler = setOf("und", "mit", "fuer", "bio", "frisch", "frische", "frischer", "grosse", "kleine", "stueck", "packung", "gramm")
}

/** Ein Einkauf, wie die KI ihn aus einem Kassenbon liest. */
object ReceiptCodec {
    /**
     * Liest `{"store": "...", "date": "YYYY-MM-DD", "items": [{"name", "quantity", "category", "shelf_days"}]}`.
     * Pfand, Tüten und Nicht-Lebensmittel lässt die KI weg (category „non_food“ wird hier ebenfalls verworfen).
     */
    fun read(json: JSONObject, today: LocalDate, newId: () -> String): List<PantryItem> {
        val store = json.str("store")?.trim()?.take(40)
        val bought = json.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { !it.isAfter(today) && it.isAfter(today.minusDays(60)) } ?: today
        return json.optJSONArray("items").objects().mapNotNull { o ->
            val name = o.optString("name").trim()
            if (name.isEmpty() || o.optString("category") == "non_food") return@mapNotNull null
            val category = FoodCategory.of(o.str("category"))
            val days = o.optInt("shelf_days", 0).takeIf { it in 1..730 } ?: category.days
            PantryItem(newId(), name.take(60), o.str("quantity")?.trim()?.take(20), category, bought, bought.plusDays(days.toLong()), store)
        }
    }

    fun encode(items: List<PantryItem>): JSONArray = JSONArray(items.map { i ->
        JSONObject().put("id", i.id).put("name", i.name).putOpt("quantity", i.quantity).put("category", i.category.key)
            .put("bought", i.bought.toString()).put("bestBefore", i.bestBefore.toString()).putOpt("store", i.store)
    })

    fun decode(array: JSONArray?): List<PantryItem> = array.objects().mapNotNull { o ->
        runCatching {
            PantryItem(o.getString("id"), o.getString("name"), o.str("quantity"), FoodCategory.of(o.str("category")),
                LocalDate.parse(o.getString("bought")), LocalDate.parse(o.getString("bestBefore")), o.str("store"))
        }.getOrNull()
    }
}
