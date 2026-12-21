package de.heimdash.assistant.intent

/**
 * Englische Kurzbefehle außerhalb von Licht und Timer: Rollläden, Heizung, Raumklima-Fragen, Musik und Uhrzeit;
 * Gegenstück zu [QuickParser]. Jeder Teil erkennt nur, was er sicher versteht; bleibt ein unbekanntes Wort übrig,
 * liefert er `null`, und der Satz geht weiter (am Ende zur KI).
 */
internal object EnQuickParser {

    fun parse(words: List<String>): Intent? =
        dismissal(words) ?: clock(words) ?: roomClimate(words) ?: cover(words) ?: climate(words) ?: media(words)

    /** „Stop“, „thanks“, „nothing“, „never mind“: Blase sofort schließen. Prüft auch Füllwörter (Eingabe: [EnNormalizer.name]). */
    fun dismissal(words: List<String>): Intent? =
        if (words.any { it in StrongDismiss } && words.all { it in DismissWords }) Intent.Dismiss else null

    /** „What time is it?“, „What day is it today?“, „What's the date?“ */
    private fun clock(words: List<String>): Intent? {
        val time = "time" in words && words.none { it in setOf("left", "remaining") }
        val date = "date" in words || "day" in words || "weekday" in words || "month" in words
        if (!time && !date) return null
        if (words.any { it !in ClockWords }) return null
        return Intent.Clock(date = date && !time)
    }

    /** „How warm is it in the bathroom?“, „What's the temperature in the bedroom?“, „Humidity in the living room“. */
    private fun roomClimate(words: List<String>): Intent? {
        val humidity = words.any { it.startsWith("humid") }
        val temperature = words.any { it in setOf("warm", "cold", "hot", "temperature", "degrees") }
        if (!humidity && !temperature) return null
        val asks = words.first() in QuestionWords || humidity || "temperature" in words
        if (!asks || "light" in words) return null
        if (words.any { it in ClimateDevices } || words.any { it.toDoubleOrNull() != null }) return null
        val rest = words.filter { it !in RoomClimateGlue && !it.startsWith("humid") }
        return Intent.RoomClimate(humidity && !temperature, rest)
    }

    /** „Open the blinds“, „close the shutters in the bathroom“, „blinds to 50 percent“, „raise the awning“. */
    private fun cover(words: List<String>): Intent? {
        if (words.none(::isCoverWord)) return null
        val used = mutableSetOf<Int>()
        val position = level(words, used)
        val action = when {
            position != null -> CoverAction.Position(position)
            words.any { it in StopWords } -> CoverAction.Stop
            words.any { it in OpenWords } -> CoverAction.Open
            words.any { it in CloseWords } -> CoverAction.Close
            else -> return null
        }
        val rest = words.filterIndexed { i, w -> i !in used && w !in StopWords && w !in OpenWords && w !in CloseWords && w != "to" }
        return Intent.Cover(action, rest)
    }

    fun isCoverWord(word: String) = word in CoverWords

    /** „Set the heating to 22 degrees“, „thermostat 21“, „heating off“, „make it warmer“. */
    private fun climate(words: List<String>): Intent? {
        val device = words.any { it in ClimateDevices }
        val step = words.firstNotNullOfOrNull { StepWords[it] }
        if (!device && (step == null || words.none { it in setOf("warmer", "cooler", "colder", "hotter") })) return null
        if ("light" in words || words.first() in QuestionWords) return null
        val used = mutableSetOf<Int>()
        val number = words.indices.firstOrNull { i ->
            val n = words[i].toDoubleOrNull()
            n != null && n in 5.0..30.0 && (words.getOrNull(i + 1) == "degrees" || words.getOrNull(i - 1) == "to" || device)
        }
        val action = when {
            number != null -> {
                used += number
                if (words.getOrNull(number + 1) == "degrees") used += number + 1
                ClimateAction.Set(words[number].toFloat())
            }
            step != null -> ClimateAction.Step(step)
            "off" in words -> ClimateAction.Off
            "on" in words -> ClimateAction.On
            else -> return null
        }
        val rest = words.filterIndexed { i, w ->
            i !in used && w !in ClimateDevices && w !in StepWords && w !in setOf("off", "on", "to", "degrees", "temperature", "it", "up", "down", "a", "bit")
        }
        return Intent.Climate(action, rest)
    }

    /** „Pause“, „next song“, „louder“, „volume 30“, „mute“. Nur aus diesen Wörtern. */
    private fun media(words: List<String>): Intent? {
        val music = words.any { it in MusicWords }
        val number = words.firstOrNull { it.toDoubleOrNull() != null }?.toDouble()?.toInt()
        val volume = "volume" in words
        val action = when {
            number != null && (music || volume) -> MediaAction.Volume(number.coerceIn(0, 100))
            words.any { it in setOf("mute", "muted", "silence") } -> MediaAction.Mute
            "louder" in words || volume && words.any { it in setOf("up", "increase", "raise", "higher") } -> MediaAction.Louder
            "quieter" in words || "softer" in words || volume && words.any { it in setOf("down", "decrease", "lower") } -> MediaAction.Quieter
            words.any { it in setOf("next", "skip", "forward") } -> MediaAction.Next
            words.any { it in setOf("previous", "last") } || music && "back" in words || words.containsSequence("go", "back") -> MediaAction.Previous
            "pause" in words || music && words.any { it in setOf("stop", "off") } -> MediaAction.Pause
            words.any { it in setOf("resume", "continue", "unpause") } || "play" in words || "playing" in words && music -> MediaAction.Resume
            else -> return null
        }
        if (words.any { it !in MediaVocabulary && it.toDoubleOrNull() == null }) return null
        return Intent.Media(action)
    }

    /** Prozentwert vor „percent“ oder nach „to“, „half“ = 50; [used] bekommt die Positionen. */
    private fun level(words: List<String>, used: MutableSet<Int>): Int? {
        val at = words.indices.firstOrNull { i ->
            words[i].toDoubleOrNull() != null && (words.getOrNull(i + 1) == "percent" || words.getOrNull(i - 1) == "to")
        }
        if (at != null) {
            used += at
            if (words.getOrNull(at + 1) == "percent") used += at + 1
            if (words.getOrNull(at - 1) == "to") used += at - 1
            return words[at].toDouble().toInt().coerceIn(0, 100)
        }
        val half = words.indexOfFirst { it == "half" || it == "halfway" }
        if (half >= 0) { used += half; return 50 }
        return null
    }

    private fun List<String>.containsSequence(vararg seq: String) = windowed(seq.size).any { it == seq.toList() }

    private val StrongDismiss = setOf(
        "stop", "cancel", "abort", "thanks", "thank", "nothing", "nevermind", "forget", "quiet", "bye", "goodbye", "enough", "nope",
    )
    private val DismissWords = StrongDismiss + setOf(
        "it", "never", "mind", "that", "all", "right", "good", "fine", "okay", "ok", "you", "very", "much", "so", "oh", "ah", "no",
        "not", "important", "about", "whatever", "is", "its", "thats", "ill", "just", "i", "didnt", "mean", "sorry", "my", "bad",
        "hey", "hi", "please", "its", "alright", "was", "nothing", "a", "lot", "thank",
    )
    private val QuestionWords = setOf("what", "whats", "how", "is", "are", "tell", "show", "which", "whos", "does")
    private val ClockWords = setOf(
        "what", "whats", "is", "it", "time", "current", "tell", "date", "day", "today", "todays", "of", "week", "right", "now",
        "exact", "are", "we", "on", "which", "month", "the", "its", "a", "got", "do", "you", "have", "weekday", "this", "for", "say",
    )
    private val RoomClimateGlue = setOf(
        "what", "whats", "how", "is", "are", "it", "in", "at", "the", "warm", "cold", "hot", "temperature", "degrees", "humidity", "current",
        "right", "now", "tell", "show", "inside", "indoors", "here", "much", "high", "its", "currently", "of", "room", "like", "do", "i",
        "have", "got", "level", "relative", "air",
    )
    private val CoverWords = setOf("blinds", "shutters", "curtains", "awning", "awnings", "jalousie", "jalousies", "roller", "rollers")
    private val OpenWords = setOf("open", "up", "raise", "lift", "extend", "opening")
    private val CloseWords = setOf("close", "down", "lower", "shut", "retract", "closing")
    private val StopWords = setOf("stop", "halt", "freeze")
    private val ClimateDevices = setOf(
        "heating", "heater", "heaters", "thermostat", "thermostats", "radiator", "radiators", "heat", "conditioning", "aircon", "ac",
    )
    private val StepWords = mapOf(
        "warmer" to 1f, "hotter" to 1f, "higher" to 1f, "up" to 1f, "increase" to 1f, "raise" to 1f,
        "cooler" to -1f, "colder" to -1f, "lower" to -1f, "down" to -1f, "decrease" to -1f,
    )
    private val MusicWords = setOf("music", "song", "songs", "track", "tracks", "playback", "radio", "playing", "playlist")
    private val MediaVocabulary = MusicWords + setOf(
        "mute", "muted", "silence", "louder", "quieter", "softer", "volume", "to", "percent", "skip", "forward", "previous", "last", "back",
        "pause", "stop", "off", "resume", "continue", "unpause", "play", "next", "go", "up", "down", "increase", "decrease", "raise", "lower",
        "higher", "it", "a", "bit", "little", "the", "some", "again", "on", "this", "that", "current",
    )
}
