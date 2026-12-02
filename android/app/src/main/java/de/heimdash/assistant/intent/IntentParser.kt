package de.heimdash.assistant.intent

import de.heimdash.data.NamedColor
import java.time.Duration

/** Was der Satz will, noch ohne zu wissen, welches Gerät gemeint ist. */
sealed interface Intent {
    /** [name]: normalisiert, z. B. `pizza`; [VoiceCommands] stellt die Schreibweise aus dem Gesagten wieder her. */
    data class TimerStart(val duration: Duration, val name: String? = null) : Intent
    data class TimerQuery(val name: String? = null) : Intent
    data class TimerPause(val name: String? = null) : Intent
    data class TimerResume(val name: String? = null) : Intent
    /** [all]: „Stopp alle Timer“ */
    data class TimerCancel(val name: String? = null, val all: Boolean = false) : Intent

    /** Licht oder Szene. [words] sind die übrigen Wörter, aus denen [EntityResolver] Raum, Gerät oder Szene liest. */
    data class Home(val action: HomeAction, val words: List<String>) : Intent

    /**
     * Saugroboter. [words]: übrige Wörter mit Räumen („Küche Flur“) oder dem Namen des Saugers. [mop]: ausdrücklich
     * Wischen verlangt („wisch die Küche“); sonst wird immer nur gesaugt.
     */
    data class Vacuum(val action: VacuumAction, val words: List<String>, val mop: Boolean = false) : Intent

    /** Wetter am Ort des Tablets; [day]: 0 heute, 1 morgen, 2 übermorgen. */
    data class Weather(val day: Int) : Intent

    data class Cover(val action: CoverAction, val words: List<String>) : Intent
    data class Climate(val action: ClimateAction, val words: List<String>) : Intent
    /** „Wie warm ist es im Bad?“; [humidity]: nach der Luftfeuchtigkeit gefragt. */
    data class RoomClimate(val humidity: Boolean, val words: List<String>) : Intent
    data class Media(val action: MediaAction) : Intent
    /** Uhrzeit, mit [date] das Datum. */
    data class Clock(val date: Boolean) : Intent
    /** „Stopp“, „danke“, „nichts“: nichts tun, Blase schließen. */
    data object Dismiss : Intent
}

sealed interface CoverAction {
    data object Open : CoverAction
    data object Close : CoverAction
    data object Stop : CoverAction
    /** Wie Home Assistant: 100 = ganz offen. */
    data class Position(val percent: Int) : CoverAction
}

sealed interface ClimateAction {
    data class Set(val celsius: Float) : ClimateAction
    data class Step(val delta: Float) : ClimateAction
    data object On : ClimateAction
    data object Off : ClimateAction
}

sealed interface MediaAction {
    data object Pause : MediaAction
    data object Resume : MediaAction
    data object Next : MediaAction
    data object Previous : MediaAction
    data object Louder : MediaAction
    data object Quieter : MediaAction
    data class Volume(val percent: Int) : MediaAction
    data object Mute : MediaAction
}

enum class VacuumAction { Clean, Pause, Return }

sealed interface HomeAction {
    data object On : HomeAction
    data object Off : HomeAction
    data class Level(val percent: Int) : HomeAction
    data class Step(val delta: Int) : HomeAction
    /** „Licht auf blau“, „Küche warmweiß auf 40 %“; schaltet ein. */
    data class Color(val color: NamedColor, val percent: Int? = null) : HomeAction
    /** „Szene …“, „aktiviere …“, „… starten“ */
    data object Activate : HomeAction
    /** Nur ein Name ohne Verb, z. B. „Filmabend“; passt nur zu Szenen. */
    data object None : HomeAction
}

/**
 * Erkennt in normalisierten Wörtern (siehe [Normalizer.command]) Timer- und Lichtbefehle. Die Reihenfolge
 * der Satzteile ist egal; gesucht wird nach Schlüsselwörtern und Werten, nicht nach festen Sätzen.
 */
object IntentParser {

    fun parse(words: List<String>): Intent? {
        if (words.isEmpty()) return null
        timer(words)?.let { return it }
        vacuum(words)?.let { return it }
        weather(words)?.let { return it }
        QuickParser.parse(words)?.let { return it }
        return home(words)
    }

    /**
     * „Sauge die Küche“, „Staubsauger Küche und Flur“, „Saugroboter starten“, „Sauger nach Hause“. Mit einer Dauer
     * („in 10 Minuten“) bleibt es der KI überlassen, denn sofort losfahren wäre falsch.
     */
    private fun vacuum(words: List<String>): Intent? {
        val named = words.any { it in VacuumNicknames }
        val mop = words.any(::isMopWord)
        // „Mach im Bad sauber“, „putz die Küche“: nur mit Raum, sonst klingt es zu sehr nach etwas anderem.
        val clean = words.any(::isCleanWord)
        if (words.none(::isVacuumWord) && !named && !mop && !clean) return null
        if (duration(words) != null) return null
        val action = when {
            words.any { it in VacuumReturnWords } || words.containsSequence("nach", "hause") -> VacuumAction.Return
            words.any { it in VacuumPauseWords } -> VacuumAction.Pause
            else -> VacuumAction.Clean
        }
        val rest = words.filter {
            !isVacuumWord(it) && !isMopWord(it) && !isCleanWord(it) && it !in VacuumGlue && it !in VacuumReturnWords && it !in VacuumPauseWords
        }
        if (words.none(::isVacuumWord) && !named && !mop && rest.isEmpty()) return null
        // „Robi“ allein ohne Befehl ist kein Auftrag; das darf die KI deuten.
        if (named && words.none(::isVacuumWord) && !mop && !clean && action == VacuumAction.Clean &&
            words.none { it in VacuumStartWords } && rest.all { it in VacuumNicknames }
        ) return null
        return Intent.Vacuum(action, rest, mop = mop && action == VacuumAction.Clean)
    }

    private fun isVacuumWord(word: String) =
        word.startsWith("saug") || word.startsWith("staubsaug") || word == "roboter" || word == "saugroboter"

    /** „wisch“, „wischen“, „wische“, „Wischroboter“. */
    private fun isMopWord(word: String) = word.startsWith("wisch")

    private fun isCleanWord(word: String) = word == "sauber" || word.startsWith("putz") || word == "reinigen" || word == "reinige"

    /** Spitznamen, mit denen der Sauger gerufen wird („Robi, sauge die Küche“); sie zählen wie „Saugroboter“. */
    val VacuumNicknames = setOf("robi", "robbi", "robby", "roby", "robbie", "robie", "robbe")

    /**
     * „Wie wird das Wetter morgen?“, „Wird es heute regnen?“. Nur ohne Ortsangabe und Uhrzeit; „Wetter in Berlin“
     * oder „Wetter am Wochenende“ kann die KI besser.
     */
    private fun weather(words: List<String>): Intent? {
        val outside = words.any { it in setOf("wird", "draussen", "aussen") } || "morgen" in words || "uebermorgen" in words
        if (words.none { it in WeatherWords } && !(outside && words.any { it in setOf("warm", "kalt", "temperatur", "grad") })) return null
        if ("licht" in words || words.any { QuickParser.isCoverWord(it) }) return null
        val day = when {
            "uebermorgen" in words -> 2
            "morgen" in words -> 1
            else -> 0
        }
        val rest = words.filter { it !in WeatherWords && it !in WeatherGlue }
        if (rest.isNotEmpty()) return null
        return Intent.Weather(day)
    }

    private fun timer(said: List<String>): Intent? {
        // „Pizzatimer“ → `pizza timer`; „Küchentimer“ und Co. sind selbst Timerwörter.
        val words = said.flatMap { w ->
            val head = TimerWords.firstOrNull { w.length > it.length + 1 && w.endsWith(it) }?.let { w.removeSuffix(it) }
            if (head != null && w !in TimerWords) listOf(head, w.removePrefix(head)) else listOf(w)
        }
        val mentionsTimer = words.any { it in TimerWords }
        val duration = duration(words)
        if (duration != null) {
            // Eine nackte Dauer („fünf Minuten“) ist ein Timer, außer es geht ums Licht.
            val rest = words.filterIndexed { i, w -> i !in duration.second && w !in TimerWords && w !in TimerGlue }
            if (mentionsTimer || rest.isEmpty()) return Intent.TimerStart(duration.first, name(words, duration.second))
        }
        val asksRemaining = words.containsSequence("wie", "lange") || words.containsSequence("wie", "viel", "zeit") ||
            "restzeit" in words || "wieviel" in words && "zeit" in words
        if (!mentionsTimer) return if (asksRemaining) Intent.TimerQuery() else null
        val name = name(words, emptySet())
        return when {
            asksRemaining -> Intent.TimerQuery(name)
            words.any { it in CancelWords } -> Intent.TimerCancel(name, all = words.any { it in AllWords })
            words.any { it in PauseWords } -> Intent.TimerPause(name)
            words.any { it in ResumeWords } -> Intent.TimerResume(name)
            else -> Intent.TimerQuery(name)
        }
    }

    /**
     * Name eines Timers: das Wort direkt vor dem Timerwort („Pizza-Timer“), nach „für“ oder „namens“
     * („Timer für die Eier“) oder direkt danach („Timer Pizza 10 Minuten“). [used] gehört zur Dauer.
     */
    private fun name(words: List<String>, used: Set<Int>): String? {
        fun at(i: Int) = words.getOrNull(i)?.takeIf { i !in used && isName(it) }
        val timer = words.indexOfFirst { it in TimerWords }
        if (timer > 0) at(timer - 1)?.let { return it }
        words.indices.firstOrNull { words[it] in NameIntro && at(it + 1) != null }?.let { return words[it + 1] }
        if (timer >= 0) at(timer + 1)?.let { return it }
        return null
    }

    private fun isName(word: String) =
        word.length >= 2 && word.all { it in 'a'..'z' } && word !in NotNames && unitOf(word) == null

    private fun home(words: List<String>): Intent? {
        val used = mutableSetOf<Int>()
        fun take(i: Int) = used.add(i)

        // Ein Helligkeitswert steht vor „Prozent“ oder nach „auf“; beim Dimmen reicht die letzte Zahl.
        // Zahlen sonst gehören zum Namen („Lampe 2“).
        fun isNumber(i: Int) = words[i].toDoubleOrNull() != null
        val levelAt = words.indices.firstOrNull { isNumber(it) && (words.getOrNull(it + 1) == "prozent" || words.getOrNull(it - 1) == "auf") }
            ?: words.indices.lastOrNull { isNumber(it) && "dimmen" in words }
        var level: Int? = null
        if (levelAt != null) {
            level = words[levelAt].toDouble().toInt().coerceIn(0, 100)
            take(levelAt)
            if (words.getOrNull(levelAt + 1) == "prozent") take(levelAt + 1)
            if (words.getOrNull(levelAt - 1) == "auf") take(levelAt - 1)
        }
        if (level == null) {
            words.indexOfFirst { it == "halb" || it == "halbe" }.takeIf { it >= 0 }?.let { level = 50; take(it) }
        }
        if (level == null) {
            words.indexOfFirst { it == "voll" || it == "maximal" || it == "maximum" }.takeIf { it >= 0 }?.let { level = 100; take(it) }
        }
        if (level != null) words.indexOf("helligkeit").takeIf { it >= 0 }?.let(::take)

        val color = color(words)?.let { (c, at) -> at.forEach(::take); c }

        val brighter = words.indexOfFirst { it in BrighterWords }
        val darker = words.indexOfFirst { it in DarkerWords }
        val on = words.indexOf("an")
        val off = words.indexOf("aus")
        val activate = words.indexOfFirst { it in ActivateWords }
        // Alle Vorkommen, z. B. „aktiviere die Szene …“
        words.indices.filter { words[it] in ActionWords }.forEach(::take)

        val action = when {
            color != null -> if (level == 0) HomeAction.Off
                else HomeAction.Color(color, level ?: if (words.any { it.startsWith("gemuetlich") }) CozyLevel else null)
            level != null -> if (level == 0) HomeAction.Off else HomeAction.Level(level!!)
            brighter >= 0 -> HomeAction.Step(+StepSize)
            darker >= 0 || "dimmen" in words -> HomeAction.Step(-StepSize)
            off >= 0 -> HomeAction.Off
            on >= 0 -> HomeAction.On
            activate >= 0 -> HomeAction.Activate
            else -> HomeAction.None
        }
        val rest = words.filterIndexed { i, _ -> i !in used }
        if (rest.isEmpty() && action !is HomeAction.Step) return null
        return Intent.Home(action, rest)
    }

    /**
     * Farbe und die Positionen ihrer Wörter: „blau“, „blaues“, „warmweiß“, „warmes Weiß“, „kaltes Licht“ nicht (das
     * kann die KI). Nur eine Farbe pro Satz; zwei Farben („Küche rot, Flur blau“) gehen an die KI.
     */
    internal fun color(words: List<String>): Pair<NamedColor, Set<Int>>? {
        val found = words.indices.mapNotNull { i -> colorOf(words[i])?.let { it to i } }.ifEmpty {
            // „Licht warm“, „Licht kälter“: Weißton, aber nur mit Licht im Satz („wärmer“ allein ist die Heizung).
            if ("licht" !in words) return null
            words.indices.mapNotNull { i ->
                when (temperatureOf(words[i]) ?: comparative(words[i])) {
                    true -> NamedColor.WarmWhite to i
                    false -> NamedColor.ColdWhite to i
                    null -> null
                }
            }
        }
        if (found.map { it.first }.distinct().size != 1) return null
        var (color, _) = found.first()
        val used = found.map { it.second }.toMutableSet()
        if (color == NamedColor.NeutralWhite) {
            // „warmes Weiß“, „kaltweißes Licht“ getrennt erkannt
            val i = used.first()
            when (words.getOrNull(i - 1)?.let(::temperatureOf)) {
                true -> { color = NamedColor.WarmWhite; used += i - 1 }
                false -> { color = NamedColor.ColdWhite; used += i - 1 }
                null -> Unit
            }
        }
        // „Farbe“ in „Licht auf die Farbe blau“
        words.indices.filter { words[it] == "farbe" || words[it] == "in" && it + 1 in used }.forEach { used += it }
        return color to used
    }

    private fun colorOf(word: String): NamedColor? {
        val stem = ColorEndings.firstNotNullOfOrNull { end ->
            word.takeIf { it.endsWith(end) && it.length > end.length }?.removeSuffix(end)?.takeIf { it in ColorStems }
        } ?: word.takeIf { it in ColorStems } ?: return null
        return ColorStems[stem]
    }

    private fun comparative(word: String): Boolean? = when (word) {
        "waermer", "waermeres", "waermere" -> true
        "kaelter", "kaelteres", "kaeltere" -> false
        else -> null
    }

    /** `true` warm, `false` kalt. */
    private fun temperatureOf(word: String): Boolean? = when (word) {
        "warm", "warmes", "warme", "warmen", "warmem" -> true
        "kalt", "kaltes", "kalte", "kalten", "kaltem" -> false
        else -> null
    }

    /** Dauer und die Positionen der Wörter, die sie ausmachen. */
    internal fun duration(words: List<String>): Pair<Duration, Set<Int>>? {
        var seconds = 0.0
        val used = mutableSetOf<Int>()
        var i = 0
        var lastUnit: Long? = null
        while (i < words.size) {
            val w = words[i]
            // „Viertelstunde“, „dreiviertel Stunde“, „halbe Stunde“
            Compact[w]?.let { seconds += it; used += i; lastUnit = null; i++; continue }
            val fraction = FractionWords[w]
            if (fraction != null && unitOf(words.getOrNull(i + 1)) == 3600L) {
                seconds += fraction * 3600; used += setOf(i, i + 1)
                if (words.getOrNull(i - 1) in Articles) used += i - 1
                lastUnit = 3600; i += 2; continue
            }
            val amount = w.toDoubleOrNull() ?: if (w in Articles) 1.0 else null
            val unit = unitOf(words.getOrNull(i + 1))
            if (amount != null && unit != null) {
                seconds += amount * unit; used += setOf(i, i + 1); lastUnit = unit; i += 2; continue
            }
            // „eine Stunde dreißig“: Zahl ohne Einheit direkt nach Stunden sind Minuten.
            if (amount != null && w !in Articles && lastUnit != null && used.contains(i - 1)) {
                seconds += amount * (lastUnit!! / 60); used += i; lastUnit = null; i++; continue
            }
            if (unitOf(w) != null && used.isEmpty() && (i == 0 || words[i - 1] in TimerWords)) {
                // „Timer Minute“ ist selten, aber „Timer eine Minute“ ist schon oben abgedeckt; nackte Einheit = 1.
                seconds += unitOf(w)!!; used += i; lastUnit = unitOf(w); i++; continue
            }
            i++
        }
        if (seconds < 1 || seconds > MaxTimer.seconds) return null
        return Duration.ofSeconds(seconds.toLong()) to used
    }

    private fun unitOf(word: String?): Long? = when (word) {
        "sekunde", "sekunden", "sek", "s" -> 1
        "minute", "minuten", "min", "m" -> 60
        "stunde", "stunden", "std", "h" -> 3600
        else -> null
    }

    private fun List<String>.containsSequence(vararg seq: String) =
        windowed(seq.size).any { it == seq.toList() }

    const val StepSize = 20
    /** „Mach es gemütlich“: warmweiß und gedimmt. */
    const val CozyLevel = 40
    private val MaxTimer: Duration = Duration.ofHours(24)

    private val TimerWords = setOf("timer", "wecker", "countdown", "eieruhr", "kurzzeitwecker", "kuechentimer")
    private val TimerGlue = setOf("in", "nach", "fuer", "auf", "von", "ein", "einen", "eine", "neuen", "starten", "noch", "lang")
    private val AllWords = setOf("alle", "allen", "saemtliche")
    private val NameIntro = setOf("fuer", "namens", "genannt", "heisst")
    private val CancelWords = setOf("stopp", "abbrechen", "beenden", "beende", "aus", "loeschen", "loesche", "weg", "abbruch", "ende", "stoppen")
    private val PauseWords = setOf("pausieren", "anhalten", "halt", "halte", "warten")
    private val ResumeWords = setOf("weiter", "fortsetzen", "weiterlaufen", "fortfahren")
    private val BrighterWords = setOf("heller", "hoch", "aufhellen", "mehr")
    private val DarkerWords = setOf("dunkler", "runter", "weniger", "abdunkeln")
    private val ActivateWords = setOf("szene", "aktivieren", "starten")
    private val VacuumReturnWords = setOf("hause", "zurueck", "ladestation", "station", "basis", "heim", "aufladen", "laden")
    private val VacuumPauseWords = setOf("stopp", "stoppen", "anhalten", "halt", "pausieren", "aufhoeren", "beenden", "beende", "aus")
    private val VacuumGlue = setOf(
        "im", "in", "ins", "am", "auf", "zur", "zum", "nach", "fahr", "fahre", "fahren", "faehrt", "schick", "schicke", "schicken",
        "starten", "los", "an", "ein", "eine", "einen", "mal", "soll", "sollst", "bei", "beim", "von", "vom",
        "mach", "mache", "machen", "und", "nur", "auch", "noch", "jetzt", "gleich", "sofort", "kannst", "du", "bitte",
    )
    private val VacuumStartWords = setOf("starten", "start", "los", "an")
    private val WeatherWords = setOf(
        "wetter", "wettervorhersage", "wetterbericht", "vorhersage", "regnen", "regnet", "regen", "regenschirm", "jacke", "schirm",
        "schneien", "schneit", "sonnig", "sonne",
    )
    private val WeatherGlue = setOf(
        "wie", "wird", "ist", "es", "heute", "morgen", "uebermorgen", "gibt", "wirds", "brauche", "brauch", "ich", "einen", "ein",
        "sagt", "sag", "zeig", "zeige", "was", "denn", "so", "aus", "sieht", "siehts", "kommt", "wetterbericht", "eine",
        "warm", "kalt", "temperatur", "grad", "aussen", "anziehen", "mitnehmen", "soll", "sollte", "scheint", "die", "draussen", "wieder", "noch", "fuer", "hier", "werden",
    )
    /** Wortstämme der Farben aus [NamedColor]; „weiss“ allein ist Neutralweiß, „rosa“ zählt als Pink. */
    private val ColorStems = mapOf(
        "rot" to NamedColor.Red, "orange" to NamedColor.Orange, "gelb" to NamedColor.Yellow, "gruen" to NamedColor.Green,
        "tuerkis" to NamedColor.Turquoise, "blau" to NamedColor.Blue, "lila" to NamedColor.Purple, "violett" to NamedColor.Purple,
        "pink" to NamedColor.Pink, "rosa" to NamedColor.Pink, "magenta" to NamedColor.Pink, "warmweiss" to NamedColor.WarmWhite,
        "neutralweiss" to NamedColor.NeutralWhite, "kaltweiss" to NamedColor.ColdWhite, "weiss" to NamedColor.NeutralWhite,
        "gemuetlich" to NamedColor.WarmWhite,
    )
    private val ColorEndings = listOf("es", "en", "em", "er", "e", "n")
    private val ActionWords = BrighterWords + DarkerWords + ActivateWords + setOf("an", "aus", "dimmen")
    private val Articles = setOf("ein", "eine", "einen", "einer")
    private val FractionWords = mapOf("halbe" to 0.5, "halben" to 0.5, "viertel" to 0.25, "dreiviertel" to 0.75)
    private val Compact = mapOf("viertelstunde" to 900.0, "dreiviertelstunde" to 2700.0, "halbestunde" to 1800.0)

    /** Wörter, die in Timersätzen vorkommen, aber nie der Name sind. */
    private val NotNames: Set<String> by lazy {
        TimerWords + TimerGlue + CancelWords + PauseWords + ResumeWords + AllWords + NameIntro + Articles +
            FractionWords.keys + Compact.keys + setOf(
                "wie", "lange", "viel", "zeit", "restzeit", "wieviel", "laeuft", "laufen", "hat", "ist", "sind",
                "mit", "mein", "meine", "meinen", "welcher", "welchen", "zweiten", "ersten", "dritten", "kein", "keinen",
                "an", "ab", "zeig", "zeige", "sag", "sage", "stellen", "setzen", "timers", "uebrig", "verbleibend",
                "dauert", "braucht", "brauchen", "wann", "fertig", "neu", "neue", "noch", "mehr", "plus", "minus",
            )
    }
}
