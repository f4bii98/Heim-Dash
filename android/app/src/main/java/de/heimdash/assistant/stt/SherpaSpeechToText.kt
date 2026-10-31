package de.heimdash.assistant.stt

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineStream
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.data.PrivacySensor
import de.heimdash.data.PrivacyState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * HeimDashs eigene Spracherkennung mit sherpa-onnx, vollständig auf dem Gerät: Audio geht nirgendwohin, das Modell
 * kommt vorher per Download ([SttModelStore]). Fehlt es, meldet [availability] das, statt still auf eine andere
 * Erkennung zu wechseln. Das Modell bleibt nach dem ersten Laden im Speicher, damit nach dem Wakeword nichts wartet.
 *
 * Nach dem Wakeword liest sie das Audio aus der Pipe von [WakeAudioFeed], sonst öffnet sie selbst ein Mikrofon.
 */
class SherpaSpeechToText(
    val store: SttModelStore,
    private val model: () -> SherpaModel,
) : SpeechToText {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loading = Mutex()
    private var engine: Engine? = null

    override suspend fun availability(): SpeechAvailability {
        if (!nativeReady) return SpeechAvailability.Unsupported
        val m = model()
        if (!store.isReady(m)) return SpeechAvailability.NeedsDownload
        prepare()
        return SpeechAvailability.Ready
    }

    override fun download() = store.download(model()) { prepare() }

    /** Lädt das gewählte Modell im Hintergrund vor, falls es da ist; sonst nichts. */
    fun prepare() {
        val m = model()
        if (!nativeReady || !store.isReady(m)) return
        scope.launch {
            try {
                engine(m)
            } catch (e: Exception) {
                Log.w(Tag, "Modell ${m.name} ließ sich nicht vorladen", e)
            }
        }
    }

    /** Gibt das geladene Modell frei, etwa nach dem Wechsel auf Androids Erkennung. */
    fun release() {
        scope.launch { loading.withLock { engine?.close(); engine = null } }
    }

    private suspend fun engine(m: SherpaModel): Engine = loading.withLock {
        engine?.takeIf { it.model == m }?.let { return it }
        engine?.close()
        engine = null
        val start = SystemClock.uptimeMillis()
        Engine(m, store).also {
            engine = it
            Log.d(TimingTag, "HeimDash/${m.label}: Modell geladen in ${SystemClock.uptimeMillis() - start} ms")
        }
    }

    override fun listen(): Flow<Hearing> = listen(null)

    override fun listen(feed: WakeAudioFeed?): Flow<Hearing> = flow {
        val m = model()
        val since = feed?.detectedAt ?: SystemClock.uptimeMillis()
        fun timing(what: String) = Log.d(TimingTag, "HeimDash/${m.label}: $what nach ${SystemClock.uptimeMillis() - since} ms" + if (feed != null) " ab Wakeword" else "")
        // Erst das Audio öffnen, dann das Modell holen: Was währenddessen gesprochen wird, puffert der Recorder.
        val source = try {
            if (feed != null) PipeSource(feed) else MicSource()
        } catch (e: SecurityException) {
            emit(Hearing.Error(HearingError.NoPermission))
            return@flow
        } catch (e: IOException) {
            emit(Hearing.Error(HearingError.Busy))
            return@flow
        }
        PrivacyState.report(PrivacyKey, PrivacySensor.Microphone, "Spracheingabe", true)
        // Das Audio wird sofort und laufend gelesen, auch solange das Modell noch lädt (Kroko braucht beim ersten Mal
        // auf dem Tablet viele Sekunden). Sonst läuft die Pipe vom Wakeword voll und der Recorder verliert den Befehl.
        val chunks = Channel<ShortArray>(Channel.UNLIMITED)
        val reading = AtomicBoolean(true)
        val reader = Thread({
            val buffer = ShortArray(ReadSamples)
            try {
                while (reading.get()) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    if (n > 0) chunks.trySend(buffer.copyOf(n))
                }
            } finally {
                chunks.close()
                source.close()
            }
        }, "HeimDash-SttAudio").apply { start() }
        try {
            val engine = try {
                engine(m)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(Tag, "Modell ${m.name} lässt sich nicht laden", e)
                emit(Hearing.Error(HearingError.LanguageMissing))
                return@flow
            }
            timing("Erkenner bereit")
            emit(Hearing.Ready)
            val endpointer = if (feed != null) Endpointer.afterWake(feed.preRollMs) else Endpointer()
            val loop = RecognitionLoop(engine.decoder(), engine.vad(), endpointer)
            var partials = 0
            while (!loop.finished) {
                currentCoroutineContext().ensureActive()
                val chunk = chunks.receiveCatching().getOrNull()
                val events = if (chunk == null) listOf(loop.finish()) else loop.accept(chunk, chunk.size)
                for (h in events) {
                    if (h is Hearing.Partial && partials++ == 0) timing("Erstes Teilergebnis")
                    if (h is Hearing.Final || h is Hearing.Error) timing("Endergebnis")
                    emit(h)
                }
            }
        } finally {
            // Der Lesethread schließt die Quelle selbst, sobald sein laufendes read() zurückkehrt; die Pipe wird hier
            // schon geschlossen, damit der Wakeword-Recorder sofort frei wird.
            reading.set(false)
            if (source is PipeSource) source.close()
            PrivacyState.report(PrivacyKey, PrivacySensor.Microphone, "Spracheingabe", false)
        }
    }.flowOn(Dispatchers.IO)

    /** Geladenes Modell mit VAD. Aufnahmen laufen nacheinander, deshalb genügt je ein Exemplar. */
    private class Engine(val model: SherpaModel, private val store: SttModelStore) {
        private fun path(file: SttFile) = store.file(model, file).absolutePath
        private val feature = FeatureConfig(sampleRate = RecognitionLoop.SampleRate, featureDim = 80, dither = 0f)

        private val online: OnlineRecognizer? = if (!model.streaming) null else OnlineRecognizer(
            config = OnlineRecognizerConfig(
                featConfig = feature,
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(path(model.encoder), path(model.decoder), path(model.joiner)),
                    tokens = path(model.tokens), numThreads = Threads, modelType = model.modelType,
                ),
                // Das Satzende kommt vom VAD, für beide Modelle gleich.
                enableEndpoint = false,
            ),
        )

        private val offline: OfflineRecognizer? = if (model.streaming) null else OfflineRecognizer(
            config = OfflineRecognizerConfig(
                featConfig = feature,
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(path(model.encoder), path(model.decoder), path(model.joiner)),
                    tokens = path(model.tokens), numThreads = Threads, modelType = model.modelType,
                ),
            ),
        )

        private val vad = Vad(
            config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = path(model.vad), threshold = 0.5f, minSilenceDuration = 0.25f, minSpeechDuration = 0.25f,
                    windowSize = RecognitionLoop.WindowSamples, maxSpeechDuration = 30f,
                ),
                sampleRate = RecognitionLoop.SampleRate, numThreads = 1,
            ),
        )

        fun vad(): VoiceActivity {
            vad.reset()
            return VoiceActivity { window ->
                vad.acceptWaveform(window)
                // Fertige Abschnitte braucht hier niemand; nicht ansammeln.
                while (!vad.empty()) vad.pop()
                vad.isSpeechDetected()
            }
        }

        fun decoder(): SttDecoder = online?.let { StreamingDecoder(it) } ?: BatchDecoder(offline!!)

        fun close() {
            online?.release()
            offline?.release()
            vad.release()
        }
    }

    /** Kroko: dekodiert mit, Zwischenstände kosten fast nichts. */
    private class StreamingDecoder(private val recognizer: OnlineRecognizer) : SttDecoder {
        private val stream: OnlineStream = recognizer.createStream()
        private var changed = false

        override fun accept(samples: FloatArray) {
            stream.acceptWaveform(samples, RecognitionLoop.SampleRate)
            while (recognizer.isReady(stream)) {
                recognizer.decode(stream)
                changed = true
            }
        }

        override fun partial(): String? {
            if (!changed) return null
            changed = false
            return recognizer.getResult(stream).text
        }

        override fun finish(): String {
            // Das Modell schaut voraus; ohne Nachlauf fehlen die letzten Silben (am Mac gemessen: ~1,5 s nötig).
            stream.acceptWaveform(FloatArray(TailPaddingSamples), RecognitionLoop.SampleRate)
            stream.inputFinished()
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            return recognizer.getResult(stream).text.also { stream.release() }
        }
    }

    /** FastConformer: sammelt den Satz und rechnet ihn in Abständen ([PartialSchedule]) und am Ende ganz. */
    private class BatchDecoder(private val recognizer: OfflineRecognizer) : SttDecoder {
        private var audio = FloatArray(RecognitionLoop.SampleRate * 4)
        private var size = 0
        private val schedule = PartialSchedule()

        override fun accept(samples: FloatArray) {
            if (size + samples.size > audio.size) audio = audio.copyOf(maxOf(audio.size * 2, size + samples.size))
            samples.copyInto(audio, size)
            size += samples.size
            schedule.add(samples.size)
        }

        override fun partial(): String? {
            if (!schedule.due) return null
            val start = SystemClock.uptimeMillis()
            return decode().also { schedule.decoded(SystemClock.uptimeMillis() - start) }
        }

        override fun finish() = decode()

        private fun decode(): String {
            val stream: OfflineStream = recognizer.createStream()
            return try {
                stream.acceptWaveform(audio.copyOf(size), RecognitionLoop.SampleRate)
                recognizer.decode(stream)
                recognizer.getResult(stream).text
            } finally {
                stream.release()
            }
        }
    }

    private interface AudioSource {
        /** Liest Samples nach [out]; −1 am Ende. */
        fun read(out: ShortArray): Int
        fun close()
    }

    /** Eigenes Mikrofon, wie beim Wakeword mit `VOICE_RECOGNITION`. */
    @SuppressLint("MissingPermission") // fehlt sie, kommt eine SecurityException, die listen() meldet
    private class MicSource : AudioSource {
        private val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, RecognitionLoop.SampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            // Großer Puffer: Lädt das Modell beim ersten Mal noch, geht bis zu 5 s Gesprochenes nicht verloren.
            maxOf(AudioRecord.getMinBufferSize(RecognitionLoop.SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RecognitionLoop.SampleRate * 2 * 5),
        )

        init {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IOException("Mikrofon belegt")
            }
            recorder.startRecording()
        }

        override fun read(out: ShortArray): Int = recorder.read(out, 0, out.size).let { if (it < 0) -1 else it }

        override fun close() {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    /** Audio ab dem Wakeword aus der Pipe; schließen gibt den Wakeword-Recorder frei. */
    private class PipeSource(private val feed: WakeAudioFeed) : AudioSource {
        private val input = FileInputStream(feed.readSide.fileDescriptor)
        private val bytes = ByteArray(ReadSamples * 2)
        private val pcm = PcmAssembler()

        override fun read(out: ShortArray): Int {
            while (true) {
                val n = try {
                    input.read(bytes, 0, minOf(bytes.size, out.size * 2 - 2))
                } catch (e: IOException) {
                    -1
                }
                if (n < 0) return -1
                val samples = pcm.assemble(bytes, n, out)
                if (samples > 0) return samples
            }
        }

        override fun close() = feed.close()
    }

    companion object {
        private const val Tag = "SherpaStt"
        private const val TimingTag = "VoiceTiming"
        private const val PrivacyKey = "speech"
        private const val Threads = 2
        private const val ReadSamples = 1_600
        private const val TailPaddingSamples = RecognitionLoop.SampleRate * 3 / 2

        private var instance: SherpaSpeechToText? = null

        /** Eine für die App: Das geladene Modell belegt einige hundert MB und soll nur einmal im Speicher liegen. */
        fun of(context: Context): SherpaSpeechToText {
            val app = context.applicationContext
            return instance ?: SherpaSpeechToText(SttModelStore(app), model = { VoicePrefs.speech(app).model }).also { instance = it }
        }

        /** Die native Bibliothek fehlt auf 32-Bit-x86 (siehe build.gradle.kts). */
        val nativeReady: Boolean by lazy {
            try {
                System.loadLibrary("sherpa-onnx-jni")
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.w(Tag, "sherpa-onnx ist auf diesem Gerät nicht verfügbar", e)
                false
            }
        }
    }
}
