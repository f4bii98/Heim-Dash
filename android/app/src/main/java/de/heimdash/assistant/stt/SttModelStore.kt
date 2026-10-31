package de.heimdash.assistant.stt

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Die Spracherkennungsmodelle liegen nicht in der APK: Sie sind 70–140 MB groß und stehen unter eigenen Lizenzen
 * (siehe LEGAL.md). Geladen wird erst, wenn jemand die HeimDash-Erkennung wählt, und nur mit passender SHA-256-Prüfsumme
 * übernommen. Ein Download läuft unabhängig von der Einstellungsseite weiter; der Zustand ist für die Oberfläche
 * beobachtbar. Alle Methoden auf dem Hauptthread aufrufen.
 */
class SttModelStore(context: Context) {
    val root = File(context.filesDir, "stt")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Laufende Downloads mit Fortschritt 0..1. */
    var progress by mutableStateOf<Map<SherpaModel, Float>>(emptyMap())
        private set

    /** Modelle, deren letzter Download fehlgeschlagen ist. */
    var failed by mutableStateOf<Set<SherpaModel>>(emptySet())
        private set

    /** Steigt, wenn sich Dateien geändert haben; wer [isReady] in der Oberfläche liest, liest das mit. */
    var changes by mutableIntStateOf(0)
        private set

    fun dir(model: SherpaModel) = File(root, model.dirName)
    fun file(model: SherpaModel, file: SttFile) = File(dir(model), file.name)

    /** Schnelle Prüfung über die Größe; die Prüfsumme wurde beim Laden schon verglichen. */
    fun isReady(model: SherpaModel): Boolean {
        changes
        return model.files.all { file(model, it).length() == it.bytes }
    }

    /** Noch zu ladende Menge in Bytes. */
    fun missingBytes(model: SherpaModel): Long {
        changes
        return model.files.filter { file(model, it).length() != it.bytes }.sumOf { it.bytes }
    }

    /** Belegter Platz auf dem Gerät, auch durch halb geladene Dateien. */
    fun storedBytes(model: SherpaModel): Long {
        changes
        return dir(model).listFiles()?.sumOf { it.length() } ?: 0L
    }

    /** Startet den Download, falls er nicht schon läuft; [onDone] nach Erfolg. */
    fun download(model: SherpaModel, onDone: () -> Unit = {}) {
        if (model in progress) return
        failed = failed - model
        progress = progress + (model to 0f)
        scope.launch {
            try {
                fetch(model) { progress = progress + (model to it) }
                changes++
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(Tag, "Modell ${model.name} ließ sich nicht laden", e)
                failed = failed + model
            } finally {
                progress = progress - model
            }
        }
    }

    /** Löscht die Dateien eines Modells, etwa nach dem Wechsel auf das andere. */
    fun delete(model: SherpaModel) {
        if (model in progress) return
        dir(model).deleteRecursively()
        changes++
    }

    private suspend fun fetch(model: SherpaModel, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dir = dir(model)
        dir.mkdirs()
        val missing = model.files.filter { File(dir, it.name).length() != it.bytes }
        val total = missing.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        var shown = -1
        for (file in missing) {
            val part = File(dir, file.name + ".part")
            val digest = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(file.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} für ${file.name}")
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
                            // Nur ganze Prozent melden; bei 140 MB wären es sonst Tausende Neuzeichnungen.
                            val percent = (done * 100 / total).toInt()
                            if (percent != shown) {
                                shown = percent
                                withContext(Dispatchers.Main) { progress((done.toFloat() / total).coerceAtMost(1f)) }
                            }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != file.sha256 || part.length() != file.bytes) {
                part.delete()
                throw IOException("Prüfsumme von ${file.name} stimmt nicht")
            }
            if (!part.renameTo(File(dir, file.name))) throw IOException("${file.name} ließ sich nicht speichern")
        }
    }

    private companion object {
        const val Tag = "SttModels"
        // Ohne Gesamtzeitlimit: 140 MB brauchen im WLAN auch mal Minuten. Hängt die Verbindung, greift das Lese-Timeout.
        val client = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    }
}
