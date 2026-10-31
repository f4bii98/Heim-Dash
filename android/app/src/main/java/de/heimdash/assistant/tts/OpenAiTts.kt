package de.heimdash.assistant.tts

import android.util.Log
import de.heimdash.assistant.stt.PcmAssembler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cloud-Stimme von OpenAI. Es geht nur der Antworttext an OpenAI, keine Aufnahme. Der Ton kommt als roher PCM-Strom
 * (24 kHz, 16 Bit) und wird schon gespielt, während der Rest noch lädt.
 */
class OpenAiTts(private val key: () -> String?) {
    /** Schlüssel hinterlegt. */
    fun configured() = !key().isNullOrBlank()

    /** `false`, wenn kein Schlüssel da ist oder OpenAI nicht antwortet, bevor etwas gespielt wurde. */
    internal suspend fun speak(text: String, voice: OpenAiVoice, player: PcmPlayer): Boolean {
        val key = key() ?: return false
        val body = JSONObject()
            .put("model", Model)
            .put("voice", voice.id)
            .put("input", text)
            .put("instructions", Instructions)
            .put("response_format", "pcm")
            .toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("https://api.openai.com/v1/audio/speech")
            .header("Authorization", "Bearer $key")
            .post(body)
            .build()
        // Bricht die Verbindung mitten in der Antwort ab, bleibt es beim Gesagten statt alles neu zu sprechen.
        var played = false
        return try {
            val call = client.newCall(request)
            val response = withContext(Dispatchers.IO) { call.execute() }
            response.use {
                if (!it.isSuccessful) {
                    Log.w(Tag, "OpenAI-Stimme: HTTP ${it.code}")
                    return false
                }
                val input = it.body.byteStream()
                val bytes = ByteArray(4_800)
                val samples = ShortArray(bytes.size / 2 + 1)
                val pcm = PcmAssembler()
                player.play(SampleRate, float = false) { write ->
                    while (true) {
                        val n = input.read(bytes)
                        if (n < 0) break
                        val count = pcm.assemble(bytes, n, samples)
                        if (count > 0) {
                            write(samples, count)
                            played = true
                        }
                    }
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(Tag, "OpenAI-Stimme nicht erreichbar", e)
            played
        }
    }

    private companion object {
        const val Tag = "OpenAiTts"
        const val Model = "gpt-4o-mini-tts"
        const val SampleRate = 24_000
        const val Instructions = "Sprich natürliches, deutliches Hochdeutsch, freundlich und entspannt wie im Gespräch zu Hause. Nicht zu schnell."
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
