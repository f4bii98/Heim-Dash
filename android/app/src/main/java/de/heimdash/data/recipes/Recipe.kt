package de.heimdash.data.recipes

import de.heimdash.ui.AppText
import de.heimdash.R
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Braucht ein Schritt die Hände (schneiden, rühren) oder läuft er allein (backen, köcheln, ruhen)? */
enum class Attention { Active, Passive }

/** Gerät, das ein Schritt belegt. [capacity]: so viele Schritte passen gleichzeitig hinein. */
enum class Resource(val key: String, @androidx.annotation.StringRes val labelRes: Int, val capacity: Int) {
    Stove("stove", R.string.rec_stove, 4),
    Oven("oven", R.string.rec_oven, 2),
    Fridge("fridge", R.string.rec_fridge, 99),
    ;

    val label: String get() = de.heimdash.ui.AppText.get(labelRes)

    companion object {
        fun of(key: String?): Resource? = entries.firstOrNull { it.key == key?.trim()?.lowercase() }
    }
}

data class Ingredient(
    val id: String,
    /** „Lachsfilet“ */
    val name: String,
    /** `null` bei „etwas“ oder „nach Geschmack“. */
    val amount: Double? = null,
    /** g, ml, EL, Stück … */
    val unit: String? = null,
    /** „Für die Soße“ */
    val group: String? = null,
    /** „gewürfelt“, „zimmerwarm“ */
    val note: String? = null,
) {
    /** „600 g Lachsfilet“, Menge mit [factor] umgerechnet. */
    fun label(factor: Double = 1.0): String = listOfNotNull(amountLabel(factor), name).joinToString(" ") +
        (note?.let { ", $it" } ?: "")

    /** Nur die Menge, z. B. „1 ½ EL“; `null` ohne Menge. */
    fun amountLabel(factor: Double = 1.0): String? {
        val a = amount ?: return unit?.takeIf { it.isNotBlank() }
        return listOfNotNull(formatAmount(a * factor, unit), unit?.takeIf { it.isNotBlank() }).joinToString(" ")
    }
}

data class StepTimer(val name: String, val seconds: Int)

data class Step(
    val id: String,
    val text: String,
    /** Geschätzte Dauer in Minuten; bei passiven Schritten die ganze Garzeit. */
    val minutes: Int,
    val attention: Attention = Attention.Active,
    val resource: Resource? = null,
    /** Schritte, die vorher fertig sein müssen. */
    val after: List<String> = emptyList(),
    val timer: StepTimer? = null,
    /** Zutaten-IDs für diesen Schritt. */
    val ingredients: List<String> = emptyList(),
) {
    /** So lange sind die Hände beschäftigt: aktiv die ganze Zeit, passiv nur kurz zum Anstoßen. */
    val handsMinutes: Int get() = if (attention == Attention.Active) minutes else minOf(minutes, 1)
}

enum class SourceKind { Own, Web, Ai }

data class RecipeSource(val kind: SourceKind, val url: String? = null, val name: String? = null) {
    /** Für die Karte: „chefkoch.de“, „Idee von HeimDash“, „Eigenes Rezept“. */
    val label: String get() = when (kind) {
        SourceKind.Own -> name ?: AppText.get(R.string.rec_src_own)
        SourceKind.Ai -> AppText.get(R.string.rec_src_ai)
        SourceKind.Web -> name ?: url?.let(::hostOf) ?: AppText.get(R.string.rec_src_web)
    }
}

data class Recipe(
    val id: String,
    val title: String,
    val summary: String? = null,
    val servings: Int = 2,
    /** 1 einfach … 3 aufwendig */
    val difficulty: Int = 1,
    val tags: List<String> = emptyList(),
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<Step> = emptyList(),
    val source: RecipeSource = RecipeSource(SourceKind.Ai),
    /** Bild aus dem Netz, noch nicht heruntergeladen. */
    val imageUrl: String? = null,
    /** Dateiname im App-Speicher: eigenes Foto, geladenes oder erzeugtes Bild. */
    val imageFile: String? = null,
    /** Symbolbild von der KI erzeugt, nicht das echte Gericht. */
    val imageGenerated: Boolean = false,
    val notes: String? = null,
    val rating: Int? = null,
    val lastCooked: LocalDate? = null,
    val cookedCount: Int = 0,
    /** In „Meine Rezepte“ gespeichert. */
    val saved: Boolean = false,
    /** Mit Herz markiert; steht in „Favoriten“ oben. */
    val favorite: Boolean = false,
) {
    /** Summe der Handgriffe, ohne Wartezeiten. */
    val activeMinutes: Int get() = steps.sumOf { it.handsMinutes }

    /** Gesamtzeit nach dem Zeitplan; parallele Schritte zählen nur einmal. */
    val totalMinutes: Int get() = CookingPlanner.plan(steps).totalMinutes

    fun ingredient(id: String) = ingredients.firstOrNull { it.id == id }
    fun step(id: String) = steps.firstOrNull { it.id == id }

    /** Nächste freie Zutaten-ID, z. B. „i12“. */
    fun nextIngredientId(): String = "i" + ((ingredients.mapNotNull { it.id.removePrefix("i").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    /** Nächste freie Schritt-ID, z. B. „s9“. */
    fun nextStepId(): String = "s" + ((steps.mapNotNull { it.id.removePrefix("s").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    /** Ohne Zutat: auch aus allen Schritten entfernt. */
    fun withoutIngredient(id: String): Recipe =
        copy(ingredients = ingredients.filter { it.id != id }, steps = steps.map { s -> s.copy(ingredients = s.ingredients - id) })

    /** Ohne Schritt; wer auf ihn gewartet hat, wartet nun auf seine Vorgänger. */
    fun withoutStep(id: String): Recipe {
        val gone = step(id) ?: return this
        return copy(steps = steps.filter { it.id != id }.map { s ->
            if (id in s.after) s.copy(after = (s.after - id + gone.after).distinct()) else s
        })
    }

    /** Geräte, die das Rezept braucht. */
    val resources: List<Resource> get() = steps.mapNotNull { it.resource }.distinct().sortedBy { it.ordinal }
}

/**
 * Menge lesbar und sinnvoll gerundet: Gramm und Milliliter auf glatte Werte, Stück und Löffel auf halbe mit ½,
 * sonst eine Nachkommastelle mit Komma.
 */
fun formatAmount(value: Double, unit: String?): String {
    if (value <= 0.0) return "0"
    val u = unit?.trim()?.lowercase(Locale.getDefault()).orEmpty()
    val metric = u in setOf("g", "gramm", "ml", "milliliter")
    if (metric) {
        val step = when {
            value >= 1000 -> 50.0
            value >= 200 -> 10.0
            value >= 50 -> 5.0
            else -> 1.0
        }
        return ((value / step).roundToInt() * step).roundToInt().coerceAtLeast(1).toString()
    }
    if (u in setOf("kg", "l", "liter")) return decimal(value)
    // Stück, Löffel, Zehen: halbe Einheiten genügen; „1,2 Zwiebeln“ hilft beim Kochen niemandem.
    if (value < 0.38) return "¼"
    val halves = (value * 2).roundToInt()
    val whole = halves / 2
    return when {
        whole == 0 -> "½"
        halves % 2 == 1 -> "$whole ½"
        else -> "$whole"
    }
}

private fun decimal(value: Double): String {
    val rounded = (value * 10).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.roundToInt().toString() else java.text.DecimalFormatSymbols.getInstance(java.util.Locale.getDefault()).decimalSeparator.let { rounded.toString().replace('.', it) }
}

internal fun hostOf(url: String): String? = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull()

/** „35 min“, „1 h 10 min“ */
fun minutesLabel(minutes: Int): String = when {
    minutes < 60 -> AppText.get(R.string.rec_min, minutes)
    minutes % 60 == 0 -> AppText.get(R.string.rec_h, minutes / 60)
    else -> AppText.get(R.string.rec_h_min, minutes / 60, minutes % 60)
}

/** „35 Minuten“, „eine Stunde und 10 Minuten“ zum Vorlesen. */
fun minutesSpoken(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    val hours = when (h) { 0 -> null; 1 -> AppText.get(R.string.rec_one_hour); else -> AppText.get(R.string.rec_n_hours, h) }
    val mins = when (m) { 0 -> null; 1 -> AppText.get(R.string.rec_one_minute); else -> AppText.get(R.string.rec_n_minutes, m) }
    return listOfNotNull(hours, mins).joinToString(AppText.get(R.string.rec_and)).ifEmpty { AppText.get(R.string.rec_under_minute) }
}
