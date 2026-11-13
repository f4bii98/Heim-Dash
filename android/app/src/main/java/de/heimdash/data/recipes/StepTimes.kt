package de.heimdash.data.recipes

/** Eine Zeitangabe im Text eines Schritts, etwa „10 Minuten“ oder „1–2 Min.“. */
data class TimeMention(val start: Int, val end: Int, val seconds: Int)

/**
 * Findet Zeitangaben in Schritttexten, damit sie im Kochmodus als Timer-Knopf erscheinen. Bei Spannen („1–2 Minuten“,
 * „10 bis 12 Min.“) zählt der größere Wert: Lieber einmal nachsehen als etwas anbrennen lassen.
 */
object StepTimes {
    private val Pattern = Regex(
        """(\d+(?:[.,]\d+)?)(?:\s*(?:-|–|bis)\s*(\d+(?:[.,]\d+)?))?\s*(Stunden|Stunde|Std\.?|Minuten|Minute|Min\.?|Sekunden|Sekunde|Sek\.?)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )

    fun find(text: String): List<TimeMention> = Pattern.findAll(text).mapNotNull { m ->
        val low = m.groupValues[1].number() ?: return@mapNotNull null
        val high = m.groupValues[2].takeIf { it.isNotEmpty() }?.number() ?: low
        val unit = m.groupValues[3].lowercase()
        val factor = when {
            unit.startsWith("st") -> 3600
            unit.startsWith("m") -> 60
            else -> 1
        }
        val seconds = (maxOf(low, high) * factor).toInt()
        if (seconds <= 0 || seconds > 24 * 3600) null else TimeMention(m.range.first, m.range.last + 1, seconds)
    }.toList()

    private fun String.number(): Double? = replace(',', '.').toDoubleOrNull()
}
