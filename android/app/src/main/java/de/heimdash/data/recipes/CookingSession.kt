package de.heimdash.data.recipes

import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/**
 * Ein laufender Kochvorgang. Unveränderlich; jede Aktion liefert einen neuen Stand. Passive Schritte laufen nach
 * dem Anstoßen ([StepProgress.Running]) weiter, bis ihre Zeit um ist und ihr Timer nicht mehr läuft.
 */
data class CookingSession(
    val recipe: Recipe,
    val servings: Int,
    val startedAt: Instant,
    val progress: Map<String, StepProgress> = emptyMap(),
    /** Reihenfolge der erledigten bzw. angestoßenen Schritte, für „Zurück“. */
    val history: List<String> = emptyList(),
    /** Schritt, den man gerade ansieht, falls man vorgeblättert hat; sonst der nächste offene. */
    val focus: String? = null,
) {
    val factor: Double get() = servings.toDouble() / recipe.servings.coerceAtLeast(1)
    val staticPlan: CookingPlan by lazy { CookingPlanner.plan(recipe.steps) }

    fun minute(now: Instant): Int = Duration.between(startedAt, now).toMinutes().toInt().coerceAtLeast(0)

    fun plan(now: Instant): CookingPlan = CookingPlanner.live(recipe.steps, staticPlan, progress, minute(now))

    /** Offene Schritte in der geplanten Reihenfolge. */
    fun pending(now: Instant): List<Step> {
        val plan = plan(now)
        return recipe.steps.filter { it.id !in progress }.sortedBy { plan.of(it.id)?.start ?: Int.MAX_VALUE }
    }

    fun running(): List<Step> = recipe.steps.filter { progress[it.id] is StepProgress.Running }

    /** Der Schritt, der jetzt dran ist: der angesehene oder der nächste offene. */
    fun current(now: Instant): Step? = focus?.let { recipe.step(it) }?.takeIf { it.id !in progress } ?: pending(now).firstOrNull()

    fun next(now: Instant): Step? = pending(now).filter { it.id != current(now)?.id }.firstOrNull()

    val finished: Boolean get() = recipe.steps.all { progress[it.id] is StepProgress.Done }
    val allStarted: Boolean get() = recipe.steps.all { it.id in progress }

    fun finishAt(now: Instant): Instant = startedAt.plusSeconds(plan(now).totalMinutes * 60L).let { if (it.isBefore(now)) now else it }

    fun doneCount(): Int = progress.values.count { it is StepProgress.Done }

    /** Wann ein laufender Schritt fertig ist. */
    fun endOf(step: Step): Instant? = (progress[step.id] as? StepProgress.Running)?.let { startedAt.plusSeconds((it.startedAt + step.minutes) * 60L) }

    /** Schritt erledigen; passive Schritte laufen ab jetzt allein weiter. */
    fun complete(step: Step, now: Instant): CookingSession {
        val m = minute(now)
        val next = when (progress[step.id]) {
            null -> if (step.attention == Attention.Passive && step.minutes > 0) StepProgress.Running(m) else StepProgress.Done(m)
            is StepProgress.Running -> StepProgress.Done(m)
            is StepProgress.Done -> return this
        }
        return copy(progress = progress + (step.id to next), history = history.filter { it != step.id } + step.id, focus = null)
    }

    /** Laufenden passiven Schritt als fertig markieren. */
    fun finishRunning(step: Step, now: Instant): CookingSession =
        if (progress[step.id] is StepProgress.Running) copy(progress = progress + (step.id to StepProgress.Done(minute(now)))) else this

    /** Den zuletzt erledigten Schritt wieder öffnen. */
    fun back(): CookingSession {
        val last = history.lastOrNull() ?: return this
        return copy(progress = progress - last, history = history.dropLast(1), focus = last)
    }

    fun focus(step: Step): CookingSession = copy(focus = step.id)

    fun withServings(n: Int): CookingSession = copy(servings = n.coerceIn(1, 20))

    /**
     * Rezept während des Kochens ändern (Menge, Schritt, Zeit). Der Fortschritt bleibt für alle Schritte, die es noch
     * gibt; Startzeit und Portionen bleiben, der Zeitplan rechnet sich neu.
     */
    fun withRecipe(next: Recipe): CookingSession {
        val ids = next.steps.map { it.id }.toSet()
        return copy(
            recipe = next,
            progress = progress.filterKeys { it in ids },
            history = history.filter { it in ids },
            focus = focus?.takeIf { it in ids },
        )
    }
}

object CookingSessionCodec {
    fun encode(s: CookingSession): JSONObject = JSONObject()
        .put("recipe", RecipeCodec.encode(s.recipe)).put("servings", s.servings).put("startedAt", s.startedAt.toEpochMilli())
        .put("progress", JSONObject().apply {
            s.progress.forEach { (id, p) ->
                put(id, when (p) {
                    is StepProgress.Running -> JSONObject().put("running", p.startedAt)
                    is StepProgress.Done -> JSONObject().put("done", p.at)
                })
            }
        })
        .put("history", org.json.JSONArray(s.history)).putOpt("focus", s.focus)

    fun decode(o: JSONObject): CookingSession? = runCatching {
        val progress = o.optJSONObject("progress")?.let { p ->
            p.keys().asSequence().associateWith { id ->
                val v = p.getJSONObject(id)
                if (v.has("running")) StepProgress.Running(v.getInt("running")) else StepProgress.Done(v.getInt("done"))
            }
        }.orEmpty()
        CookingSession(
            RecipeCodec.decode(o.getJSONObject("recipe")), o.getInt("servings"), Instant.ofEpochMilli(o.getLong("startedAt")),
            progress, o.optJSONArray("history").strings(), o.str("focus"),
        )
    }.getOrNull()
}
