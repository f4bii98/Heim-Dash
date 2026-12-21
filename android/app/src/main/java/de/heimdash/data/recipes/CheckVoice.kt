package de.heimdash.data.recipes

import de.heimdash.assistant.intent.Normalizer

/** Kurze Befehle zur Prüfliste, solange ein Rezept offen ist; lokal verstanden, ohne KI. */
sealed interface CheckCommand {
    data object HaveAll : CheckCommand
    data object AddMissing : CheckCommand
    data object ReadMissing : CheckCommand
    data object StartCooking : CheckCommand
    data class Missing(val names: List<String>) : CheckCommand
    data class Have(val names: List<String>) : CheckCommand
    data class Servings(val count: Int) : CheckCommand
}

object CheckVoice {
    /**
     * „Hab ich alles“, „Sahne fehlt“, „Tomaten hab ich“, „Setz den Rest auf die Liste“, „Was fehlt noch?“,
     * „Für vier Personen“, „Fang an zu kochen“. Alles andere ist `null` und geht weiter an Schnellpfad oder KI.
     */
    fun interpret(text: String): CheckCommand? {
        if (de.heimdash.assistant.AssistantLanguage.current() == de.heimdash.assistant.Lang.En) return EnCheckVoice.interpret(text)
        val s = Normalizer.fold(text.lowercase()).replace(Regex("[^a-z0-9 ,]"), " ").replace(Regex("\\s+"), " ").trim()
            .removePrefix("hey jarvis ").removePrefix("okay ").removePrefix("ok ").trim().trimEnd(',')
        if (s.isEmpty()) return null
        if (s in HaveAll) return CheckCommand.HaveAll
        if (ListWords.any { it in s } && MissingWords.any { Regex("\\b$it\\b").containsMatchIn(s) }) return CheckCommand.AddMissing
        if (s in ReadMissing) return CheckCommand.ReadMissing
        if (s in Start) return CheckCommand.StartCooking
        servings(s)?.let { return CheckCommand.Servings(it) }
        MissingEnd.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Missing) }
        MissingStart.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Missing) }
        HaveEnd.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Have) }
        HaveStart.matchEntire(s)?.let { return names(it.groupValues[1])?.let(CheckCommand::Have) }
        return null
    }

    private fun servings(s: String): Int? {
        val m = Servings.matchEntire(s) ?: return null
        val word = m.groupValues[1].ifEmpty { m.groupValues[2] }
        return Normalizer.number(word)?.toDoubleOrNull()?.toInt()?.takeIf { it in 1..20 }
    }

    /** „sahne und tomaten“ → `sahne`, `tomaten`; Füllwörter weg. `null`, wenn nichts übrig bleibt. */
    private fun names(raw: String): List<String>? = raw.split(Regex(",|\\bund\\b|\\boder\\b"))
        .map { part -> part.trim().split(' ').filter { it.isNotEmpty() && it !in Fillers }.joinToString(" ") }
        .filter { it.isNotEmpty() && it !in Never }
        .takeIf { it.isNotEmpty() && it.all { n -> n.split(' ').size <= 3 } }

    private val HaveAll = setOf(
        "hab ich alles", "habe ich alles", "ich hab alles", "ich habe alles", "hab alles", "alles da", "alles ist da",
        "ist alles da", "alles vorhanden", "hab ich alles da", "habe ich alles da", "ich hab alles da", "ich habe alles da",
    )
    private val ReadMissing = setOf("was fehlt", "was fehlt noch", "was fehlt mir", "was fehlt mir noch", "was brauche ich noch", "was muss ich kaufen", "was muss ich noch kaufen")
    private val Start = setOf(
        "fang an zu kochen", "kochen starten", "starte den kochmodus", "kochmodus starten", "starte kochmodus", "los gehts",
        "los geht s", "lass uns kochen", "lass uns anfangen", "jetzt kochen", "fangen wir an", "kochen", "koch los",
    )
    private val ListWords = listOf("liste", "einkaufszettel")
    private val MissingWords = listOf("fehlenden", "fehlende", "rest", "restlichen", "restliche", "fehlt", "fehlen")
    private const val Thing = "([a-z0-9 ,]+?)"
    private val MissingEnd = Regex("^$Thing (?:fehlt|fehlen|fehlt mir|fehlen mir|hab ich nicht|habe ich nicht|ist nicht da|sind nicht da|hab ich keine?n?)$")
    private val MissingStart = Regex("^(?:mir fehlt|mir fehlen|es fehlt|es fehlen|ich hab keine?n?|ich habe keine?n?|hab keine?n?|habe keine?n?|kein|keine|keinen) $Thing(?: da| mehr)?$")
    private val HaveEnd = Regex("^$Thing (?:hab ich|habe ich|hab ich da|habe ich da|ist da|sind da|ist noch da|sind noch da)$")
    private val HaveStart = Regex("^(?:ich hab|ich habe|hab ich|habe ich) (?:noch |auch )?$Thing(?: da)?$")
    private val Servings = Regex(
        "^(?:(?:mach es|mach das|mach|rechne es|rechne)\\s+)?(?:fuer|auf)\\s+([a-z0-9]+)(?:\\s+(?:personen|portionen|leute|esser))?(?:\\s+bitte)?$|^([a-z0-9]+)\\s+portionen$",
    )
    private val Fillers = setOf("die", "der", "das", "den", "ein", "eine", "einen", "noch", "auch", "mehr", "da", "leider", "gar", "keine", "kein", "keinen", "nicht")
    private val Never = setOf("alles", "nichts", "zeit", "lust", "hunger", "es", "ich", "du", "wir")
}
