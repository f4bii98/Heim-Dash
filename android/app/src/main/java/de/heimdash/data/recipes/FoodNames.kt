package de.heimdash.data.recipes

import de.heimdash.assistant.intent.Normalizer

/** Lebensmittelnamen vergleichen, großzügig: für „Wie viel Mehl?“ im Kochmodus und genannte Zutaten. */
object FoodNames {
    /**
     * Passt [have] (etwas, das da ist oder gefragt wird) zu der Zutat [ingredientName]? „Kartoffeln festkochend“
     * passt zu „Kartoffeln“, „Lachs Filet“ zu „Lachsfilet“, „Hähnchen“ zu „Hähnchenbrust“, aber „Milch“ nicht zu
     * „Kokosmilch“.
     */
    fun matches(have: String, ingredientName: String): Boolean {
        val item = squash(have)
        val wanted = words(ingredientName)
        if (wanted.isEmpty() || item.isEmpty()) return false
        if (item.contains(squash(ingredientName))) return true
        return wanted.any { w -> w.length >= 4 && item.contains(stem(w)) } ||
            // Nur am Wortanfang: „Hähnchen“ passt zu „Hähnchenbrust“, „Milch“ nicht zu „Kokosmilch“.
            words(have).any { w -> w.length >= 5 && words(ingredientName).any { it.startsWith(stem(w)) } }
    }

    private fun words(text: String) = Normalizer.fold(text.lowercase()).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && !it.any(Char::isDigit) && it !in Filler }
    private fun squash(text: String) = Normalizer.fold(text.lowercase()).filter { it.isLetter() }
    private fun stem(word: String) = word.removeSuffix("en").removeSuffix("n").removeSuffix("e").removeSuffix("s").let { if (it.length >= 4) it else word }

    private val Filler = setOf("und", "mit", "fuer", "bio", "frisch", "frische", "frischer", "grosse", "kleine", "stueck", "packung", "gramm")
}
