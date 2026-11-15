package de.heimdash.intercom

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import de.heimdash.assistant.TabletSpeaker
import kotlin.math.sqrt

/**
 * Nimmt eine Durchsage auf (16 kHz, Mono, 16 Bit). Bevorzugt kommen die Frames über [Intercom.capture] vom einen
 * Wakeword-Recorder; kommt dort nach [FallbackMs] nichts an (Wakeword gerade belegt), öffnet die Aufnahme selbst ein
 * Mikrofon. Höchstens [MaxSeconds] Sekunden, danach endet sie von selbst.
 *
 * Für die Wellenform führt sie [Bars] Pegel (0…1) als Ring; [tick] zählt jeden neuen Pegel hoch und ist der einzige
 * Zustand, den das Zeichnen liest. So zeichnet nur die Wellenform neu, nicht die ganze Ansicht.
 */
class IntercomRecorder {
    val levels = FloatArray(Bars)
    /** Index des nächsten Pegels im Ring; ändert sich etwa 20-mal pro Sekunde. */
    var tick by mutableIntStateOf(0)
        private set
    var seconds by mutableFloatStateOf(0f)
        private set
    var recording by androidx.compose.runtime.mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var pcm = ShortArray(SampleRate * 4)
    private var length = 0
    private var window = 0.0
    private var windowCount = 0
    @Volatile private var lastFrameAt = 0L
    @Volatile private var own: Thread? = null
    @Volatile private var running = false
    private var usingCapture = false

    private val sink: (ShortArray, Int) -> Unit = { samples, count -> append(samples, count) }

    /** Beginnt eine neue Aufnahme; eine laufende wird verworfen. */
    fun start() {
        stop()
        synchronized(lock) {
            length = 0
            window = 0.0
            windowCount = 0
        }
        levels.fill(0f)
        seconds = 0f
        tick++
        running = true
        recording = true
        lastFrameAt = 0L
        val capture = Intercom.capture
        if (capture != null) {
            usingCapture = true
            capture(sink)
            val startedAt = SystemClock.uptimeMillis()
            main.postDelayed({
                if (running && usingCapture && lastFrameAt < startedAt) {
                    // Der Wakeword-Recorder liefert nicht (z. B. noch vom Assistenten belegt): selbst aufnehmen.
                    capture(null)
                    usingCapture = false
                    startOwn()
                }
            }, FallbackMs)
        } else startOwn()
    }

    /** Beendet die Aufnahme; das Aufgenommene bleibt für [wav] erhalten. */
    fun stop() {
        if (!running) return
        running = false
        recording = false
        main.removeCallbacksAndMessages(null)
        if (usingCapture) Intercom.capture?.invoke(null)
        usingCapture = false
        own?.let { t -> runCatching { t.join(500) } }
        own = null
    }

    /** Die Aufnahme als WAV, auf gut hörbare Lautstärke gebracht; `null`, wenn (fast) nichts aufgenommen wurde. */
    fun wav(): ByteArray? {
        val samples = synchronized(lock) { pcm.copyOf(length) }
        if (samples.size < SampleRate / 2) return null
        return IntercomAudio.wav(IntercomAudio.normalized(samples), SampleRate)
    }

    private fun append(samples: ShortArray, count: Int) {
        if (!running || count <= 0) return
        lastFrameAt = SystemClock.uptimeMillis()
        val pushes = ArrayList<Float>(2)
        var full = false
        synchronized(lock) {
            if (length + count > pcm.size) {
                if (pcm.size >= SampleRate * MaxSeconds) full = true
                else pcm = pcm.copyOf(minOf(pcm.size * 2, SampleRate * MaxSeconds))
            }
            val n = minOf(count, pcm.size - length)
            System.arraycopy(samples, 0, pcm, length, n)
            length += n
            for (i in 0 until n) {
                val v = samples[i] / 32768.0
                window += v * v
                if (++windowCount == LevelWindow) {
                    pushes += IntercomAudio.level(sqrt(window / windowCount))
                    window = 0.0
                    windowCount = 0
                }
            }
            if (length >= pcm.size && pcm.size >= SampleRate * MaxSeconds) full = true
        }
        val secs = length.toFloat() / SampleRate
        main.post {
            for (p in pushes) {
                levels[tick % Bars] = p
                tick++
            }
            seconds = secs
            if (full) stop()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startOwn() {
        own = Thread({
            var recorder: AudioRecord? = null
            try {
                // Der Wakeword-Recorder gibt das Mikrofon eventuell gerade erst frei: ein paar Versuche.
                for (attempt in 0 until 10) {
                    if (!running) return@Thread
                    val min = AudioRecord.getMinBufferSize(SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    val r = runCatching {
                        AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
                    }.getOrNull()
                    if (r != null && r.state == AudioRecord.STATE_INITIALIZED) { recorder = r; break }
                    r?.release()
                    Thread.sleep(100)
                }
                val rec = recorder ?: return@Thread
                TabletSpeaker.input()?.let { rec.setPreferredDevice(it) }
                rec.startRecording()
                val buffer = ShortArray(1024)
                while (running) {
                    val n = rec.read(buffer, 0, buffer.size)
                    if (n < 0) break
                    append(buffer, n)
                }
            } catch (_: Exception) {
            } finally {
                runCatching { recorder?.stop() }
                recorder?.release()
            }
        }, "HeimDash-Intercom").apply { isDaemon = true; start() }
    }

    companion object {
        const val SampleRate = 16_000
        const val MaxSeconds = 30
        const val Bars = 56
        /** 50 ms je Pegel. */
        private const val LevelWindow = SampleRate / 20
        private const val FallbackMs = 1_500L
    }
}

/** Reine Audio-Helfer, ohne Android; getestet in `IntercomAudioTest`. */
internal object IntercomAudio {
    /** Pegel 0…1 aus einem RMS-Wert: logarithmisch, −50 dBFS ist still, −10 dBFS voll. */
    fun level(rms: Double): Float {
        if (rms <= 0.0) return 0f
        val db = 20 * kotlin.math.log10(rms)
        return ((db + 50) / 40).toFloat().coerceIn(0f, 1f)
    }

    /** Hebt leise Aufnahmen an (Spitze auf etwa −1 dBFS, höchstens 6-fach), damit die Durchsage überall gut hörbar ist. */
    fun normalized(samples: ShortArray): ShortArray {
        var peak = 1
        for (s in samples) peak = maxOf(peak, kotlin.math.abs(s.toInt()))
        val gain = (29_000f / peak).coerceIn(1f, 6f)
        if (gain <= 1.01f) return samples
        return ShortArray(samples.size) { i -> (samples[i] * gain).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** PCM 16 Bit Mono als WAV-Datei. */
    fun wav(samples: ShortArray, sampleRate: Int): ByteArray {
        val data = samples.size * 2
        val out = java.nio.ByteBuffer.allocate(44 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(data)
        for (s in samples) out.putShort(s)
        return out.array()
    }
}
