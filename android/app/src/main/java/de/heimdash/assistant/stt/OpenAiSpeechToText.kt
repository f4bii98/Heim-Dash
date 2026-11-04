package de.heimdash.assistant.stt

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.audioLevel
import de.heimdash.assistant.wake.pcmBytes
import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

/** Nur bei expliziter Auswahl: Audio nach Aktivierung an OpenAI, das Wakeword bleibt lokal. */
class OpenAiSpeechToText(private val key: () -> String?) : SpeechToText {
    override suspend fun availability(): SpeechAvailability =
        if (key().isNullOrBlank()) SpeechAvailability.MissingCloudKey else SpeechAvailability.Ready

    override fun listen(): Flow<Hearing> = listen(null)

    @SuppressLint("MissingPermission")
    override fun listen(feed: WakeAudioFeed?): Flow<Hearing> = callbackFlow {
        val apiKey = key()?.takeIf { it.isNotBlank() }
        if (apiKey == null) {
            trySend(Hearing.Error(HearingError.CloudKeyMissing))
            close()
            return@callbackFlow
        }
        val ready = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val transcript = CloudTranscript()
        val request = Request.Builder().url("wss://api.openai.com/v1/realtime?intent=transcription")
            .header("Authorization", "Bearer $apiKey").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(cloudTranscriptionConfig().toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val event = JSONObject(text)
                    when (event.optString("type")) {
                        "session.updated" -> ready.complete(Unit)
                        "conversation.item.input_audio_transcription.delta" ->
                            transcript.delta(event)?.let { trySend(Hearing.Partial(it)) }
                        "conversation.item.input_audio_transcription.completed" -> {
                            val result = event.optString("transcript").trim()
                            trySend(if (result.isEmpty()) Hearing.Error(HearingError.NothingHeard) else Hearing.Final(result))
                            finished.complete(Unit)
                            close()
                        }
                        "error", "conversation.item.input_audio_transcription.failed" -> {
                            trySend(Hearing.Error(cloudError(event)))
                            close()
                        }
                    }
                } catch (_: Exception) {
                    trySend(Hearing.Error(HearingError.CloudFailed))
                    close()
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                trySend(Hearing.Error(when (response?.code) { 401, 403 -> HearingError.CloudKeyRejected else -> HearingError.CloudFailed }))
                close()
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!finished.isCompleted) trySend(Hearing.Error(HearingError.CloudFailed))
                close()
            }
        })
        var recorder: AudioRecord? = null
        var input: FileInputStream? = null
        val recording = launch(Dispatchers.IO) {
            try {
                if (feed != null) {
                    input = FileInputStream(feed.readSide.fileDescriptor)
                } else {
                    val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, InputRate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(AudioRecord.getMinBufferSize(InputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), InputRate * 4))
                    recorder = mic
                    check(mic.state == AudioRecord.STATE_INITIALIZED) { "Mikrofon nicht verfügbar" }
                    mic.startRecording()
                }
                PrivacyState.report("cloud-speech", PrivacySensor.Microphone, "Spracheingabe · OpenAI", true)
                trySend(Hearing.Ready)
                val samples = ShortArray(1_600)
                val raw = ByteArray(3_200)
                val assembler = PcmAssembler()
                val resampler = Pcm16To24()
                val endpoint = if (feed == null) Endpointer() else Endpointer.afterWake(feed.preRollMs)
                var elapsed = 0
                val pending = ArrayDeque<ByteArray>()
                val connectDeadline = System.nanoTime() + 10_000_000_000L
                fun sendAudio(audio: ByteArray) {
                    check(socket.send(JSONObject().put("type", "input_audio_buffer.append")
                        .put("audio", Base64.encodeToString(audio, Base64.NO_WRAP)).toString()))
                }
                fun flushAudio() { while (pending.isNotEmpty()) sendAudio(pending.removeFirst()) }
                while (isActive && elapsed < 25_000) {
                    val count = if (feed == null) recorder!!.read(samples, 0, samples.size) else {
                        val n = input!!.read(raw)
                        if (n < 0) -1 else assembler.assemble(raw, n, samples)
                    }
                    if (count < 0) break
                    if (count == 0) continue
                    val level = audioLevel(samples, count)
                    trySend(Hearing.Level(level))
                    val audio = resampler.convert(samples, count)
                    if (ready.isCompleted) { flushAudio(); sendAudio(audio) } else {
                        check(System.nanoTime() < connectDeadline) { "Verbindung zu langsam" }
                        pending.addLast(audio)
                    }
                    val ms = count * 1_000 / InputRate
                    elapsed += ms
                    // Lokale Pegelerkennung beendet den Satz; kein Dauerstream außerhalb der Anfrage.
                    val rms = kotlin.math.sqrt((0 until count).sumOf { val v = samples[it].toDouble() / 32768; v * v } / count)
                    if (rms > 0.012) trySend(Hearing.SpeechStarted)
                    if (endpoint.offer(rms > 0.012, ms)) break
                }
                if (!endpoint.heardSpeech) {
                    trySend(Hearing.Error(HearingError.NothingHeard))
                    close()
                } else {
                    trySend(Hearing.Recognizing)
                    withTimeout(10_000) { ready.await() }
                    flushAudio()
                    check(socket.send(JSONObject().put("type", "input_audio_buffer.commit").toString()))
                    withTimeout(15_000) { finished.await() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (isActive) { trySend(Hearing.Error(HearingError.CloudFailed)); close() }
                else throw e
            } catch (_: SecurityException) {
                trySend(Hearing.Error(HearingError.NoPermission)); close()
            } catch (_: Exception) {
                trySend(Hearing.Error(HearingError.CloudFailed)); close()
            } finally {
                runCatching { recorder?.stop() }
                recorder?.release()
                recorder = null
                runCatching { input?.close() }
                feed?.close()
                PrivacyState.report("cloud-speech", PrivacySensor.Microphone, "Spracheingabe · OpenAI", false)
            }
        }
        awaitClose {
            socket.cancel()
            runCatching { recorder?.stop() }
            feed?.close()
            runCatching { input?.close() }
            recording.cancel()
        }
    }

    companion object {
        private const val InputRate = 16_000
        private val client = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
    }
}

internal fun cloudTranscriptionConfig() = JSONObject().put("type", "session.update").put("session",
    JSONObject().put("type", "transcription").put("audio", JSONObject().put("input", JSONObject()
        .put("format", JSONObject().put("type", "audio/pcm").put("rate", 24_000))
        .put("transcription", JSONObject().put("model", "gpt-live-transcribe").put("languages", JSONArray().put("de"))
            .put("prompt", "Sprachbefehle für HeimDash. Aktivierungswort: Hey Jarvis.").put("delay", "low"))
        .put("turn_detection", JSONObject.NULL))))

/** Fehler-Ereignis von OpenAI: leeres Guthaben und abgelehnter Schlüssel bekommen eine eigene Meldung. */
internal fun cloudError(event: JSONObject): HearingError {
    val error = event.optJSONObject("error") ?: return HearingError.CloudFailed
    val codes = setOf(error.optString("code"), error.optString("type"))
    return when {
        codes.any { it == "insufficient_quota" || it == "credit_balance_exhausted" || it == "billing_hard_limit_reached" } -> HearingError.CloudQuota
        codes.any { it == "invalid_api_key" || it == "authentication_error" } -> HearingError.CloudKeyRejected
        else -> HearingError.CloudFailed
    }
}

/** Eine Sitzung enthält genau einen Audioturn; Deltas anderer Items werden nicht vermischt. */
internal class CloudTranscript {
    private var item: String? = null
    private val text = StringBuilder()
    fun delta(event: JSONObject): String? {
        val id = event.optString("item_id")
        if (item != null && item != id) return null
        item = id
        text.append(event.optString("delta"))
        return text.toString()
    }
}

/** Streaming-Resampling 16 → 24 kHz, einschließlich Sample-Paaren über Blockgrenzen. */
internal class Pcm16To24 {
    private var previous = 0
    private var index = 0L
    private var next = 0L
    fun convert(samples: ShortArray, count: Int): ByteArray {
        val output = ShortArray(count * 3 / 2 + 3)
        var n = 0
        for (i in 0 until count) {
            val current = samples[i].toInt()
            val time = index * 3
            if (index == 0L) {
                output[n++] = current.toShort()
                next = 2
            } else while (next <= time) {
                val fraction = (next - (time - 3)).toInt()
                output[n++] = ((previous * (3 - fraction) + current * fraction) / 3).toShort()
                next += 2
            }
            previous = current
            index++
        }
        return ByteArray(n * 2).also { pcmBytes(output, 0, n, it) }
    }
}
