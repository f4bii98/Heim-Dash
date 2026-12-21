package de.heimdash.assistant

import de.heimdash.assistant.intent.Interpretation
import de.heimdash.R
import de.heimdash.assistant.intent.CommandLanguages

/**
 * Wann sich die Sprachblase von selbst schließt. Reine Logik, damit sie ohne Oberfläche testbar ist.
 *
 * Grundsatz: Jedes Ergebnis schließt sich, sobald nicht mehr gesprochen wird und die Lesezeit ([linger]) um ist.
 * Hängt die Sprachausgabe (kein „fertig“), schließt [speakingFallback] trotzdem. Offen bleibt nur, was ausdrücklich
 * auf den Menschen wartet: Mikrofon-Erlaubnis, fehlendes Sprachpaket, eine laufende Freigabe, das Zuhören selbst.
 */
object AutoClose {
    /** Kürzeste und längste Lesezeit nach dem Ende der Sprachausgabe. */
    const val MinLinger = 4_000L
    const val MaxLinger = 12_000L
    private const val PerWord = 250L

    /**
     * Ausgeführter Befehl ohne Auskunft („Küche · Blau“): Das Licht zeigt schon, dass es geklappt hat, die Blase muss
     * nur kurz bestätigen.
     */
    const val QuickLinger = 1_800L

    /** Auswahl-Chips ohne Zuhören (Rückfragen aufgebraucht): Zeit zum Tippen. */
    const val ChooseLinger = 20_000L

    /** Nach einer unbeantworteten Rückfrage: weich ausblenden, ohne nochmals Lesezeit. */
    const val AfterFollowUpSilence = 600L

    /**
     * Ohne jede Änderung so lange in „Einen Moment …“ oder einer halben Antwort: Der Strom hängt, die Blase geht
     * trotzdem zu.
     */
    const val StallLimit = 90_000L

    /** Lesezeit für [text]: 4 s plus etwas pro Wort, höchstens 12 s. */
    fun linger(text: String): Long {
        val words = text.split(' ', '\n').count { it.isNotBlank() }
        return (MinLinger + words * PerWord).coerceIn(MinLinger, MaxLinger)
    }

    /**
     * Wie lange [text] ungefähr gesprochen wird, großzügig gerechnet, plus Lesezeit und Puffer. Danach schließt die
     * Blase auch dann, wenn die Sprachausgabe nie „fertig“ gemeldet hat.
     */
    fun speakingFallback(text: String): Long = speakingTime(text) + linger(text) + 10_000L

    /** Großzügige Sprechdauer (12 Zeichen pro Sekunde), mindestens 3 s. */
    fun speakingTime(text: String): Long = (text.length * 1_000L / 12).coerceAtLeast(3_000L)

    /**
     * Nach wie vielen Millisekunden ohne Änderung von [state] bzw. [active] sich die Blase schließt; `null`: Sie
     * bleibt bewusst offen. Jede Berührung startet die Zählung neu.
     */
    fun delay(state: AssistantState, active: Boolean): Long? = when (state) {
        // Gleich geht es los, bzw. es braucht eine Handlung des Menschen.
        AssistantState.Idle, AssistantState.NeedsPermission, is AssistantState.Unavailable -> null
        // Zuhören und Freigaben haben eigene Zeitlimits im Ablauf.
        is AssistantState.Listening, is AssistantState.Permission -> null
        is AssistantState.Working -> StallLimit
        is AssistantState.Answer -> when {
            !state.finished -> StallLimit
            active -> speakingFallback(state.text)
            else -> linger(state.text)
        }
        // Ein ausgeführter Befehl („Küche aus“) schließt nach kurzer Bestätigung; eine Auskunft bleibt zum Lesen stehen.
        is AssistantState.Done -> when {
            active -> speakingFallback(state.text)
            state.answer -> linger(state.text)
            else -> QuickLinger
        }
        is AssistantState.Choose -> if (active) speakingFallback(state.question) else ChooseLinger
        is AssistantState.Failed -> if (active) speakingFallback(state.text) else linger(state.text)
        is AssistantState.NotUnderstood -> if (active) speakingFallback(NotUnderstoodText) else linger(NotUnderstoodText)
        is AssistantState.Closing -> AfterFollowUpSilence
    }

    const val NotUnderstoodText = "Das kann ich noch nicht"
}

/**
 * Rückfragen: Nach einer Frage des Assistenten hört er direkt wieder zu, ohne Wakeword, höchstens [MaxRounds] Mal
 * hintereinander. Erkannt wird eine Rückfrage bevorzugt am ausdrücklichen Signal (Auswahl, Werkzeug
 * `expects_reply`), sonst an einem Fragezeichen am Ende.
 */
object FollowUp {
    const val MaxRounds = 3

    /** So lange Stille nach einer Rückfrage, dann endet das Zuhören. */
    const val Silence = 7_000L

    /** Endet [text] mit einer Frage? Anführungszeichen, Klammern und Auslassungspunkte am Ende zählen nicht. */
    fun endsWithQuestion(text: String): Boolean =
        text.trimEnd().trimEnd('“', '”', '"', '»', '«', ')', '…', ' ').endsWith('?')

    /**
     * Ob nach [state] zugehört werden soll. [explicit]: Die KI hat ausdrücklich eine Antwort erbeten. [round]: so viele
     * Rückfragen wurden in diesem Gespräch schon beantwortet bzw. abgewartet.
     */
    fun expectsReply(state: AssistantState, explicit: Boolean, round: Int, limit: Int = MaxRounds): Boolean {
        if (round >= limit) return false
        return when (state) {
            is AssistantState.Choose -> true
            is AssistantState.Answer -> state.finished && (explicit || endsWithQuestion(state.text))
            is AssistantState.Done -> explicit || endsWithQuestion(state.text)
            else -> false
        }
    }

    /** Was eine gesprochene Antwort auf eine Auswahl-Rückfrage bedeutet. */
    sealed interface Reply {
        data class Pick(val option: Interpretation.Option) : Reply
        data object Decline : Reply
        /** Keine Option erkannt; als ergänzter Satz neu verstehen. */
        data object Other : Reply
    }

    private val YesDe = setOf("ja", "jawohl", "jo", "jep", "okay", "ok", "genau", "gerne", "gern", "bitte", "mach", "machs", "klar", "sicher", "richtig", "passt")
    private val NoDe = setOf("nein", "nee", "ne", "noe", "nicht", "abbrechen", "abbruch", "stopp", "stop", "vergiss", "egal", "lass")
    private val YesEn = setOf("yes", "yeah", "yep", "yup", "sure", "okay", "ok", "please", "correct", "right", "go", "definitely", "absolutely", "do")
    private val NoEn = setOf("no", "nope", "nah", "not", "cancel", "abort", "stop", "forget", "never", "nevermind", "dont", "leave")

    /**
     * Ordnet [heard] einer der [options] zu: über den Namen („Büro“, „im Büro“) oder, bei einer einzigen Option wie
     * „Ja“, über Zustimmung. „Nein“ oder „abbrechen“ lehnt ab.
     */
    fun match(heard: String, options: List<Interpretation.Option>): Reply {
        val rules = CommandLanguages.current()
        val (yesWords, noWords) = if (rules.lang == Lang.De) YesDe to NoDe else YesEn to NoEn
        val words = rules.name(heard)
        if (words.isEmpty()) return Reply.Other
        val byName = options.filter { option ->
            val label = rules.name(option.label)
            label.isNotEmpty() && label.all { it in words }
        }
        // Bei mehreren Treffern („Licht“ in „Licht Küche“ und „Licht Flur“) gewinnt der längste Name.
        byName.maxByOrNull { rules.name(it.label).size }?.let { best ->
            if (byName.count { rules.name(it.label).size == rules.name(best.label).size } == 1) return Reply.Pick(best)
        }
        if (words.any { it in noWords }) return Reply.Decline
        if (words.any { it in yesWords }) {
            val yes = options.singleOrNull() ?: options.firstOrNull { rules.name(it.label) == rules.name(tx(R.string.assistant_yes)) }
            if (yes != null) return Reply.Pick(yes)
        }
        return Reply.Other
    }
}

/**
 * Was die Sprachblase über den Ablauf zeigt, abgeleitet aus Zustand, laufendem Ablauf, Sprachausgabe und Rückfrage.
 * Reine Logik, damit die Zuordnung ohne Oberfläche testbar ist.
 */
data class VoiceActivity(val phase: Phase, val followUp: Boolean = false) {
    enum class Phase {
        /** Nichts läuft oder es wartet auf eine Handlung (Mikrofon erlauben, Sprachpaket laden). */
        Idle,
        /** Mikrofon offen: man darf sprechen. Mit [followUp] als Antwort auf eine Rückfrage. */
        Listening,
        /** Mikrofon zu, er wertet aus oder fragt die KI. */
        Thinking,
        /** Die Sprachausgabe läuft, es wird nicht zugehört. Mit [followUp] ist es eine Rückfrage. */
        Speaking,
        /** Rückfrage gestellt, gleich geht das Mikrofon wieder auf. */
        AwaitingReply,
        /** Ergebnis steht, das Gespräch ist vorbei (oder wartet nur noch auf ein Antippen). */
        Finished,
    }

    companion object {
        fun of(state: AssistantState, active: Boolean, speaking: Boolean, replyExpected: Boolean): VoiceActivity = when (state) {
            AssistantState.Idle, AssistantState.NeedsPermission, is AssistantState.Unavailable -> VoiceActivity(Phase.Idle)
            is AssistantState.Listening -> VoiceActivity(Phase.Listening, followUp = state.prompt != null)
            is AssistantState.Working -> VoiceActivity(Phase.Thinking)
            is AssistantState.Closing -> VoiceActivity(Phase.Finished)
            is AssistantState.Permission -> VoiceActivity(Phase.Finished)
            else -> when {
                !active -> VoiceActivity(Phase.Finished)
                speaking -> VoiceActivity(Phase.Speaking, followUp = replyExpected)
                // Die KI schreibt noch weiter (zwischen zwei Sätzen oder während eines Werkzeugs).
                state is AssistantState.Answer && !state.finished -> VoiceActivity(Phase.Thinking)
                replyExpected -> VoiceActivity(Phase.AwaitingReply, followUp = true)
                else -> VoiceActivity(Phase.Finished)
            }
        }
    }
}
