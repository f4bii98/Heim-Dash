package de.heimdash.assistant.stt

/** Bewertung eines Worts im Vergleich mit dem vorgelesenen Satz. */
enum class WordMark { Ok, Wrong, Missing }

data class ScoredWord(val text: String, val mark: WordMark)

/** Ergebnis des Wortvergleichs; [errors] zählt Ersetzungen, Auslassungen und Einfügungen (Wortfehlerrate). */
data class WordScore(val words: List<ScoredWord>, val errors: Int, val referenceWords: Int) {
    /** Anteil richtiger Wörter, 0..1. */
    val accuracy get() = if (referenceWords == 0) 1f else (1f - errors.toFloat() / referenceWords).coerceAtLeast(0f)
}

/**
 * Vergleicht Gehörtes mit dem vorgelesenen Satz Wort für Wort (Levenshtein). Groß- und Kleinschreibung, Satzzeichen,
 * ß/ss und Zahlen als Ziffern oder Wort zählen nicht als Fehler.
 */
fun scoreWords(reference: String, heard: String): WordScore {
    val ref = normalizeWords(reference)
    val hyp = normalizeWords(heard)
    val d = Array(ref.size + 1) { IntArray(hyp.size + 1) }
    for (i in 0..ref.size) d[i][0] = i
    for (j in 0..hyp.size) d[0][j] = j
    for (i in 1..ref.size) for (j in 1..hyp.size) {
        val same = if (ref[i - 1] == hyp[j - 1]) 0 else 1
        d[i][j] = minOf(d[i - 1][j - 1] + same, d[i - 1][j] + 1, d[i][j - 1] + 1)
    }
    // Rückweg: welche gehörten Wörter stimmen, welche sind falsch oder zu viel, welche fehlen.
    val words = ArrayDeque<ScoredWord>()
    var i = ref.size
    var j = hyp.size
    while (i > 0 || j > 0) {
        when {
            i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + (if (ref[i - 1] == hyp[j - 1]) 0 else 1) -> {
                words.addFirst(ScoredWord(hyp[j - 1], if (ref[i - 1] == hyp[j - 1]) WordMark.Ok else WordMark.Wrong))
                i--; j--
            }
            j > 0 && d[i][j] == d[i][j - 1] + 1 -> { words.addFirst(ScoredWord(hyp[j - 1], WordMark.Wrong)); j-- }
            else -> { words.addFirst(ScoredWord(ref[i - 1], WordMark.Missing)); i-- }
        }
    }
    return WordScore(words.toList(), d[ref.size][hyp.size], ref.size)
}

internal fun normalizeWords(text: String): List<String> =
    text.lowercase().replace("ß", "ss").replace("%", " prozent ")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        .map { word -> word.toIntOrNull()?.takeIf { it in 0..999 }?.let(::germanNumber) ?: word.removePrefix("ein").takeIf { word.startsWith("einhundert") } ?: word }

private val Units = listOf(
    "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn",
    "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn",
)
private val Tens = listOf("", "", "zwanzig", "dreissig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig")

/** 0..999 als ausgeschriebenes Wort, so wie [normalizeWords] es vergleicht („hundert“ statt „einhundert“). */
internal fun germanNumber(n: Int): String {
    if (n >= 100) {
        val rest = n % 100
        return (if (n / 100 == 1) "" else Units[n / 100]) + "hundert" + if (rest == 0) "" else germanNumber(rest)
    }
    if (n < 20) return Units[n]
    val unit = n % 10
    return (if (unit == 0) "" else (if (unit == 1) "ein" else Units[unit]) + "und") + Tens[n / 10]
}
