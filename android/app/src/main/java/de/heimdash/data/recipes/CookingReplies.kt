package de.heimdash.data.recipes

import de.heimdash.ui.AppText
import de.heimdash.R
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Führt lokal verstandene Kochbefehle aus und formuliert die gesprochene Antwort. `null`, wenn kein Kochmodus läuft
 * oder der Satz nicht dazugehört; dann übernehmen der normale Parser oder die KI.
 */
object CookingReplies {
    fun handle(text: String, now: Instant = Instant.now()): String? {
        val s = RecipeHub.session ?: return null
        val command = CookingVoice.interpret(text, s.recipe) ?: return null
        return when (command) {
            CookingCommand.Next -> next(now)
            CookingCommand.Back -> {
                RecipeHub.back()
                RecipeHub.session?.current(now)?.let { AppText.get(R.string.rep_back, it.text) } ?: AppText.get(R.string.rep_at_start)
            }
            CookingCommand.Repeat -> s.current(now)?.let { say(it, s) } ?: running(s, now)
            CookingCommand.WhatNext -> s.next(now)?.let { AppText.get(R.string.rep_then, it.text) } ?: AppText.get(R.string.rep_nothing_after)
            CookingCommand.FinishTime -> finishTime(s, now)
            CookingCommand.StartTimer -> startTimer(s, now)
            CookingCommand.StepIngredients -> {
                val step = s.current(now) ?: return AppText.get(R.string.rep_no_step)
                val list = step.ingredients.mapNotNull { s.recipe.ingredient(it) }
                if (list.isEmpty()) AppText.get(R.string.rep_no_ingredients)
                else AppText.get(R.string.rep_you_need) + spokenList(list.map { it.label(s.factor) })
            }
            CookingCommand.Stop -> {
                RecipeHub.finishCooking()
                AppText.get(R.string.rep_enjoy_rate)
            }
            is CookingCommand.Amount -> {
                val i = command.ingredient ?: return AppText.get(R.string.rep_not_in_recipe, command.asked.replaceFirstChar { it.uppercase() })
                val amount = i.amountLabel(s.factor)
                if (amount == null) AppText.get(R.string.rep_to_taste, i.name) else "$amount ${i.name}" + (i.group?.let { " ($it)" } ?: "")
            }
        }
    }

    private fun next(now: Instant): String {
        val done = RecipeHub.complete(now = now) ?: return AppText.get(R.string.rep_no_step)
        val s = RecipeHub.session ?: return AppText.get(R.string.rep_done)
        val started = if (s.progress[done.id] is StepProgress.Running) done.timer?.let { AppText.get(R.string.rep_timer_running_dot, it.name, minutesSpoken(it.seconds / 60)) } ?: "" else ""
        val cur = s.current(now)
        return when {
            cur != null -> started + say(cur, s)
            s.finished -> {
                RecipeHub.finishCooking()
                AppText.get(R.string.rep_all_done)
            }
            else -> started + AppText.get(R.string.rep_just_wait) + running(s, now)
        }
    }

    private fun say(step: Step, s: CookingSession): String {
        val n = s.recipe.steps.indexOf(step) + 1
        return AppText.get(R.string.rep_step, n, step.text)
    }

    private fun running(s: CookingSession, now: Instant): String {
        val parts = s.running().mapNotNull { st ->
            val left = st.timer?.let { RecipeHub.timerLeft(it.name, now) } ?: s.endOf(st)?.let { Duration.between(now, it) }
            left?.let { AppText.get(R.string.rep_remaining, st.timer?.name ?: AiRecipeReader.shortName(st.text), minutesSpoken(it.toMinutes().toInt().coerceAtLeast(0))) }
        }
        return if (parts.isEmpty()) AppText.get(R.string.rep_nothing_running) else spokenList(parts)
    }

    private fun finishTime(s: CookingSession, now: Instant): String {
        val at = s.finishAt(now)
        val minutes = Duration.between(now, at).toMinutes().toInt()
        val clock = at.atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)
        return if (minutes <= 1) AppText.get(R.string.rep_almost_done) else AppText.get(R.string.rep_done_at, clock, minutesSpoken(minutes))
    }

    private fun startTimer(s: CookingSession, now: Instant): String {
        val step = s.current(now)?.takeIf { it.timer != null } ?: s.running().firstOrNull { it.timer != null }
        val timer = step?.timer ?: return AppText.get(R.string.rep_no_timer)
        if (s.progress[step.id] == null && step.attention == Attention.Passive) {
            RecipeHub.complete(step, now)
        } else {
            RecipeHub.startTimer(timer, onlyIfIdle = true)
        }
        return AppText.get(R.string.rep_timer_running, timer.name, minutesSpoken(timer.seconds / 60))
    }

    internal fun spokenList(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + AppText.get(R.string.rec_and) + items.last()
    }
}
