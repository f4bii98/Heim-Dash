package de.heimdash.assistant

import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.SystemClock
import android.util.Log
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.WakeFeatures
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** Was die Spracherkennung während einer Aufnahme meldet. */
sealed interface Hearing {
    /** Mikrofon offen, es darf gesprochen werden. */
    data object SpeechStarted : Hearing
    data object Recognizing : Hearing
    data object Ready : Hearing
    /** Lautstärke 0..1, für die pulsierende Kugel. */
    data class Level(val value: Float) : Hearing
    data class Partial(val text: String) : Hearing
    /** Endergebnis; danach endet der Flow. */
    data class Final(val text: String) : Hearing
    data class Error(val reason: HearingError) : Hearing
}

enum class HearingError {
    /** Nichts oder nichts Verständliches gehört. */
    NothingHeard,
    /** Deutsch ist auf dem Gerät nicht offline verfügbar. */
    LanguageMissing,
    NoPermission,
    Busy,
    Other,
    CloudKeyMissing,
    CloudFailed,
    /** OpenAI-Konto ohne Guthaben. */
    CloudQuota,
    /** OpenAI hat den Schlüssel abgelehnt. */
    CloudKeyRejected,
    /** Home Assistant nicht verbunden oder die Pipeline lieferte einen Fehler. */
    HomeAssistantFailed,
}

/** Ob die Erkennung auf diesem Gerät offline Deutsch kann. */
sealed interface SpeechAvailability {
    data object MissingCloudKey : SpeechAvailability
    /** Erkennung in Home Assistant gewählt, aber gerade keine Verbindung. */
    data object HomeAssistantOffline : SpeechAvailability
    data object Ready : SpeechAvailability
    /** Unterstützt, aber das Sprachpaket fehlt; [SpeechToText.download] lädt es. */
    data object NeedsDownload : SpeechAvailability
    data object Unsupported : SpeechAvailability
    /** Vor Android 13 lässt sich das nicht abfragen; erst ein Versuch zeigt es. */
    data object Unknown : SpeechAvailability
}

/** Austauschbare Spracherkennung. Eine Aufnahme ist ein Flow; Abbrechen des Sammelns stoppt das Mikrofon. */
interface SpeechToText {
    suspend fun availability(): SpeechAvailability
    fun listen(): Flow<Hearing>
    /** Wie [listen], aber mit dem Audio ab dem Wakeword statt eigenem Mikrofonstart; ohne Unterstützung wie [listen]. */
    fun listen(feed: WakeAudioFeed?): Flow<Hearing> = listen()
    fun download() {}
}

/**
 * Androids eingebaute Erkennung, ausdrücklich auf dem Gerät (`createOnDeviceSpeechRecognizer`). Es geht kein Audio
 * ins Netz; fehlt das deutsche Sprachpaket, gibt es einen Fehler statt eines stillen Wechsels in die Cloud.
 * Muss auf dem Hauptthread gesammelt werden.
 */
class AndroidSpeechToText(private val context: Context) : SpeechToText {

    /** Prüfungen nacheinander: Zwei Erkenner gleichzeitig melden „belegt“ statt eines Ergebnisses. */
    private val checking = Mutex()

    override suspend fun availability(): SpeechAvailability = checking.withLock {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return SpeechAvailability.Unsupported
        if (Build.VERSION.SDK_INT < 33) return SpeechAvailability.Unknown
        // Ein Fehler bei der Abfrage ist oft vorübergehend; einmal neu fragen, bevor es „unbekannt“ heißt.
        check() ?: run { delay(300); check() } ?: SpeechAvailability.Unknown
    }

    private suspend fun check(): SpeechAvailability? {
        if (Build.VERSION.SDK_INT < 33) return SpeechAvailability.Unknown
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.checkRecognitionSupport(intent(), context.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        val installed = support.installedOnDeviceLanguages + support.pendingOnDeviceLanguages
                        cont.resume(
                            when {
                                installed.any(::isGerman) -> SpeechAvailability.Ready
                                support.supportedOnDeviceLanguages.any(::isGerman) -> SpeechAvailability.NeedsDownload
                                else -> SpeechAvailability.Unsupported
                            },
                        )
                    }

                    override fun onError(error: Int) = cont.resume(null)
                })
            }
        } finally {
            recognizer.destroy()
        }
    }

    override fun download() {
        if (Build.VERSION.SDK_INT < 33) return
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer.triggerModelDownload(intent())
        recognizer.destroy()
    }

    override fun listen(): Flow<Hearing> = listen(null)

    override fun listen(feed: WakeAudioFeed?): Flow<Hearing> = callbackFlow {
        var partials = 0
        fun timing(what: String) {
            if (feed != null) Log.d(TimingTag, "$what nach ${SystemClock.uptimeMillis() - feed.detectedAt} ms ab Wakeword")
        }
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                timing("Erkenner bereit")
                trySend(Hearing.Ready)
            }
            override fun onBeginningOfSpeech() = Unit
            // RMS kommt etwa von -2 (still) bis 10 (laut).
            override fun onRmsChanged(rmsdB: Float) { trySend(Hearing.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                best(partialResults)?.let {
                    if (partials++ == 0) timing("Erstes Teilergebnis")
                    trySend(Hearing.Partial(it))
                }
            }

            override fun onResults(results: Bundle?) {
                timing("Endergebnis")
                val text = best(results)
                trySend(if (text.isNullOrBlank()) Hearing.Error(HearingError.NothingHeard) else Hearing.Final(text))
                close()
            }

            override fun onError(error: Int) {
                trySend(Hearing.Error(errorOf(error)))
                close()
            }
        })
        val intent = intent()
        if (feed != null && Build.VERSION.SDK_INT >= 33) {
            // Nach dem Wakeword setzen viele kurz ab; die Pause nach „Hey Jarvis“ soll den Befehl nicht beenden.
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, AfterWakeSilenceMs)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, AfterWakeSilenceMs)
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, feed.readSide)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, WakeFeatures.SampleRate)
        }
        recognizer.startListening(intent)
        PrivacyState.report("speech", PrivacySensor.Microphone, "Spracheingabe", true)
        awaitClose {
            PrivacyState.report("speech", PrivacySensor.Microphone, "Spracheingabe", false)
            recognizer.cancel()
            recognizer.destroy()
        }
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Language)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_000L)

    private fun best(bundle: Bundle?) =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun isGerman(tag: String) = tag.lowercase().startsWith("de")

    private fun errorOf(error: Int) = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> HearingError.NothingHeard
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> HearingError.LanguageMissing
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> HearingError.NoPermission
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> HearingError.Busy
        else -> HearingError.Other
    }

    private companion object {
        const val Language = "de-DE"
        const val TimingTag = "VoiceTiming"
        const val AfterWakeSilenceMs = 1_500L
    }
}
