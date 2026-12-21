package de.heimdash.identity.voice

import de.heimdash.R

import de.heimdash.tr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import de.heimdash.identity.FaceVectors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Sprechermodell: ERes2Net von 3D-Speaker (Alibaba DAMO, auf VoxCeleb trainiert, Apache 2.0), in der ONNX-Fassung
 * aus dem sherpa-onnx-Release „speaker-recongition-models“. 80 Fbank-Merkmale je 10 ms rein, 192 Werte raus. Wie
 * Gesichts- und Wakeword-Modelle erst beim Einschalten geladen und nur mit passender SHA-256 übernommen.
 */
object SpeakerModelFile {
    const val Version = "3dspeaker-eres2net-voxceleb-16k"
    const val Name = "3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
    const val Url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/$Name"
    const val Sha256 = "c59158379255ad66e161679cca6af8d52d51e389e3224ab7d7a7baae295c2db5"
    const val Bytes = 26_485_263L
    const val Dimensions = 192
}

class SpeakerModelStore(context: Context) {
    val file = File(File(context.filesDir, "voices"), SpeakerModelFile.Name)

    fun isReady() = file.length() == SpeakerModelFile.Bytes

    /** Lädt das Modell. [progress] bekommt 0..1. Wirft [IOException], wenn etwas nicht stimmt. */
    suspend fun download(progress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        var done = 0L
        client.newCall(Request.Builder().url(SpeakerModelFile.Url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        withContext(Dispatchers.Main) { progress((done.toFloat() / SpeakerModelFile.Bytes).coerceAtMost(1f)) }
                    }
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != SpeakerModelFile.Sha256 || part.length() != SpeakerModelFile.Bytes) {
            part.delete()
            throw IOException(tr(R.string.id_speaker_checksum))
        }
        if (!part.renameTo(file)) throw IOException(tr(R.string.id_speaker_save))
    }

    private companion object {
        val client = OkHttpClient.Builder().callTimeout(180, TimeUnit.SECONDS).build()
    }
}

/**
 * Sprecher-Embedding für genau 2 s Audio über ONNX Runtime. Merkmale, Ein- und Ausgabe liegen fest im Objekt; eine
 * Äußerung kostet keine neuen Puffer. Nur von einem Thread zur Zeit benutzen.
 */
class SpeakerEmbedder(file: File) : AutoCloseable {
    private val features = SpeakerFeatures()
    private val env = OrtEnvironment.getEnvironment().apply { runCatching { setTelemetry(false) } }
    private val options = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(2)
        setInterOpNumThreads(1)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val session = env.createSession(file.path, options)
    private val input = directFloats(SpeakerFeatures.Frames * SpeakerFeatures.Bins)
    private val inputTensor = OnnxTensor.createTensor(
        env, input, longArrayOf(1, SpeakerFeatures.Frames.toLong(), SpeakerFeatures.Bins.toLong()),
    )
    private val inputs = mapOf(session.inputNames.first() to inputTensor)
    private val output = directFloats(SpeakerModelFile.Dimensions)
    private val outputTensor = OnnxTensor.createTensor(env, output, longArrayOf(1, SpeakerModelFile.Dimensions.toLong()))
    private val outputs = mapOf(session.outputNames.first() to outputTensor)

    /** Normiertes Embedding der 2 s ab [offset] in [samples] nach [out]. */
    fun embed(samples: ShortArray, offset: Int, out: FloatArray) {
        features.compute(samples, offset)
        input.clear()
        input.put(features.features)
        input.rewind()
        session.run(inputs, outputs).close()
        output.rewind()
        output.get(out, 0, SpeakerModelFile.Dimensions)
        FaceVectors.normalize(out)
    }

    override fun close() {
        outputTensor.close()
        inputTensor.close()
        session.close()
        options.close()
    }

    private fun directFloats(count: Int): FloatBuffer =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
}
