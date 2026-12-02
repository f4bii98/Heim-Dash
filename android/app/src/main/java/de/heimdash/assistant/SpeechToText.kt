package de.heimdash.assistant

import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.SystemClock
import android.util.Log
import de.heimdash.assistant.wake.WakeAudioFeed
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
}

/** Ob die Erkennung auf diesem Gerät offline Deutsch kann. */
sealed interface SpeechAvailability {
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
    /**
     * Wie [listen] mit [feed]; [complete] sagt zu einem Zwischenstand, ob er schon ein vollständiger, eindeutiger Befehl
     * ist. Dann darf die Aufnahme nach kurzer Stille enden statt nach der üblichen langen Pause.
     */
    fun listen(feed: WakeAudioFeed?, complete: ((String) -> Boolean)?): Flow<Hearing> = listen(feed)
    fun download() {}
}
