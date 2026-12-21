package de.heimdash.identity

import de.heimdash.R

import de.heimdash.tr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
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
 * Merkmalsmodell: SFace aus dem OpenCV Model Zoo, eine MobileFaceNet-Architektur, int8-quantisiert (Apache 2.0,
 * siehe docs/FACE-IDENTITY.md). 112×112 RGB rein, 128 Werte raus. Fest auf einen Commit gepinnt und nur mit
 * passender SHA-256 übernommen. Wie die Wakeword-Modelle wird es erst beim Einrichten geladen, damit die APK ohne
 * Gesichtserkennung nicht um 10 MB wächst.
 */
object FaceModelFile {
    /** Steht in jeder gespeicherten Vorlage; ein anderes Modell verlangt neues Einlernen. */
    const val Version = "sface-2021dec-int8"
    const val Name = "face_recognition_sface_2021dec_int8.onnx"
    const val Url = "https://github.com/opencv/opencv_zoo/raw/088c3571ec70df15100a5e4c26894d95951e92e9/models/face_recognition_sface/$Name"
    const val Sha256 = "2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a"
    const val Bytes = 9_896_933L
    const val Dimensions = 128
}

class FaceModelStore(context: Context) {
    val file = File(File(context.filesDir, "faces"), FaceModelFile.Name)

    /** Schnelle Prüfung über die Größe; die Prüfsumme wurde beim Laden schon verglichen. */
    fun isReady() = file.length() == FaceModelFile.Bytes

    /** Lädt das Modell. [progress] bekommt 0..1. Wirft [IOException], wenn etwas nicht stimmt. */
    suspend fun download(progress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        var done = 0L
        client.newCall(Request.Builder().url(FaceModelFile.Url).build()).execute().use { response ->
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
                        withContext(Dispatchers.Main) { progress((done.toFloat() / FaceModelFile.Bytes).coerceAtMost(1f)) }
                    }
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != FaceModelFile.Sha256 || part.length() != FaceModelFile.Bytes) {
            part.delete()
            throw IOException(tr(R.string.id_face_checksum))
        }
        if (!part.renameTo(file)) throw IOException(tr(R.string.id_face_save))
    }

    private companion object {
        val client = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build()
    }
}

/**
 * SFace über ONNX Runtime. Ein- und Ausgabe liegen in festen, direkten Puffern; pro Gesicht wird nur hinein- und
 * herauskopiert. Nur von einem Thread zur Zeit benutzen.
 */
class FaceEmbedder(file: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment().apply { runCatching { setTelemetry(false) } }
    private val options = OrtSession.SessionOptions().apply {
        // Ein Gesicht höchstens fünfmal pro Sekunde: zwei Kerne reichen und lassen dem Rest der App Luft.
        setIntraOpNumThreads(2)
        setInterOpNumThreads(1)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val session = env.createSession(file.path, options)
    private val input = directFloats(3 * FaceAligner.Size * FaceAligner.Size)
    private val inputTensor = OnnxTensor.createTensor(env, input, longArrayOf(1, 3, FaceAligner.Size.toLong(), FaceAligner.Size.toLong()))
    private val inputs = mapOf(session.inputNames.first() to inputTensor)
    private val output = directFloats(FaceModelFile.Dimensions)
    private val outputTensor = OnnxTensor.createTensor(env, output, longArrayOf(1, FaceModelFile.Dimensions.toLong()))
    private val outputs = mapOf(session.outputNames.first() to outputTensor)

    /** Schreibt den normierten Merkmalsvektor von [tensor] (siehe [FaceAligner.tensor]) nach [out]. */
    fun embed(tensor: FloatArray, out: FloatArray) {
        input.clear()
        input.put(tensor)
        input.rewind()
        session.run(inputs, outputs).close()
        output.rewind()
        output.get(out, 0, FaceModelFile.Dimensions)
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
