package de.heimdash.assistant.wake

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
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
import de.heimdash.assistant.VoiceMode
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
    var settings by mutableStateOf(VoicePrefs.wake(context))
        private set

    /** Test in den Einstellungen: hört auch bei ausgeschaltetem Wakeword, Treffer öffnen nichts, Pegel wird gezeigt. */
    var testing by mutableStateOf(false)
        private set

    /** Ob gerade wirklich zugehört wird: Modelle geladen, Recorder läuft. */
    var listening by mutableStateOf(false)
        private set

    /** Zuhörer gestartet, aber Modelle oder Recorder noch nicht bereit („Wird vorbereitet …“). */
    var preparing by mutableStateOf(false)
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

    /**
     * Wird beim erkannten Wort aufgerufen, außer im Test. Startet denselben Ablauf wie die Geste. [feed] trägt das
     * Audio ab kurz vor dem Treffer lückenlos weiter (ab Android 13); `null` heißt: Erkenner öffnet das Mikrofon selbst.
     */
    var onWake: (feed: WakeAudioFeed?) -> Unit = {}

    /**
     * Bekommt beim erkannten Wort, noch auf dem Aufnahme-Thread, die letzten [RingSamples] Samples als Ringpuffer und
     * die Schreibposition (ältestes Sample). Für die Sprechererkennung; muss sofort kopieren und zurückkehren.
     */
    @Volatile var onWakeAudio: ((ring: ShortArray, head: Int) -> Unit)? = null

    /** Rohaudio für das Einlernen der Stimme, auf dem Aufnahme-Thread; dabei wird nicht auf das Wort gehört. */
    private var captureSink: ((samples: ShortArray, count: Int) -> Unit)? = null

    /** Der Recorder nimmt für das Einlernen der Stimme auf, statt nur auf das Wort zu warten. */
    var capturing by mutableStateOf(false)
        private set

    /**
     * Statt [onWake]: Der Erkennungstest in den Einstellungen bekommt den Treffer, der Assistent startet dann nicht.
     */
    var intercept: ((feed: WakeAudioFeed?) -> Unit)? = null

    private var visible = false
    private var assistantBusy = false
    /** Beim Einlernen der Stimme liest man „Hey Jarvis“ vor; das darf den Assistenten nicht starten. */
    private var paused = false
    private var holdUntil = 0L
    private val main = Handler(Looper.getMainLooper())
    private val recheck = Runnable { refresh() }

    private var listener: Listener? = null
    /** Zuletzt gestarteter Thread, auch wenn er schon beendet werden soll; der nächste wartet auf ihn. */
    private var lastThread: Listener? = null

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

    /**
     * Gibt die Frames des einen Recorders an [sink] weiter (Einlernen der Stimme), auch bei ausgeschaltetem Wakeword.
     * `null` beendet das und das Wakeword hört wieder zu. So bleibt es bei genau einem Recorder.
     */
    fun capture(sink: ((samples: ShortArray, count: Int) -> Unit)?) {
        captureSink = sink
        capturing = sink != null
        stopListener()
        refresh()
    }

    /** Hält das Wakeword an, solange [on]; eine Aufnahme über [capture] läuft trotzdem. */
    fun pause(on: Boolean) {
        if (paused == on) return
        paused = on
        stopListener()
        refresh()
    }

    fun micAllowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Das zuletzt erkannte Wort, etwa „Okay Nabu“; zum Entfernen aus dem Transkript. */
    var lastPhrase = settings.label
        private set

    /** Prüft alle Bedingungen und startet oder stoppt den Zuhörer. Auch nach geänderter Mikrofonfreigabe aufrufen. */
    fun refresh() {
        main.removeCallbacks(recheck)
        val now = SystemClock.uptimeMillis()
        val s = settings
        val capture = captureSink
        val should = !paused && WakeGate.shouldListen(
            enabled = s.enabled && VoicePrefs.mode(context) != VoiceMode.Off, testing = testing, micAllowed = micAllowed(), modelsReady = true,
            visible = visible, assistantBusy = assistantBusy, nowMs = now, holdUntilMs = holdUntil,
        ) || (capture != null && micAllowed() && visible && !assistantBusy)
        if (should) {
            if (listener == null) {
                listener = Listener(s, testing, capture, lastThread).also {
                    lastThread = it
                    it.start()
                }
            }
        } else {
            stopListener()
            if (now < holdUntil) main.postAtTime(recheck, holdUntil)
        }
        preparing = listener != null && !listening
        if (listener == null) listening = false
    }

    /** Beim Verlassen von HeimDash: alles freigeben. */
    fun release() {
        visible = false
        stopListener()
        listening = false
    }

    private fun hold(ms: Long) {
        holdUntil = maxOf(holdUntil, SystemClock.uptimeMillis() + ms)
    }

    private fun stopListener() {
        listener?.active = false
        listener = null
        listening = false
        preparing = false
    }

    private fun onRunning(from: Listener) {
        if (listener !== from) return
        listening = true
        preparing = false
    }

    private fun onDetected(from: Listener, feed: WakeAudioFeed?) {
        if (listener !== from) {
            feed?.close()
            return
        }
        listener = null
        listening = false
        if (from.testing) {
            testHits++
            lastTestHit = SystemClock.uptimeMillis()
            hold(TestHoldMs)
        } else {
            // Bis der Assistent übernimmt, nicht wieder zuhören; sonst gäbe es zwei Recorder.
            hold(HandOverMs)
            lastPhrase = from.phrase
            (intercept ?: onWake)(feed)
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
        val settings: WakeSettings,
        val testing: Boolean,
        private val capture: ((ShortArray, Int) -> Unit)?,
        private var previous: Listener?,
    ) : Thread("HeimDash-Wakeword") {
        private val useMicro = capture == null
        /** Erkanntes Wort, zum Entfernen aus dem Transkript. */
        val phrase: String = settings.label
        @Volatile var active = true
        /** Höchster Wert seit der letzten Log-Zeile, für die Abstimmung vor dem Fernseher. */
        private var peak = 0f
        private var peakSince = 0L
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
            // Modelle mit normaler Priorität laden (ONNX Runtime beim ersten Mal ~100 ms+), damit die Oberfläche
            // flüssig bleibt; erst für die Aufnahme auf Audio-Priorität.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val loadStart = SystemClock.uptimeMillis()
            previous?.join()
            // Nicht die ganze Kette alter Threads festhalten.
            previous = null
            if (!active) return
            // microWakeWord: kleines Modell aus der APK, ein eigener Interpreter je Zuhörer (Zustand im Modell).
            val micro = if (!useMicro) null else try {
                MicroWakeModel(context, settings.microWord, settings.sensitivity).also {
                    Log.d(Tag, "microWakeWord bereit nach ${SystemClock.uptimeMillis() - loadStart} ms · ${it.word.label}, Schwelle ${it.cutoff}")
                }
            } catch (e: Throwable) {
                Log.w(Tag, "microWakeWord lässt sich nicht laden", e)
                main.post { onFailed(this) }
                return
            }
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            // Kurzer RAM-Ringpuffer: Vorlauf für die Spracherkennung und Wakeword-Äußerung für die Sprechererkennung.
            val ring = ShortArray(RingSamples)
            var head = 0
            val minBuffer = AudioRecord.getMinBufferSize(WakeAudio.SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, WakeAudio.SampleRate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, WakeAudio.FrameSamples * 2 * 4),
                ).also { r -> de.heimdash.assistant.TabletSpeaker.input()?.let { r.setPreferredDevice(it) } }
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
            var feed: WakeAudioFeed? = null
            val buffer = ShortArray(WakeAudio.FrameSamples)
            try {
                recorder.startRecording()
                main.post { onRunning(this) }
                while (active) {
                    val n = recorder.read(buffer, 0, buffer.size)
                    if (n < 0) { failed = true; break }
                    if (capture != null) {
                        capture(buffer, n)
                        continue
                    }
                    val sink = onWakeAudio
                    if (!testing) {
                        var i = 0
                        while (i < n) {
                            val m = minOf(n - i, RingSamples - head)
                            System.arraycopy(buffer, i, ring, head, m)
                            head = (head + m) % RingSamples
                            i += m
                        }
                    }
                    if (micro != null) {
                        val hit = micro.accept(buffer, n)
                        if (testing) {
                            lastLevel = audioLevel(buffer, n)
                            lastScore = micro.score
                            main.post(publish)
                        }
                        logScore(micro.score, micro.cutoff)
                        if (!hit) continue
                        Log.i(Tag, "Wakeword erkannt (microWakeWord): ${"%.3f".format(micro.score)} (Schwelle ${micro.cutoff})" + if (testing) " (Test)" else "")
                        detected = true
                        if (!testing) {
                            sink?.invoke(ring, head)
                            feed = handOver(ring, head)
                        }
                        break
                    }
                }
                // Nach dem Treffer weiter aufnehmen und an die Spracherkennung reichen, bis sie die Pipe schließt.
                val f = feed
                if (f != null) {
                    main.post { onDetected(this, f) }
                    val until = SystemClock.uptimeMillis() + FeedLimitMs
                    // Nach release()/onPause sofort aufhören, nicht erst nach FeedLimitMs: sonst bliebe das Mikrofon an.
                    while (f.open && active && SystemClock.uptimeMillis() < until) {
                        val n = recorder.read(buffer, 0, buffer.size)
                        if (n < 0 || !f.write(buffer, 0, n)) break
                    }
                }
            } catch (e: Exception) {
                Log.w(Tag, "Wakeword-Aufnahme abgebrochen", e)
                failed = true
            } finally {
                micro?.close()
                // Recorder freigeben, bevor ein anderer startet: kein zweiter Recorder.
                runCatching { recorder.stop() }
                recorder.release()
                feed?.markFinished()
            }
            when {
                feed != null -> Unit
                detected && active -> main.post { onDetected(this, null) }
                failed && active -> main.post { onFailed(this) }
            }
        }

        /**
         * Schreibt Beinahe-Treffer ins Log: höchstens einmal pro Sekunde den höchsten Wert, sobald er über 60 % der
         * Schwelle lag. So zeigt das Log, wie nah Fernsehton an eine Auslösung kommt.
         */
        private fun logScore(s: Float, threshold: Float) {
            val now = SystemClock.uptimeMillis()
            if (s > peak) peak = s
            if (now - peakSince < 1_000) return
            if (peak >= threshold * 0.6f) Log.d(Tag, "Kandidat ${"%.3f".format(peak)} (Schwelle $threshold)")
            peak = 0f
            peakSince = now
        }

        /** Pipe mit Vorlauf aus dem Ringpuffer; ab Android 13 nimmt der Erkenner fremde Audioquellen an. */
        private fun handOver(ring: ShortArray, head: Int): WakeAudioFeed? {
            if (Build.VERSION.SDK_INT < 33) return null
            return try {
                val f = WakeAudioFeed(SystemClock.uptimeMillis(), preRollMs = PreRollSamples / 16)
                val pre = ShortArray(PreRollSamples)
                ringTail(ring, head, PreRollSamples, pre)
                f.write(pre, 0, pre.size)
                Log.d(Tag, "Wakeword erkannt, Übergabe mit ${PreRollSamples / 16} ms Vorlauf")
                f
            } catch (e: Exception) {
                Log.w(Tag, "Audio-Übergabe nicht möglich", e)
                null
            }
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
        /**
         * Vorlauf vor dem Treffer, der an die Spracherkennung geht: Das Modell meldet das Wort 100–250 ms nach seinem
         * Ende. 300 ms fangen einen sofort angehängten Befehl auf, ohne viel vom Wakeword mitzunehmen (bei 500 ms landete
         * oft „Nabu“ im Text); was davon noch übrig ist, entfernt [stripWakeWord] aus dem Transkript.
         */
        const val PreRollSamples = 4_800
        /** Höchstens so lange nach dem Treffer an die Spracherkennung weiterreichen. */
        const val FeedLimitMs = 35_000L
        /** 2 s bei 16 kHz: das Wakeword und was kurz davor kam. */
        const val RingSamples = 32_000
    }
}
