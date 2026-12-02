package de.heimdash.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.assistant.ai.AiSource
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AnswerCard
import de.heimdash.assistant.ai.AiEvent
import de.heimdash.assistant.ai.AiException
import de.heimdash.assistant.ai.AiStop
import de.heimdash.assistant.ai.AiToolResult
import de.heimdash.assistant.ai.AiTurn
import de.heimdash.assistant.ai.AiUsage
import de.heimdash.assistant.ai.ExpectsReplyTool
import de.heimdash.assistant.ai.ToolOutcome
import de.heimdash.assistant.ai.SentenceChunker
import de.heimdash.assistant.intent.Catalog
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.assistant.intent.NameCorrector
import de.heimdash.assistant.intent.IntercomCommand
import de.heimdash.assistant.intent.ShoppingCommands
import de.heimdash.data.ShoppingList
import de.heimdash.data.ShoppingUnavailable
import de.heimdash.assistant.intent.VoiceCommands
import de.heimdash.data.HomeState
import android.util.Log
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.stripWakeWord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import de.heimdash.identity.ConversationIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Für [AssistantCoordinator.runExternal]: was die Blase zeigt, und der Startton vor erneutem Zuhören. */
interface ExternalTurn {
    fun show(state: AssistantState)
    suspend fun startTone()
    /**
     * Die Antwort wird gerade hörbar ausgegeben ([on]); [replyNext]: Es ist eine Rückfrage, danach wird wieder
     * zugehört. Nur für die Anzeige.
     */
    fun speaking(on: Boolean, replyNext: Boolean = false) = Unit
}

/** Was die Sprachblase gerade zeigt. */
sealed interface AssistantState {
    data object Idle : AssistantState
    /** Mikrofon noch nicht erlaubt; die Oberfläche fragt nach. */
    data object NeedsPermission : AssistantState
    /** Keine Offline-Erkennung für Deutsch. [canDownload]: Das Sprachpaket lässt sich laden. */
    data class Unavailable(val canDownload: Boolean) : AssistantState
    /**
     * Mikrofon offen. [prompt]: die Rückfrage, auf die gerade ohne Wakeword eine Antwort erwartet wird
     * („Für wie lange?“); die Blase zeigt sie, bis gesprochen wird.
     */
    data class Listening(
        val partial: String = "",
        val level: Float = 0f,
        val prompt: String? = null,
        /** Es wird gesprochen, aber der Erkenner liefert (noch) keinen Zwischentext, etwa Home Assistant. */
        val hearing: Boolean = false,
    ) : AssistantState
    data class Working(val transcript: String) : AssistantState
    /** [answer]: eine Auskunft („Noch 3 Minuten“) statt einer ausgeführten Aktion. */
    /** [app]: passende App, die hinter der Blase aufgeht; die Blase zeigt dazu eine Karte, die sie nach vorn holt. */
    data class Done(val transcript: String, val text: String, val answer: Boolean = false, val app: AnswerApp? = null) : AssistantState
    data class Choose(val transcript: String, val question: String, val options: List<Interpretation.Option>) : AssistantState
    data class Permission(val transcript: String, val question: String) : AssistantState
    data class NotUnderstood(val transcript: String) : AssistantState
    /**
     * Antwort der KI auf etwas, das HeimDash nicht selbst versteht. [text] wächst mit dem Strom, gesprochen wird
     * Satz für Satz schon währenddessen; [finished], wenn die Antwort vollständig ist.
     */
    data class Answer(
        val transcript: String,
        val text: String,
        val finished: Boolean = false,
        /** Was die KI dabei ausgeführt hat, z. B. „Küche · 40 %“. */
        val actions: List<String> = emptyList(),
        val sources: List<AiSource> = emptyList(),
        /** Karten aus Tool-Ergebnissen, z. B. das geöffnete Rezept. */
        val cards: List<AnswerCard> = emptyList(),
    ) : AssistantState
    data class Failed(val transcript: String?, val text: String) : AssistantState

    /**
     * Auf eine Rückfrage kam keine Antwort: Zuhören beendet, die Blase blendet mit [shown] weich aus, ohne nochmals
     * Lesezeit.
     */
    data class Closing(val shown: AssistantState) : AssistantState
}

/**
 * Ablauf einer Sprachanfrage: zuhören → verstehen → ausführen → Ergebnis zeigen. Genau eine Aufnahme zur Zeit;
 * [cancel] beendet sie sofort und verwirft alles, was noch nicht ausgeführt wurde.
 */
class AssistantCoordinator(
    private val home: HomeState,
    private val speech: SpeechToText,
    private val scope: CoroutineScope,
    /** Raum dieses Tablets, bei jeder Anfrage neu gelesen, damit eine geänderte Einstellung sofort gilt. */
    private val hereRoomId: () -> String? = { null },
    private val output: VoiceOutput = SilentOutput,
    private val silenceLimit: Long = SilenceLimit,
    private val listenLimit: Long = ListenLimit,
    /** Wer spricht (Gesicht, Stimme, manuelle Wahl); einmal pro Gespräch abgefragt. */
    private val identify: () -> ConversationIdentity = { ConversationIdentity.Uncertain("Keine Erkennung") },
    /** KI für alles, was lokal nicht verstanden wird; `null`, wenn sie aus ist oder kein Schlüssel hinterlegt ist. */
    private val ai: (ConversationIdentity?) -> AiAssistant? = { null },
    private val firstAnswerLimit: Long = FirstAnswerLimit,
    private val speechOutputLimit: Long = 60_000L,
    /** Ein lokal verstandener Befehl wurde ausgeführt; die Oberfläche zeigt dazu die passende App. */
    private val onExecuted: (Command) -> Unit = {},
    /**
     * Lokale Fachbefehle vor allem anderen, etwa „weiter“ im Kochmodus. Liefert die gesprochene Antwort oder `null`,
     * wenn der Satz nicht dazugehört.
     */
    private val local: suspend (String) -> String? = { null },
    /** Setzt Artikel auf die Einkaufsliste; wirft [ShoppingUnavailable] mit einem fertigen Satz, wenn das nicht geht. */
    private val addToShoppingList: suspend (List<String>) -> Unit = { ShoppingList.add(it) },
    /** Offene Einträge der Einkaufsliste; wirft [ShoppingUnavailable] wie [addToShoppingList]. */
    private val readShoppingList: suspend () -> List<String> = { ShoppingList.openItems().second.map { it.summary } },
    /** Eine lokale Antwort hat eine App, die hinter der Blase aufgehen soll (etwa die Einkaufsliste). */
    private val onAnswerApp: (AnswerApp) -> Unit = {},
    /** Höchstens so viele Rückfragen hintereinander mit erneutem Zuhören ohne Wakeword; 0 schaltet es ab. */
    private val followUps: Int = FollowUp.MaxRounds,
    /** Stille nach einer Rückfrage, bis das Zuhören endet. */
    private val followUpSilence: Long = FollowUp.Silence,
    /** Wetter am Ort des Tablets für „Wie wird das Wetter morgen?“ ohne KI. */
    weather: suspend () -> de.heimdash.data.WeatherReport? = { null },
    /** Musik für „Pause“, „Nächstes Lied“, „Lauter“ ohne KI; `null` ohne Musikdienst. */
    music: de.heimdash.assistant.ai.MusicControl? = null,
) {
    var state by mutableStateOf<AssistantState>(AssistantState.Idle)
        private set

    /** Solange zugehört, verarbeitet oder gesprochen wird; dann ruht das Wakeword und gibt das Mikrofon frei. */
    var active by mutableStateOf(false)
        private set

    /**
     * Identitätskontext des laufenden Gesprächs, festgehalten beim ersten Verstehen und bis zum nächsten Gespräch
     * gleich, auch wenn die Kamera inzwischen jemand anderen sieht. [ConversationIdentity.Uncertain] heißt: keine
     * persönlichen Daten, sondern nachfragen oder Profil wählen lassen.
     */
    var identity by mutableStateOf<ConversationIdentity?>(null)
        private set

    /** Die Sprachausgabe spricht gerade hörbar (nicht bei reinen Tönen oder „Nur Text“). */
    var speaking by mutableStateOf(false)
        private set

    /**
     * Das gerade gezeigte Ergebnis ist eine Rückfrage: Nach der Sprachausgabe geht das Mikrofon ohne Wakeword wieder
     * auf. Bleibt bis zum Beginn des erneuten Zuhörens gesetzt.
     */
    var replyExpected by mutableStateOf(false)
        private set

    /** Was die Blase über den Zustand zeigt: hört zu, denkt, spricht, wartet auf Antwort, fertig. */
    val activity: VoiceActivity get() = VoiceActivity.of(state, active, speaking, replyExpected)

    /** Runde der laufenden Rückfragen-Folge; `null`, wenn nach diesem Ablauf nicht wieder zugehört wird. */
    private var followUpRound: Int? = null

    private val dispatcher = ActionDispatcher(home, weather, music)
    private var job: Job? = null
    private var nextRequest = 1L

    /** Vom Wakeword gestartet und noch nicht beendet; ein [start] vom sich öffnenden Overlay ändert dann nichts. */
    private var fromWake = false
    private var permission: CompletableDeferred<Boolean>? = null

    /** KI-Verlauf der letzten Antwort, damit eine Antwort auf ihre Rückfrage im selben Gespräch weitergeht. */
    private class AiThread(val assistant: AiAssistant, val history: List<AiTurn>, val expectsReply: Boolean)
    private var aiThread: AiThread? = null

    /** Spricht eine Durchsage ohne Gespräch (etwa die Müll-Erinnerung). Läuft gerade ein Gespräch, bleibt sie stumm. */
    suspend fun announce(text: String) {
        if (active) return
        output.announce(text)
    }

    /**
     * Start durch das Wakeword: sofort zuhören, mit dem lückenlos weitergereichten Audio ab dem Treffer, ohne Startton
     * (er würde mit aufgenommen). Das Wakeword [word], etwa „Okay Nabu“, wird aus dem Transkript entfernt.
     */
    fun startFromWake(feed: WakeAudioFeed?, word: String) {
        begin(feed, word)
        fromWake = true
    }

    /**
     * Ein Gespräch, das jemand anderes führt, etwa Home Assistant, wenn das Tablet als Sprachsatellit läuft. Die
     * Sprachblase zeigt nur an, was [block] meldet; Musik bleibt währenddessen leiser. Schließen der Blase oder ein
     * neues Gespräch bricht [block] ab, wie bei einer eigenen Anfrage.
     */
    fun runExternal(feed: WakeAudioFeed?, block: suspend ExternalTurn.() -> Unit) {
        cancel()
        identity = null
        val turn = object : ExternalTurn {
            override fun show(state: AssistantState) {
                // Neues Zuhören oder Verarbeiten: Die vorige Rückfrage ist beantwortet.
                if (state is AssistantState.Listening || state is AssistantState.Working) replyExpected = false
                this@AssistantCoordinator.state = state
            }
            override suspend fun startTone() = output.beginListening()
            override fun speaking(on: Boolean, replyNext: Boolean) {
                speaking = on
                replyExpected = replyNext
            }
        }
        track(scope.launch {
            try {
                state = AssistantState.Listening()
                output.beginQuietly()
                turn.block()
            } finally {
                speaking = false
                replyExpected = false
                output.end()
            }
        }.also { job ->
            job.invokeOnCompletion { cause ->
                feed?.close()
                if (cause != null) Log.d(TimingTag, "Externes Gespräch beendet: $cause")
            }
        })
        // Das sich öffnende Overlay startet dann keine eigene Aufnahme.
        fromWake = true
    }

    /**
     * Ersetzt das eigene Zuhören beim Öffnen der Blase, etwa im Satellitenmodus: Dann hört Home Assistant zu.
     * `null` = HeimDash selbst.
     */
    var external: (() -> Unit)? = null

    fun start(micAllowed: Boolean) {
        if (fromWake && active) return
        if (!micAllowed) {
            cancel()
            identity = null
            state = AssistantState.NeedsPermission
            return
        }
        external?.let {
            it()
            return
        }
        begin(null, null)
    }

    private fun begin(feed: WakeAudioFeed?, word: String?) {
        cancel()
        identity = null
        track(scope.launch {
            // Startton sofort beim Herunterziehen, nicht erst nach der Prüfung der Spracherkennung (die dauert spürbar).
            val tone = if (feed == null) async { output.beginListening() } else null
            val availability = speech.availability()
            if (availability == SpeechAvailability.Unsupported || availability == SpeechAvailability.NeedsDownload) {
                // Der Ton läuft schon und hat die Musik abgesenkt: ausklingen lassen, dann wieder laut.
                tone?.await()
                output.end()
                state = AssistantState.Unavailable(canDownload = availability == SpeechAvailability.NeedsDownload)
                return@launch
            }
            converse {
                state = AssistantState.Listening()
                val heard = if (feed != null && word != null) {
                    // Musik absenken, aber kein Startton: Die Aufnahme läuft schon.
                    output.beginQuietly()
                    listenAfterWake(feed, word)
                } else {
                    // Erst zuhören, wenn der Startton verklungen ist, damit die Erkennung ihn nicht mithört.
                    tone?.await()
                    listen()
                }
                when (heard) {
                    is Hearing.Final -> understand(heard.text)
                    is Hearing.Error -> state = heard.reason.toState()
                    else -> Unit
                }
            }
        }.also { job -> job.invokeOnCompletion { feed?.close() } })
    }

    /**
     * Zuhören mit dem Audio ab dem Wakeword. Lehnt der Erkenner die fremde Audioquelle ab, bevor er etwas erkannt hat,
     * oder blieb nach dem Entfernen des Wakewords nichts übrig („Hey Jarvis“ … Pause), wird normal mit eigenem
     * Mikrofon weiter zugehört; vorher gibt der Wakeword-Recorder das Mikrofon frei.
     */
    private suspend fun listenAfterWake(feed: WakeAudioFeed, word: String): Hearing {
        val first = listen(feed, word)
        val text = (first as? Hearing.Final)?.text
        if (text != null && text.isNotBlank()) return Hearing.Final(text)
        val rejected = first is Hearing.Error && first.reason in setOf(HearingError.Other, HearingError.Busy)
        if (text == null && !rejected) return first
        Log.d(TimingTag, if (rejected) "Fremde Audioquelle abgelehnt, eigenes Mikrofon" else "Nur das Wakeword gehört, weiter zuhören")
        feed.closeAndAwait()
        state = AssistantState.Listening()
        output.beginListening()
        return listen(word = word)
    }

    private fun HearingError.toState(): AssistantState = when (this) {
        HearingError.NothingHeard -> AssistantState.Failed(null, "Ich habe nichts gehört")
        HearingError.LanguageMissing -> AssistantState.Unavailable(canDownload = false)
        HearingError.NoPermission -> AssistantState.NeedsPermission
        HearingError.Busy -> AssistantState.Failed(null, "Das Mikrofon ist gerade belegt")
        HearingError.Other -> AssistantState.Failed(null, "Die Spracherkennung hat nicht geklappt")
    }

    /**
     * Ein Gespräch: [first] wie gehabt mit Rückmeldung, danach, solange der Assistent eine Rückfrage gestellt hat,
     * erneut zuhören, ohne Wakeword und erst nach dem Ende der eigenen Sprachausgabe (sonst hörte er sich selbst).
     * Höchstens [followUps] Runden; bleibt es [followUpSilence] lang still, endet das Zuhören und die Blase schließt.
     */
    private suspend fun converse(first: suspend () -> Unit) {
        aiThread = null
        // Nicht im finally zurücksetzen: Ein abgebrochener Ablauf räumt erst auf, wenn der nächste schon läuft.
        followUpRound = 0
        withFeedback(first)
        var round = 0
        while (true) {
            val asked = state
            val thread = aiThread
            aiThread = null
            if (!FollowUp.expectsReply(asked, thread?.expectsReply == true, round, followUps)) return
            round++
            followUpRound = round
            val prompt = when (asked) {
                is AssistantState.Choose -> asked.question
                is AssistantState.Answer -> asked.text
                is AssistantState.Done -> asked.text
                else -> null
            }
            log { Log.d(TimingTag, "Rückfrage $round: höre ohne Wakeword zu") }
            val heard = withFeedbackResult {
                // Startton wie beim Herunterziehen: Er zeigt hörbar, dass das Mikrofon wieder offen ist.
                output.beginListening()
                state = AssistantState.Listening(prompt = prompt)
                replyExpected = false
                val heard = listen(silence = followUpSilence, prompt = prompt)
                when (heard) {
                    is Hearing.Final -> if (heard.text.isNotBlank()) reply(asked, thread, heard.text)
                    else -> Unit
                }
                heard
            }
            val text = (heard as? Hearing.Final)?.text
            if (text.isNullOrBlank()) {
                // Keine Antwort: still schließen. Echte Fehler (Mikrofon belegt …) zeigen, was los ist.
                state = when {
                    heard is Hearing.Error && heard.reason != HearingError.NothingHeard -> heard.reason.toState()
                    else -> AssistantState.Closing(asked)
                }
                return
            }
        }
    }

    /** Antwort [heard] auf die Rückfrage [asked] im Zusammenhang verstehen. */
    private suspend fun reply(asked: AssistantState, thread: AiThread?, heard: String) {
        // „Danke“, „nichts“, „stopp“ beenden jede Rückfrage sofort, auch eine der KI.
        if (VoiceCommands.interpret(heard, home.voiceCatalog(hereRoomId())).let { it is Interpretation.Run && it.command == Command.Dismiss }) {
            return dismiss(heard)
        }
        when {
            asked is AssistantState.Choose -> when (val r = FollowUp.match(heard, asked.options)) {
                is FollowUp.Reply.Pick -> execute(asked.transcript, r.option.command)
                FollowUp.Reply.Decline -> state = AssistantState.Done(heard, "Okay, abgebrochen", answer = true)
                // „Licht an“ → „In welchem Raum?“ → „in der Küche“: als ergänzter Satz neu verstehen. Ist die Antwort
                // selbst ein vollständiger Befehl, gilt sie allein; sonst würden etwa zwei Timer-Angaben addiert.
                FollowUp.Reply.Other -> understand(if (standsAlone(heard)) heard else "${asked.transcript} $heard")
            }
            thread != null && asked is AssistantState.Answer -> {
                val transcript = NameCorrector.correct(heard, home.voiceCatalog(hereRoomId()))
                ask(transcript, thread.assistant, thread.history + AiTurn.User(transcript))
            }
            else -> understand(heard)
        }
    }

    private fun standsAlone(heard: String): Boolean =
        requiresExtendedTools(heard) || ShoppingCommands.parse(heard) != null || ShoppingCommands.query(heard) != null ||
            VoiceCommands.interpret(heard, home.voiceCatalog(hereRoomId())) is Interpretation.Run

    private fun track(running: Job) {
        job = running
        active = true
        running.invokeOnCompletion {
            if (job === running) {
                active = false
                fromWake = false
            }
        }
    }

    /**
     * Führt [block] aus und meldet das Ergebnis per Ton oder Sprache. Musik bleibt bis zum Ende der Rückmeldung
     * leiser; bei Abbruch endet die Ausgabe sofort.
     */
    private suspend fun withFeedback(block: suspend () -> Unit) { withFeedbackResult(block) }

    private suspend fun <T> withFeedbackResult(block: suspend () -> T): T {
        try {
            val result = block()
            // Vor dem Sprechen festlegen, ob danach wieder zugehört wird; dieselbe Regel wie in [conversation].
            replyExpected = mayFollowUp(state, aiThread?.expectsReply == true)
            when (val s = state) {
                is AssistantState.Done -> (if (s.answer) Cue.Answer else Cue.Done).let { cue -> boundedSpeech(s.text, cue) { output.respond(cue, s.text) } }
                is AssistantState.Choose -> boundedSpeech(s.question, Cue.Question) { output.respond(Cue.Question, s.question) }
                is AssistantState.NotUnderstood -> boundedSpeech(AutoClose.NotUnderstoodText, Cue.Problem) { output.respond(Cue.Problem, AutoClose.NotUnderstoodText) }
                is AssistantState.Failed -> boundedSpeech(s.text, Cue.Problem) { output.respond(Cue.Problem, s.text) }
                else -> Unit
            }
            return result
        } finally {
            speaking = false
            output.end()
        }
    }

    /**
     * Auch bei fehlendem TTS-Endsignal das Gespräch und die Musik wieder freigeben: nach der großzügig geschätzten
     * Sprechdauer von [text] plus Puffer, höchstens [speechOutputLimit].
     */
    private suspend fun boundedSpeech(text: String, cue: Cue, block: suspend () -> Unit) {
        val limit = (AutoClose.speakingTime(text) * 2 + 8_000L).coerceAtMost(speechOutputLimit)
        // Nur echte Sprache zählt als „spricht“; ein kurzer Ton nicht.
        speaking = output.speaks(cue)
        try {
            if (withTimeoutOrNull(limit) { block(); true } == null) {
                log { Log.w(TimingTag, "Sprachausgabe hat nach $limit ms kein Ende gemeldet") }
                output.end()
            }
        } finally {
            speaking = false
        }
    }

    /** Ob nach [shown] im laufenden Gespräch wieder zugehört wird. */
    private fun mayFollowUp(shown: AssistantState, explicit: Boolean): Boolean {
        val round = followUpRound ?: return false
        return FollowUp.expectsReply(shown, explicit, round, followUps)
    }

    /** Antwort auf eine Rückfrage. */
    fun choose(option: Interpretation.Option) {
        val transcript = (state as? AssistantState.Choose)?.transcript ?: return
        job?.cancel()
        track(scope.launch { converse { execute(transcript, option.command) } })
    }

    fun approveTool(approved: Boolean) { permission?.complete(approved) }

    /**
     * Eine Anfrage ohne Zuhören, etwa aus einem Knopf der Rezepte-App („Was koche ich heute?“). Läuft wie eine
     * gesprochene Frage, mit Antwort in der Sprachblase.
     */
    fun askText(text: String) {
        cancel()
        identity = null
        followUpRound = null
        // Ohne Rückfrage-Zuhören: askText läuft auch ohne sichtbare Blase (Rezepte), dann darf das Mikrofon nicht
        // von selbst aufgehen.
        track(scope.launch { aiThread = null; withFeedback { understand(text) } })
        // Wie beim Wakeword: Das sich öffnende Overlay startet dann keine neue Aufnahme.
        fromWake = true
    }

    fun cancel() {
        val running = job ?: return run { state = AssistantState.Idle }
        running.cancel()
        permission?.cancel()
        permission = null
        job = null
        active = false
        fromWake = false
        speaking = false
        replyExpected = false
        // Sofort still, nicht erst wenn der abgebrochene Ablauf aufgeräumt hat.
        output.end()
        state = AssistantState.Idle
    }

    fun downloadLanguage() = speech.download()

    // Für die Einstellungen
    suspend fun speechAvailability() = speech.availability()
    suspend fun germanVoices() = output.germanVoices()
    suspend fun previewVoice() = output.preview()
    /** Nur die Erkennung, ohne Verstehen und Ausführen; für den Erkennungstest. */
    fun listenOnly(feed: WakeAudioFeed?): Flow<Hearing> = speech.listen(feed)

    /**
     * Sammelt bis zum Endergebnis. Nach [silenceLimit] ohne Sprache Abbruch, nach [listenLimit] gilt das bisher
     * Erkannte als Endergebnis. Beide Zeiten laufen erst, wenn der Erkenner bereit ist ([Hearing.Ready]): Ein Modell,
     * das beim ersten Mal noch lädt, frisst sonst die ganze Zeit, und es hieße „nichts gehört“, obwohl gesprochen wurde.
     * Höchstens [ReadyLimit] wird darauf gewartet; jede andere Meldung zählt ebenfalls als bereit. Mit [word] zählt nur, was nach dem Wakeword kam, auch in der Anzeige.
     * Startwerte aus dem Plan: [SilenceLimit], [ListenLimit].
     */
    private suspend fun listen(
        feed: WakeAudioFeed? = null,
        word: String? = null,
        silence: Long = silenceLimit,
        /** Rückfrage, auf die geantwortet wird; bleibt in der Anzeige, bis gesprochen wird. */
        prompt: String? = null,
    ): Hearing = coroutineScope {
        var partial = ""
        var silent = false
        var recognizing = false
        var speechStarted = false
        val ready = CompletableDeferred<Unit>()
        // Ein einfacher Hausbefehl („Licht im Schlafzimmer an“) gilt schon nach kurzer Stille als fertig, nicht erst nach
        // der langen Pause, die für längere Fragen gedacht ist. Nach einer Rückfrage nicht: Dort wird geantwortet.
        val catalog = home.voiceCatalog(hereRoomId())
        val quick: ((String) -> Boolean)? = if (prompt != null) null else { text ->
            val said = NameCorrector.correct(word?.let { stripWakeWord(text, it) } ?: text, catalog)
            isQuickCommand(said, catalog)
        }
        val heard = async {
            speech.listen(feed, quick)
                .transformWhile { emit(it); !it.isEnd() }
                .onEach { h ->
                    // Wer schon Pegel oder Text liefert, ist auch bereit.
                    ready.complete(Unit)
                    when (h) {
                        is Hearing.Partial -> {
                            partial = liveTranscript(word?.let { stripWakeWord(h.text, it) } ?: h.text)
                            state = AssistantState.Listening(partial, (state as? AssistantState.Listening)?.level ?: 0f, prompt, speechStarted)
                        }
                        is Hearing.Level -> if (!recognizing) { state = AssistantState.Listening(partial, h.value, prompt, speechStarted) }
                        Hearing.SpeechStarted -> {
                            speechStarted = true
                            if (!recognizing) state = AssistantState.Listening(partial, (state as? AssistantState.Listening)?.level ?: 0f, prompt, hearing = true)
                        }
                        Hearing.Recognizing -> { recognizing = true; state = AssistantState.Working(partial.ifBlank { "Sprache wird erkannt …" }) }
                        else -> Unit
                    }
                }
                .filter { it.isEnd() }
                .lastOrNull()
        }
        val watchdog = launch {
            withTimeoutOrNull(ReadyLimit) { ready.await() }
            delay(silence)
            if (partial.isEmpty() && !recognizing && !speechStarted) {
                silent = true
                heard.cancel()
                return@launch
            }
            // Nach einer Rückfrage ist die Stille länger eingestellt; wer dann zu sprechen beginnt, darf ausreden.
            val total = if (silence > silenceLimit) maxOf(listenLimit, silence + ListenAfterSpeech) else listenLimit
            delay((total - silence).coerceAtLeast(0))
            if (recognizing) delay(16_000)
            heard.cancel()
        }
        val result = try {
            heard.await()
        } catch (e: CancellationException) {
            ensureActive()
            null
        }
        watchdog.cancel()
        val nothing = Hearing.Error(HearingError.NothingHeard)
        when {
            silent -> nothing
            // Zeit abgelaufen oder „nichts erkannt“, obwohl schon Text da war: das Erkannte nehmen.
            (result == null || result == nothing) && partial.isNotBlank() -> Hearing.Final(partial)
            result is Hearing.Final && word != null -> Hearing.Final(stripWakeWord(result.text, word))
            else -> result ?: nothing
        }
    }

    private fun Hearing.isEnd() = this is Hearing.Final || this is Hearing.Error

    /** Eindeutige Haussteuerung ohne Rückfrage und ohne KI: darf die Aufnahme früh beenden. */
    private fun isQuickCommand(text: String, catalog: Catalog): Boolean {
        if (text.isBlank() || VoiceCommands.needsAi(text, catalog)) return false
        val run = VoiceCommands.interpret(text, catalog) as? Interpretation.Run ?: return false
        return when (run.command) {
            is Command.SetPower, is Command.SetLevel, is Command.ActivateScene, is Command.SetColor, is Command.Cover -> true
            else -> false
        }
    }

    /**
     * Lokal zuerst; ist sich der Parser nicht sicher, entscheidet die KI, falls eingerichtet: bei Licht- und
     * Szenenbefehlen mit mehreren Zielen, Stimmungen oder Schritten ([VoiceCommands.needsAi]), wenn er kein passendes
     * Ziel findet, und bei allem, was er gar nicht versteht. Timer, Saugroboter, Wetter und einfache Farben bleiben
     * lokal: Sie laufen ohne Netz in Sekundenbruchteilen, und danach wird nicht weiter zugehört (siehe [FollowUp]).
     */
    private suspend fun understand(heard: String) {
        // Verhörte Namen aus dem Haus-Katalog ausbessern („Wiki Schreibtischlampe“ → „Vickys Schreibtischlampe“).
        val transcript = NameCorrector.correct(heard, home.voiceCatalog(hereRoomId()))
        state = AssistantState.Working(transcript)
        if (identity == null) identity = identify()
        local(transcript)?.let { reply ->
            state = AssistantState.Done(transcript, reply, answer = true)
            return
        }
        val catalog = home.voiceCatalog(hereRoomId())
        // „Durchsage (in der Küche)“: Gegensprechen öffnen; die Blase geht sofort zu, damit das Mikrofon frei wird.
        IntercomCommand.parse(transcript, catalog.rooms)?.let { request ->
            output.end()
            state = AssistantState.Closing(AssistantState.Done(transcript, "Durchsage"))
            de.heimdash.intercom.Intercom.open(request.roomId?.let { de.heimdash.intercom.Intercom.Preset.Room(it) } ?: de.heimdash.intercom.Intercom.Preset.Everywhere)
            return
        }
        val meaning = VoiceCommands.interpret(transcript, catalog)
        if (meaning is Interpretation.Run) {
            val command = meaning.command
            if (command == Command.Dismiss) {
                // „Stopp“, während ein Timer klingelt, stoppt ihn; sonst einfach schließen.
                return if (home.timers.ringing.isNotEmpty()) execute(transcript, Command.CancelTimer()) else dismiss(transcript)
            }
            // Eigene Fachbefehle vor dem Weg zur KI: „lauter“, „Heizung auf 22 Grad“, „Rollladen zu“ klingen nach
            // erweiterten Werkzeugen, sind aber lokal eindeutig.
            if (command.isQuickDomain()) return execute(transcript, command)
        }
        // „Heizung auf 22 Grad“ ohne Heizung im Raum des Tablets: lokal nachfragen statt die KI raten zu lassen.
        if (meaning is Interpretation.Clarify && meaning.options.isNotEmpty() && meaning.options.all { it.command.isQuickDomain() }) {
            state = AssistantState.Choose(transcript, meaning.question, meaning.options)
            return
        }
        // „Setz Milch auf die Einkaufsliste“ braucht keine KI; was der Schnellpfad nicht sicher erkennt, geht weiter.
        ShoppingCommands.query(transcript)?.let { query -> return readShopping(transcript, query) }
        ShoppingCommands.parse(transcript)?.let { items -> return shop(transcript, items) }
        if (requiresExtendedTools(transcript)) {
            val assistant = ai(identity)
            if (assistant != null) ask(transcript, assistant)
            else state = AssistantState.Failed(transcript, "Dafür muss der KI-Assistent mit einem API-Schlüssel eingerichtet sein")
            return
        }
        val homeCommand = when (meaning) {
            is Interpretation.Run -> meaning.command.let {
                it is Command.SetPower || it is Command.SetLevel || it is Command.StepLevel || it is Command.ActivateScene || it is Command.SetColor
            }
            is Interpretation.Clarify -> meaning.options.none { it.command is Command.StartTimer || it.command is Command.QueryTimer }
            else -> false
        }
        if (homeCommand && VoiceCommands.needsAi(transcript, catalog)) ai(identity)?.let { return ask(transcript, it) }
        state = when (meaning) {
            is Interpretation.Run -> return execute(transcript, meaning.command)
            is Interpretation.Clarify -> AssistantState.Choose(transcript, meaning.question, meaning.options)
            is Interpretation.Refused -> {
                // Bewusste Absagen wie Türschlösser bleiben lokal; unbekannte Ziele kann die KI auflösen.
                if (meaning.unmatched || VoiceCommands.needsAi(transcript, catalog)) ai(identity)?.let { return ask(transcript, it) }
                AssistantState.Failed(transcript, meaning.message)
            }
            is Interpretation.NotUnderstood -> return ai(identity)?.let { ask(transcript, it) } ?: run {
                state = AssistantState.NotUnderstood(transcript)
            }
        }
    }

    /**
     * Fragt die KI. Sätze werden vorgelesen, sobald sie fertig sind, während der Rest noch kommt. Will die KI
     * Werkzeuge nutzen, laufen sie über den [dispatcher] und das Ergebnis geht zurück, höchstens [MaxToolRounds]
     * Runden lang. Braucht ein Werkzeug eine Entscheidung des Menschen (Timer ersetzen?), endet die KI-Runde mit
     * Auswahl-Chips. Ein Fehler mitten in der Antwort lässt das schon Gesagte und Erledigte stehen.
     */
    private suspend fun ask(
        transcript: String,
        assistant: AiAssistant,
        /** Bisheriger Verlauf samt dieser Frage; bei einer Antwort auf eine Rückfrage der Verlauf davor. */
        prior: List<AiTurn> = listOf(assistant.question(transcript)),
    ) = coroutineScope {
        state = AssistantState.Working(transcript)
        val sentences = Channel<String>(Channel.UNLIMITED)
        // Wird vorgelesen, erscheint der Text erst, während er gesprochen wird, statt der Stimme weit voraus.
        val synced = output.speaksAnswers()
        var spoken = ""
        val chunker = SentenceChunker()
        val history = prior.toMutableList()
        // Die KI hat ausdrücklich eine Antwort erbeten (expects_reply); deren Tool-Ergebnisse gehen mit der Antwort mit.
        var expectsReply = false
        var awaiting: List<AiToolResult>? = null
        val actions = mutableListOf<String>()
        val cards = mutableListOf<AnswerCard>()
        val sources = mutableListOf<AiSource>()
        var text = ""
        var stop: AiStop? = null
        var failure: String? = null
        var question: ToolOutcome.Ask? = null
        var rounds = 0
        val completedTools = mutableMapOf<String, AiToolResult>()
        fun show() {
            val shown = (if (synced) spoken else text).trim()
            // Bis der erste Satz hörbar ist, bleibt die Arbeitsanzeige stehen.
            if (shown.isEmpty() && actions.isEmpty() && sources.isEmpty() && cards.isEmpty()) return
            state = AssistantState.Answer(transcript, shown, actions = actions.toList(), sources = sources.toList(), cards = cards.toList())
        }
        val speaker = launch {
            var first = true
            for (sentence in sentences) {
                val before = spoken
                val audible = CompletableDeferred<Unit>()
                val reveal = if (synced) launch {
                    audible.await()
                    revealWords(sentence, output.charsPerSecond) { part ->
                        spoken = joinSentences(before, part)
                        show()
                    }
                } else null
                boundedSpeech(sentence, Cue.Answer) { output.speakAnswer(sentence, first) { audible.complete(Unit) } }
                reveal?.cancel()
                if (synced) {
                    spoken = joinSentences(before, sentence)
                    show()
                }
                first = false
            }
        }

        while (true) {
            // Zwischen den Runden ein Leerzeichen, sonst kleben „Moment.“ und die Antwort aneinander.
            if (text.isNotEmpty() && !text.last().isWhitespace()) text += " "
            val round = round(assistant, history, onSource = { source ->
                if (sources.none { it.url == source.url }) sources += source
                show()
            }) { delta ->
                text += delta
                show()
                chunker.add(delta).forEach { output.prepareAnswer(it); sentences.send(it) }
            }
            chunker.rest()?.let { output.prepareAnswer(it); sentences.send(it) }
            round.usage?.let(assistant.onUsage)
            if (round.failure != null) {
                failure = round.failure
                break
            }
            round.reply?.let { history += AiTurn.Reply(it) }
            stop = round.stop
            if (round.stop == AiStop.Continue) {
                if (++rounds > MaxToolRounds) { failure = "Die Suche dauert zu lange"; break }
                continue
            }
            if (round.stop != AiStop.ToolUse || round.calls.isEmpty()) break
            val calls = round.calls.distinctBy { it.id }
            if (calls.any { it.name == ExpectsReplyTool.Name }) expectsReply = true
            // Die Anzeige soll schon während der Sprachausgabe zeigen, dass gleich wieder zugehört wird.
            if (expectsReply && followUpRound.let { it != null && it < followUps }) replyExpected = true
            if (calls.all { it.name == ExpectsReplyTool.Name }) {
                // Nur „ich warte auf Antwort“: keine weitere Runde, die Antwort der Person setzt den Verlauf fort.
                awaiting = calls.map { AiToolResult(it.id, ExpectsReplyTool.Result) }
                break
            }
            if (++rounds > MaxToolRounds) {
                failure = "Das war mir zu verschachtelt"
                break
            }
            val results = mutableListOf<AiToolResult>()
            for (call in calls) {
                if (call.name == ExpectsReplyTool.Name) { results += AiToolResult(call.id, ExpectsReplyTool.Result); continue }
                val completed = completedTools[call.id]
                if (completed != null) { results += completed; continue }
                var outcome = assistant.toolbox?.execute(call) { command -> dispatcher.run(command, nextRequest++) }
                    ?: ToolOutcome.Result("Keine Werkzeuge verfügbar.", isError = true)
                if (outcome is ToolOutcome.Consent) {
                    val consent = outcome
                    // Bereits gesprochene Antwort beenden, bevor die Freigabe angezeigt wird.
                    val decision = CompletableDeferred<Boolean>()
                    permission = decision
                    state = AssistantState.Permission(transcript, consent.question)
                    val approved = try { withTimeoutOrNull(120_000) { decision.await() } == true }
                        finally { if (permission === decision) permission = null }
                    outcome = if (approved) consent.proceed() else ToolOutcome.Result("Nicht freigegeben. Keine Kalenderdaten gelesen oder geändert.", isError = true)
                    state = AssistantState.Working(transcript)
                }
                when (outcome) {
                    is ToolOutcome.Result -> {
                        val result = AiToolResult(call.id, outcome.content, outcome.isError)
                        completedTools[call.id] = result
                        results += result
                        outcome.shown?.let { actions += it }
                        outcome.card?.let { cards += it }
                        if (outcome.shown != null || outcome.card != null) show()
                    }
                    is ToolOutcome.Consent -> error("Freigabe wurde nicht verarbeitet")
                    is ToolOutcome.Ask -> {
                        question = outcome
                        break
                    }
                }
            }
            if (question != null) break
            history += AiTurn.ToolResults(results)
        }
        sentences.close()
        val asked = question
        when {
            asked != null -> {
                speaker.join()
                state = AssistantState.Choose(transcript, asked.question, asked.options)
            }
            text.isBlank() && cards.any { it !is AnswerCard.App } -> {
                // Die Karte zeigt das Ergebnis; ohne Satz der KI bleibt sie mit ihrem Titel stehen.
                speaker.cancel()
                state = AssistantState.Answer(transcript, (actions + cards.map { it.label }).joinToString(" · "), finished = true, actions = actions.toList(), cards = cards.toList())
            }
            text.isBlank() && actions.isNotEmpty() -> {
                speaker.cancel()
                state = AssistantState.Done(transcript, actions.joinToString(" · "), app = cards.filterIsInstance<AnswerCard.App>().firstOrNull()?.app)
            }
            text.isBlank() -> {
                speaker.cancel()
                state = AssistantState.Failed(
                    transcript,
                    failure ?: if (stop == AiStop.Refused) "Dabei kann ich nicht helfen" else AiException.Kind.Other.text,
                )
            }
            else -> {
                val cut = failure != null || stop == AiStop.Truncated
                // Der Text steht fest, die Stimme liest noch: Schon jetzt zeigen, ob eine Rückfrage folgt.
                if (!cut) replyExpected = mayFollowUp(AssistantState.Answer(transcript, text.trim(), finished = true), expectsReply)
                if (synced) speaker.join()
                state = AssistantState.Answer(transcript, text.trim() + if (cut) " …" else "", finished = true, actions = actions.toList(), sources = sources.toList(), cards = cards.toList())
                if (!synced) speaker.join()
                // Abgebrochene Antworten setzen kein Gespräch fort.
                if (!cut) aiThread = AiThread(assistant, history.toList() + listOfNotNull(awaiting?.let(AiTurn::ToolResults)), expectsReply)
            }
        }
        Unit
    }

    private class Round(
        val stop: AiStop? = null,
        val reply: Any? = null,
        val calls: List<AiEvent.ToolCall> = emptyList(),
        val usage: AiUsage? = null,
        val failure: String? = null,
    )

    /** Ein Zug der KI. Kommt nach [firstAnswerLimit] gar nichts, gilt er als zu langsam. */
    private suspend fun round(assistant: AiAssistant, history: List<AiTurn>, onSource: (AiSource) -> Unit, onText: suspend (String) -> Unit): Round = coroutineScope {
        var heard = false
        var slow = false
        val calls = mutableListOf<AiEvent.ToolCall>()
        var finished: AiEvent.Finished? = null
        // Fehler bleiben in diesem Kind; ein fehlgeschlagenes async würde sonst den ganzen Ablauf abbrechen.
        val reading = async {
            try {
                assistant.provider.turn(assistant.request(history.toList())).collect { event ->
                    heard = true
                    when (event) {
                        AiEvent.Progress -> Unit
                        is AiEvent.Source -> onSource(event.source)
                        is AiEvent.Text -> onText(event.delta)
                        is AiEvent.ToolCall -> calls += event
                        is AiEvent.Finished -> finished = event
                    }
                }
                null
            } catch (e: AiException) {
                e.kind.text
            }
        }
        val watchdog = launch {
            delay(firstAnswerLimit)
            if (!heard) {
                slow = true
                reading.cancel()
            }
        }
        val failure = try {
            reading.await()
        } catch (e: CancellationException) {
            ensureActive()
            if (slow) AiException.Kind.Timeout.text else AiException.Kind.Other.text
        }
        watchdog.cancel()
        val done = finished
        Round(done?.stop, done?.reply, calls, done?.usage, failure)
    }

    /** Nichts zu tun: Sprachausgabe sofort beenden und die Blase ohne Lesezeit ausblenden. */
    private fun dismiss(transcript: String) {
        output.end()
        state = AssistantState.Closing(AssistantState.Done(transcript, "Okay"))
    }

    private fun Command.isQuickDomain() = this is Command.Cover || this is Command.Climate || this is Command.QueryClimate ||
        this is Command.Media || this is Command.QueryTime || this is Command.Vacuum || this is Command.CleanRooms || this is Command.QueryWeather

    private suspend fun shop(transcript: String, items: List<String>) = shopping(transcript) {
        addToShoppingList(items)
        ShoppingCommands.reply(items)
    }

    private suspend fun readShopping(transcript: String, query: ShoppingCommands.Query) = shopping(transcript) {
        val items = readShoppingList()
        if (query == ShoppingCommands.Query.Show) ShoppingCommands.showReply(items.size) else ShoppingCommands.readReply(items)
    }

    /** Einkaufsliste lokal: [work] liefert den Satz; die Liste geht dazu hinter der Blase auf. */
    private suspend fun shopping(transcript: String, work: suspend () -> String) {
        state = try {
            val text = work()
            onAnswerApp(AnswerApp.Shopping)
            AssistantState.Done(transcript, text, app = AnswerApp.Shopping)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ShoppingUnavailable) {
            AssistantState.Failed(transcript, e.message.orEmpty())
        } catch (_: Exception) {
            AssistantState.Failed(transcript, "Die Einkaufsliste hat nicht geantwortet.")
        }
    }

    private suspend fun execute(transcript: String, command: Command) {
        state = AssistantState.Working(transcript)
        state = when (val outcome = dispatcher.run(command, nextRequest++)) {
            is Outcome.Done -> AssistantState.Done(transcript, outcome.text, outcome.answer, app = AnswerApps.forCommand(command)).also { onExecuted(command) }
            is Outcome.Failed -> AssistantState.Failed(transcript, outcome.text)
            is Outcome.Confirm -> AssistantState.Choose(
                transcript, outcome.question, listOf(Interpretation.Option("Ja", outcome.command)),
            )
            is Outcome.Choose -> AssistantState.Choose(transcript, outcome.question, outcome.options)
            Outcome.Duplicate -> return
        }
    }

    companion object {
        private const val TimingTag = "VoiceTiming"
        const val SilenceLimit = 5_000L
        const val ListenLimit = 10_000L
        /** So lange darf der Erkenner zum Laden brauchen, bevor die Zeitlimits trotzdem anlaufen. */
        const val ReadyLimit = 30_000L
        /** Bis hierhin muss das erste Wort der KI da sein. */
        const val FirstAnswerLimit = 15_000L
        /** So viele Werkzeug-Runden darf eine Anfrage brauchen; mehr deutet auf eine Schleife. */
        const val MaxToolRounds = 4
        /** Nach dem ersten Wort darf noch so lange gesprochen werden, auch wenn die Stille kurz eingestellt ist. */
        private const val ListenAfterSpeech = 5_000L
    }
}

/** Automatische Satzzeichen des Erkenners erst im fertigen Transkript zeigen. */
internal fun liveTranscript(text: String): String = text.trimEnd().trimEnd('.', ',', '!', '?', '…').trimEnd()

/** Neue Domänen dürfen nicht vom lokalen Licht-/Timerparser als ähnlicher Befehl ausgeführt werden. */
internal fun requiresExtendedTools(text: String): Boolean =
    de.heimdash.assistant.intent.Normalizer.name(text).any { word ->
        word in setOf("wecker", "weck", "wecke", "wecken", "musik", "lautstaerke", "lauter", "leiser", "kalender", "termin", "termine", "heizung", "heizen", "thermostat") ||
            word.startsWith("erinner") || word.startsWith("rolllad") || word.startsWith("rolla") || word.startsWith("jalous") ||
            // Rezepte: „Koch was in 20 Minuten“ ist kein Timer.
            word.startsWith("rezept") || word.startsWith("koch") || word in setOf("essen", "gericht", "gerichte", "abendessen", "mittagessen", "vorrat", "zutaten", "moodboard") ||
            // Einkaufsliste lesen, abhaken, streichen: nicht als Licht- oder Szenenbefehl deuten.
            word.startsWith("einkauf") || word in setOf("liste", "abhaken", "hak", "hake", "streich", "streiche")
    }

/** Protokoll, das in Unit-Tests ohne Android still bleibt. */
private inline fun log(block: () -> Unit) { runCatching(block) }

private fun joinSentences(before: String, next: String) = if (before.isEmpty()) next else "$before $next"

/** Zeigt [sentence] Wort für Wort ungefähr im Sprechtempo; ganz grob, das Satzende holt den Rest ohnehin nach. */
internal suspend fun revealWords(sentence: String, charsPerSecond: Double, show: (String) -> Unit) {
    val words = sentence.split(' ').filter { it.isNotEmpty() }
    val shown = StringBuilder()
    for (word in words) {
        if (shown.isNotEmpty()) shown.append(' ')
        shown.append(word)
        show(shown.toString())
        delay(((word.length + 1) * 1_000 / charsPerSecond).toLong())
    }
}
