package de.heimdash.data.recipes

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
                RecipeHub.session?.current(now)?.let { "Zurück: ${it.text}" } ?: "Schon am Anfang"
            }
            CookingCommand.Repeat -> s.current(now)?.let { say(it, s) } ?: running(s, now)
            CookingCommand.WhatNext -> s.next(now)?.let { "Danach: ${it.text}" } ?: "Danach ist nichts mehr zu tun"
            CookingCommand.FinishTime -> finishTime(s, now)
            CookingCommand.StartTimer -> startTimer(s, now)
            CookingCommand.StepIngredients -> {
                val step = s.current(now) ?: return "Gerade ist kein Schritt offen"
                val list = step.ingredients.mapNotNull { s.recipe.ingredient(it) }
                if (list.isEmpty()) "Für diesen Schritt brauchst du keine Zutaten"
                else "Du brauchst " + spokenList(list.map { it.label(s.factor) })
            }
            CookingCommand.Stop -> {
                RecipeHub.finishCooking()
                "Guten Appetit! Wie war's? Du kannst das Rezept jetzt bewerten"
            }
            is CookingCommand.Amount -> {
                val i = command.ingredient ?: return "${command.asked.replaceFirstChar { it.uppercase() }} kommt in diesem Rezept nicht vor"
                val amount = i.amountLabel(s.factor)
                if (amount == null) "${i.name} nach Geschmack" else "$amount ${i.name}" + (i.group?.let { " ($it)" } ?: "")
            }
        }
    }

    private fun next(now: Instant): String {
        val done = RecipeHub.complete(now = now) ?: return "Gerade ist kein Schritt offen"
        val s = RecipeHub.session ?: return "Fertig"
        val started = if (s.progress[done.id] is StepProgress.Running) done.timer?.let { "Timer ${it.name} läuft, ${minutesSpoken(it.seconds / 60)}. " } ?: "" else ""
        val cur = s.current(now)
        return when {
            cur != null -> started + say(cur, s)
            s.finished -> {
                RecipeHub.finishCooking()
                "Alles erledigt. Guten Appetit!"
            }
            else -> started + "Jetzt nur noch warten. " + running(s, now)
        }
    }

    private fun say(step: Step, s: CookingSession): String {
        val n = s.recipe.steps.indexOf(step) + 1
        return "Schritt $n: ${step.text}"
    }

    private fun running(s: CookingSession, now: Instant): String {
        val parts = s.running().mapNotNull { st ->
            val left = st.timer?.let { RecipeHub.timerLeft(it.name, now) } ?: s.endOf(st)?.let { Duration.between(now, it) }
            left?.let { "${st.timer?.name ?: AiRecipeReader.shortName(st.text)} noch ${minutesSpoken(it.toMinutes().toInt().coerceAtLeast(0))}" }
        }
        return if (parts.isEmpty()) "Gerade läuft nichts" else spokenList(parts)
    }

    private fun finishTime(s: CookingSession, now: Instant): String {
        val at = s.finishAt(now)
        val minutes = Duration.between(now, at).toMinutes().toInt()
        val clock = at.atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)
        return if (minutes <= 1) "Gleich fertig" else "Fertig um $clock, in ${minutesSpoken(minutes)}"
    }

    private fun startTimer(s: CookingSession, now: Instant): String {
        val step = s.current(now)?.takeIf { it.timer != null } ?: s.running().firstOrNull { it.timer != null }
        val timer = step?.timer ?: return "In diesem Schritt gibt es keinen Timer. Sag zum Beispiel: Timer 5 Minuten"
        if (s.progress[step.id] == null && step.attention == Attention.Passive) {
            RecipeHub.complete(step, now)
        } else {
            RecipeHub.startTimer(timer, onlyIfIdle = true)
        }
        return "Timer ${timer.name} läuft, ${minutesSpoken(timer.seconds / 60)}"
    }

    internal fun spokenList(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " und " + items.last()
    }
}
