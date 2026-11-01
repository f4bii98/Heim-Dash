package de.heimdash.assistant.stt

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.WakeWord
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.assistant.wake.stripWakeWord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Bewertung eines Worts im Vergleich mit dem vorgelesenen Satz. */
enum class WordMark { Ok, Wrong, Missing }

data class ScoredWord(val text: String, val mark: WordMark)

/** Ergebnis des Wortvergleichs; [errors] zählt Ersetzungen, Auslassungen und Einfügungen (Wortfehlerrate). */
data class WordScore(val words: List<ScoredWord>, val errors: Int, val referenceWords: Int) {
    /** Anteil richtiger Wörter, 0..1. */
    val accuracy get() = if (referenceWords == 0) 1f else (1f - errors.toFloat() / referenceWords).coerceAtLeast(0f)
}

/**
 * Vergleicht Gehörtes mit dem vorgelesenen Satz Wort für Wort (Levenshtein). Groß- und Kleinschreibung, Satzzeichen,
 * ß/ss und Zahlen als Ziffern oder Wort zählen nicht als Fehler.
 */
fun scoreWords(reference: String, heard: String): WordScore {
    val ref = normalizeWords(reference)
    val hyp = normalizeWords(heard)
    val d = Array(ref.size + 1) { IntArray(hyp.size + 1) }
    for (i in 0..ref.size) d[i][0] = i
    for (j in 0..hyp.size) d[0][j] = j
    for (i in 1..ref.size) for (j in 1..hyp.size) {
        val same = if (ref[i - 1] == hyp[j - 1]) 0 else 1
        d[i][j] = minOf(d[i - 1][j - 1] + same, d[i - 1][j] + 1, d[i][j - 1] + 1)
    }
    // Rückweg: welche gehörten Wörter stimmen, welche sind falsch oder zu viel, welche fehlen.
    val words = ArrayDeque<ScoredWord>()
    var i = ref.size
    var j = hyp.size
    while (i > 0 || j > 0) {
        when {
            i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + (if (ref[i - 1] == hyp[j - 1]) 0 else 1) -> {
                words.addFirst(ScoredWord(hyp[j - 1], if (ref[i - 1] == hyp[j - 1]) WordMark.Ok else WordMark.Wrong))
                i--; j--
            }
            j > 0 && d[i][j] == d[i][j - 1] + 1 -> { words.addFirst(ScoredWord(hyp[j - 1], WordMark.Wrong)); j-- }
            else -> { words.addFirst(ScoredWord(ref[i - 1], WordMark.Missing)); i-- }
        }
    }
    return WordScore(words.toList(), d[ref.size][hyp.size], ref.size)
}

internal fun normalizeWords(text: String): List<String> =
    text.lowercase().replace("ß", "ss").replace("%", " prozent ")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        .flatMap { word -> word.toIntOrNull()?.takeIf { it in 0..99 }?.let { listOf(germanNumber(it)) } ?: listOf(word) }

private val Units = listOf(
    "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn",
    "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn",
)
private val Tens = listOf("", "", "zwanzig", "dreissig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig")

/** 0..99 als ausgeschriebenes Wort, so wie [normalizeWords] es vergleicht. */
internal fun germanNumber(n: Int): String {
    if (n < 20) return Units[n]
    val unit = n % 10
    return (if (unit == 0) "" else (if (unit == 1) "ein" else Units[unit]) + "und") + Tens[n / 10]
}

/** Ein abgeschlossener Testlauf. Zeiten in ms, `null` wenn nicht messbar. */
data class BenchRun(
    val engine: String,
    val reference: String?,
    /** Was erkannt wurde, beim Start per Wakeword ohne das Wort selbst. */
    val heard: String,
    val score: WordScore?,
    val viaWake: Boolean,
    val error: HearingError?,
    /** Bis der Erkenner bereit war (Modell geladen, Mikrofon offen). */
    val readyMs: Long?,
    /** Vom Ende des Sprechens (Pegel) bis zum Endergebnis: so lange wartet man im Alltag. */
    val afterSpeechMs: Long?,
    val totalMs: Long,
)

enum class BenchPhase { Idle, WaitingForWake, Listening, Recognizing }

/**
 * Erkennungstest für die Einstellungen: hört mit der gewählten Erkennung zu, ohne zu verstehen oder auszuführen, und
 * misst Genauigkeit und Wartezeiten. Mit Wakeword fängt er den Treffer ab, statt den Assistenten zu starten.
 */
class SpeechBench(
    private val listen: (WakeAudioFeed?) -> Flow<Hearing>,
    private val wake: WakeWordEngine,
    private val scope: CoroutineScope,
    /** Name der gerade gewählten Erkennung, für die Ergebnisliste. */
    private val engineLabel: () -> String,
) {
    var phase by mutableStateOf(BenchPhase.Idle)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var partial by mutableStateOf("")
        private set
    val runs = mutableStateListOf<BenchRun>()

    private var job: Job? = null
    /** Der laufende Durchgang; ein abgebrochener, der noch aufräumt, ändert nichts mehr. */
    private var current: Any? = null

    /** Sofort zuhören, wie beim Tippen auf das Mikrofon. */
    fun start(reference: String?) {
        cancel()
        begin(null, null, reference)
    }

    /** Auf das Wakeword warten; der Treffer startet den Test statt des Assistenten. */
    fun startWithWake(reference: String?) {
        cancel()
        phase = BenchPhase.WaitingForWake
        wake.intercept = { feed ->
            wake.intercept = null
            begin(feed, wake.settings.word, reference)
        }
    }

    /** Beendet das Zuhören und wertet aus, was bis jetzt erkannt wurde. */
    fun stop() {
        if (phase == BenchPhase.WaitingForWake) return cancel()
        job?.cancel()
    }

    /** Abbrechen ohne Ergebnis, etwa beim Verlassen der Seite. */
    fun cancel() {
        wake.intercept = null
        val listening = current != null
        current = null
        job?.cancel()
        job = null
        if (listening) wake.setAssistantBusy(false)
        phase = BenchPhase.Idle
        level = 0f
        partial = ""
    }

    fun clear() = runs.clear()

    private fun begin(feed: WakeAudioFeed?, word: WakeWord?, reference: String?) {
        // Das Wakeword gibt das Mikrofon frei, solange der Test läuft; wie beim Assistenten.
        wake.setAssistantBusy(true)
        phase = BenchPhase.Listening
        level = 0f
        partial = ""
        val run = Any()
        current = run
        val started = SystemClock.uptimeMillis()
        var readyAt: Long? = null
        var lastLoudAt: Long? = null
        var result: Hearing? = null
        job = scope.launch {
            try {
                withTimeoutOrNull(MaxListenMs) {
                    listen(feed).takeWhile { h ->
                        val now = SystemClock.uptimeMillis()
                        if (readyAt == null && h !is Hearing.Error) readyAt = now
                        when (h) {
                            is Hearing.Level -> {
                                level = h.value
                                if (h.value >= LoudLevel) lastLoudAt = now
                            }
                            is Hearing.Partial -> partial = h.text
                            Hearing.Recognizing -> phase = BenchPhase.Recognizing
                            is Hearing.Final, is Hearing.Error -> result = h
                            else -> Unit
                        }
                        h !is Hearing.Final && h !is Hearing.Error
                    }.collect {}
                }
            } finally {
                if (current === run) {
                    current = null
                    // Über „Stopp“ oder das Zeitlimit beendet: Das bisher Erkannte gilt.
                    val final = result ?: partial.takeIf { it.isNotBlank() }?.let { Hearing.Final(it) }
                    if (final != null) record(final, word, reference, feed != null, started, readyAt, lastLoudAt, SystemClock.uptimeMillis())
                    wake.setAssistantBusy(false)
                    phase = BenchPhase.Idle
                    level = 0f
                    job = null
                }
            }
        }
    }

    private fun record(
        final: Hearing, word: WakeWord?, reference: String?, viaWake: Boolean,
        started: Long, readyAt: Long?, lastLoudAt: Long?, end: Long,
    ) {
        val raw = (final as? Hearing.Final)?.text.orEmpty()
        val heard = word?.let { stripWakeWord(raw, it) } ?: raw
        runs.add(
            0,
            BenchRun(
                engine = engineLabel(),
                reference = reference,
                heard = heard,
                score = reference?.takeIf { final is Hearing.Final }?.let { scoreWords(it, heard) },
                viaWake = viaWake,
                error = (final as? Hearing.Error)?.reason,
                readyMs = readyAt?.minus(started),
                afterSpeechMs = lastLoudAt?.let { end - it }?.takeIf { final is Hearing.Final },
                totalMs = end - started,
            ),
        )
        while (runs.size > MaxRuns) runs.removeAt(runs.lastIndex)
    }

    companion object {
        private const val MaxListenMs = 45_000L
        private const val MaxRuns = 12
        /** Pegel (0..1 über −60..0 dB), ab dem jemand spricht; grob, reicht für das Sprechende. */
        private const val LoudLevel = 0.4f

        /** Sätze zum Vorlesen: Alltagsbefehle, dann längere und verschachtelte. */
        val Sentences = listOf(
            "Mach im Wohnzimmer das Licht an.",
            "Stell einen Timer auf zwölf Minuten für die Nudeln.",
            "Wie wird das Wetter morgen Nachmittag?",
            "Dimm die Lampe über dem Esstisch auf dreißig Prozent und mach sie etwas wärmer.",
            "Spiel bitte ruhige Musik in der Küche und mach sie ein bisschen leiser als vorhin.",
            "Erinnere mich am Donnerstag daran, den Müll rauszubringen und die Pflanzen zu gießen.",
            "Schalte alle Lampen im Erdgeschoss aus, außer der Stehlampe im Flur.",
            "Was steht heute in meinem Kalender, und habe ich am Abend noch Zeit für einen Anruf?",
            "Ich komme heute später nach Hause, also lass die Heizung im Bad bitte noch eine Stunde aus.",
        )
    }
}
