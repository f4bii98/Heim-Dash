package de.heimdash.assistant.stt

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.audioLevel
import de.heimdash.assistant.wake.pcmBytes
import de.heimdash.data.AssistRun
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Spracherkennung in Home Assistant, etwa Whisper auf dem Rechner im Heimnetz: Nach dem Aktivieren geht das Audio
 * über die bestehende WebSocket-Verbindung an die Assist-Pipeline, nur die Stufe „stt“. Verstanden und ausgeführt
 * wird danach wie immer in HeimDash; Home Assistant liefert nur den Text. Das Satzende erkennt das Tablet selbst
 * (wie bei der Cloud-Erkennung), Home Assistants eigene Sprach-Erkennung beendet den Satz zusätzlich.
 *
 * [pipeline]: ID der Pipeline, `null` = die bevorzugte in Home Assistant.
 */
class HaSpeechToText(private val pipeline: () -> String?) : SpeechToText {
    override suspend fun availability(): SpeechAvailability =
        if (HomeAssistant.status == HaStatus.Connected) SpeechAvailability.Ready else SpeechAvailability.HomeAssistantOffline

    override fun listen(): Flow<Hearing> = listen(null)

    @SuppressLint("MissingPermission")
    override fun listen(feed: WakeAudioFeed?): Flow<Hearing> = callbackFlow {
        val since = feed?.detectedAt ?: SystemClock.uptimeMillis()
        fun timing(what: String) = Log.d(TimingTag, "Home Assistant: $what nach ${SystemClock.uptimeMillis() - since} ms" + if (feed != null) " ab Wakeword" else "")
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        // Home Assistant hat das Satzende selbst erkannt; dann kein Audio mehr schicken.
        val serverEnded = AtomicBoolean(false)
        // Aus `run-start`; kann ankommen, bevor der Lauf hier übergeben ist.
        val handlerId = AtomicInteger(-1)
        val message = JSONObject()
            .put("type", "assist_pipeline/run")
            .put("start_stage", "stt")
            .put("end_stage", "stt")
            .put("input", JSONObject().put("sample_rate", InputRate))
            .put("timeout", RunTimeoutSec)
        pipeline()?.let { message.put("pipeline", it) }
        fun onEvent(event: JSONObject) {
            val data = event.optJSONObject("data") ?: JSONObject()
            when (event.optString("type")) {
                "run-start" -> {
                    AssistRun.handlerOf(event)?.let { handlerId.set(it) }
                    started.complete(Unit)
                    timing("Pipeline bereit")
                }
                "stt-vad-start" -> trySend(Hearing.SpeechStarted)
                "stt-vad-end" -> serverEnded.set(true)
                "stt-end" -> {
                    val text = data.optJSONObject("stt_output")?.optString("text")?.trim().orEmpty()
                    timing("Endergebnis")
                    trySend(if (text.isEmpty()) Hearing.Error(HearingError.NothingHeard) else Hearing.Final(text))
                    finished.complete(Unit)
                    close()
                }
                "error" -> {
                    val code = data.optString("code")
                    Log.w(Tag, "Pipeline-Fehler: $code ${data.optString("message")}")
                    trySend(Hearing.Error(if (code == "stt-no-text-recognized") HearingError.NothingHeard else HearingError.HomeAssistantFailed))
                    finished.complete(Unit)
                    close()
                }
                "run-end" -> if (!finished.isCompleted) {
                    trySend(Hearing.Error(HearingError.NothingHeard))
                    close()
                }
            }
        }
        // Die Verbindung gehört dem Hauptthread; Ereignisse kommen dort an.
        val run = withContext(Dispatchers.Main) { HomeAssistant.assistRun(message, ::onEvent) }
        if (run == null) {
            trySend(Hearing.Error(HearingError.HomeAssistantFailed))
            close()
            awaitClose { feed?.close() }
            return@callbackFlow
        }
        val active = run
        var recorder: AudioRecord? = null
        var input: FileInputStream? = null
        val recording = launch(Dispatchers.IO) {
            try {
                if (feed != null) {
                    input = FileInputStream(feed.readSide.fileDescriptor)
                } else {
                    val mic = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION, InputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(AudioRecord.getMinBufferSize(InputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), InputRate * 4),
                    )
                    recorder = mic
                    check(mic.state == AudioRecord.STATE_INITIALIZED) { "Mikrofon nicht verfügbar" }
                    mic.startRecording()
                }
                PrivacyState.report(PrivacyKey, PrivacySensor.Microphone, "Spracheingabe · Home Assistant", true)
                trySend(Hearing.Ready)
                val samples = ShortArray(1_600)
                // Höchstens so viele Bytes, dass mit einem übrigen Byte vom letzten Mal alles in [samples] passt.
                val raw = ByteArray(3_000)
                val bytes = ByteArray(3_200)
                val assembler = PcmAssembler()
                val endpoint = if (feed == null) Endpointer() else Endpointer.afterWake(feed.preRollMs)
                // Bis Home Assistant die Handler-ID schickt, wird gepuffert; danach geht alles in Echtzeit raus.
                val pending = ArrayDeque<ByteArray>()
                val connectDeadline = SystemClock.uptimeMillis() + ConnectLimitMs
                var elapsed = 0
                while (isActive && elapsed < MaxSpeechMs && !serverEnded.get()) {
                    val count = if (feed == null) recorder!!.read(samples, 0, samples.size) else {
                        val n = input!!.read(raw)
                        if (n < 0) -1 else assembler.assemble(raw, n, samples)
                    }
                    if (count < 0) break
                    if (count == 0) continue
                    trySend(Hearing.Level(audioLevel(samples, count)))
                    pcmBytes(samples, 0, count, bytes)
                    val chunk = bytes.copyOf(count * 2)
                    if (!active.ready) handlerId.get().takeIf { it >= 0 }?.let { active.handler = it }
                    if (active.ready) {
                        while (pending.isNotEmpty()) active.audio(pending.removeFirst())
                        active.audio(chunk)
                    } else {
                        check(SystemClock.uptimeMillis() < connectDeadline) { "Home Assistant antwortet nicht" }
                        pending.addLast(chunk)
                    }
                    val ms = count * 1_000 / InputRate
                    elapsed += ms
                    var sum = 0.0
                    for (i in 0 until count) { val v = samples[i] / 32_768.0; sum += v * v }
                    val voiced = kotlin.math.sqrt(sum / count) > SpeechRms
                    if (voiced) trySend(Hearing.SpeechStarted)
                    if (endpoint.offer(voiced, ms)) break
                }
                if (!endpoint.heardSpeech && !serverEnded.get()) {
                    trySend(Hearing.Error(HearingError.NothingHeard))
                    active.end()
                    close()
                } else {
                    trySend(Hearing.Recognizing)
                    withTimeout(ConnectLimitMs) { started.await() }
                    if (!active.ready) active.handler = handlerId.get()
                    while (pending.isNotEmpty()) active.audio(pending.removeFirst())
                    active.end()
                    timing("Audio zu Ende")
                    if (withTimeoutOrNull(ResultLimitMs) { finished.await() } == null) {
                        trySend(Hearing.Error(HearingError.HomeAssistantFailed))
                        close()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: SecurityException) {
                trySend(Hearing.Error(HearingError.NoPermission)); close()
            } catch (e: Exception) {
                Log.w(Tag, "Erkennung über Home Assistant abgebrochen", e)
                trySend(Hearing.Error(HearingError.HomeAssistantFailed)); close()
            } finally {
                runCatching { recorder?.stop() }
                recorder?.release()
                recorder = null
                runCatching { input?.close() }
                feed?.close()
                PrivacyState.report(PrivacyKey, PrivacySensor.Microphone, "Spracheingabe · Home Assistant", false)
            }
        }
        awaitClose {
            active.close()
            runCatching { recorder?.stop() }
            feed?.close()
            runCatching { input?.close() }
            recording.cancel()
        }
    }

    private companion object {
        const val Tag = "HaSpeech"
        const val TimingTag = "VoiceTiming"
        const val PrivacyKey = "ha-speech"
        const val InputRate = 16_000
        const val RunTimeoutSec = 60
        const val ConnectLimitMs = 5_000L
        const val ResultLimitMs = 20_000L
        const val MaxSpeechMs = 25_000
        const val SpeechRms = 0.012
    }
}
