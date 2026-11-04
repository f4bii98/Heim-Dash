package de.heimdash.assistant.wake

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Ein microWakeWord-Modell im Streaming-Betrieb, wie in ESPHome: Je 10 ms entsteht ein Merkmalsvektor
 * ([MicroFrontend]); sobald so viele beisammen sind, wie das Modell auf einmal sieht (meist 3 = 30 ms), rechnet es und
 * liefert eine Wahrscheinlichkeit. Das Modell hält seinen Zustand selbst (Ressourcen-Variablen), deshalb braucht es
 * genau einen Interpreter pro Zuhörer. Ausgelöst wird, wenn der Mittelwert der letzten [window] Werte die Schwelle
 * erreicht. Die erste Sekunde zählt nicht, bis sich Rauschschätzung und Modellzustand eingeschwungen haben.
 *
 * Nur von einem Thread benutzen.
 */
class MicroWakeModel(context: Context, val word: MicroWakeWord, sensitivity: WakeSensitivity) : AutoCloseable {
    private val interpreter: Interpreter
    private val stride: Int
    private val input: ByteBuffer
    private val output = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder())
    private val frontend = MicroFrontend()
    val cutoff: Float
    private val window: Int
    private val recent: IntArray
    private var recentCount = 0
    private var recentNext = 0
    private var slices = 0
    private var stacked = 0

    /** Letzter Mittelwert 0..1, für Anzeige und Log. */
    var score = 0f
        private set

    init {
        val bytes = context.assets.open("microwakeword/${word.asset}").use { it.readBytes() }
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.rewind() }
        interpreter = Interpreter(model, Interpreter.Options().setNumThreads(1))
        val shape = interpreter.getInputTensor(0).shape()
        stride = shape[1]
        require(shape[2] == MicroFrontend.Channels) { "Unerwartete Eingabe ${shape.joinToString()}" }
        input = ByteBuffer.allocateDirect(stride * MicroFrontend.Channels).order(ByteOrder.nativeOrder())
        val (c, w) = word.tuning(sensitivity)
        cutoff = c
        window = w
        recent = IntArray(window)
    }

    /**
     * Nimmt [count] Samples beliebiger Stückelung. `true`, sobald das Wort erkannt wurde; danach zählt es von vorn
     * (Fenster leer, eine Sekunde Pause).
     */
    fun accept(samples: ShortArray, count: Int): Boolean {
        var i = 0
        var hit = false
        while (i < count) {
            i += frontend.process(samples, i, count - i)
            if (!frontend.ready) continue
            if (step()) hit = true
        }
        return hit
    }

    private fun step(): Boolean {
        // Wie ESPHome: Merkmal 0..~670 → int8. 666 ≈ 25,6 × 26, die Skalierung aus dem Training.
        val values = frontend.output
        for (k in 0 until MicroFrontend.Channels) {
            val v = ((values[k] * 256 + 333) / 666 - 128).coerceIn(-128, 127)
            input.put(stacked * MicroFrontend.Channels + k, v.toByte())
        }
        slices++
        if (++stacked < stride) return false
        stacked = 0
        input.rewind()
        output.rewind()
        interpreter.run(input, output)
        val p = output.get(0).toInt() and 0xFF
        recent[recentNext] = p
        recentNext = (recentNext + 1) % window
        if (recentCount < window) recentCount++
        score = recent.sum() / (window * 255f)
        if (slices < WarmUpSlices || recentCount < window) return false
        if (score < cutoff) return false
        // Nach einem Treffer neu anfangen, damit dasselbe Wort nicht gleich noch einmal zählt.
        recent.fill(0)
        recentCount = 0
        slices = WarmUpSlices - CooldownSlices
        return true
    }

    override fun close() = interpreter.close()

    private companion object {
        /** 1 s, wie MIN_SLICES_BEFORE_DETECTION in ESPHome. */
        const val WarmUpSlices = 100
        /** Nach einem Treffer 1 s Pause. */
        const val CooldownSlices = 100
    }
}
