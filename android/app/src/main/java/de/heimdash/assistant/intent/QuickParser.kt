package de.heimdash.assistant.intent

/**
 * Kurze Befehle außerhalb von Licht und Timer: Rollläden, Heizung, Raumklima-Fragen, Musik und Uhrzeit. Jeder Teil
 * erkennt nur, was er sicher versteht; bleibt ein unbekanntes Wort übrig, liefert er `null`, und der Satz geht wie
 * bisher weiter (am Ende zur KI).
 */
internal object QuickParser {

    fun parse(words: List<String>): Intent? =
        dismissal(words) ?: clock(words) ?: roomClimate(words) ?: cover(words) ?: climate(words) ?: media(words)

    /**
     * „Stopp“, „danke“, „nichts“, „vergiss es“: Blase sofort schließen. Prüft auch ungefilterte Wörter
     * ([Normalizer.name]), weil „danke“ sonst als Füllwort verschwindet.
     */
    fun dismissal(words: List<String>): Intent? =
        if (words.any { it in StrongDismiss } && words.all { it in DismissWords }) Intent.Dismiss else null

    /** „Wie spät ist es?“, „Welcher Tag ist heute?“, „Den Wievielten haben wir?“ */
    private fun clock(words: List<String>): Intent? {
        val time = "spaet" in words || "uhrzeit" in words || "uhr" in words && ("wieviel" in words || "viel" in words)
        val date = "datum" in words || "wievielte" in words || "wievielten" in words ||
            "tag" in words && words.any { it in setOf("welcher", "welchen", "was") } ||
            "wochentag" in words
        if (!time && !date) return null
        if (words.any { it !in ClockWords }) return null
        return Intent.Clock(date = date && !time)
    }

    /**
     * „Wie warm ist es im Wohnzimmer?“, „Wie ist die Temperatur im Bad?“, „Luftfeuchtigkeit im Schlafzimmer“. Fragen
     * nach draußen oder morgen sind Wetter (siehe [IntentParser]).
     */
    private fun roomClimate(words: List<String>): Intent? {
        val humidity = words.any { it.startsWith("luftfeucht") || it.startsWith("feucht") }
        val temperature = words.any { it in setOf("warm", "kalt", "temperatur", "grad", "raumtemperatur") }
        if (!humidity && !temperature) return null
        val asks = words.first() in QuestionWords || "wieviel" in words || humidity || "temperatur" in words || "raumtemperatur" in words
        if (!asks || "licht" in words) return null
        if (words.any { it in ClimateDevices } || words.any { it.toDoubleOrNull() != null }) return null
        val rest = words.filter { it !in RoomClimateGlue && !it.startsWith("luftfeucht") && !it.startsWith("feucht") }
        return Intent.RoomClimate(humidity && !temperature, rest)
    }

    /** „Rollladen auf“, „Jalousie im Bad zu“, „Rollo auf 50 %“, „Markise einfahren“, „Rollläden stopp“. */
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
        val rest = words.filterIndexed { i, w -> i !in used && w !in StopWords && w !in OpenWords && w !in CloseWords }
        return Intent.Cover(action, rest)
    }

    fun isCoverWord(word: String) = CoverStems.any { word.contains(it) }

    /**
     * „Heizung im Bad auf 22 Grad“, „Thermostat 21“, „Heizung aus“, „Mach es wärmer“. Fragen („Ist die Heizung an?“)
     * und Sätze mit Licht gehören nicht hierher.
     */
    private fun climate(words: List<String>): Intent? {
        val device = words.any { it in ClimateDevices }
        val step = words.firstNotNullOfOrNull { StepWords[it] }
        if (!device && (step == null || words.any { it in setOf("waermer", "kaelter") }.not())) return null
        if ("licht" in words || words.first() in QuestionWords) return null
        val used = mutableSetOf<Int>()
        val number = words.indices.firstOrNull { i ->
            val n = words[i].toDoubleOrNull()
            n != null && n in 5.0..30.0 && (words.getOrNull(i + 1) == "grad" || words.getOrNull(i - 1) == "auf" || device)
        }
        val action = when {
            number != null -> {
                used += number
                if (words.getOrNull(number + 1) == "grad") used += number + 1
                ClimateAction.Set(words[number].toFloat())
            }
            step != null -> ClimateAction.Step(step)
            "aus" in words -> ClimateAction.Off
            "an" in words -> ClimateAction.On
            else -> return null
        }
        val rest = words.filterIndexed { i, w ->
            i !in used && w !in ClimateDevices && w !in StepWords && w !in setOf("aus", "an", "auf", "grad", "temperatur", "es")
        }
        return Intent.Climate(action, rest)
    }

    /** „Pause“, „Musik weiter“, „Nächstes Lied“, „Lauter“, „Lautstärke auf 30“, „Stumm“. Nur aus diesen Wörtern. */
    private fun media(words: List<String>): Intent? {
        val music = words.any { it in MusicWords }
        val number = words.firstOrNull { it.toDoubleOrNull() != null }?.toDouble()?.toInt()
        val action = when {
            number != null && (music || "lautstaerke" in words) -> MediaAction.Volume(number.coerceIn(0, 100))
            words.any { it in setOf("stumm", "stummschalten", "lautlos") } -> MediaAction.Mute
            "lauter" in words -> MediaAction.Louder
            "leiser" in words -> MediaAction.Quieter
            words.any { it.startsWith("naechst") || it == "ueberspringen" || it == "skip" } -> MediaAction.Next
            words.any { it.startsWith("vorherig") || it == "zurueck" || it.startsWith("letzt") } && music -> MediaAction.Previous
            words.any { it in setOf("pausieren", "anhalten") } || music && words.any { it in setOf("stopp", "stoppen", "aus") } -> MediaAction.Pause
            words.any { it in setOf("weiterspielen", "fortsetzen", "weiter") } || music && words.any { it in setOf("spiel", "spiele", "an", "abspielen") } ->
                MediaAction.Resume
            else -> return null
        }
        // Ein Satz wie „Pause“ ohne Musikwort muss ganz aus Medienwörtern bestehen.
        if (words.any { it !in MediaVocabulary && it.toDoubleOrNull() == null && !it.startsWith("naechst") && !it.startsWith("vorherig") && !it.startsWith("letzt") }) return null
        return Intent.Media(action)
    }

    /** Prozentwert vor „Prozent“ oder nach „auf“, „halb“ = 50; [used] bekommt die Positionen. */
    private fun level(words: List<String>, used: MutableSet<Int>): Int? {
        val at = words.indices.firstOrNull { i ->
            words[i].toDoubleOrNull() != null && (words.getOrNull(i + 1) == "prozent" || words.getOrNull(i - 1) == "auf")
        }
        if (at != null) {
            used += at
            if (words.getOrNull(at + 1) == "prozent") used += at + 1
            if (words.getOrNull(at - 1) == "auf") used += at - 1
            return words[at].toDouble().toInt().coerceIn(0, 100)
        }
        val half = words.indexOfFirst { it == "halb" || it == "halbe" }
        if (half >= 0) { used += half; return 50 }
        return null
    }

    private val StrongDismiss = setOf(
        "stopp", "abbrechen", "abbruch", "danke", "dankeschoen", "nichts", "nix", "vergiss", "ruhe", "tschuess", "egal", "wars",
        "nevermind", "sei",
    )
    private val DismissWords = StrongDismiss + setOf(
        "es", "schon", "gut", "halt", "ende", "nein", "passt", "alles", "klar", "lass", "sein", "war", "vielen", "dank", "still",
        "ach", "oh", "doch", "nicht", "na", "schoen", "das", "mir", "bitte", "ok", "okay", "hey", "und",
    )
    private val QuestionWords = setOf("wie", "welche", "welcher", "welches", "was", "ist", "sind", "hat", "haben", "wieviel", "laeuft")
    private val ClockWords = setOf(
        "wie", "spaet", "ist", "es", "wieviel", "viel", "uhr", "uhrzeit", "welche", "welcher", "welchen", "welches", "tag", "heute",
        "datum", "haben", "wir", "wievielte", "wievielten", "sag", "sage", "zeit", "gerade", "denn", "was", "fuer", "ein", "einen",
        "wochentag", "aktuelle", "aktuell", "genau",
    )
    private val RoomClimateGlue = setOf(
        "wie", "welche", "welcher", "was", "ist", "sind", "hat", "haben", "es", "warm", "kalt", "temperatur", "raumtemperatur",
        "grad", "wieviel", "viel", "hoch", "gerade", "aktuell", "denn", "so", "luft", "im", "in", "ins", "am", "zimmer", "hier",
        "drinnen", "innen", "sag", "sage", "zeig", "zeige",
    )
    private val CoverStems = listOf("rolllad", "rolllaed", "rollad", "rollaed", "rollo", "jalousie", "markise", "beschattung", "raffstore")
    private val OpenWords = setOf("auf", "hoch", "rauf", "oeffnen", "oeffne", "oeffnet", "aufmachen", "ausfahren", "hochfahren")
    private val CloseWords = setOf("zu", "runter", "herunter", "schliessen", "schliesse", "schliesst", "zumachen", "einfahren", "runterfahren")
    private val StopWords = setOf("stopp", "stoppen", "anhalten", "halt", "stehen")
    private val ClimateDevices = setOf("heizung", "heizungen", "thermostat", "thermostate", "heizkoerper", "heizen", "klima", "klimaanlage")
    private val StepWords = mapOf(
        "waermer" to 1f, "hoeher" to 1f, "hoch" to 1f, "rauf" to 1f, "mehr" to 1f,
        "kaelter" to -1f, "niedriger" to -1f, "runter" to -1f, "weniger" to -1f, "kuehler" to -1f,
    )
    private val MusicWords = setOf("musik", "lied", "song", "titel", "track", "wiedergabe", "playback", "radio")
    private val MediaVocabulary = MusicWords + setOf(
        "stumm", "stummschalten", "lautlos", "lauter", "leiser", "lautstaerke", "auf", "prozent", "ueberspringen", "skip",
        "zurueck", "pausieren", "anhalten", "stopp", "stoppen", "aus", "weiterspielen", "fortsetzen", "weiter", "spiel", "spiele",
        "an", "abspielen", "etwas", "bisschen", "noch", "viel", "ein", "wenig", "mal", "den", "nach",
    )
}
