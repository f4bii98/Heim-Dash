package de.heimdash.assistant.bench

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.assistant.ActionDispatcher
import de.heimdash.assistant.Cue
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.Outcome
import de.heimdash.assistant.VoiceOutput
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AiEvent
import de.heimdash.assistant.ai.AiException
import de.heimdash.assistant.ai.AiModel
import de.heimdash.assistant.ai.AiStop
import de.heimdash.assistant.ai.AiToolResult
import de.heimdash.assistant.ai.AiTurn
import de.heimdash.assistant.ai.AiUsage
import de.heimdash.assistant.ai.SentenceChunker
import de.heimdash.assistant.ai.ToolOutcome
import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.assistant.intent.NameCorrector
import de.heimdash.assistant.intent.VoiceCommands
import de.heimdash.assistant.requiresExtendedTools
import de.heimdash.assistant.stt.WordScore
import de.heimdash.assistant.stt.scoreWords
import de.heimdash.assistant.voiceCatalog
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.assistant.wake.stripWakeWord
import de.heimdash.data.HomeState
import de.heimdash.data.LightColor
import de.heimdash.identity.ConversationIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Wie weit ein Durchlauf geht. */
enum class BenchMode(val label: String) {
    /** Nur Spracherkennung, nichts wird verstanden oder ausgeführt. */
    SpeechOnly("Nur Erkennung"),
    /** Wie im Alltag: lokaler Parser zuerst, die KI nur bei dem, was er nicht sicher kann. */
    LocalFirst("Lokal zuerst"),
    /** Jeder Satz geht an die KI; zeigt, wie sie mit Befehlen umgeht, die sonst lokal liefen. */
    AiOnly("Immer KI"),
}

/** Die Kombination eines Durchlaufs, so wie sie im Log steht. */
data class BenchConfig(
    val stt: String,
    val ai: AiModel?,
    val tts: String,
    val mode: BenchMode,
    /** Aktionen wirklich ausführen; sonst Trockenlauf mit simuliertem Erfolg. */
    val live: Boolean,
    /** Antwort vorlesen, damit die Zeit bis zur Sprachausgabe messbar ist. */
    val speak: Boolean,
)

/** Ein Werkzeugaufruf der KI oder ein lokal erkannter Befehl. */
data class BenchTool(val name: String, val input: String, val result: String, val simulated: Boolean, val error: Boolean)

enum class BenchRoute { None, Local, Ai }

/** Ein Durchlauf. Zeiten in ms, `null` wenn nicht messbar. */
data class BenchResult(
    val session: String,
    val at: Long,
    val config: BenchConfig,
    val sentence: BenchSentence?,
    val viaWake: Boolean,
    val heard: String = "",
    val score: WordScore? = null,
    /** [heard] mit ausgebesserten Namen aus dem Haus-Katalog ([NameCorrector]), so wie der Assistent ihn versteht. */
    val corrected: String = "",
    val correctedScore: WordScore? = null,
    val route: BenchRoute = BenchRoute.None,
    val tools: List<BenchTool> = emptyList(),
    val answer: String = "",
    val error: String? = null,
    /** Bis der Erkenner bereit war (Modell geladen, Mikrofon offen). */
    val readyMs: Long? = null,
    /** Ende des Sprechens (Pegel) bis zum erkannten Text. */
    val sttMs: Long? = null,
    /** Erkannter Text bis zur ersten Reaktion: erstes Wort oder Werkzeugaufruf der KI, lokal das Ergebnis. */
    val firstMs: Long? = null,
    /** Erkannter Text bis zum ersten Text der KI. */
    val firstTextMs: Long? = null,
    /** Erkannter Text bis die Sprachausgabe hörbar beginnt. */
    val ttsMs: Long? = null,
    val usage: AiUsage? = null,
) {
    /** Ende des Sprechens bis zur hörbaren Antwort: die Wartezeit im Alltag. */
    val totalMs get() = if (sttMs != null && ttsMs != null) sttMs + ttsMs else null

    /** Ob das erwartete Werkzeug benutzt wurde; `null` ohne Satz oder ohne Verstehen. */
    val actionOk: Boolean? get() {
        val expected = sentence?.tools ?: return null
        if (config.mode == BenchMode.SpeechOnly || error != null && route == BenchRoute.None) return null
        val used = tools.map { it.name }.toSet()
        return if (expected.isEmpty()) used.isEmpty() else used.any { it in expected }
    }

    val cost get() = usage?.let { u -> config.ai?.cost(u) }
}

enum class BenchPhase(val label: String) {
    Idle("Bereit"), Listening("Hört zu …"), Recognizing("Wird erkannt …"), Thinking("Denkt nach …"), Speaking("Spricht …"),
}

/**
 * Testlabor für den Sprachassistenten: derselbe Ablauf wie im Alltag (zuhören → verstehen → ausführen → antworten),
 * aber mit gemessenen Zeiten und jedem Durchlauf als Zeile im [log]. Ohne [BenchConfig.live] werden Aktionen nur
 * simuliert: Lesende Werkzeuge (Zustand, Wetter, Kalender lesen) laufen echt, schaltende melden Erfolg, ohne etwas
 * zu tun. Solange die Seite offen ist, startet das Wakeword einen Durchlauf statt des Assistenten.
 */
class AssistantBench(
    private val listen: (WakeAudioFeed?) -> Flow<Hearing>,
    private val wake: WakeWordEngine,
    private val home: HomeState,
    private val scope: CoroutineScope,
    private val config: () -> BenchConfig,
    private val identify: () -> ConversationIdentity,
    private val ai: (ConversationIdentity?) -> AiAssistant?,
    private val hereRoomId: () -> String?,
    private val log: BenchLog,
    makeOutput: (onAudioStart: () -> Unit) -> VoiceOutput,
) {
    private val output = makeOutput(::audioStarted)
    private val dispatcher = ActionDispatcher(home)
    private var nextRequest = 1L
    /** Zusammengehörige Durchläufe, damit das Skript die letzte Sitzung allein auswerten kann. */
    val session = java.time.LocalDateTime.now().withNano(0).toString()

    var phase by mutableStateOf(BenchPhase.Idle)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var partial by mutableStateOf("")
        private set
    /** Der laufende Durchlauf, wächst mit; danach der letzte. */
    var live by mutableStateOf<BenchResult?>(null)
        private set
    val results = mutableStateListOf<BenchResult>()
    /** Gewählter Satz, 0 = frei sprechen, sonst Index + 1 in [BenchSentences.All]. */
    var sentence by mutableIntStateOf(1)

    private var job: Job? = null
    private var listening: Job? = null
    /** Der laufende Durchlauf; ein abgebrochener, der noch aufräumt, ändert nichts mehr. */
    private var current: Any? = null
    @Volatile private var audioAt: Long? = null
    private var cancelTrace: String? = null

    /** Wakeword abfangen, solange die Seite offen ist. */
    fun attach() {
        wake.intercept = { feed ->
            if (phase == BenchPhase.Idle) begin(feed, viaWake = true) else feed?.close()
        }
    }

    /** Seite verlassen: alles beenden und freigeben. */
    fun detach() {
        wake.intercept = null
        cancel()
        (output as? de.heimdash.assistant.AndroidVoiceOutput)?.shutdown()
    }

    fun start() = begin(null, viaWake = false)

    /** Beim Zuhören: jetzt auswerten. Danach: Durchlauf abbrechen. */
    fun stop() {
        listening?.cancel() ?: cancel()
    }

    fun cancel() {
        val running = job ?: return
        // Wer abbricht, steht mit im Log; so fällt ein ungewollter Abbruch beim Auswerten auf.
        cancelTrace = Throwable().stackTrace.drop(1).take(4).joinToString(" < ") { "${it.methodName}:${it.lineNumber}" }
        job = null
        current = null
        listening = null
        running.cancel()
        output.end()
        wake.setAssistantBusy(false)
        phase = BenchPhase.Idle
        level = 0f
    }

    fun clear() {
        results.clear()
        live = null
    }

    private fun audioStarted() {
        if (audioAt == null) audioAt = SystemClock.uptimeMillis()
    }

    private fun begin(feed: WakeAudioFeed?, viaWake: Boolean) {
        cancel()
        val cfg = config()
        val picked = BenchSentences.All.getOrNull(sentence - 1)
        var run = BenchResult(session, System.currentTimeMillis(), cfg, picked, viaWake)
        live = run
        val token = Any()
        current = token
        // Das Wakeword gibt das Mikrofon frei, solange der Durchlauf läuft; wie beim Assistenten.
        wake.setAssistantBusy(true)
        job = scope.launch {
            try {
                run = pass(run, feed)
            } catch (e: Throwable) {
                // Auch ein abgebrochener Durchlauf kommt ins Log, mit Grund; ein Fehler darf den Kiosk nicht beenden.
                val reason = if (e is CancellationException) "Abgebrochen (${cancelTrace ?: "Seite verlassen"})" else "Fehler: ${e.javaClass.simpleName} ${e.message.orEmpty()}"
                run = run.copy(error = reason)
                cancelTrace = null
                if (current !== token) {
                    results.add(0, run)
                    log.append(run)
                }
                if (e is CancellationException) throw e
            } finally {
                feed?.close()
                if (current === token) {
                    current = null
                    job = null
                    output.end()
                    wake.setAssistantBusy(false)
                    phase = BenchPhase.Idle
                    level = 0f
                    live = run
                    results.add(0, run)
                    while (results.size > MaxResults) results.removeAt(results.lastIndex)
                    log.append(run)
                    // Nach einem vorgelesenen Satz gleich der nächste, damit eine Runde zügig durchläuft.
                    if (picked != null && run.error == null && sentence < BenchSentences.All.size) sentence++
                }
            }
        }
    }

    private suspend fun pass(start: BenchResult, feed: WakeAudioFeed?): BenchResult {
        var run = start
        audioAt = null
        phase = BenchPhase.Listening
        level = 0f
        partial = ""
        // Musik leiser wie beim Assistenten, ohne Startton (der würde mitgehört).
        output.beginQuietly()
        val began = SystemClock.uptimeMillis()
        var readyAt: Long? = null
        // Pegel mit Zeit; das Sprechende ergibt sich erst am Schluss relativ zum lautesten Moment.
        val levels = ArrayList<Pair<Long, Float>>()
        var partialAt: Long? = null
        var result: Hearing? = null
        coroutineScope {
            listening = launch {
                withTimeoutOrNull(MaxListenMs) {
                    listen(feed).takeWhile { h ->
                        val now = SystemClock.uptimeMillis()
                        if (readyAt == null && h !is Hearing.Error) readyAt = now
                        when (h) {
                            is Hearing.Level -> {
                                level = h.value
                                levels += now to h.value
                            }
                            is Hearing.Partial -> if (h.text != partial) {
                                partial = h.text
                                partialAt = now
                            }
                            Hearing.Recognizing -> phase = BenchPhase.Recognizing
                            is Hearing.Final, is Hearing.Error -> result = h
                            else -> Unit
                        }
                        h !is Hearing.Final && h !is Hearing.Error
                    }.collect {}
                }
            }
        }
        listening = null
        feed?.close()
        val textAt = SystemClock.uptimeMillis()
        level = 0f
        val lastLoudAt = speechEnd(levels) ?: partialAt
        val word = if (run.viaWake) wake.lastPhrase else null
        // Über „Stopp“ oder das Zeitlimit beendet: Das bisher Erkannte gilt.
        val raw = (result as? Hearing.Final)?.text ?: partial.takeIf { it.isNotBlank() }
        val heard = raw?.let { text -> word?.let { stripWakeWord(text, it) } ?: text }?.trim().orEmpty()
        run = run.copy(
            heard = heard,
            score = run.sentence?.takeIf { heard.isNotEmpty() }?.let { scoreWords(it.text, heard) },
            readyMs = readyAt?.minus(began),
            sttMs = lastLoudAt?.let { textAt - it }?.takeIf { heard.isNotEmpty() },
        )
        live = run
        if (heard.isEmpty()) {
            val reason = (result as? Hearing.Error)?.reason ?: HearingError.NothingHeard
            return run.copy(error = hearingText(reason))
        }
        val corrected = NameCorrector.correct(heard, home.voiceCatalog(hereRoomId()))
        run = run.copy(corrected = corrected, correctedScore = run.sentence?.let { scoreWords(it.text, corrected) })
        live = run
        if (run.config.mode == BenchMode.SpeechOnly) return run

        phase = BenchPhase.Thinking
        output.beginQuietly()
        val identity = identify()
        return understand(run, corrected, identity, textAt)
    }

    /** Wie [de.heimdash.assistant.AssistantCoordinator]: lokal zuerst, die KI bei allem, was der Parser nicht sicher kann. */
    private suspend fun understand(run: BenchResult, text: String, identity: ConversationIdentity, textAt: Long): BenchResult {
        val assistant = ai(identity)
        if (run.config.mode == BenchMode.AiOnly || requiresExtendedTools(text)) {
            return if (assistant != null) ask(run, text, assistant, textAt) else local(run, textAt, answer = "", error = "KI nicht eingerichtet")
        }
        val catalog = home.voiceCatalog(hereRoomId())
        val meaning = VoiceCommands.interpret(text, catalog)
        val homeCommand = when (meaning) {
            is Interpretation.Run -> meaning.command.let { it is Command.SetPower || it is Command.SetLevel || it is Command.StepLevel || it is Command.ActivateScene }
            is Interpretation.Clarify -> meaning.options.none { it.command is Command.StartTimer || it.command is Command.QueryTimer }
            else -> false
        }
        if (homeCommand && assistant != null && VoiceCommands.needsAi(text, catalog)) return ask(run, text, assistant, textAt)
        return when (meaning) {
            is Interpretation.Run -> {
                val (outcome, simulated) = execute(meaning.command, run.config.live)
                val shown = when (outcome) {
                    is Outcome.Done -> outcome.text
                    is Outcome.Failed -> outcome.text
                    is Outcome.Confirm -> outcome.question
                    is Outcome.Choose -> outcome.question
                    Outcome.Duplicate -> "Schon ausgeführt"
                }
                val tool = BenchTool(meaning.command.toolName(), describe(meaning.command), shown, simulated, outcome is Outcome.Failed)
                local(run.copy(tools = listOf(tool)), textAt, shown)
            }
            is Interpretation.Clarify -> local(
                run.copy(tools = listOf(BenchTool(BenchSentences.Clarify, meaning.options.joinToString(" / ") { it.label }, meaning.question, simulated = false, error = false))),
                textAt, meaning.question,
            )
            is Interpretation.Refused ->
                if ((meaning.unmatched || VoiceCommands.needsAi(text, catalog)) && assistant != null) ask(run, text, assistant, textAt)
                else local(run, textAt, meaning.message)
            is Interpretation.NotUnderstood ->
                if (assistant != null) ask(run, text, assistant, textAt) else local(run, textAt, "Das kann ich noch nicht")
        }
    }

    /** Lokales Ergebnis: Zeit bis zur Reaktion, dann vorlesen. */
    private suspend fun local(run: BenchResult, textAt: Long, answer: String, error: String? = null): BenchResult {
        val first = SystemClock.uptimeMillis() - textAt
        var done = run.copy(route = if (error == null) BenchRoute.Local else BenchRoute.None, answer = answer, error = error, firstMs = first)
        live = done
        if (answer.isNotBlank() && run.config.speak) {
            phase = BenchPhase.Speaking
            withTimeoutOrNull(SpeechLimitMs) { output.respond(Cue.Answer, answer) }
            done = done.copy(ttsMs = audioAt?.minus(textAt))
        }
        return done
    }

    /** Fragt die KI, Werkzeuge im Trockenlauf oder echt, Sätze werden schon während des Stroms vorgelesen. */
    private suspend fun ask(start: BenchResult, transcript: String, assistant: AiAssistant, textAt: Long): BenchResult = coroutineScope {
        var run = start.copy(route = BenchRoute.Ai)
        live = run
        val sentences = Channel<String>(Channel.UNLIMITED)
        val speaker = launch {
            var first = true
            for (sentence in sentences) {
                if (!run.config.speak) continue
                phase = BenchPhase.Speaking
                withTimeoutOrNull(SpeechLimitMs) { if (first) output.respond(Cue.Answer, sentence) else output.continueAnswer(sentence) }
                first = false
            }
        }
        val chunker = SentenceChunker()
        val history = mutableListOf<AiTurn>(assistant.question(transcript))
        var text = ""
        var usage = AiUsage()
        var firstAt: Long? = null
        var firstTextAt: Long? = null
        var failure: String? = null
        var rounds = 0
        val tools = mutableListOf<BenchTool>()
        fun show() {
            run = run.copy(answer = text.trim(), tools = tools.toList())
            live = run
        }

        rounds@ while (true) {
            if (text.isNotEmpty() && !text.last().isWhitespace()) text += " "
            val calls = mutableListOf<AiEvent.ToolCall>()
            var finished: AiEvent.Finished? = null
            val reading = async {
                try {
                    assistant.provider.turn(assistant.request(history.toList())).collect { event ->
                        val now = SystemClock.uptimeMillis()
                        when (event) {
                            AiEvent.Progress, is AiEvent.Source -> Unit
                            is AiEvent.Text -> {
                                if (firstAt == null) firstAt = now
                                if (firstTextAt == null) firstTextAt = now
                                text += event.delta
                                show()
                                chunker.add(event.delta).forEach { sentences.send(it) }
                            }
                            is AiEvent.ToolCall -> {
                                if (firstAt == null) firstAt = now
                                calls += event
                            }
                            is AiEvent.Finished -> finished = event
                        }
                    }
                    null
                } catch (e: AiException) {
                    e.kind.text
                }
            }
            val timedOut = withTimeoutOrNull(FirstAnswerLimitMs) { while (firstAt == null && finished == null && reading.isActive) delay(50) } == null
            failure = if (timedOut && firstAt == null) {
                reading.cancel()
                AiException.Kind.Timeout.text
            } else reading.await()
            chunker.rest()?.let { sentences.send(it) }
            finished?.usage?.let { u ->
                usage = AiUsage(usage.input + u.input, usage.cacheRead + u.cacheRead, usage.cacheWrite + u.cacheWrite, usage.output + u.output)
                assistant.onUsage(u)
            }
            if (failure != null) break
            val done = finished ?: break
            done.reply?.let { history += AiTurn.Reply(it) }
            if (done.stop == AiStop.Continue && ++rounds <= MaxToolRounds) continue
            if (done.stop != AiStop.ToolUse || calls.isEmpty()) break
            if (++rounds > MaxToolRounds) { failure = "Zu viele Werkzeug-Runden"; break }
            val results = mutableListOf<AiToolResult>()
            for (call in calls.distinctBy { it.id }) {
                val (outcome, simulated) = tool(assistant, call, run.config.live)
                when (outcome) {
                    is ToolOutcome.Result -> {
                        results += AiToolResult(call.id, outcome.content, outcome.isError)
                        tools += BenchTool(call.name, call.input.toString(), outcome.shown ?: outcome.content.take(200), simulated, outcome.isError)
                    }
                    is ToolOutcome.Ask -> {
                        tools += BenchTool(call.name, call.input.toString(), "Rückfrage: ${outcome.question}", simulated, error = false)
                        if (text.isBlank()) text = outcome.question
                        show()
                        break@rounds
                    }
                    is ToolOutcome.Consent -> error("Freigabe wurde schon erteilt")
                }
                show()
            }
            history += AiTurn.ToolResults(results)
        }
        sentences.close()
        // Nur Werkzeuge, kein Text: die Aktionen vorlesen, wie die Sprachblase sie zeigen würde.
        if (text.isBlank() && tools.isNotEmpty() && failure == null && run.config.speak) {
            phase = BenchPhase.Speaking
            withTimeoutOrNull(SpeechLimitMs) { output.respond(Cue.Answer, tools.joinToString(", ") { it.result }) }
        }
        speaker.join()
        show()
        run.copy(
            error = failure ?: if (text.isBlank() && tools.isEmpty()) "Keine Antwort" else null,
            firstMs = firstAt?.minus(textAt),
            firstTextMs = firstTextAt?.minus(textAt),
            ttsMs = audioAt?.minus(textAt),
            usage = usage,
        )
    }

    /**
     * Ein Werkzeug der KI. Im Trockenlauf melden schaltende Werkzeuge Erfolg, ohne etwas zu tun; lesende laufen echt.
     * Licht, Szenen und Timer gehen trotzdem durch die Prüfung der Toolbox, damit erfundene IDs auffallen.
     * Freigaben (Kalender lesen) erteilt das Testlabor selbst. Liefert das Ergebnis und ob es simuliert war.
     */
    private suspend fun tool(assistant: AiAssistant, call: AiEvent.ToolCall, live: Boolean): Pair<ToolOutcome, Boolean> {
        val action = call.input.optString("action")
        val switches = when (call.name) {
            "set_climate", "set_covers", "open_app" -> true
            "music" -> action != "status" && !(action == "volume" && !call.input.has("percent") && !call.input.has("change"))
            "schedule" -> action != "list"
            "calendar" -> action == "create"
            else -> false
        }
        if (!live && switches) return ToolOutcome.Result("Erledigt.", shown = "Trockenlauf · ${call.name} $action".trim()) to true
        var simulated = false
        var outcome = assistant.toolbox?.execute(call) { command ->
            if (live || command is Command.QueryTimer) dispatcher.run(command, nextRequest++)
            else {
                simulated = true
                Outcome.Done("Trockenlauf · ${describe(command)}")
            }
        } ?: ToolOutcome.Result("Keine Werkzeuge verfügbar.", isError = true)
        if (outcome is ToolOutcome.Consent) outcome = outcome.proceed()
        return outcome to simulated
    }

    /** Lokaler Befehl: echt oder simuliert; Timer abfragen ist harmlos und läuft immer echt. */
    private suspend fun execute(command: Command, live: Boolean): Pair<Outcome, Boolean> =
        if (live || command is Command.QueryTimer) dispatcher.run(command, nextRequest++) to false
        else Outcome.Done("Trockenlauf · ${describe(command)}") to true

    /** Lesbar fürs Log: „Küche, Pilzlampe · 30 %“. */
    private fun describe(command: Command): String {
        fun names(ids: List<String>) = ids.joinToString(", ") { home.device(it)?.name ?: it }
        return when (command) {
            is Command.SetPower -> "${names(command.deviceIds)} ${if (command.on) "an" else "aus"}"
            is Command.SetLevel -> "${names(command.deviceIds)} · ${command.percent} %"
            is Command.StepLevel -> "${names(command.deviceIds)} · ${if (command.delta > 0) "+" else ""}${command.delta} %"
            is Command.SetColor -> "${names(command.deviceIds)} · " + when (val c = command.color) {
                is LightColor.Hs -> "Farbton ${c.hue.toInt()}°"
                is LightColor.White -> "${c.kelvin} K"
            } + (command.percent?.let { " · $it %" } ?: "")
            is Command.ActivateScene -> "Szene ${home.scenes.firstOrNull { it.id == command.sceneId }?.name ?: command.sceneId}"
            is Command.StartTimer -> "Timer ${command.duration.toMinutes()} min${command.name?.let { " „$it“" } ?: ""}"
            else -> command.toString()
        }
    }

    companion object {
        private const val MaxListenMs = 30_000L
        private const val MaxResults = 200
        private const val FirstAnswerLimitMs = 15_000L
        private const val SpeechLimitMs = 60_000L
        private const val MaxToolRounds = 3
        /** Pegel (0..1 über −60..0 dB), unter dem es sicher still ist. */
        private const val QuietLevel = 0.15f

        /**
         * Ende des Sprechens: der letzte Pegel über der Hälfte des lautesten. Eine feste Schwelle verfehlt leises oder
         * entferntes Sprechen; so zählt, was im Vergleich zum eigenen Satz laut war. `null` ohne verwertbaren Pegel.
         */
        internal fun speechEnd(levels: List<Pair<Long, Float>>): Long? {
            val peak = levels.maxOfOrNull { it.second } ?: return null
            val threshold = maxOf(QuietLevel, peak * 0.5f)
            return levels.lastOrNull { it.second >= threshold && peak >= QuietLevel * 1.5f }?.first
        }
    }
}

/** Werkzeug, das die KI für denselben Befehl aufrufen würde; so vergleichen sich lokale und KI-Durchläufe. */
internal fun Command.toolName() = when (this) {
    is Command.StartTimer, is Command.QueryTimer, is Command.PauseTimer, is Command.ResumeTimer, is Command.CancelTimer -> "timer"
    is Command.ActivateScene -> "activate_scene"
    is Command.SetPower, is Command.SetLevel, is Command.StepLevel, is Command.SetColor -> "set_lights"
}

internal fun hearingText(error: HearingError) = when (error) {
    HearingError.NothingHeard -> "Nichts verstanden"
    HearingError.LanguageMissing -> "Modell fehlt oder lässt sich nicht laden"
    HearingError.NoPermission -> "Mikrofon nicht erlaubt"
    HearingError.Busy -> "Mikrofon belegt"
    HearingError.CloudKeyMissing -> "OpenAI-Schlüssel fehlt"
    HearingError.CloudFailed -> "Cloud-Erkennung fehlgeschlagen"
    HearingError.CloudQuota -> "OpenAI-Guthaben aufgebraucht"
    HearingError.CloudKeyRejected -> "OpenAI-Schlüssel abgelehnt"
    HearingError.HomeAssistantFailed -> "Home Assistant fehlgeschlagen"
    HearingError.Other -> "Fehler bei der Erkennung"
}
