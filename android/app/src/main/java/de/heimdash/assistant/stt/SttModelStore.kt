package de.heimdash.assistant.stt

import de.heimdash.R
import de.heimdash.assistant.tx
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

/** Ein Satz Modelldateien mit eigenem Ordner, etwa ein Spracherkennungsmodell oder eine Stimme. */
interface ModelPack {
    val dirName: String
    /** [SttFile.name] darf Unterordner enthalten („espeak-ng-data/lang/gmw/de“). */
    val files: List<SttFile>
}

/** Speicher der Spracherkennungsmodelle. */
typealias SttModelStore = ModelStore<SherpaModel>

/**
 * Sprachmodelle liegen nicht in der APK: Sie sind 60–140 MB groß und stehen unter eigenen Lizenzen (siehe LEGAL.md).
 * Geladen wird erst, wenn jemand sie wählt, und nur mit passender SHA-256-Prüfsumme übernommen. Ein Download läuft
 * unabhängig von der Einstellungsseite weiter; der Zustand ist für die Oberfläche beobachtbar. Alle Methoden auf dem
 * Hauptthread aufrufen.
 */
class ModelStore<T : ModelPack>(context: Context, folder: String = "stt") {
    val root = File(context.filesDir, folder)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Laufende Downloads mit Fortschritt 0..1. */
    var progress by mutableStateOf<Map<T, Float>>(emptyMap())
        private set

    /** Modelle, deren letzter Download fehlgeschlagen ist. */
    var failed by mutableStateOf<Set<T>>(emptySet())
        private set

    /** Steigt, wenn sich Dateien geändert haben; wer [isReady] in der Oberfläche liest, liest das mit. */
    var changes by mutableIntStateOf(0)
        private set

    fun dir(model: T) = File(root, model.dirName)
    fun file(model: T, file: SttFile) = File(dir(model), file.name)

    /** Schnelle Prüfung über die Größe; die Prüfsumme wurde beim Laden schon verglichen. */
    fun isReady(model: T): Boolean {
        changes
        return model.files.all { file(model, it).length() == it.bytes }
    }

    /** Noch zu ladende Menge in Bytes. */
    fun missingBytes(model: T): Long {
        changes
        return model.files.filter { file(model, it).length() != it.bytes }.sumOf { it.bytes }
    }

    /** Belegter Platz auf dem Gerät, auch durch halb geladene Dateien. */
    fun storedBytes(model: T): Long {
        changes
        return dir(model).walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Startet den Download, falls er nicht schon läuft; [onDone] nach Erfolg. */
    fun download(model: T, onDone: () -> Unit = {}) {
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
                Log.w(Tag, "Modell ${model.dirName} ließ sich nicht laden", e)
                failed = failed + model
            } finally {
                progress = progress - model
            }
        }
    }

    /** Löscht die Dateien eines Modells, etwa nach dem Wechsel auf das andere. */
    fun delete(model: T) {
        if (model in progress) return
        dir(model).deleteRecursively()
        changes++
    }

    private suspend fun fetch(model: T, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dir = dir(model)
        dir.mkdirs()
        val missing = model.files.filter { File(dir, it.name).length() != it.bytes }
        val total = missing.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        var shown = -1
        for (file in missing) {
            val part = File(dir, file.name + ".part")
            part.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(file.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException(tx(R.string.assistant_dl_http, response.code, file.name))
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
                throw IOException(tx(R.string.assistant_dl_checksum, file.name))
            }
            if (!part.renameTo(File(dir, file.name))) throw IOException(tx(R.string.assistant_dl_save, file.name))
        }
    }

    private companion object {
        const val Tag = "SttModels"
        // Ohne Gesamtzeitlimit: 140 MB brauchen im WLAN auch mal Minuten. Hängt die Verbindung, greift das Lese-Timeout.
        val client = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    }
}
