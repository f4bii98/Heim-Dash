package de.heimdash.assistant.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Spielt erzeugte Sprache als Strom ab: Stücke kommen, sobald sie fertig sind, und laufen ohne Lücke weiter.
 * [play] kehrt zurück, wenn alles verklungen ist; Abbrechen der Coroutine oder [stop] beendet sofort.
 */
internal class PcmPlayer(
    private val attributes: AudioAttributes,
    /** Bei jedem Strom, sobald das erste Stück an den Lautsprecher geht; für Messungen im Testlabor. */
    private val onStart: () -> Unit = {},
) {
    @Volatile private var current: AudioTrack? = null

    /** Ein Strom mit Abtastrate [rate]; [produce] reicht die Stücke an `write` weiter (Float −1..1 oder 16 Bit). */
    suspend fun play(rate: Int, float: Boolean, started: () -> Unit = {}, produce: suspend (write: suspend (Any, Int) -> Unit) -> Unit) = withContext(Dispatchers.IO) {
        val encoding = if (float) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, encoding)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(encoding).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            // Etwa eine halbe Sekunde Puffer: genug gegen Ruckeln, wenig Verzögerung beim Abbrechen.
            .setBufferSizeInBytes(maxOf(minBuffer, rate * (if (float) 4 else 2) / 2))
            .build()
        // Immer der Tablet-Lautsprecher, nie Bluetooth (siehe TabletSpeaker).
        de.heimdash.assistant.TabletSpeaker.output()?.let { track.setPreferredDevice(it) }
        current = track
        var frames = 0L
        try {
            track.play()
            produce { chunk, count ->
                coroutineContext.ensureActive()
                when (chunk) {
                    is FloatArray -> track.write(chunk, 0, count, AudioTrack.WRITE_BLOCKING)
                    is ShortArray -> track.write(chunk, 0, count, AudioTrack.WRITE_BLOCKING)
                }
                if (frames == 0L && count > 0) { onStart(); started() }
                frames += count
            }
            // Warten, bis das letzte Stück aus dem Lautsprecher ist.
            while (track.playState == AudioTrack.PLAYSTATE_PLAYING && (track.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < frames) {
                coroutineContext.ensureActive()
                delay(20)
            }
        } finally {
            current = null
            runCatching { track.pause(); track.flush(); track.stop() }
            track.release()
        }
    }

    /** Sofort still, etwa wenn die Anfrage abgebrochen wird. */
    fun stop() {
        runCatching { current?.pause() }
        runCatching { current?.stop() }
    }
}
