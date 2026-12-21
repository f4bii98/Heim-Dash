package de.heimdash.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.assistant.tts.NaturalVoice
import de.heimdash.assistant.tts.SpeechTempo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Wie HeimDash antwortet. */
enum class FeedbackMode(@StringRes private val labelRes: Int) {
    /** Ton bei ausgeführten Befehlen, Sprache bei Antworten, Rückfragen und Problemen. */
    Auto(R.string.assistant_feedback_auto),
    Speech(R.string.assistant_feedback_speech),
    Tone(R.string.assistant_feedback_tone),
    Silent(R.string.assistant_feedback_silent),
    ;

    val label: String get() = tx(labelRes)
}

/** Art der Rückmeldung; [FeedbackMode] entscheidet, ob daraus Ton, Sprache oder nichts wird. */
enum class Cue {
    /** Befehl ausgeführt: „Küche aus“. */
    Done,
    /** Antwort auf eine Frage: „Noch 3 Minuten“. */
    Answer,
    /** Rückfrage: „In welchem Raum?“ */
    Question,
    /** Nicht verstanden oder fehlgeschlagen. */
    Problem,
}

/** Was bei [cue] im Modus [mode] passiert. */
data class Reaction(val earcon: Earcon?, val speak: Boolean) {
    companion object {
        fun of(mode: FeedbackMode, cue: Cue): Reaction = when (mode) {
            FeedbackMode.Silent -> Reaction(null, false)
            FeedbackMode.Speech -> Reaction(null, true)
            FeedbackMode.Tone -> Reaction(if (cue == Cue.Problem) Earcon.Problem else Earcon.Done, false)
            FeedbackMode.Auto -> if (cue == Cue.Done) Reaction(Earcon.Done, false) else Reaction(null, true)
        }
    }
}

/** Ton und Sprache der Sprachsteuerung. Zwischen [beginListening] und [end] ist eigene Musik leiser. */
interface VoiceOutput {
    /** Musik absenken und Startton spielen; kehrt zurück, wenn der Ton verklungen ist. */
    suspend fun beginListening()
    /** Wie [beginListening], aber ohne Startton, weil die Aufnahme schon läuft (Wakeword). */
    suspend fun beginQuietly() = Unit
    suspend fun respond(cue: Cue, text: String)
    /** Weitere Sätze einer Antwort, die mit [respond] begonnen hat: ohne Ton, nur wenn gesprochen wird. */
    suspend fun continueAnswer(text: String) = Unit
    /** Satz einer Antwort, der bald gesprochen wird: die Stimme darf ihn schon vorbereiten. */
    fun prepareAnswer(text: String) = Unit

    /**
     * Ein Satz einer KI-Antwort, der erste wie [respond] mit [Cue.Answer], die weiteren wie [continueAnswer].
     * [started] kommt, sobald er hörbar beginnt; ohne Sprache gleich danach.
     */
    suspend fun speakAnswer(text: String, first: Boolean, started: () -> Unit) {
        if (first) respond(Cue.Answer, text) else continueAnswer(text)
        started()
    }

    /** Ob KI-Antworten vorgelesen werden; dann läuft der Text in der Anzeige mit der Stimme mit. */
    fun speaksAnswers(): Boolean = false

    /** Ob bei [cue] gesprochen wird (statt nur eines Tons oder gar nichts); für die Anzeige „spricht“. */
    fun speaks(cue: Cue): Boolean = if (cue == Cue.Answer) speaksAnswers() else false

    /** Wie schnell die Stimme ungefähr vorankommt, in Zeichen pro Sekunde. */
    val charsPerSecond: Double get() = 15.0
    /**
     * Eine Durchsage außerhalb eines Gesprächs, etwa die Müll-Erinnerung. Spricht unabhängig von [FeedbackMode], weil
     * sie eigens eingeschaltet wurde; ohne Stimme ein Ton.
     */
    suspend fun announce(text: String) = respond(Cue.Answer, text)

    /** Ausgabe sofort beenden, Musik wieder laut. */
    fun end()

    /** Installierte deutsche Stimmen, die ohne Netz sprechen (Namen der Sprachausgabe). */
    suspend fun germanVoices(): List<String> = emptyList()

    /** Hörprobe der eingestellten Stimme; ohne Stimme ein Ton. */
    suspend fun preview() = Unit
}

/** Für Tests und als Rückfall: keine Ausgabe. */
object SilentOutput : VoiceOutput {
    override suspend fun beginListening() = Unit
    override suspend fun respond(cue: Cue, text: String) = Unit
    override fun end() = Unit
}

/** Anzeige-Text zum Vorlesen: „Küche · 40 %“ → „Küche, 40 Prozent“, „21 °C“ → „21 Grad“. */
fun spokenText(text: String): String = text
    .replace(" · ", ", ")
    .replace(Regex("(\\d)\\s*%"), "$1 " + pick("Prozent", "percent"))
    .replace(Regex("(\\d)\\s*°\\s*[CF]?"), "$1 " + pick("Grad", "degrees"))
    .replace("„", "").replace("“", "").replace("”", "")

/**
 * Sprache und synthetisierte Töne. Gesprochen wird mit der natürlichen Stimme ([natural], Piper oder OpenAI), sonst
 * mit Androids Sprachausgabe und deutscher Offline-Stimme. Gibt es keine deutsche Stimme, die ohne Netz auskommt,
 * wird statt Sprache ein Ton gespielt – nie still in eine Cloud-Stimme gewechselt.
 * Während der ganzen Anfrage hält sie Audio-Fokus mit „Absenken erlaubt“, damit Musik leiser weiterläuft.
 */
class AndroidVoiceOutput(
    context: Context,
    private val mode: () -> FeedbackMode,
    /** Gewählte Stimme; `null` oder nicht mehr installiert: die erste deutsche Offline-Stimme. */
    private val voiceName: () -> String? = { null },
    /** Startton beim Zuhören; abschaltbar in den Einstellungen. */
    private val startTone: () -> Boolean = { true },
    /** Natürliche Stimme vor Android; `null` oder ohne geladene Stimme spricht Android. */
    natural: ((AudioAttributes) -> NaturalVoice)? = null,
    /** Sobald Androids Sprachausgabe hörbar beginnt; die natürliche Stimme meldet das selbst. */
    private val onAudioStart: () -> Unit = {},
    /** Sprechtempo für alle Stimmen. */
    private val tempo: () -> SpeechTempo = { SpeechTempo.Normal },
) : VoiceOutput {
    private val audio = context.getSystemService(AudioManager::class.java).also { TabletSpeaker.init(context) }
    private val cacheDir = context.applicationContext.cacheDir
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private var focused = false
    private val ready = CompletableDeferred<Boolean>()
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) tts.setAudioAttributes(attributes)
        ready.complete(status == TextToSpeech.SUCCESS)
    }
    private val sounds = Earcon.entries.associateWith(EarconSynth::render)
    private val natural = natural?.invoke(attributes)

    /** Spricht mit der natürlichen Stimme, sonst mit Android; `false`, wenn es keine Stimme gibt. */
    private suspend fun say(text: String, started: () -> Unit = {}): Boolean {
        if (natural?.speak(text, started) == true) return true
        if (!useGermanVoice()) return false
        tts.setSpeechRate(tempo().factor)
        // Androids Sprachausgabe lässt sich keinem Lautsprecher zuweisen. Ist Bluetooth verbunden, erst in eine Datei
        // sprechen und die dann auf dem Tablet abspielen; sonst direkt.
        val speaker = TabletSpeaker.output()
        if (speaker != null && TabletSpeaker.bluetoothConnected() && speakViaFile(text, speaker, started)) return true
        speak(text, started)
        return true
    }

    /**
     * Deutsche Stimmen ohne Netz, Deutschland zuerst. Jedes Mal neu, falls inzwischen eine installiert wurde.
     * Google listet für jede Sprache eine Platzhalter-Stimme („de-DE-language“), auch wenn die Sprachdaten fehlen;
     * deshalb zählt erst, ob Deutsch wirklich installiert ist, und Platzhalter nur, wenn es keine echte Stimme gibt.
     */
    private fun offlineGerman(): List<android.speech.tts.Voice> {
        val (locale, code, home) = when (AssistantLanguage.current()) {
            Lang.En -> Triple(Locale.US, "en", "US")
            Lang.De -> Triple(Locale.GERMANY, "de", "DE")
        }
        if (tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return emptyList()
        val voices = tts.voices.orEmpty()
            .filter { it.locale.language == code && !it.isNetworkConnectionRequired && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ if (it.locale.country == home) 0 else 1 }, { it.name }))
        return voices.filterNot { it.name.endsWith("-language") }.ifEmpty { voices }
    }

    /** Stellt die gewählte deutsche Offline-Stimme ein; `false`, wenn es keine gibt. */
    private suspend fun useGermanVoice(): Boolean {
        if (withTimeoutOrNull(3_000) { ready.await() } != true) return false
        val voices = offlineGerman()
        val voice = voices.firstOrNull { it.name == voiceName() } ?: voices.firstOrNull() ?: return false
        tts.voice = voice
        return true
    }

    override suspend fun germanVoices(): List<String> =
        if (withTimeoutOrNull(3_000) { ready.await() } == true) offlineGerman().map { it.name } else emptyList()

    override suspend fun preview() {
        if (!focused) focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        try {
            if (!say(tx(R.string.assistant_preview_sentence))) play(Earcon.Done)
        } finally {
            end()
        }
    }

    override suspend fun announce(text: String) {
        if (!focused) focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        try {
            if (!say(spokenText(text))) play(Earcon.Done)
        } finally {
            end()
        }
    }

    override suspend fun beginListening() {
        beginQuietly()
        if (mode() != FeedbackMode.Silent && startTone()) play(Earcon.Listen)
    }

    override suspend fun beginQuietly() {
        if (!focused) focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    override suspend fun respond(cue: Cue, text: String) {
        val reaction = Reaction.of(mode(), cue)
        reaction.earcon?.let { play(it) }
        if (reaction.speak && !say(spokenText(text))) play(if (cue == Cue.Problem) Earcon.Problem else Earcon.Done)
    }

    override suspend fun continueAnswer(text: String) {
        if (Reaction.of(mode(), Cue.Answer).speak) say(spokenText(text))
    }

    override suspend fun speakAnswer(text: String, first: Boolean, started: () -> Unit) {
        val reaction = Reaction.of(mode(), Cue.Answer)
        if (first) reaction.earcon?.let { play(it) }
        if (reaction.speak && !say(spokenText(text), started) && first) play(Earcon.Done)
        started()
    }

    override fun speaksAnswers() = Reaction.of(mode(), Cue.Answer).speak

    override fun speaks(cue: Cue) = Reaction.of(mode(), cue).speak

    override val charsPerSecond get() = tempo().charsPerSecond

    override fun end() {
        tts.stop()
        natural?.stop()
        if (focused) audio.abandonAudioFocusRequest(focus)
        focused = false
    }

    /** Gibt die Sprachausgabe frei; danach nicht mehr verwenden. */
    fun shutdown() {
        end()
        tts.shutdown()
    }

    private suspend fun play(earcon: Earcon) {
        val samples = sounds.getValue(earcon)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(EarconSynth.SampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        TabletSpeaker.output()?.let { track.setPreferredDevice(it) }
        try {
            track.write(samples, 0, samples.size)
            track.play()
            delay(EarconSynth.durationMs(samples))
        } finally {
            track.release()
        }
    }

    /** Spricht in eine WAV-Datei und spielt sie auf [speaker] ab; `false`, wenn das Erzeugen nicht klappt. */
    private suspend fun speakViaFile(text: String, speaker: android.media.AudioDeviceInfo, started: () -> Unit): Boolean {
        val file = java.io.File(cacheDir, "tts-utterance.wav")
        val made = suspendCancellableCoroutine { cont ->
            val id = "heimdash-file-${System.nanoTime()}"
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(true) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(false) }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { if (utteranceId == id && cont.isActive) cont.resume(false) }
            })
            cont.invokeOnCancellation { tts.stop() }
            if (tts.synthesizeToFile(text, null, file, id) != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
        }
        if (!made || !file.exists()) return false
        suspendCancellableCoroutine { cont ->
            val player = android.media.MediaPlayer()
            fun finish() {
                runCatching { player.release() }
                if (cont.isActive) cont.resume(Unit)
            }
            try {
                player.setAudioAttributes(attributes)
                player.setDataSource(file.path)
                player.setPreferredDevice(speaker)
                player.setOnCompletionListener { finish() }
                player.setOnErrorListener { _, _, _ -> finish(); true }
                player.prepare()
                player.start()
                onAudioStart()
                started()
            } catch (e: Exception) {
                finish()
            }
            cont.invokeOnCancellation { runCatching { player.stop(); player.release() } }
        }
        return true
    }

    private suspend fun speak(text: String, started: () -> Unit = {}) = suspendCancellableCoroutine { cont ->
        val id = "heimdash-${System.nanoTime()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { if (utteranceId == id) { onAudioStart(); started() } }
            override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
        })
        cont.invokeOnCancellation { tts.stop() }
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS && cont.isActive) cont.resume(Unit)
    }
}
