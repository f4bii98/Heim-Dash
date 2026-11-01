package de.heimdash.identity.voice

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.assistant.wake.audioLevel
import de.heimdash.identity.FaceMatch
import de.heimdash.identity.FaceTemplateStore
import de.heimdash.identity.PersonTemplates
import de.heimdash.identity.SealedStorage
import de.heimdash.identity.VoiceThresholds
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Stand beim Einlernen der Stimme. */
data class VoiceEnrollmentState(
    val profileId: String,
    val sentence: Int,
    val total: Int,
    val text: String?,
    val recording: Boolean = false,
    val working: Boolean = false,
    val message: String? = null,
    val done: Boolean = false,
)

/**
 * Lokale Sprechererkennung. Hat keinen eigenen Recorder: Beim erkannten Wakeword gibt [WakeWordEngine] die letzten 2 s
 * aus ihrem Ringpuffer ([onWakeAudio]); daraus entsteht einmal pro Äußerung auf einem Hintergrund-Thread ein
 * Embedding, das mit den Vorlagen verglichen wird. Beim Einlernen liefert dieselbe Engine die Frames ([startRecording]).
 * Gespeichert werden nur gemittelte Vektoren, verschlüsselt wie die Gesichtsvorlagen; Audio liegt nur im RAM.
 *
 * Alle öffentlichen Methoden außer [onWakeAudio] auf dem Hauptthread aufrufen.
 */
class SpeakerIdentity private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("faces", Context.MODE_PRIVATE)
    val model = SpeakerModelStore(context)
    private val store = FaceTemplateStore(
        object : SealedStorage {
            private val secrets = PersonTemplates.voiceSecrets(context)
            override fun load() = secrets.load()
            override fun save(plain: String) = secrets.save(plain)
            override fun clear() = secrets.clear()
        },
        SpeakerModelFile.Version,
    )

    /** Schalter „Stimmerkennung“, Standard aus. */
    var enabled by mutableStateOf(prefs.getBoolean(KeyEnabled, false))
        private set

    var enrolled by mutableStateOf(store.templates.mapValues { it.value.samples })
        private set

    val outdated get() = store.outdated

    var enrollment by mutableStateOf<VoiceEnrollmentState?>(null)
        private set

    /** Pegel 0..1 während einer Einlern-Aufnahme. */
    var level by mutableFloatStateOf(0f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "HeimDash-Stimme") }
    private val busy = AtomicBoolean(false)
    @Volatile private var templates = store.templates.values.toList()
    private var embedder: SpeakerEmbedder? = null

    // Wakeword-Äußerung: fester Puffer, wird nur überschrieben, wenn der Hintergrund-Thread frei ist.
    private val wakeAudio = ShortArray(SpeakerFeatures.Samples)
    private val wakeEmbedding = FloatArray(SpeakerModelFile.Dimensions)
    @Volatile private var wakeAt = 0L
    private val identifyWake = Runnable {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            // Nur das Wort und Stille: lieber keine Aussage als eine geratene.
            if (VoiceActivity.voicedRatio(wakeAudio, 0, wakeAudio.size) < MinWakeVoiced) return@Runnable
            val model = embedderOrNull() ?: return@Runnable
            model.embed(wakeAudio, 0, wakeEmbedding)
            val match = VoiceThresholds.matcher.match(wakeEmbedding, templates)
            val at = wakeAt
            main.post { lastVoice = match to at }
        } catch (e: Exception) {
            Log.w(Tag, "Stimme nicht auswertbar", e)
        } finally {
            busy.set(false)
        }
    }

    /** Letzter Vergleich mit Zeitpunkt des Wakewords; wird beim Abholen verbraucht. */
    private var lastVoice: Pair<FaceMatch, Long>? = null

    // Einlernen
    private var session: VoiceEnrollmentSession? = null
    private var wake: WakeWordEngine? = null
    private val recording = ShortArray(VoiceEnrollmentSession.MaxSeconds * SpeakerFeatures.SampleRate)
    @Volatile private var recorded = 0
    private val stopRecording = Runnable { finishRecording() }
    @Volatile private var capturedLevel = 0f
    private val publishLevel = Runnable { if (enrollment?.recording == true) level = capturedLevel }

    fun enable(on: Boolean) {
        enabled = on
        prefs.edit { putBoolean(KeyEnabled, on) }
    }

    /**
     * Vom Wakeword-Thread: Ringpuffer kopieren und im Hintergrund auswerten. Läuft noch eine Auswertung, wird diese
     * Äußerung übersprungen.
     */
    fun onWakeAudio(ring: ShortArray, head: Int) {
        if (!enabled || templates.isEmpty() || !model.isReady()) return
        if (!busy.compareAndSet(false, true)) return
        val tail = ring.size - head
        System.arraycopy(ring, head, wakeAudio, 0, tail)
        System.arraycopy(ring, 0, wakeAudio, tail, head)
        wakeAt = SystemClock.uptimeMillis()
        executor.execute(identifyWake)
    }

    /**
     * Ergebnis zur Äußerung eines Gesprächs: nur, wenn das Wakeword höchstens [maxAgeMs] zurückliegt; danach ist es
     * verbraucht, ein später angetipptes Gespräch bekommt es nicht.
     */
    fun takeVoice(maxAgeMs: Long = MaxVoiceAgeMs): FaceMatch? {
        val (match, at) = lastVoice ?: return null
        lastVoice = null
        return match.takeIf { SystemClock.uptimeMillis() - at <= maxAgeMs }
    }

    fun forget(profileId: String) {
        if (enrollment?.profileId == profileId) cancelEnrollment()
        store.remove(profileId)
        templatesChanged()
    }

    fun startEnrollment(profileId: String, wake: WakeWordEngine) {
        cancelEnrollment()
        this.wake = wake
        wake.pause(true)
        val s = VoiceEnrollmentSession(profileId)
        session = s
        enrollment = VoiceEnrollmentState(profileId, 0, s.sentences.size, s.current)
    }

    /** Aufnahme des aktuellen Satzes; endet nach dem Satz ([EndOfSpeech]), nach [VoiceEnrollmentSession.MaxSeconds] oder mit [finishRecording]. */
    fun startRecording() {
        val state = enrollment ?: return
        val engine = wake ?: return
        if (state.recording || state.working || state.done) return
        recorded = 0
        level = 0f
        enrollment = state.copy(recording = true, message = null)
        // Ist der Satz gesprochen, endet die Aufnahme nach kurzer Stille von selbst.
        val end = EndOfSpeech()
        engine.capture { samples, count ->
            val n = minOf(count, recording.size - recorded)
            if (n > 0) {
                System.arraycopy(samples, 0, recording, recorded, n)
                recorded += n
            }
            capturedLevel = audioLevel(samples, count)
            main.post(publishLevel)
            if (recorded >= recording.size || end.offer(samples, count)) main.post(stopRecording)
        }
        main.postDelayed(stopRecording, VoiceEnrollmentSession.MaxSeconds * 1_000L + 300)
    }

    /** Aufnahme beenden und auswerten. */
    fun finishRecording() {
        main.removeCallbacks(stopRecording)
        val state = enrollment ?: return
        if (!state.recording) return
        wake?.capture(null)
        level = 0f
        enrollment = state.copy(recording = false, working = true)
        val s = session ?: return
        val length = recorded
        executor.execute {
            val windows = VoiceActivity.windows(recording, length)
            val embeddings = embedderOrNull()?.let { model ->
                windows.map { start -> FloatArray(SpeakerModelFile.Dimensions).also { model.embed(recording, start, it) } }
            }.orEmpty()
            main.post { onRecorded(s, embeddings) }
        }
    }

    fun cancelEnrollment() {
        main.removeCallbacks(stopRecording)
        if (enrollment?.recording == true) wake?.capture(null)
        wake?.pause(false)
        session = null
        enrollment = null
        level = 0f
    }

    private fun onRecorded(s: VoiceEnrollmentSession, embeddings: List<FloatArray>) {
        if (session !== s) return
        val state = enrollment ?: return
        val accepted = s.offer(embeddings)
        if (s.done) {
            store.put(s.profileId, s.embeddings())
            session = null
            wake?.pause(false)
            templatesChanged()
            enrollment = state.copy(sentence = s.sentence, text = null, working = false, done = true, message = null)
        } else {
            enrollment = state.copy(
                sentence = s.sentence, text = s.current, working = false,
                message = if (accepted) null else "Zu leise oder zu kurz. Bitte den Satz noch einmal deutlich vorlesen.",
            )
        }
    }

    private fun templatesChanged() {
        enrolled = store.templates.mapValues { it.value.samples }
        templates = store.templates.values.toList()
    }

    /** Nur auf dem Hintergrund-Thread. */
    private fun embedderOrNull(): SpeakerEmbedder? {
        embedder?.let { return it }
        return try {
            SpeakerEmbedder(model.file).also { embedder = it }
        } catch (e: Exception) {
            Log.w(Tag, "Sprechermodell lässt sich nicht laden", e)
            null
        }
    }

    companion object {
        private const val Tag = "SpeakerIdentity"
        private const val KeyEnabled = "voice_enabled"
        /** Mindestens so viel der 2 s muss gesprochen sein. */
        private const val MinWakeVoiced = 0.3f
        /** Zuhören dauert höchstens 10 s, dazu Puffer bis zum Verstehen. */
        private const val MaxVoiceAgeMs = 20_000L

        @SuppressLint("StaticFieldLeak") // Application-Context
        private var instance: SpeakerIdentity? = null

        fun of(context: Context): SpeakerIdentity =
            instance ?: SpeakerIdentity(context.applicationContext).also { instance = it }
    }
}
