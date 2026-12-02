package de.heimdash.assistant.tts

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.ModelStore
import de.heimdash.assistant.stt.SherpaSpeechToText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Piper-Stimme über sherpa-onnx, vollständig auf dem Gerät. Die Stimme bleibt nach dem ersten Laden im Speicher,
 * damit die erste Antwort nicht wartet. Mehrere Sätze werden nacheinander erzeugt und schon gespielt, während der
 * nächste noch entsteht.
 */
class PiperTts(val store: ModelStore<PiperVoice>, private val voice: () -> PiperVoice) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loading = Mutex()
    /** Ein Modell erzeugt nicht zwei Texte gleichzeitig. */
    private val generating = Mutex()
    private var engine: Pair<PiperVoice, OfflineTts>? = null

    /** Gewählte Stimme geladen und Bibliothek vorhanden. */
    fun ready(): Boolean = SherpaSpeechToText.nativeReady && store.isReady(voice())

    /** Lädt die gewählte Stimme im Hintergrund vor, falls sie da ist. */
    fun prepare() {
        if (!ready()) return
        val v = voice()
        scope.launch {
            try {
                engine(v)
            } catch (e: Exception) {
                Log.w(Tag, "Stimme ${v.name} ließ sich nicht vorladen", e)
            }
        }
    }

    fun release() {
        scope.launch { loading.withLock { engine?.second?.release(); engine = null } }
    }

    private suspend fun engine(v: PiperVoice): OfflineTts = loading.withLock {
        engine?.takeIf { it.first == v }?.let { return it.second }
        engine?.second?.release()
        engine = null
        val start = SystemClock.uptimeMillis()
        val tts = withContext(Dispatchers.Default) {
            OfflineTts(
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = store.file(v, v.model).absolutePath,
                            tokens = store.file(v, v.tokens).absolutePath,
                            dataDir = store.file(v, v.model).parentFile!!.resolve("espeak-ng-data").absolutePath,
                        ),
                        numThreads = Threads,
                    ),
                ),
            )
        }
        Log.d(Tag, "Stimme ${v.label} geladen in ${SystemClock.uptimeMillis() - start} ms")
        engine = v to tts
        tts
    }

    /**
     * Spricht [text] über [player]. `false`, wenn die Stimme fehlt oder nicht lädt; dann spricht jemand anderes.
     * Abbrechen hält auch die Erzeugung an (nach dem laufenden Satz).
     */
    internal suspend fun speak(text: String, player: PcmPlayer, tempo: Float = 1f, started: () -> Unit = {}): Boolean {
        if (!ready()) return false
        val tts = try {
            engine(voice())
        } catch (e: Exception) {
            Log.w(Tag, "Stimme lässt sich nicht laden", e)
            return false
        }
        val start = SystemClock.uptimeMillis()
        val chunks = Channel<FloatArray>(Channel.UNLIMITED)
        val going = AtomicBoolean(true)
        coroutineScope {
            launch(Dispatchers.Default) {
                try {
                    generating.withLock {
                        tts.generateWithCallback(text, sid = 0, speed = (if (tempo > 1.2f) 1f else Speed) * tempo, callback = ChunkSink(start, chunks, going))
                    }
                } finally {
                    chunks.close()
                }
            }
            try {
                player.play(tts.sampleRate(), float = true, started) { write ->
                    for (chunk in chunks) write(chunk, chunk.size)
                }
            } finally {
                going.set(false)
            }
        }
        return true
    }

    companion object {
        private const val Tag = "PiperTts"
        private const val Threads = 4
        /** Thorsten spricht von sich aus zügig; einen Hauch langsamer klingt am Tablet ruhiger. Gilt nur für die ruhigen
         * Tempi: Wer „Flott“ oder schneller wählt, will es wirklich schnell. */
        private const val Speed = 0.95f

        private var instance: PiperTts? = null

        /** Eine für die App: Die geladene Stimme belegt 60–110 MB. */
        fun of(context: Context): PiperTts {
            val app = context.applicationContext
            return instance ?: PiperTts(ModelStore(app, "tts"), voice = { VoicePrefs.tts(app).piper }).also { instance = it }
        }
    }
}

/**
 * Nimmt die Audio-Stücke von sherpa-onnx entgegen. Bewusst eine eigene Klasse statt eines Lambdas: Der native Code
 * sucht per JNI genau `invoke(float[]): Integer`, ein Kotlin-Lambda hat aber nur `invoke(Object)`. Ohne diese
 * Methode (und die Regel in proguard-rules.pro) stürzt die App beim ersten Satz ab.
 */
private class ChunkSink(
    private val start: Long,
    private val chunks: Channel<FloatArray>,
    private val going: AtomicBoolean,
) : (FloatArray) -> Int {
    private var first = true

    override fun invoke(samples: FloatArray): Int {
        if (first) Log.d("PiperTts", "Erster Satz nach ${SystemClock.uptimeMillis() - start} ms")
        first = false
        chunks.trySend(samples.copyOf())
        return if (going.get()) 1 else 0
    }
}
