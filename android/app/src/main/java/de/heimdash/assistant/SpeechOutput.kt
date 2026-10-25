package de.heimdash.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Wie HeimDash antwortet. */
enum class FeedbackMode(val label: String) {
    /** Ton bei ausgeführten Befehlen, Sprache bei Antworten, Rückfragen und Problemen. */
    Auto("Automatisch"),
    Speech("Immer sprechen"),
    Tone("Nur Töne"),
    Silent("Nur Text"),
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
    suspend fun respond(cue: Cue, text: String)
    /** Ausgabe sofort beenden, Musik wieder laut. */
    fun end()
}

/** Für Tests und als Rückfall: keine Ausgabe. */
object SilentOutput : VoiceOutput {
    override suspend fun beginListening() = Unit
    override suspend fun respond(cue: Cue, text: String) = Unit
    override fun end() = Unit
}

/** Anzeige-Text zum Vorlesen: „Küche · 40 %“ → „Küche, 40 Prozent“. */
fun spokenText(text: String): String = text
    .replace(" · ", ", ")
    .replace(Regex("(\\d)\\s*%"), "$1 Prozent")
    .replace("„", "").replace("“", "")

/**
 * Androids Sprachausgabe mit deutscher Offline-Stimme, dazu synthetisierte Töne. Gibt es keine deutsche Stimme,
 * die ohne Netz auskommt, wird statt Sprache ein Ton gespielt – nie still in eine Cloud-Stimme gewechselt.
 * Während der ganzen Anfrage hält sie Audio-Fokus mit „Absenken erlaubt“, damit Musik leiser weiterläuft.
 */
class AndroidVoiceOutput(context: Context, private val mode: () -> FeedbackMode) : VoiceOutput {
    private val audio = context.getSystemService(AudioManager::class.java)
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
        ready.complete(status == TextToSpeech.SUCCESS && setUpGerman())
    }
    private val sounds = Earcon.entries.associateWith(EarconSynth::render)

    private fun setUpGerman(): Boolean {
        tts.setAudioAttributes(attributes)
        val result = tts.setLanguage(Locale.GERMANY)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) return false
        val offline = tts.voices.orEmpty()
            .filter { it.locale.language == "de" && !it.isNetworkConnectionRequired }
            .minByOrNull { if (it.locale.country == "DE") 0 else 1 }
            ?: return false
        tts.voice = offline
        return true
    }

    /** Ob gerade eine deutsche Offline-Stimme bereitsteht (für die Einstellungen). */
    suspend fun hasGermanVoice() = withTimeoutOrNull(3_000) { ready.await() } == true

    override suspend fun beginListening() {
        if (!focused) focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (mode() != FeedbackMode.Silent) play(Earcon.Listen)
    }

    override suspend fun respond(cue: Cue, text: String) {
        val reaction = Reaction.of(mode(), cue)
        reaction.earcon?.let { play(it) }
        if (reaction.speak) {
            if (hasGermanVoice()) speak(spokenText(text))
            else play(if (cue == Cue.Problem) Earcon.Problem else Earcon.Done)
        }
    }

    override fun end() {
        tts.stop()
        if (focused) audio.abandonAudioFocusRequest(focus)
        focused = false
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
        try {
            track.write(samples, 0, samples.size)
            track.play()
            delay(EarconSynth.durationMs(samples))
        } finally {
            track.release()
        }
    }

    private suspend fun speak(text: String) = suspendCancellableCoroutine { cont ->
        val id = "heimdash-${System.nanoTime()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
        })
        cont.invokeOnCancellation { tts.stop() }
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS && cont.isActive) cont.resume(Unit)
    }
}
