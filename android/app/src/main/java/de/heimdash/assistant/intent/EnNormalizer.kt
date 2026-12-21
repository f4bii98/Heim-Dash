package de.heimdash.assistant.intent

/**
 * Englisches Gegenstück zu [Normalizer]: klein, Apostrophe weg („what's“ → `whats`), Zahlwörter als Ziffern,
 * Füllwörter weg, Synonyme vereinheitlicht. „Please turn the living room lights on to fifty percent“ wird zu
 * `living room light on to 50 percent`. Lichtwörter werden zu `light`, damit „Desk Lamp“ und „desk light“ gleich sind.
 */
object EnNormalizer {

    /** Für gesprochene Befehle: zusätzlich Füllwörter entfernen. */
    fun command(text: String): List<String> = words(text).let { w ->
        // „switch on the light“: das Verb fällt weg, das Gerät „Kitchen Switch“ bleibt.
        w.filterIndexed { i, word -> word != "switch" || w.getOrNull(i + 1) !in setOf("on", "off") }
    }.filter { it !in Fillers }

    /** Für Namen von Räumen, Geräten und Szenen: nur vereinheitlichen, nichts weglassen. */
    fun name(text: String): List<String> = words(text)

    private fun words(text: String): List<String> {
        val cleaned = Normalizer.fold(text.lowercase())
            .replace(Regex("[’'`]"), "")
            .replace(Regex("(\\d)[,.](\\d)"), "$1.$2")
            .replace("%", " percent ")
            .replace(Regex("[^a-z0-9. ]"), " ")
            .replace(Regex("(?<!\\d)\\.|\\.(?!\\d)"), " ")
        val raw = cleaned.split(' ').filter { it.isNotEmpty() }.map { Synonyms[it] ?: it }
        return numbers(raw)
    }

    /** Fasst Zahlwörter zusammen: `twenty five` → `25`, `one hundred` → `100`, `thirty` → `30`. */
    private fun numbers(words: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val (value, used) = number(words, i)
            if (value != null) { out += value; i += used } else { out += words[i]; i++ }
        }
        return out
    }

    /** Einzelnes Zahlwort („five“, „12“) als Ziffernfolge; `null`, wenn es keine Zahl ist. */
    internal fun number(word: String): String? = number(listOf(word), 0).first

    private fun number(words: List<String>, at: Int): Pair<String?, Int> {
        val w = words[at]
        if (w.matches(Regex("\\d+(\\.\\d+)?"))) return w to 1
        var total = 0
        var used = 0
        var i = at
        // „one hundred twenty five“, „a hundred“ (nur mit hundred)
        Units[w]?.takeIf { words.getOrNull(at + 1) == "hundred" }?.let { total = it * 100; used = 2; i = at + 2 }
        if (used == 0 && w == "hundred") { total = 100; used = 1; i = at + 1 }
        if (used > 0) {
            if (words.getOrNull(i) == "and" && (Tens[words.getOrNull(i + 1)] != null || Units[words.getOrNull(i + 1)] != null)) i++
        }
        val tens = Tens[words.getOrNull(i)]
        if (tens != null) {
            total += tens; used = i + 1 - at
            Units[words.getOrNull(i + 1)]?.takeIf { it in 1..9 }?.let { total += it; used = i + 2 - at }
            return total.toString() to used
        }
        val unit = Units[words.getOrNull(i)]
        if (unit != null) { total += unit; return total.toString() to (i + 1 - at) }
        if (used > 0) return total.toString() to used
        return null to 0
    }

    private val Units = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val Tens = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )

    private val Synonyms = buildMap {
        for (w in listOf("lights", "lamp", "lamps", "lighting", "bulb", "bulbs", "lantern", "lanterns", "light")) put(w, "light")
        put("tv", "tv")
        put("stop", "stop"); put("stopp", "stop")
        put("percent", "percent"); put("per", "per")
        put("centigrade", "degrees"); put("celsius", "degrees"); put("degree", "degrees")
        put("seconds", "seconds"); put("second", "seconds"); put("secs", "seconds"); put("sec", "seconds")
        put("minutes", "minutes"); put("minute", "minutes"); put("mins", "minutes"); put("min", "minutes")
        put("hours", "hours"); put("hour", "hours"); put("hrs", "hours"); put("hr", "hours")
        put("cancelled", "cancel"); put("canceled", "cancel"); put("cancelling", "cancel"); put("canceling", "cancel")
        put("dimmer", "dimmer"); put("darker", "dimmer")
        put("shutter", "shutters"); put("shutters", "shutters"); put("rollershutter", "shutters"); put("rollershutters", "shutters")
        put("blind", "blinds"); put("blinds", "blinds"); put("shade", "blinds"); put("shades", "blinds")
        put("curtain", "curtains"); put("curtains", "curtains")
        put("vacuuming", "vacuum"); put("hoover", "vacuum"); put("hoovering", "vacuum")
        put("hallway", "hallway"); put("hall", "hallway")
    }

    /** Wörter, die in Befehlen nichts bedeuten. */
    private val Fillers = setOf(
        "please", "pls", "can", "could", "would", "you", "hey", "hi", "hello", "ok", "okay", "now", "just", "kindly", "the",
        "me", "us", "lets", "let", "um", "uh", "turn", "set", "make", "put", "change",
    )
}
