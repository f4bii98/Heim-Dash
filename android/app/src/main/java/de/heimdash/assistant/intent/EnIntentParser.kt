package de.heimdash.assistant.intent

import de.heimdash.data.NamedColor
import java.time.Duration

/**
 * Englische Befehle für Timer, Licht, Sauger und Wetter; Gegenstück zu [IntentParser] und liefert dieselben [Intent]s.
 * Arbeitet auf Wörtern aus [EnNormalizer.command]. Die Reihenfolge der Satzteile ist egal; gesucht wird nach
 * Schlüsselwörtern und Werten, nicht nach festen Sätzen.
 */
object EnIntentParser {

    fun parse(words: List<String>): Intent? {
        if (words.isEmpty()) return null
        timer(words)?.let { return it }
        vacuum(words)?.let { return it }
        weather(words)?.let { return it }
        EnQuickParser.parse(words)?.let { return it }
        return home(words)
    }

    // ---- Sauger -------------------------------------------------------------------------------------------------

    /** „Vacuum the kitchen“, „start the vacuum“, „send the vacuum home“, „mop the hallway“. */
    private fun vacuum(words: List<String>): Intent? {
        val named = words.any { it in VacuumNicknames }
        val mop = words.any { it.startsWith("mop") }
        val clean = words.any { it == "clean" || it == "cleaning" }
        if (words.none(::isVacuumWord) && !named && !mop && !clean) return null
        if (duration(words) != null) return null
        val action = when {
            words.any { it in ReturnWords } -> VacuumAction.Return
            words.any { it in PauseWords } -> VacuumAction.Pause
            else -> VacuumAction.Clean
        }
        val rest = words.filter {
            !isVacuumWord(it) && !it.startsWith("mop") && it != "clean" && it != "cleaning" && it !in VacuumGlue &&
                it !in ReturnWords && it !in PauseWords
        }
        if (words.none(::isVacuumWord) && !named && !mop && rest.isEmpty()) return null
        if (named && words.none(::isVacuumWord) && !mop && !clean && action == VacuumAction.Clean &&
            words.none { it in StartWords } && rest.all { it in VacuumNicknames }
        ) return null
        return Intent.Vacuum(action, rest, mop = mop && action == VacuumAction.Clean)
    }

    private fun isVacuumWord(word: String) = word.startsWith("vacuum") || word == "robot" || word == "roomba" || word == "robovac"

    val VacuumNicknames = setOf("robi", "robbi", "robby", "roby", "robbie", "robie")

    // ---- Wetter -------------------------------------------------------------------------------------------------

    /** „What's the weather tomorrow?“, „Will it rain today?“; nur ohne Ort und Uhrzeit, den Rest kann die KI. */
    private fun weather(words: List<String>): Intent? {
        val outside = words.any { it in setOf("outside", "outdoors") } || "tomorrow" in words
        val temperatureTalk = outside && words.any { it in setOf("warm", "cold", "hot", "temperature", "degrees") }
        if (words.none { it in WeatherWords } && !temperatureTalk) return null
        if ("light" in words || words.any(EnQuickParser::isCoverWord)) return null
        val day = when {
            words.containsSequence("day", "after", "tomorrow") -> 2
            "tomorrow" in words -> 1
            else -> 0
        }
        val rest = words.filter { it !in WeatherWords && it !in WeatherGlue }
        if (rest.isNotEmpty()) return null
        return Intent.Weather(day)
    }

    // ---- Timer --------------------------------------------------------------------------------------------------

    private fun timer(said: List<String>): Intent? {
        // „Pizzatimer“ → `pizza timer`
        val words = said.flatMap { w ->
            val head = TimerWords.firstOrNull { w.length > it.length + 1 && w.endsWith(it) }?.let { w.removeSuffix(it) }
            if (head != null && w !in TimerWords) listOf(head, w.removePrefix(head)) else listOf(w)
        }
        val mentionsTimer = words.any { it in TimerWords }
        val duration = duration(words)
        if (duration != null) {
            val rest = words.filterIndexed { i, w -> i !in duration.second && w !in TimerWords && w !in TimerGlue }
            if (mentionsTimer || rest.isEmpty()) return Intent.TimerStart(duration.first, name(words, duration.second))
        }
        val asksRemaining = ("left" in words || "remaining" in words || words.containsSequence("much", "time") ||
            words.containsSequence("how", "long") && mentionsTimer)
        if (!mentionsTimer) return if (asksRemaining && words.none { it in NotTimerTalk } && "how" in words) Intent.TimerQuery() else null
        val name = name(words, emptySet())
        return when {
            asksRemaining -> Intent.TimerQuery(name)
            words.any { it in CancelWords } -> Intent.TimerCancel(name, all = words.any { it in AllWords })
            words.any { it in PauseWords } -> Intent.TimerPause(name)
            words.any { it in ResumeWords } -> Intent.TimerResume(name)
            else -> Intent.TimerQuery(name)
        }
    }

    /** Name eines Timers: das Wort vor dem Timerwort („pizza timer“), nach „for“/„named“/„called“ oder direkt danach. */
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

    // ---- Licht und Szenen ---------------------------------------------------------------------------------------

    private fun home(words: List<String>): Intent? {
        val used = mutableSetOf<Int>()
        fun take(i: Int) = used.add(i)
        fun isNumber(i: Int) = words[i].toDoubleOrNull() != null
        val dim = "dim" in words
        // Ein Helligkeitswert steht vor „percent“ oder nach „to“/„at“; beim Dimmen reicht die letzte Zahl.
        val levelAt = words.indices.firstOrNull { isNumber(it) && (words.getOrNull(it + 1) == "percent" || words.getOrNull(it - 1) in setOf("to", "at")) }
            ?: words.indices.lastOrNull { isNumber(it) && dim }
        var level: Int? = null
        if (levelAt != null) {
            level = words[levelAt].toDouble().toInt().coerceIn(0, 100)
            take(levelAt)
            if (words.getOrNull(levelAt + 1) == "percent") take(levelAt + 1)
            if (words.getOrNull(levelAt - 1) in setOf("to", "at")) take(levelAt - 1)
        }
        if (level == null) words.indexOfFirst { it == "half" || it == "halfway" }.takeIf { it >= 0 }?.let { level = 50; take(it) }
        if (level == null) words.indexOfFirst { it == "full" || it == "max" || it == "maximum" || it == "fully" }.takeIf { it >= 0 }?.let { level = 100; take(it) }
        if (level != null) words.indexOf("brightness").takeIf { it >= 0 }?.let(::take)

        val color = color(words)?.let { (c, at) -> at.forEach(::take); c }

        val brighter = words.indexOfFirst { it in BrighterWords }
        val darker = words.indexOfFirst { it in DarkerWords }
        val on = words.indexOf("on")
        val off = words.indexOf("off")
        val activate = words.indexOfFirst { it in ActivateWords }
        words.indices.filter { words[it] in ActionWords }.forEach(::take)

        val action = when {
            color != null -> if (level == 0) HomeAction.Off
                else HomeAction.Color(color, level ?: if (words.any { it == "cozy" || it == "cosy" }) CozyLevel else null)
            level != null -> if (level == 0) HomeAction.Off else HomeAction.Level(level!!)
            brighter >= 0 -> HomeAction.Step(+StepSize)
            darker >= 0 || dim -> HomeAction.Step(-StepSize)
            off >= 0 -> HomeAction.Off
            on >= 0 -> HomeAction.On
            activate >= 0 -> HomeAction.Activate
            else -> HomeAction.None
        }
        val rest = words.filterIndexed { i, w -> i !in used && w !in HomeGlue }
        if (rest.isEmpty() && action !is HomeAction.Step) return null
        return Intent.Home(action, rest)
    }

    /**
     * Farbe und die Positionen ihrer Wörter: „blue“, „warm white“, „cozy“. „Light warm“ und „warmer“ mit Licht im
     * Satz sind Weißtöne. Nur eine Farbe pro Satz; zwei Farben gehen an die KI.
     */
    internal fun color(words: List<String>): Pair<NamedColor, Set<Int>>? {
        val found = words.indices.mapNotNull { i -> ColorStems[words[i]]?.let { it to i } }.ifEmpty {
            if ("light" !in words) return null
            words.indices.mapNotNull { i ->
                when (words[i]) {
                    "warm", "warmer" -> NamedColor.WarmWhite to i
                    "cool", "cold", "cooler", "colder" -> NamedColor.ColdWhite to i
                    else -> null
                }
            }
        }
        if (found.map { it.first }.distinct().size != 1) return null
        var (color, _) = found.first()
        val used = found.map { it.second }.toMutableSet()
        if (color == NamedColor.NeutralWhite) {
            val i = used.first()
            when (words.getOrNull(i - 1)) {
                "warm" -> { color = NamedColor.WarmWhite; used += i - 1 }
                "cool", "cold" -> { color = NamedColor.ColdWhite; used += i - 1 }
                "neutral" -> { used += i - 1 }
            }
        }
        // „to blue“, „in blue“, „color blue“
        words.indices.filter { words[it] in setOf("color", "colour") || words[it] in setOf("in", "to") && it + 1 in used }.forEach { used += it }
        return color to used
    }

    // ---- Dauer --------------------------------------------------------------------------------------------------

    /** Dauer und die Positionen der Wörter, die sie ausmachen: „10 minutes“, „an hour and a half“, „half an hour“. */
    internal fun duration(words: List<String>): Pair<Duration, Set<Int>>? {
        var seconds = 0.0
        val used = mutableSetOf<Int>()
        var i = 0
        var lastUnit: Long? = null
        fun isArticle(j: Int) = words.getOrNull(j) in Articles
        while (i < words.size) {
            val w = words[i]
            // „half an hour“, „half hour“, „a quarter of an hour“, „three quarters of an hour“
            val fraction = Fractions[w]
            if (fraction != null || w == "quarters" && words.getOrNull(i - 1) == "3") {
                var j = i + 1
                if (words.getOrNull(j) == "of") j++
                if (isArticle(j)) j++
                val unit = unitOf(words.getOrNull(j))
                if (unit != null) {
                    val value = if (w == "quarters") 0.75 else fraction!!
                    seconds += value * unit; used += i..j
                    if (w == "quarters") used += i - 1
                    if (words.getOrNull(i - 1) in Articles && w != "quarters") used += i - 1
                    lastUnit = unit; i = j + 1; continue
                }
            }
            val amount = w.toDoubleOrNull() ?: if (w in Articles) 1.0 else null
            // „two and a half hours“
            if (amount != null && w !in Articles && words.getOrNull(i + 1) == "and" && isArticle(i + 2) && words.getOrNull(i + 3) == "half") {
                val unit = unitOf(words.getOrNull(i + 4))
                if (unit != null) { seconds += (amount + 0.5) * unit; used += i..i + 4; lastUnit = unit; i += 5; continue }
            }
            val unit = unitOf(words.getOrNull(i + 1))
            if (amount != null && unit != null) {
                seconds += amount * unit; used += setOf(i, i + 1); lastUnit = unit; i += 2
                // „an hour and a half“
                if (words.getOrNull(i) == "and" && isArticle(i + 1) && words.getOrNull(i + 2) == "half") {
                    seconds += 0.5 * unit; used += i..i + 2; i += 3
                } else if (words.getOrNull(i) == "and" && words.getOrNull(i + 1)?.toDoubleOrNull() != null) {
                    // „one hour and 30 minutes“: das „and“ gehört dazu
                    used += i; i++
                }
                continue
            }
            // „one hour thirty“: Zahl ohne Einheit direkt nach Stunden sind Minuten.
            if (amount != null && w !in Articles && lastUnit == 3600L && used.contains(i - 1)) {
                seconds += amount * 60; used += i; lastUnit = null; i++; continue
            }
            if (unitOf(w) != null && used.isEmpty() && (i == 0 || words[i - 1] in TimerWords)) {
                seconds += unitOf(w)!!; used += i; lastUnit = unitOf(w); i++; continue
            }
            i++
        }
        if (seconds < 1 || seconds > MaxTimer.seconds) return null
        return Duration.ofSeconds(seconds.toLong()) to used
    }

    private fun unitOf(word: String?): Long? = when (word) {
        "seconds" -> 1
        "minutes" -> 60
        "hours" -> 3600
        else -> null
    }

    private fun List<String>.containsSequence(vararg seq: String) = windowed(seq.size).any { it == seq.toList() }

    const val StepSize = 20
    const val CozyLevel = 40
    private val MaxTimer: Duration = Duration.ofHours(24)

    private val TimerWords = setOf("timer", "timers", "countdown")
    private val TimerGlue = setOf("in", "for", "of", "a", "an", "new", "start", "starting", "still", "long", "on", "at", "to", "with", "and", "about")
    private val AllWords = setOf("all", "every", "each")
    private val NameIntro = setOf("for", "named", "called", "labeled")
    private val CancelWords = setOf("cancel", "stop", "end", "delete", "remove", "off", "abort", "clear", "dismiss", "kill", "stopped")
    private val PauseWords = setOf("pause", "hold", "freeze", "halt")
    private val ResumeWords = setOf("resume", "continue", "unpause", "restart")
    private val BrighterWords = setOf("brighter", "brighten", "increase", "raise", "up", "more")
    private val DarkerWords = setOf("dimmer", "decrease", "lower", "down", "less", "dim")
    private val ActivateWords = setOf("scene", "activate", "start", "run", "launch", "enable", "trigger")
    private val ReturnWords = setOf("home", "back", "dock", "charge", "charging", "station", "base", "return")
    private val StartWords = setOf("start", "go", "begin", "run", "on")
    private val VacuumGlue = setOf(
        "in", "the", "to", "a", "an", "my", "our", "please", "and", "only", "also", "now", "right", "start", "starting", "go", "run",
        "send", "can", "you", "for", "on", "up", "of", "at", "room", "rooms", "begin", "your", "it", "all", "areas", "area",
    )
    private val WeatherWords = setOf(
        "weather", "forecast", "rain", "raining", "rainy", "umbrella", "jacket", "snow", "snowing", "snowy", "sunny", "sun", "storm",
    )
    private val WeatherGlue = setOf(
        "what", "whats", "how", "is", "it", "in", "will", "be", "going", "to", "today", "tomorrow", "day", "after", "like", "outside",
        "outdoors", "do", "i", "need", "an", "a", "bring", "take", "should", "tell", "show", "current", "now", "again", "there", "for",
        "the", "this", "tonight", "morning", "afternoon", "evening", "warm", "cold", "hot", "temperature", "degrees", "going", "wear",
        "check", "get", "have", "has", "gonna", "or", "going",
    )
    private val ColorStems = mapOf(
        "red" to NamedColor.Red, "orange" to NamedColor.Orange, "yellow" to NamedColor.Yellow, "green" to NamedColor.Green,
        "turquoise" to NamedColor.Turquoise, "teal" to NamedColor.Turquoise, "cyan" to NamedColor.Turquoise, "blue" to NamedColor.Blue,
        "purple" to NamedColor.Purple, "violet" to NamedColor.Purple, "pink" to NamedColor.Pink, "magenta" to NamedColor.Pink,
        "white" to NamedColor.NeutralWhite, "cozy" to NamedColor.WarmWhite, "cosy" to NamedColor.WarmWhite,
    )
    /** Wörter, die der Parser verbraucht, auch wenn sie keinen Wert tragen. */
    private val ActionWords = BrighterWords + DarkerWords + ActivateWords + setOf("on", "off", "dim")
    private val HomeGlue = setOf("to", "at", "a", "an", "it", "that", "this", "up", "down", "with", "and", "all")
        .minus(setOf("all"))
    private val Articles = setOf("a", "an")
    private val Fractions = mapOf("half" to 0.5, "quarter" to 0.25)

    /** Wörter, die in Timersätzen vorkommen, aber nie der Name sind. */
    private val NotNames: Set<String> by lazy {
        TimerWords + TimerGlue + CancelWords + PauseWords + ResumeWords + AllWords + NameIntro + Articles + Fractions.keys + setOf(
            "how", "long", "much", "time", "left", "remaining", "whats", "what", "is", "are", "does", "do", "it", "my", "mine", "which",
            "second", "first", "third", "no", "any", "show", "tell", "say", "running", "runs", "active", "when", "done", "ready", "new",
            "more", "plus", "minus", "and", "up", "down", "the", "again", "that", "this", "one", "ones", "other", "another",
        )
    }
    private val NotTimerTalk = setOf("cook", "boil", "bake", "take", "takes", "does", "heat", "fry", "grill", "roast", "drive", "get", "walk")
}
