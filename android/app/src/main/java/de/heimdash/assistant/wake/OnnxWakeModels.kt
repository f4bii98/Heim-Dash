package de.heimdash.assistant.wake

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * openWakeWord über ONNX Runtime. Ein- und Ausgaben liegen in direkten Puffern, die ONNX Runtime ohne Kopie liest
 * und beschreibt; pro Frame wird nur hinein- und herauskopiert. Nur von einem Thread zur Zeit benutzen.
 */
class OnnxWakeModels(dir: File, word: WakeWord) : WakeModels {
    private val env = OrtEnvironment.getEnvironment().apply {
        // Der Telemetrie-Provider ist im Manifest entfernt; sicherheitshalber auch hier aus.
        runCatching { setTelemetry(false) }
    }
    private val options = OrtSession.SessionOptions().apply {
        // Drei kleine Modelle alle 80 ms: ein Kern reicht und lässt den Rest der App in Ruhe.
        setIntraOpNumThreads(1)
        setInterOpNumThreads(1)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val melModel = Model(File(dir, BaseModels.Melspectrogram.name), longArrayOf(1, WakeFeatures.MelInputSamples.toLong()))
    private val embedModel = Model(
        File(dir, BaseModels.Embedding.name),
        longArrayOf(1, WakeFeatures.MelWindow.toLong(), WakeFeatures.MelBins.toLong(), 1),
    )
    // Fensterlänge aus dem Modell lesen ([1, 16, 96]), damit ein eigenes Wort mit anderer Länge passt.
    private val wordModel = Model(File(dir, word.model.name), null)

    override val windowEmbeddings = wordModel.inputShape[1].toInt()

    override fun melspectrogram(audio: FloatArray, mel: FloatArray) = melModel.run(audio, mel)
    override fun embed(mel: FloatArray, embedding: FloatArray) = embedModel.run(mel, embedding)

    private val scoreOut = FloatArray(1)
    override fun score(embeddings: FloatArray): Float {
        wordModel.run(embeddings, scoreOut)
        return scoreOut[0]
    }

    override fun close() {
        melModel.close()
        embedModel.close()
        wordModel.close()
        options.close()
    }

    /** Eine Sitzung mit fester Eingabeform; die Ausgabeform ergibt sich beim ersten Lauf und bleibt dann gleich. */
    private inner class Model(file: File, fixedShape: LongArray?) : AutoCloseable {
        private val session = env.createSession(file.path, options)
        private val inputName = session.inputNames.first()
        /** [fixedShape] für Modelle mit variabler Eingabe, sonst die Form aus dem Modell. */
        val inputShape = fixedShape ?: (session.inputInfo.getValue(inputName).info as TensorInfo).shape
        private val outputName = session.outputNames.first()
        private val input = directFloats(inputShape.fold(1L, Long::times).toInt())
        private val inputTensor = OnnxTensor.createTensor(env, input, inputShape)
        private val inputs = mapOf(inputName to inputTensor)
        private var output: FloatBuffer? = null
        private var outputs: Map<String, OnnxTensor>? = null

        fun run(values: FloatArray, out: FloatArray) {
            input.clear()
            input.put(values)
            input.rewind()
            val pinned = outputs
            if (pinned == null) {
                // Erster Lauf: Ausgabeform lernen und einen festen Ausgabepuffer anlegen.
                session.run(inputs).use { result ->
                    val tensor = result.get(0) as OnnxTensor
                    val shape = tensor.info.shape
                    val buffer = directFloats(shape.fold(1L, Long::times).toInt())
                    buffer.put(tensor.floatBuffer)
                    buffer.rewind()
                    buffer.get(out, 0, minOf(out.size, buffer.capacity()))
                    buffer.rewind()
                    output = buffer
                    outputs = mapOf(outputName to OnnxTensor.createTensor(env, buffer, shape))
                }
            } else {
                session.run(inputs, pinned).close()
                val buffer = output!!
                buffer.rewind()
                buffer.get(out, 0, minOf(out.size, buffer.capacity()))
            }
        }

        override fun close() {
            outputs?.values?.forEach { it.close() }
            inputTensor.close()
            session.close()
        }
    }

    private fun directFloats(count: Int): FloatBuffer =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
}
