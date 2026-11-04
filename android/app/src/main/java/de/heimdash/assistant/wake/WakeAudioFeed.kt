package de.heimdash.assistant.wake

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStream

/**
 * Audio ab dem Wakeword, lückenlos für die Spracherkennung: Der Wakeword-Recorder läuft nach dem Treffer weiter und
 * schreibt in eine Pipe, deren Leseseite Androids Erkenner per `EXTRA_AUDIO_SOURCE` bekommt. So geht nichts verloren,
 * während Overlay und Erkenner starten, und es bleibt bei genau einem Recorder. Format: 16 kHz, Mono, PCM 16 Bit LE.
 */
class WakeAudioFeed(
    val word: WakeWord,
    /** [android.os.SystemClock.uptimeMillis] des Treffers, für die Zeitmessung. */
    val detectedAt: Long,
    /** So viel Audio von vor dem Treffer steht am Anfang; es gehört fast ganz zum Wakeword. */
    val preRollMs: Int = 0,
) {
    private val pipe = ParcelFileDescriptor.createPipe()
    /** Für den Erkenner; der Aufrufer behält die Verantwortung und schließt sie mit [close]. */
    val readSide: ParcelFileDescriptor = pipe[0]
    private val output: OutputStream = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
    private val bytes = ByteArray(WakeFeatures.FrameSamples * 2)
    private val finished = CompletableDeferred<Unit>()

    @Volatile var open = true
        private set

    /** Vom Aufnahme-Thread. Gibt `false` zurück, sobald niemand mehr liest. */
    fun write(samples: ShortArray, offset: Int, count: Int): Boolean {
        if (!open) return false
        var i = 0
        while (i < count) {
            val n = minOf(count - i, bytes.size / 2)
            pcmBytes(samples, offset + i, n, bytes)
            try {
                output.write(bytes, 0, n * 2)
            } catch (e: IOException) {
                // Erkenner hat die Pipe geschlossen (fertig oder abgebrochen).
                open = false
                return false
            }
            i += n
        }
        return true
    }

    /** Vom Aufnahme-Thread, wenn der Recorder freigegeben ist. */
    fun markFinished() {
        open = false
        runCatching { output.close() }
        finished.complete(Unit)
    }

    /** Beendet die Weitergabe; der Recorder wird danach freigegeben. */
    fun close() {
        open = false
        runCatching { readSide.close() }
    }

    /** Schließt und wartet, bis der Recorder frei ist, damit danach ein anderer das Mikrofon öffnen kann. */
    suspend fun closeAndAwait() {
        close()
        withTimeoutOrNull(1_000) { finished.await() }
    }
}

/** 16-Bit-Samples als Little-Endian-Bytes in [out]. */
fun pcmBytes(samples: ShortArray, offset: Int, count: Int, out: ByteArray) {
    for (k in 0 until count) {
        val s = samples[offset + k].toInt()
        out[2 * k] = (s and 0xFF).toByte()
        out[2 * k + 1] = (s shr 8 and 0xFF).toByte()
    }
}

/**
 * Kopiert die letzten [count] Samples aus dem Ringpuffer [ring] (ältestes Sample bei [head]) in zeitlicher Reihenfolge
 * nach [out].
 */
fun ringTail(ring: ShortArray, head: Int, count: Int, out: ShortArray) {
    val n = minOf(count, ring.size, out.size)
    val start = Math.floorMod(head - n, ring.size)
    val first = minOf(n, ring.size - start)
    System.arraycopy(ring, start, out, 0, first)
    System.arraycopy(ring, 0, out, first, n - first)
}

/**
 * Entfernt das Wakeword am Anfang des Transkripts, auch leicht falsch erkannt: „Hey Jarvis, mach das Licht an“,
 * „he Jarvis mach …“, „Jervis mach …“ → „mach das Licht an“. Gesucht wird das letzte Wort des Wakewords unter den
 * ersten Wörtern; davor darf höchstens so viel stehen, wie das Wakeword Wörter hat.
 */
fun stripWakeWord(text: String, word: WakeWord): String = stripWakeWord(text, word.label)

/** Wie oben, für ein Wort aus beliebiger Erkennung („Okay Nabu“ aus microWakeWord oder Home Assistant). */
fun stripWakeWord(text: String, label: String): String {
    val wakeTokens = label.lowercase().split(' ')
    val key = wakeTokens.last()
    val tokens = Regex("\\S+").findAll(text).toList()
    // Manche Erkenner trennen den Namen („Hey Jar Vis“, „Dsch arvis“).
    for (start in 0..minOf(1, tokens.size - 1)) {
        if (start == 1 && tokens[0].value.lowercase().trim { !it.isLetter() } !in Greetings) continue
        val parts = tokens.drop(start).take(2)
        if (parts.size != 2 || key.length < 5) continue
        val letters = parts.map { it.value.lowercase().trim { c -> !c.isLetter() } }
        if (letters.any { it.length < 2 || it.length >= key.length }) continue
        val joined = letters.joinToString("")
        if (similarity(joined, key) >= 0.75) {
            return text.substring(parts.last().range.last + 1).trimStart(' ', ',', '.', '!', '?', ';', ':', '-').trimEnd()
        }
    }
    for (i in 0 until minOf(tokens.size, wakeTokens.size + 1)) {
        val token = tokens[i].value.lowercase().trim { !it.isLetter() }
        if (similarity(token, key) >= if (key.length >= 5) 0.5 else 0.6) {
            // Vor dem Treffer nur Wörter, die zum Anfang des Wakewords passen („hey“, „he“, „hi“).
            val before = tokens.take(i).map { it.value.lowercase().trim { c -> !c.isLetter() } }
            if (before.size > wakeTokens.size - 1) continue
            if (before.any { b -> b !in Greetings && wakeTokens.dropLast(1).none { similarity(b, it) >= 0.5 } }) continue
            return text.substring(tokens[i].range.last + 1).trimStart(' ', ',', '.', '!', '?', ';', ':', '-').trimEnd()
        }
    }
    // Nur ein Rest des Wakewords („Hey“, „Jar“), der Rest des Worts ging im Vorlauf verloren: ebenfalls weg, sonst
    // gälte „Hey“ als ganzer Befehl.
    var cut = 0
    while (cut < minOf(tokens.size, wakeTokens.size)) {
        val token = tokens[cut].value.lowercase().trim { !it.isLetter() }
        if (token in Greetings || (token.length >= 3 && wakeTokens.any { similarity(token, it) >= 0.5 })) cut++ else break
    }
    if (cut > 0) return text.substring(tokens[cut - 1].range.last + 1).trimStart(' ', ',', '.', '!', '?', ';', ':', '-').trimEnd()
    return text.trim()
}

/** So hört die Erkennung „Hey“ oft. */
private val Greetings = setOf("hey", "hi", "he", "hei", "hej", "ey", "eh", "ok", "okay")

/** 1 = gleich, 0 = ganz verschieden; nach Levenshtein-Distanz. */
internal fun similarity(a: String, b: String): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val prev = IntArray(b.length + 1) { it }
    val cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        cur.copyInto(prev)
    }
    return 1.0 - prev[b.length].toDouble() / maxOf(a.length, b.length)
}
