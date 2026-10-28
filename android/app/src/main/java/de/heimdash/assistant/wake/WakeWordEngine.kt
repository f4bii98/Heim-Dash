package de.heimdash.assistant.wake

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import de.heimdash.assistant.VoicePrefs

/**
 * Hört in Bereitschaft auf das Wakeword. Besitzt dafür als Einziges das Mikrofon: Läuft der Assistent (Aufnahme,
 * Erkennung, Sprechen), ist der Recorder freigegeben, damit Androids Spracherkennung ihn bekommt. Alles bleibt auf
 * dem Gerät; gehalten werden nur die letzten 110 ms Audio für das Melspektrogramm, nichts wird gespeichert.
 *
 * Läuft nur, solange HeimDash sichtbar ist ([visible]), auch abgedunkelt. Alle Methoden auf dem Hauptthread aufrufen;
 * Aufnahme und Inferenz laufen auf einem eigenen Thread.
 */
class WakeWordEngine(private val context: Context) {
    val store = WakeModelStore(context)

    var settings by mutableStateOf(VoicePrefs.wake(context))
        private set

    /** Test in den Einstellungen: hört auch bei ausgeschaltetem Wakeword, Treffer öffnen nichts, Pegel wird gezeigt. */
    var testing by mutableStateOf(false)
        private set

    /** Ob gerade wirklich zugehört wird. */
    var listening by mutableStateOf(false)
        private set

    /** Pegel und Modellsicherheit 0..1; nur während [testing] aktuell. */
    var level by mutableFloatStateOf(0f)
        private set
    var score by mutableFloatStateOf(0f)
        private set

    /** Treffer im Test und Zeitpunkt des letzten ([SystemClock.uptimeMillis]). */
    var testHits by mutableIntStateOf(0)
        private set
    var lastTestHit by mutableLongStateOf(0L)
        private set

    /** Wird beim erkannten Wort aufgerufen, außer im Test. Startet denselben Ablauf wie die Geste. */
    var onWake: () -> Unit = {}

    private var visible = false
    private var assistantBusy = false
    private var holdUntil = 0L
    private val main = Handler(Looper.getMainLooper())
    private val recheck = Runnable { refresh() }

    private var listener: Listener? = null
    /** Zuletzt gestarteter Thread, auch wenn er schon beendet werden soll; der nächste wartet auf ihn. */
    private var lastThread: Listener? = null
    /** Nur von Listener-Threads benutzt, die nacheinander laufen (jeder wartet auf seinen Vorgänger). */
    private var models: Pair<WakeWord, WakeModels>? = null

    fun update(settings: WakeSettings) {
        this.settings = settings
        VoicePrefs.setWake(context, settings)
        // Neues Wort oder neue Schwelle: Zuhörer mit den neuen Werten neu starten.
        stopListener()
        refresh()
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        refresh()
    }

    fun setAssistantBusy(busy: Boolean) {
        if (assistantBusy && !busy) hold(ResumeAfterAssistantMs)
        assistantBusy = busy
        refresh()
    }

    fun test(on: Boolean) {
        testing = on
        if (on) {
            testHits = 0
            lastTestHit = 0L
        }
        level = 0f
        score = 0f
        stopListener()
        refresh()
    }

    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Prüft alle Bedingungen und startet oder stoppt den Zuhörer. Auch nach geänderter Mikrofonfreigabe aufrufen. */
    fun refresh() {
        main.removeCallbacks(recheck)
        val now = SystemClock.uptimeMillis()
        val s = settings
        val should = WakeGate.shouldListen(
            enabled = s.enabled, testing = testing, micAllowed = micAllowed(), modelsReady = store.isReady(s.word),
            visible = visible, assistantBusy = assistantBusy, nowMs = now, holdUntilMs = holdUntil,
        )
        if (should) {
            if (listener == null) {
                listener = Listener(s.word, s.sensitivity.threshold, testing, lastThread).also {
                    lastThread = it
                    it.start()
                }
            }
        } else {
            stopListener()
            if (now < holdUntil) main.postAtTime(recheck, holdUntil)
        }
        listening = listener != null
    }

    /** Beim Verlassen von HeimDash: alles freigeben. */
    fun release() {
        visible = false
        stopListener()
        listening = false
        // Modelle erst schließen, wenn der letzte Zuhörer fertig ist.
        val last = lastThread
        Thread {
            last?.join()
            models?.second?.close()
            models = null
        }.start()
    }

    private fun hold(ms: Long) {
        holdUntil = maxOf(holdUntil, SystemClock.uptimeMillis() + ms)
    }

    private fun stopListener() {
        listener?.active = false
        listener = null
        listening = false
    }

    private fun onDetected(from: Listener) {
        if (listener !== from) return
        listener = null
        if (from.testing) {
            testHits++
            lastTestHit = SystemClock.uptimeMillis()
            hold(TestHoldMs)
        } else {
            // Bis der Assistent übernimmt, nicht wieder zuhören; sonst gäbe es zwei Recorder.
            hold(HandOverMs)
            onWake()
        }
        refresh()
    }

    private fun onFailed(from: Listener) {
        if (listener !== from) return
        listener = null
        // Mikrofon belegt oder Modell defekt: nicht im Takt neu versuchen.
        hold(RetryAfterFailureMs)
        refresh()
    }

    private inner class Listener(
        private val word: WakeWord,
        threshold: Float,
        val testing: Boolean,
        private var previous: Listener?,
    ) : Thread("HeimDash-Wakeword") {
        @Volatile var active = true
        private val trigger = WakeTrigger(threshold)
        @Volatile private var lastLevel = 0f
        @Volatile private var lastScore = 0f
        private val publish = Runnable {
            if (this@WakeWordEngine.listener === this) {
                level = lastLevel
                score = lastScore
            }
        }

        @SuppressLint("MissingPermission") // geprüft in refresh(), Entzug fängt der SecurityException-Zweig
        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            previous?.join()
            // Nicht die ganze Kette alter Threads festhalten.
            previous = null
            if (!active) return
            val wakeModels = try {
                loadModels()
            } catch (e: Exception) {
                Log.w(Tag, "Wakeword-Modell lässt sich nicht laden", e)
                main.post { onFailed(this) }
                return
            }
            val features = WakeFeatures(wakeModels)
            val minBuffer = AudioRecord.getMinBufferSize(WakeFeatures.SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, WakeFeatures.SampleRate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, WakeFeatures.FrameSamples * 2 * 4),
                )
            } catch (e: SecurityException) {
                main.post { onFailed(this) }
                return
            }
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                main.post { onFailed(this) }
                return
            }
            var detected = false
            var failed = false
            val buffer = ShortArray(WakeFeatures.FrameSamples)
            try {
                recorder.startRecording()
                while (active) {
                    val n = recorder.read(buffer, 0, buffer.size)
                    if (n < 0) { failed = true; break }
                    val s = features.accept(buffer, n)
                    if (testing) {
                        lastLevel = audioLevel(buffer, n)
                        if (s != WakeFeatures.NoScore) lastScore = s
                        main.post(publish)
                    }
                    if (s != WakeFeatures.NoScore && trigger.offer(s, SystemClock.uptimeMillis())) {
                        detected = true
                        break
                    }
                }
            } catch (e: Exception) {
                Log.w(Tag, "Wakeword-Aufnahme abgebrochen", e)
                failed = true
            } finally {
                // Recorder freigeben, bevor der Assistent startet: kein zweiter Recorder.
                runCatching { recorder.stop() }
                recorder.release()
            }
            when {
                detected && active -> main.post { onDetected(this) }
                failed && active -> main.post { onFailed(this) }
            }
        }

        private fun loadModels(): WakeModels {
            models?.let { (w, m) -> if (w == word) return m else m.close() }
            models = null
            return OnnxWakeModels(store.dir, word).also { models = word to it }
        }
    }

    private companion object {
        const val Tag = "WakeWord"
        /** Zeit für Overlay und Spracherkennung, das Mikrofon zu übernehmen. */
        const val HandOverMs = 4_000L
        /** Nach dem Assistenten kurz warten, damit der Nachklang der Antwort nicht auslöst. */
        const val ResumeAfterAssistantMs = 1_000L
        const val TestHoldMs = 1_200L
        const val RetryAfterFailureMs = 10_000L
    }
}
