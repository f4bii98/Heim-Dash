package de.heimdash

import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.SherpaModel
import de.heimdash.assistant.stt.SherpaSpeechToText
import de.heimdash.assistant.wake.WakeAudioFeed
import de.heimdash.assistant.wake.WakeWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile

/**
 * Schickt WAV-Dateien (16 kHz, Mono, 16 Bit) über dieselbe Pipe wie nach dem Wakeword durch die HeimDash-Erkennung mit
 * dem gewählten Modell (`-e model Kroko|FastConformer`, sonst wie in den Einstellungen) und meldet Text und Zeiten.
 * Ohne Mikrofon, also reproduzierbar. Test-APK mit `./gradlew :app:installDebugAndroidTest -PtestRunner=de.heimdash.SpeechFileCheck`, dann:
 *
 * adb shell am instrument -w -e dir /data/local/tmp/stt -e model Kroko de.heimdash.test/de.heimdash.SpeechFileCheck
 */
class SpeechFileCheck : Instrumentation() {
    private lateinit var arguments: Bundle
    override fun onCreate(arguments: Bundle?) { this.arguments = arguments ?: Bundle(); start() }

    override fun onStart() {
        val result = Bundle()
        try {
            val dir = File(arguments.getString("dir") ?: error("-e dir <Ordner mit .wav> fehlt"))
            val context = targetContext.applicationContext
            val stt = SherpaSpeechToText.of(context)
            val before = VoicePrefs.speech(context)
            val model = arguments.getString("model")?.let { SherpaModel.valueOf(it) } ?: before.model
            // Nur für die Dauer der Prüfung; danach gilt wieder die Einstellung.
            VoicePrefs.setSpeech(context, before.copy(model = model))
            try {
            check(stt.store.isReady(model)) { "Modell ${model.label} fehlt auf dem Gerät" }
            val report = StringBuilder("Modell ${model.label}\n")
            runBlocking {
                for (wav in dir.listFiles { f -> f.name.endsWith(".wav") }.orEmpty().sortedBy { it.name }) {
                    val samples = readWav(wav)
                    val feed = WakeAudioFeed(WakeWord.HeyJarvis, SystemClock.uptimeMillis())
                    // Schreiber wie der Wakeword-Thread: in Echtzeit-Häppchen, danach Stille bis die Erkennung schließt.
                    val writer = launch(Dispatchers.IO) {
                        val frame = 1_280
                        var i = 0
                        while (feed.open) {
                            val chunk = if (i < samples.size) samples.copyOfRange(i, minOf(i + frame, samples.size)) else ShortArray(frame)
                            if (!feed.write(chunk, 0, chunk.size)) break
                            i += frame
                            Thread.sleep(80)
                            if (i > samples.size + 16_000 * 5) break
                        }
                        feed.markFinished()
                    }
                    val start = SystemClock.uptimeMillis()
                    var first = -1L
                    val events = mutableListOf<Hearing>()
                    stt.listen(feed).collect {
                        if (it is Hearing.Partial && first < 0) first = SystemClock.uptimeMillis() - start
                        events += it
                    }
                    writer.join()
                    val end = events.last()
                    val audioMs = samples.size / 16
                    report.append("${wav.name}: ${(end as? Hearing.Final)?.text ?: end} | erstes Teilergebnis ${first} ms, fertig ${SystemClock.uptimeMillis() - start - audioMs} ms nach Audioende\n")
                }
            }
            result.putString("stream", report.toString())
            } finally {
                VoicePrefs.setSpeech(context, before)
            }
            finish(0, result)
        } catch (e: Throwable) {
            result.putString("stream", "FAIL: ${e.stackTraceToString()}")
            finish(1, result)
        }
    }

    private fun readWav(file: File): ShortArray = RandomAccessFile(file, "r").use { f ->
        val bytes = ByteArray(f.length().toInt()).also { f.readFully(it) }
        // Den "data"-Block suchen; afconvert legt davor weitere Blöcke an.
        var p = 12
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val len = (bytes[p + 4].toInt() and 0xFF) or ((bytes[p + 5].toInt() and 0xFF) shl 8) or
                ((bytes[p + 6].toInt() and 0xFF) shl 16) or ((bytes[p + 7].toInt() and 0xFF) shl 24)
            if (id == "data") return ShortArray(len / 2) { k ->
                ((bytes[p + 8 + 2 * k + 1].toInt() shl 8) or (bytes[p + 8 + 2 * k].toInt() and 0xFF)).toShort()
            }
            p += 8 + len + (len and 1)
        }
        error("${file.name}: kein data-Block")
    }
}
