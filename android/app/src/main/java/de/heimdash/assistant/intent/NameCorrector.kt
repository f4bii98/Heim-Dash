package de.heimdash.assistant.intent

import de.heimdash.assistant.wake.similarity

/**
 * Bessert verhörte Namen aus dem Haus-Katalog im erkannten Text aus, bevor er verstanden wird: „Wiki
 * Schreibtischlampe“ → „Vickys Schreibtischlampe“, „Flureingang“ → „Flur Eingang“, „Mundlampe“ → „Mondlampe“.
 * Bewusst vorsichtig: nur Namen ab [MinLetters] Buchstaben, gleicher Anfangslaut, Zahlen müssen genau stimmen, und
 * ein Wortlaut, der schon ein anderer Name ist, bleibt stehen. Lieber einen Fehler stehen lassen als einen erfinden.
 */
object NameCorrector {
    fun correct(text: String, catalog: Catalog): String {
        val names = (catalog.rooms.flatMap { listOf(it.name) + it.aliases } +
            catalog.devices.flatMap { listOf(it.name) + it.aliases } +
            catalog.scenes.flatMap { listOf(it.name) + it.aliases })
            .map { it.trim() }.filter { key(it).length >= MinLetters }.distinct()
        if (names.isEmpty()) return text
        val known = names.map(::key).toSet()
        // Wörter mit Merker, ob sie schon zu einem ausgebesserten Namen gehören.
        var words = Regex("\\S+").findAll(text).map { it.value to false }.toMutableList()
        // Lange Namen zuerst, damit „Küche Licht Decke“ nicht von „Küche“ zerlegt wird.
        for (name in names.sortedByDescending { key(it).length }) {
            val spoken = words.joinToString(" ") { bare(it.first).lowercase() }
            if (" $spoken ".contains(" ${name.lowercase()} ")) continue
            val target = key(name)
            val size = name.split(Regex("\\s+")).size
            var best: Triple<Int, Int, Double>? = null
            for (k in maxOf(1, size - 1)..size + 1) {
                for (start in 0..words.size - k) {
                    val window = words.subList(start, start + k)
                    if (window.any { it.second }) continue
                    val heard = key(window.joinToString("") { it.first })
                    if (heard.isEmpty() || (heard in known && heard != target)) continue
                    // Steckt im Fenster schon ein anderer vollständiger Name, wird er nicht zu einem längeren
                    // „ergänzt“: „vom Schlafzimmer“ bleibt das Schlafzimmer und wird nicht zum „Flur Schlafzimmer“.
                    if (containsOtherName(window.map { it.first }, known, target)) continue
                    if (digits(heard) != digits(target) || sound(heard.first()) != sound(target.first())) continue
                    val score = similarity(heard, target) + if (k == size) Tiny else 0.0
                    if (score >= threshold(target) && (best == null || score > best.third)) best = Triple(start, k, score)
                }
            }
            val (start, k, _) = best ?: continue
            val replaced = leading(words[start].first) + name + trailing(words[start + k - 1].first)
            words = (words.subList(0, start) + (replaced to true) + words.subList(start + k, words.size)).toMutableList()
        }
        return words.joinToString(" ") { it.first }
    }

    private fun containsOtherName(tokens: List<String>, known: Set<String>, target: String): Boolean {
        for (a in tokens.indices) for (b in a until tokens.size) {
            if (a == 0 && b == tokens.size - 1) continue
            val part = key(tokens.subList(a, b + 1).joinToString(""))
            if (part.length >= MinLetters && part in known && part != target) return true
        }
        return false
    }

    /** Nur Buchstaben und Ziffern, klein, Umlaute ausgeschrieben; Leerzeichen zählen nicht („Flureingang“ = „Flur Eingang“). */
    private fun key(text: String) = Normalizer.fold(text.lowercase()).filter { it.isLetterOrDigit() }

    private fun bare(token: String) = token.trim { !it.isLetterOrDigit() }
    private fun leading(token: String) = token.takeWhile { !it.isLetterOrDigit() }
    private fun trailing(token: String) = token.takeLastWhile { !it.isLetterOrDigit() }
    private fun digits(text: String) = text.filter { it.isDigit() }

    /** Lange Namen vertragen mehr Abweichung, weil ein Treffer dort kaum Zufall ist. */
    private fun threshold(target: String) = if (target.length >= 15) 0.75 else 0.8

    /** Lautklasse des Anfangsbuchstabens nach der Kölner Phonetik: „w“ und „v“ klingen gleich, „k“ und „c“ auch. */
    private fun sound(c: Char) = when (c) {
        'a', 'e', 'i', 'o', 'u', 'y', 'j', 'h' -> 0
        'b', 'p' -> 1
        'd', 't' -> 2
        'f', 'v', 'w' -> 3
        'c', 'g', 'k', 'q', 'x' -> 4
        'l' -> 5
        'm', 'n' -> 6
        'r' -> 7
        's', 'z' -> 8
        else -> c.code
    }

    /** Bei Gleichstand gewinnt das Fenster mit so vielen Wörtern, wie der Name hat. */
    private const val Tiny = 0.001
    private const val MinLetters = 8
}
