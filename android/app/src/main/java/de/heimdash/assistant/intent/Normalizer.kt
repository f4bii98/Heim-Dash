package de.heimdash.assistant.intent

/**
 * Bereitet erkannten Text und Gerätenamen gleich auf, damit sie Wort für Wort vergleichbar sind:
 * klein, Umlaute ausgeschrieben, Zahlwörter als Ziffern, Füllwörter weg, Synonyme vereinheitlicht.
 * „Mach bitte das Wohnzimmerlicht auf fünfzig Prozent“ wird zu `wohnzimmer licht auf 50 prozent`.
 */
object Normalizer {

    /** Für gesprochene Befehle: zusätzlich Füllwörter und Befehlsverben entfernen. */
    fun command(text: String): List<String> = words(text).filter { it !in Fillers }.let(::trailingParticle)

    /** Für Namen von Räumen, Geräten und Szenen: nur vereinheitlichen, nichts weglassen. */
    fun name(text: String): List<String> = words(text)

    private fun words(text: String): List<String> {
        val cleaned = fold(text.lowercase())
            .replace(Regex("(\\d)[,.](\\d)"), "$1.$2")
            .replace("%", " prozent ")
            .replace(Regex("[^a-z0-9. ]"), " ")
            .replace(Regex("(?<!\\d)\\.|\\.(?!\\d)"), " ")
        return cleaned.split(' ').filter { it.isNotEmpty() }.flatMap(::word)
    }

    private fun word(raw: String): List<String> {
        Synonyms[raw]?.let { return listOf(it) }
        number(raw)?.let { return listOf(it) }
        // „Wohnzimmerlicht“, „Stehlampe“ → `wohnzimmer licht`, `steh licht`
        for (suffix in LightWords) {
            if (raw.length > suffix.length + 2 && raw.endsWith(suffix)) {
                val head = raw.removeSuffix(suffix).removeSuffix("n").ifEmpty { return listOf("licht") }
                return listOf(head, "licht")
            }
        }
        return listOf(raw)
    }

    /** „Schalt das Licht ein“: ein `ein` am Ende oder vor einer Ortsangabe heißt „an“, sonst ist es ein Artikel. */
    private fun trailingParticle(words: List<String>): List<String> = words.mapIndexed { i, w ->
        if (w == "ein" && (i == words.lastIndex || words[i + 1] in Places)) "an" else w
    }

    /** Zahlwort oder Bruch als Ziffern; `null`, wenn es keins ist. Artikel wie „ein“ bleiben Wörter. */
    internal fun number(word: String): String? {
        if (word.matches(Regex("\\d+(\\.\\d+)?"))) return word
        Fractions[word]?.let { return it }
        // „zweieinhalb“, „dreiviertel“ wird beim Timer behandelt
        if (word.endsWith("einhalb")) integer(word.removeSuffix("einhalb"))?.let { return "$it.5" }
        return integer(word)?.toString()
    }

    private fun integer(word: String): Int? {
        if (word.isEmpty()) return null
        Units[word]?.let { return it }
        Tens[word]?.let { return it }
        if (word.startsWith("hundert")) return 100 + (word.removePrefix("hundert").takeIf { it.isNotEmpty() }?.let { integer(it) ?: return null } ?: 0)
        if (word.startsWith("einhundert")) return integer(word.removePrefix("ein"))
        val und = word.indexOf("und")
        if (und > 0) {
            val unit = Units[word.substring(0, und).let { if (it == "ein") "eins" else it }] ?: return null
            val ten = Tens[word.substring(und + 3)] ?: return null
            if (unit in 1..9) return ten + unit
        }
        return null
    }

    fun fold(text: String): String = text
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")

    private val Units = mapOf(
        "null" to 0, "eins" to 1, "zwei" to 2, "zwo" to 2, "drei" to 3, "vier" to 4, "fuenf" to 5, "sechs" to 6,
        "sieben" to 7, "acht" to 8, "neun" to 9, "zehn" to 10, "elf" to 11, "zwoelf" to 12, "dreizehn" to 13,
        "vierzehn" to 14, "fuenfzehn" to 15, "sechzehn" to 16, "siebzehn" to 17, "achtzehn" to 18, "neunzehn" to 19,
    )
    private val Tens = mapOf(
        "zwanzig" to 20, "dreissig" to 30, "vierzig" to 40, "fuenfzig" to 50, "sechzig" to 60,
        "siebzig" to 70, "achtzig" to 80, "neunzig" to 90,
    )
    private val Fractions = mapOf("eineinhalb" to "1.5", "anderthalb" to "1.5")

    /** Endungen, die ein Wort zum Licht machen. Längere zuerst, damit „lampen“ nicht als „lampe“ + „n“ endet. */
    private val LightWords = listOf("beleuchtung", "leuchten", "leuchte", "lampen", "lampe", "lichter", "licht")

    private val Synonyms = buildMap {
        for (w in LightWords) put(w, "licht")
        for (w in listOf("einschalten", "anschalten", "anmachen", "anknipsen", "einmachen")) put(w, "an")
        for (w in listOf("ausschalten", "ausmachen", "ausknipsen", "abschalten", "abdrehen")) put(w, "aus")
        put("stop", "stopp")
        put("pausiere", "pausieren"); put("pause", "pausieren")
        put("dimm", "dimmen"); put("dimme", "dimmen"); put("dimmt", "dimmen")
        put("aktiviere", "aktivieren"); put("starte", "starten"); put("start", "starten")
    }

    private val Places = setOf("im", "in", "ins", "auf", "am", "beim", "bei", "ueberall", "hier")

    private val Fillers = setOf(
        "bitte", "mal", "doch", "kannst", "koenntest", "wuerdest", "du", "hey", "hallo", "ok", "okay", "jetzt",
        "gerne", "gern", "schon", "einfach", "eben", "mir", "uns", "danke", "und",
        // Auch die 3. Person: Die Erkennung hört „Macht das Licht an“ und „Schaltet die Lampe aus“.
        "mach", "mache", "machen", "macht", "machst", "schalte", "schalt", "schalten", "schaltet", "schaltest",
        "stell", "stelle", "stellen", "stellt", "stellst", "setz", "setze", "setzen", "setzt", "dreh", "drehe", "drehen", "dreht",
        "der", "die", "das", "den", "dem", "des",
    )
}
