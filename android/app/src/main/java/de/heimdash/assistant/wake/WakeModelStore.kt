package de.heimdash.assistant.wake

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Die Modelle liegen nicht in der APK: Die vortrainierten Gewichte stehen unter CC BY-NC-SA 4.0 (siehe LEGAL.md) und
 * würden die APK für alle um 3–4 MB vergrößern, auch ohne Wakeword. Sie werden beim ersten Einschalten aus dem
 * offiziellen Release geladen und nur mit passender SHA-256-Prüfsumme übernommen.
 */
class WakeModelStore(context: Context) {
    val dir = File(context.filesDir, "wakeword")

    /** Schnelle Prüfung über die Größe; die Prüfsumme wurde beim Laden schon verglichen. */
    fun isReady(word: WakeWord) = word.files.all { File(dir, it.name).length() == it.bytes }

    /** Noch zu ladende Menge in Bytes. */
    fun missingBytes(word: WakeWord) = word.files.filter { File(dir, it.name).length() != it.bytes }.sumOf { it.bytes }

    /** Lädt, was für [word] fehlt. [progress] bekommt 0..1. Wirft [IOException], wenn etwas nicht stimmt. */
    suspend fun download(word: WakeWord, progress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val missing = word.files.filter { File(dir, it.name).length() != it.bytes }
        val total = missing.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        for (model in missing) {
            val part = File(dir, model.name + ".part")
            val digest = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(model.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} für ${model.name}")
                response.body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            done += n
                            withContext(Dispatchers.Main) { progress((done.toFloat() / total).coerceAtMost(1f)) }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != model.sha256 || part.length() != model.bytes) {
                part.delete()
                throw IOException("Prüfsumme von ${model.name} stimmt nicht")
            }
            if (!part.renameTo(File(dir, model.name))) throw IOException("${model.name} ließ sich nicht speichern")
        }
    }

    private companion object {
        val client = OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()
    }
}
