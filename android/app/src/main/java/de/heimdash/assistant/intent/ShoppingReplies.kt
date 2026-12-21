package de.heimdash.assistant.intent

import de.heimdash.R
import de.heimdash.assistant.tx

/** Gesprochene Antworten der Einkaufsliste in der App-Sprache (Texte in `strings_assistant.xml`). */
object ShoppingReplies {
    /** Antwort auf „Was steht auf der Einkaufsliste?“: alles bis acht Einträge, sonst die ersten sechs und wie viele noch. */
    fun read(entries: List<String>): String = entries.map { de.heimdash.data.ShoppingList.plain(it) }.distinct().let { items ->
        when {
            items.isEmpty() -> tx(R.string.assistant_shop_empty)
            items.size == 1 -> tx(R.string.assistant_shop_only, items[0])
            items.size <= 8 -> tx(R.string.assistant_shop_list, items.dropLast(1).joinToString(", "), items.last())
            else -> tx(R.string.assistant_shop_many, items.size, items.take(6).joinToString(", "))
        }
    }

    /** Antwort auf „Zeig die Einkaufsliste“: kurz, die Liste ist ja zu sehen. */
    fun show(count: Int): String = when (count) {
        0 -> tx(R.string.assistant_shop_empty)
        1 -> tx(R.string.assistant_shop_show_one)
        else -> tx(R.string.assistant_shop_show_many, count)
    }

    /** „Milch“ steht … / „Milch, Eier und Butter“ stehen auf der Einkaufsliste. */
    fun added(items: List<String>): String =
        if (items.size == 1) tx(R.string.assistant_shop_added_one, items[0])
        else tx(R.string.assistant_shop_added_many, items.dropLast(1).joinToString(", "), items.last())
}
