package de.heimdash.data.recipes

import de.heimdash.assistant.intent.Normalizer

/** Kurze Befehle im Kochmodus, lokal verstanden, ohne KI. */
sealed interface CookingCommand {
    data object Next : CookingCommand
    data object Back : CookingCommand
    data object Repeat : CookingCommand
    data object WhatNext : CookingCommand
    data object FinishTime : CookingCommand
    data object StartTimer : CookingCommand
    data object StepIngredients : CookingCommand
    data object Stop : CookingCommand
    data class Amount(val ingredient: Ingredient?, val asked: String) : CookingCommand
}

object CookingVoice {
    /**
     * Versteht feste Wendungen; alles andere (`null`) geht an die KI. Zeitangaben („Timer 5 Minuten“) bleiben beim
     * normalen Timer-Parser.
     */
    fun interpret(text: String, recipe: Recipe): CookingCommand? {
        if (de.heimdash.assistant.AssistantLanguage.current() == de.heimdash.assistant.Lang.En) return EnCookingVoice.interpret(text, recipe)
        val raw = Normalizer.fold(text.lowercase()).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        val words = raw.split(' ').filter { it.isNotEmpty() && it !in Fillers }
        if (words.isEmpty()) return null
        val s = words.joinToString(" ")
        val hasNumber = words.any { Normalizer.number(it) != null && it !in setOf("ein", "eine") }

        if (s.startsWith("wie viel") || s.startsWith("wieviel")) {
            val asked = words.dropWhile { it in setOf("wie", "viel", "viele", "wieviel", "wieviele") }
                .filter { it !in setOf("brauche", "brauch", "brauchen", "ich", "wir", "kommt", "kommen", "rein", "davon", "noch", "nehme", "nehmen", "muss", "von", "an", "gramm") }
                .joinToString(" ")
            if (asked.isEmpty()) return null
            return CookingCommand.Amount(recipe.ingredients.firstOrNull { FoodNames.matches(it.name, asked) || FoodNames.matches(asked, it.name) }, asked)
        }
        if (s in setOf("weiter", "naechster schritt", "naechster", "fertig", "erledigt", "geschafft", "ok weiter", "und weiter", "schritt weiter", "weiter bitte", "naechste")) return CookingCommand.Next
        if (words.size <= 4 && (words.first() == "weiter" || s.startsWith("naechster schritt") || s.endsWith("schritt fertig") || s.endsWith("bin fertig"))) return CookingCommand.Next
        if (s in setOf("zurueck", "vorheriger schritt", "schritt zurueck", "einen schritt zurueck", "zurueck bitte", "vorher")) return CookingCommand.Back
        if (s in setOf("nochmal", "noch mal", "wiederholen", "wiederhole", "wiederhol das", "was muss ich machen", "was muss ich tun", "was jetzt", "was ist jetzt dran", "aktueller schritt", "lies vor", "vorlesen")) return CookingCommand.Repeat
        if (s.startsWith("was kommt") || s.startsWith("und dann") || s == "was danach" || s.startsWith("was ist der naechste")) return CookingCommand.WhatNext
        if (s.startsWith("wann") && ("fertig" in words || "essen" in words)) return CookingCommand.FinishTime
        if (s.startsWith("wie lange") && !("timer" in words) && ("dauert" in words || "fertig" in words || "essen" in words || words.size == 3 && "noch" in words)) return CookingCommand.FinishTime
        if (!hasNumber && "timer" in words && words.any { it.startsWith("start") || it == "an" || it == "los" || it == "stell" || it == "stellen" }) return CookingCommand.StartTimer
        if (s in setOf("welche zutaten", "was brauche ich", "zutaten", "was brauch ich", "was brauche ich dafuer", "welche zutaten brauche ich")) return CookingCommand.StepIngredients
        if (s.startsWith("kochmodus beenden") || s.startsWith("beende den kochmodus") || s.startsWith("beende kochmodus") || s == "kochen beenden" || s == "wir sind fertig" || s == "essen ist fertig") return CookingCommand.Stop
        return null
    }

    private val Fillers = setOf("hey", "jarvis", "bitte", "mal", "doch", "jetzt", "okay", "ok", "also", "den", "die", "das", "dann")
}
