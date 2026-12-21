package de.heimdash.data.recipes

import de.heimdash.assistant.intent.EnNormalizer

/** Englische Entsprechungen zu [CheckVoice], [CookingVoice] und den Übernehmen-Phrasen in [RecipeVoice]. */
internal object EnCheckVoice {
    fun interpret(text: String): CheckCommand? {
        val s = clean(text)
        if (s.isEmpty()) return null
        if (s in HaveAll) return CheckCommand.HaveAll
        if (ListWords.any { Regex("\\b$it\\b").containsMatchIn(s) } && MissingWords.any { Regex("\\b$it\\b").containsMatchIn(s) }) return CheckCommand.AddMissing
        if (s in ReadMissing) return CheckCommand.ReadMissing
        if (s in Start) return CheckCommand.StartCooking
        servings(s)?.let { return CheckCommand.Servings(it) }
        MissingEnd.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Missing) }
        MissingStart.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Missing) }
        HaveEnd.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Have) }
        HaveStart.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Have) }
        return null
    }

    private fun clean(text: String) = text.lowercase().replace("'", "").replace(Regex("[^a-z0-9 ,]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("hey jarvis ").removePrefix("okay ").removePrefix("ok ").trim().trimEnd(',')

    private fun servings(s: String): Int? {
        val m = Servings.matchEntire(s) ?: return null
        val word = m.groupValues[1].ifEmpty { m.groupValues[2] }
        return EnNormalizer.number(word)?.toDoubleOrNull()?.toInt()?.takeIf { it in 1..20 }
    }

    private fun names(raw: String): List<String>? = raw.split(Regex(",|\\band\\b|\\bor\\b"))
        .map { part -> part.trim().split(' ').filter { it.isNotEmpty() && it !in Fillers }.joinToString(" ") }
        .filter { it.isNotEmpty() && it !in Never }
        .takeIf { it.isNotEmpty() && it.all { n -> n.split(' ').size <= 3 } }

    private val HaveAll = setOf(
        "i have everything", "i have it all", "i got everything", "have i got everything", "do i have everything", "everything is here",
        "everythings here", "everything is there", "got everything", "have everything", "i have everything here", "i have all of it",
    )
    private val ReadMissing = setOf("whats missing", "what is missing", "what am i missing", "whats still missing", "what do i still need", "what do i need to buy", "what do i still need to buy", "what else do i need")
    private val Start = setOf(
        "start cooking", "lets cook", "lets start cooking", "lets get cooking", "lets go", "lets begin", "begin cooking", "start cooking mode",
        "cooking mode", "start the cooking mode", "cook", "lets start",
    )
    private val ListWords = listOf("list", "shopping list", "grocery list")
    private val MissingWords = listOf("missing", "rest", "remaining", "others", "everything missing")
    private const val Thing = "([a-z0-9 ,]+?)"
    private val MissingEnd = Regex("^$Thing (?:is missing|are missing|is not here|are not here|i dont have|i do not have|is gone|are gone)$")
    private val MissingStart = Regex("^(?:im missing|i am missing|were missing|i dont have|i do not have|i have no|i have not got|no|there is no|theres no|we have no|we dont have) $Thing(?: left| here)?$")
    private val HaveEnd = Regex("^$Thing (?:i have|i got|i have here|is here|are here|is there|are there|i have got)$")
    private val HaveStart = Regex("^(?:i (?:still |also )?have|i got|i have got|ive got|ive) (?:some |still |also |got )*$Thing(?: here)?$")
    private val Servings = Regex(
        "^(?:(?:make it|make this|make that|scale it|scale this|do it|do this)\\s+)?(?:for|to)\\s+([a-z0-9]+)(?:\\s+(?:people|persons|servings|portions|guests))?(?:\\s+please)?$|^([a-z0-9]+)\\s+(?:servings|portions|people)$",
    )
    private val Fillers = setOf("the", "a", "an", "some", "any", "more", "here", "there", "left", "still", "also", "got", "no", "not", "of")
    private val Never = setOf("everything", "nothing", "time", "hunger", "it", "i", "you", "we", "hungry")
}

internal object EnCookingVoice {
    fun interpret(text: String, recipe: Recipe): CookingCommand? {
        val raw = text.lowercase().replace("'", "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        val words = raw.split(' ').filter { it.isNotEmpty() && it !in Fillers }
        if (words.isEmpty()) return null
        val s = words.joinToString(" ")
        val hasNumber = words.any { EnNormalizer.number(it) != null && it !in setOf("a", "an", "one") }

        if (s.startsWith("how much") || s.startsWith("how many")) {
            val asked = words.dropWhile { it in setOf("how", "much", "many") }
                .filter { it !in setOf("do", "i", "we", "need", "needed", "does", "it", "take", "go", "in", "of", "should", "use", "add", "is", "are", "required", "grams", "gram") }
                .joinToString(" ")
            if (asked.isEmpty()) return null
            return CookingCommand.Amount(recipe.ingredients.firstOrNull { FoodNames.matches(it.name, asked) || FoodNames.matches(asked, it.name) }, asked)
        }
        if (s in setOf("next", "next step", "done", "finished", "next one", "ok next", "and next", "next please", "continue", "go on", "got it next", "step done")) return CookingCommand.Next
        if (words.size <= 4 && (words.first() == "next" || s.endsWith("step done") || s.endsWith("im done") || s.endsWith("i am done"))) return CookingCommand.Next
        if (s in setOf("back", "previous", "previous step", "go back", "step back", "one step back", "back please", "last step")) return CookingCommand.Back
        if (s in setOf("again", "repeat", "repeat that", "say that again", "what do i do", "what do i have to do", "what now", "whats now", "current step", "read it", "read it out", "read aloud", "read that")) return CookingCommand.Repeat
        if (s.startsWith("whats next") || s.startsWith("what is next") || s.startsWith("and then") || s == "what after that" || s == "what comes next" || s == "what comes after") return CookingCommand.WhatNext
        if (s.startsWith("when") && ("done" in words || "ready" in words || "eat" in words || "finished" in words)) return CookingCommand.FinishTime
        if (s.startsWith("how long") && !("timer" in words) && ("take" in words || "takes" in words || "done" in words || "ready" in words || "left" in words || "eat" in words)) return CookingCommand.FinishTime
        if (!hasNumber && "timer" in words && words.any { it.startsWith("start") || it == "on" || it == "set" || it == "go" }) return CookingCommand.StartTimer
        if (s in setOf("which ingredients", "what ingredients", "ingredients", "what do i need", "which ingredients do i need", "what ingredients do i need", "what do i need for this")) return CookingCommand.StepIngredients
        if (s.startsWith("end cooking mode") || s.startsWith("stop cooking mode") || s.startsWith("exit cooking mode") || s == "stop cooking" || s == "end cooking" || s == "were done" || s == "dinner is ready" || s == "food is ready") return CookingCommand.Stop
        return null
    }

    private val Fillers = setOf("hey", "jarvis", "please", "just", "now", "okay", "ok", "so", "the", "then")
}

internal val EnConvertPhrases = setOf(
    "take it", "take that", "use it", "use that", "as recipe", "open as recipe", "open as a recipe", "make it a recipe", "make this a recipe",
    "make a recipe out of it", "make a recipe out of this", "convert", "convert it", "convert to recipe", "read recipe", "import", "import recipe", "ill take it", "i will take it",
)
