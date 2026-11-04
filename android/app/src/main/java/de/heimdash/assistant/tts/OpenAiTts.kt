package de.heimdash.assistant.tts

import android.util.Log
import de.heimdash.assistant.stt.PcmAssembler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cloud-Stimme von OpenAI. Es geht nur der Antworttext an OpenAI, keine Aufnahme. Der Ton kommt als roher PCM-Strom
 * (24 kHz, 16 Bit) und wird schon gespielt, während der Rest noch lädt. Mit [prepare] wird der nächste Satz schon
 * angefragt, während der vorige noch spricht; so entsteht zwischen den Sätzen keine Pause.
 */
class OpenAiTts(private val key: () -> String?) {
    /** Schlüssel hinterlegt. */
    fun configured() = !key().isNullOrBlank()

    /** Ein angefragter Satz: der Ton läuft in [chunks] ein, [accepted] sagt, ob OpenAI geantwortet hat. */
    private class Pending(val text: String, val voice: OpenAiVoice, val speed: Float, val chunks: Channel<ByteArray>, val accepted: CompletableDeferred<Boolean>, val job: Job)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = ArrayDeque<Pending>()

    /** Satz schon anfragen; [speak] mit demselben Text nimmt den Ton dann ohne Wartezeit. */
    fun prepare(text: String, voice: OpenAiVoice, speed: Float) {
        val key = key()?.takeIf { it.isNotBlank() } ?: return
        synchronized(pending) {
            if (pending.size >= MaxPending) return
            pending.addLast(fetch(key, text, voice, speed))
        }
    }

    /** Vorab angefragte Sätze verwerfen, etwa wenn die Antwort abgebrochen wird. */
    fun cancelPrepared() = synchronized(pending) {
        pending.forEach { it.job.cancel() }
        pending.clear()
    }

    /**
     * Verbindung zu OpenAI schon aufbauen, während noch zugehört wird; der erste Satz spart so den TLS-Aufbau
     * (gemessen etwa 0,3 s). Ohne Schlüssel, ohne Kosten: die Anfrage wird nur abgewiesen.
     */
    fun warmUp() {
        if (!configured()) return
        val now = System.currentTimeMillis()
        if (now - lastWarmUp < 30_000) return
        lastWarmUp = now
        scope.launch {
            runCatching { client.newCall(Request.Builder().url("https://api.openai.com/v1/models").head().build()).execute().close() }
        }
    }

    @Volatile private var lastWarmUp = 0L

    private fun fetch(key: String, text: String, voice: OpenAiVoice, speed: Float): Pending {
        val body = JSONObject()
            .put("model", Model)
            .put("voice", voice.id)
            .put("input", text)
            .put("instructions", Instructions)
            .put("speed", speed.toDouble())
            .put("response_format", "pcm")
            .toString()
            .toRequestBody("application/json".toMediaType())
        val call = client.newCall(Request.Builder()
            .url("https://api.openai.com/v1/audio/speech")
            .header("Authorization", "Bearer $key")
            .post(body)
            .build())
        val chunks = Channel<ByteArray>(Channel.UNLIMITED)
        val accepted = CompletableDeferred<Boolean>()
        val job = scope.launch {
            var failure: Throwable? = null
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(Tag, "OpenAI-Stimme: HTTP ${response.code}")
                        accepted.complete(false)
                        return@use
                    }
                    accepted.complete(true)
                    val input = response.body.byteStream()
                    val buffer = ByteArray(4_800)
                    while (isActive) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n > 0) chunks.send(buffer.copyOf(n))
                    }
                }
            } catch (e: IOException) {
                Log.w(Tag, "OpenAI-Stimme nicht erreichbar", e)
                failure = e
            } finally {
                accepted.complete(false)
                chunks.close(failure)
            }
        }
        job.invokeOnCompletion { if (it != null) call.cancel() }
        return Pending(text, voice, speed, chunks, accepted, job)
    }

    /** `false`, wenn kein Schlüssel da ist oder OpenAI nicht antwortet, bevor etwas gespielt wurde. */
    internal suspend fun speak(text: String, voice: OpenAiVoice, player: PcmPlayer, speed: Float = 1f, started: () -> Unit = {}): Boolean {
        val request = synchronized(pending) {
            pending.firstOrNull { it.text == text && it.voice == voice && it.speed == speed }?.also { pending.remove(it) }
        } ?: fetch(key()?.takeIf { it.isNotBlank() } ?: return false, text, voice, speed)
        // Bricht die Verbindung mitten in der Antwort ab, bleibt es beim Gesagten statt alles neu zu sprechen.
        var played = false
        return try {
            if (!request.accepted.await()) return false
            val samples = ShortArray(4_800 / 2 + 1)
            val pcm = PcmAssembler()
            player.play(SampleRate, float = false, started) { write ->
                for (bytes in request.chunks) {
                    val count = pcm.assemble(bytes, bytes.size, samples)
                    if (count > 0) {
                        write(samples, count)
                        played = true
                    }
                }
            }
            true
        } catch (e: CancellationException) {
            request.job.cancel()
            throw e
        } catch (e: IOException) {
            played
        }
    }

    private companion object {
        const val Tag = "OpenAiTts"
        const val Model = "gpt-4o-mini-tts"
        const val SampleRate = 24_000
        /** Mehr Sätze hat eine Antwort selten; begrenzt Anfragen, falls niemand sie abholt. */
        const val MaxPending = 4
        const val Instructions = "Sprich natürliches, deutliches Hochdeutsch, freundlich und locker wie im Gespräch zu Hause, in zügigem Tempo ohne lange Pausen."
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
