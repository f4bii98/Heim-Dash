package de.heimdash.data.recipes

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Einmal gekocht: wann, wie viele Portionen, wie es war. Nicht gespeicherte Rezepte (etwa eine KI-Idee) bleiben als
 * [recipe] dabei, damit man sie aus dem Verlauf wieder öffnen kann.
 */
data class CookLog(
    val id: String,
    val recipeId: String,
    val title: String,
    val date: LocalDate,
    val servings: Int,
    val rating: Int? = null,
    val imageFile: String? = null,
    val recipe: Recipe? = null,
)

/** Eine Zwischenfrage zum Rezept und die Antwort von HeimDash; [answer] wächst, bis [finished]. */
data class RecipeQa(val id: Long, val question: String, val answer: String = "", val finished: Boolean = false, val failed: Boolean = false)

object CookLogCodec {
    fun encode(list: List<CookLog>): JSONArray = JSONArray(list.map { l ->
        JSONObject().put("id", l.id).put("recipeId", l.recipeId).put("title", l.title).put("date", l.date.toString())
            .put("servings", l.servings).putOpt("rating", l.rating).putOpt("imageFile", l.imageFile)
            .putOpt("recipe", l.recipe?.let(RecipeCodec::encode))
    })

    fun decode(a: JSONArray?): List<CookLog> = a.objects().mapNotNull { o ->
        runCatching {
            CookLog(
                o.getString("id"), o.getString("recipeId"), o.getString("title"), LocalDate.parse(o.getString("date")),
                o.optInt("servings", 2), if (o.has("rating") && !o.isNull("rating")) o.getInt("rating") else null,
                o.str("imageFile"), o.optJSONObject("recipe")?.let { runCatching { RecipeCodec.decode(it) }.getOrNull() },
            )
        }.getOrNull()
    }
}

/** „Heute“, „Gestern“, „Diese Woche“, „Oktober 2026“: Gruppen für den Verlauf, neueste zuerst. */
fun historyGroups(logs: List<CookLog>, today: LocalDate = LocalDate.now()): List<Pair<String, List<CookLog>>> =
    logs.sortedByDescending { it.date }.groupBy { log ->
        val days = ChronoUnit.DAYS.between(log.date, today)
        when {
            days <= 0L -> "Heute"
            days == 1L -> "Gestern"
            days < 7L -> "Diese Woche"
            days < 14L -> "Letzte Woche"
            else -> log.date.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.GERMAN) + " " + log.date.year
        }
    }.toList()

/** „Mo, 2.11.“ */
fun shortDate(date: LocalDate): String =
    date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.GERMAN).removeSuffix(".") + ", ${date.dayOfMonth}.${date.monthValue}."
