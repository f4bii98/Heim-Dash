package de.heimdash.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Ein vorbereitetes Foto für die Raum-Ansicht.
 * - [subject]: nur die freigestellten Personen, gleich groß wie [photo]; darüber gezeichnet treten sie vor die Uhr.
 *   `null`, wenn keine Person zu finden war.
 * - [facesTop], [facesBottom], [facesCenterX]: Gesichter als Anteil der Fotohöhe bzw. -breite, damit der Ausschnitt
 *   im Querformat die Köpfe trifft. Ohne Gesichter die Bildmitte.
 */
class AmbientPhoto(
    val photo: ImageBitmap,
    val subject: ImageBitmap?,
    val coverage: SubjectCoverage?,
    val facesTop: Float,
    val facesBottom: Float,
    val facesCenterX: Float,
)

/**
 * Ein Fotoordner auf dem Tablet unter `Android/data/de.heimdash/files/<folder>/`. Die Fotos kommen per „Fotos senden“
 * (siehe [PhotoDrop]) vom Handy oder per adb dorthin, nie ins Repo oder in ein Release.
 *
 * Für eine Diashow mit vielen Fotos liegen nicht alle aufbereitet im Speicher: [files] ist nur die Liste, [load] bereitet
 * ein Foto bei Bedarf auf und hält die letzten paar vor. Mit [analyze] rechnet ML Kit dabei Gesichter und Freistellung
 * aus, ohne Netz.
 */
class PhotoAlbum(val folder: String, private val analyze: Boolean) {
    var files by mutableStateOf<List<File>>(emptyList())
        private set

    fun isNotEmpty() = files.isNotEmpty()

    private var loadedKeys: List<String>? = null
    private val cache = LinkedHashMap<String, AmbientPhoto>(4, 0.75f, true)
    private val preparing = Mutex()

    fun dir(context: Context): File = File(context.getExternalFilesDir(null), folder)

    /** Liest den Ordner neu ein, wenn sich darin etwas geändert hat. Läuft im Hintergrund. */
    suspend fun refresh(context: Context) {
        val list = withContext(Dispatchers.IO) {
            dir(context).apply { mkdirs() }.listFiles().orEmpty()
                .filter { it.isFile && it.extension.lowercase() in PhotoExtensions }
                .sortedBy { it.name }
        }
        val keys = list.map(::key)
        if (keys == loadedKeys) return
        loadedKeys = keys
        synchronized(cache) { cache.keys.retainAll(keys.toSet()) }
        files = list
    }

    /** Das aufbereitete Foto; `null`, wenn die Datei nicht lesbar ist. */
    suspend fun load(file: File): AmbientPhoto? {
        val key = key(file)
        synchronized(cache) { cache[key] }?.let { return it }
        return preparing.withLock {
            synchronized(cache) { cache[key] }?.let { return@withLock it }
            val photo = withContext(Dispatchers.Default) { prepare(file) } ?: return@withLock null
            synchronized(cache) {
                cache[key] = photo
                while (cache.size > CacheSize) cache.remove(cache.keys.first())
            }
            photo
        }
    }

    private fun key(file: File) = "${file.name}:${file.length()}:${file.lastModified()}"

    private companion object {
        const val Tag = "PhotoAlbum"
        const val MaxSide = 2400
        const val MaskSide = 1024
        /** Aktuelles, nächstes und das gerade ausblendende Foto. */
        const val CacheSize = 3
    }

    private fun prepare(file: File): AmbientPhoto? = try {
        // ImageDecoder dreht nach EXIF selbst; Software-Bitmap, weil ML Kit und Canvas die Pixel lesen.
        val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = max(info.size.width, info.size.height)
            if (long > MaxSide) {
                val s = MaxSide.toFloat() / long
                decoder.setTargetSize((info.size.width * s).roundToInt(), (info.size.height * s).roundToInt())
            }
        }
        val faces = if (analyze) runCatching { faceBounds(photo) }.getOrNull() else null
        val subject = if (analyze) runCatching { subject(photo) }.onFailure { Log.w(Tag, "Freistellen fehlgeschlagen", it) }.getOrNull() else null
        AmbientPhoto(
            photo.asImageBitmap(),
            subject?.first?.asImageBitmap(),
            subject?.second,
            facesTop = faces?.let { it.top.toFloat() / photo.height } ?: 0.4f,
            facesBottom = faces?.let { it.bottom.toFloat() / photo.height } ?: 0.6f,
            facesCenterX = faces?.let { it.exactCenterX() / photo.width } ?: 0.5f,
        )
    } catch (e: Exception) {
        Log.w(Tag, "Foto ${file.name} nicht lesbar", e)
        null
    }

    /** Umriss aller Gesichter zusammen, in Fotopixeln. */
    private fun faceBounds(photo: Bitmap): Rect? {
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(0.05f)
                .build(),
        )
        try {
            val faces = Tasks.await(detector.process(InputImage.fromBitmap(photo, 0)), 10, TimeUnit.SECONDS)
            if (faces.isEmpty()) return null
            val r = Rect(faces[0].boundingBox)
            faces.drop(1).forEach { r.union(it.boundingBox) }
            return r
        } finally {
            detector.close()
        }
    }

    /** Personen freistellen: Maske auf kleinerem Bild rechnen, weich auf volle Größe ziehen und das Foto damit ausstanzen. */
    private fun subject(photo: Bitmap): Pair<Bitmap, SubjectCoverage>? {
        val s = MaskSide.toFloat() / max(photo.width, photo.height)
        val small = if (s < 1f) Bitmap.createScaledBitmap(photo, (photo.width * s).roundToInt(), (photo.height * s).roundToInt(), true) else photo
        val segmenter = Segmentation.getClient(
            SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build(),
        )
        val mask = try {
            Tasks.await(segmenter.process(InputImage.fromBitmap(small, 0)), 20, TimeUnit.SECONDS)
        } finally {
            segmenter.close()
        }
        val w = mask.width
        val h = mask.height
        val buffer = mask.buffer.apply { rewind() }
        val pixels = IntArray(w * h)
        var covered = 0
        for (i in pixels.indices) {
            // Weiche Kante statt harter Schwelle, sonst flimmern Haare und Ränder.
            val c = ((buffer.float - 0.35f) / 0.4f).coerceIn(0f, 1f)
            val a = (c * c * (3 - 2 * c) * 255).roundToInt()
            if (a > 128) covered++
            pixels[i] = a shl 24
        }
        // Kaum Person gefunden: lieber ohne Tiefeneffekt als mit Flecken.
        if (covered < pixels.size * 0.02f) return null
        val coverage = SubjectCoverage.fromAlpha(pixels, w, h)
        val alpha = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawBitmap(photo, 0f, 0f, null)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            drawBitmap(alpha, null, Rect(0, 0, photo.width, photo.height), paint)
        }
        alpha.recycle()
        if (small !== photo) small.recycle()
        return out to coverage
    }
}

val PhotoExtensions = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")

/** Fotos für die Ansicht, die erscheint, wenn jemand im Raum ist (Sperrbildschirm mit Uhr). */
val AmbientPhotos = PhotoAlbum("ambient", analyze = true)

/** Eigene Fotos für das Foto-Face; ohne Fotos zeigt es gezeichnete Landschaften. */
val FacePhotos = PhotoAlbum("photoface", analyze = true)

/** Eigene Hintergrundbilder; ohne Fotos der eingebaute Glas-Hintergrund. */
val WallpaperPhotos = PhotoAlbum("wallpaper", analyze = false)

/**
 * Grobes Raster, wie stark Personen jede Stelle des Fotos bedecken (0..1), damit die Uhr dorthin kommt, wo sie lesbar
 * bleibt. Koordinaten [u], [v] sind Anteile der Fotobreite und -höhe.
 */
class SubjectCoverage(private val cols: Int, private val rows: Int, private val cells: FloatArray) {
    fun at(u: Float, v: Float): Float {
        if (u < 0f || u >= 1f || v < 0f || v >= 1f) return 0f
        return cells[(v * rows).toInt() * cols + (u * cols).toInt()]
    }

    /** Mittlere Bedeckung im Rechteck, abgetastet auf einem festen Punktraster. */
    fun average(u0: Float, v0: Float, u1: Float, v1: Float, steps: Int = 24): Float {
        var sum = 0f
        for (j in 0 until steps) {
            val v = v0 + (v1 - v0) * (j + 0.5f) / steps
            for (i in 0 until steps) sum += at(u0 + (u1 - u0) * (i + 0.5f) / steps, v)
        }
        return sum / (steps * steps)
    }

    companion object {
        private const val Cols = 64

        /** [pixels]: Alpha im obersten Byte, wie es die Maske liefert. */
        fun fromAlpha(pixels: IntArray, width: Int, height: Int): SubjectCoverage {
            // Nie mehr Zellen als Pixel, sonst blieben Zellen leer.
            val cols = minOf(Cols, width)
            val rows = (cols * height / width.toFloat()).roundToInt().coerceIn(1, height)
            val sums = FloatArray(cols * rows)
            val counts = IntArray(cols * rows)
            for (y in 0 until height) {
                val r = y * rows / height
                for (x in 0 until width) {
                    val k = r * cols + x * cols / width
                    sums[k] += (pixels[y * width + x] ushr 24) / 255f
                    counts[k]++
                }
            }
            for (k in sums.indices) if (counts[k] > 0) sums[k] /= counts[k]
            return SubjectCoverage(cols, rows, sums)
        }
    }
}

/** Wo und wie groß die Uhr steht; [depth]: Personen dürfen davor treten. Maße als Anteil der Anzeigehöhe. */
data class ClockPlacement(val fontSize: Float, val top: Float, val depth: Boolean)

/**
 * Sucht die größte Uhr, deren Ziffern höchstens [maxOcclusion] verdeckt sind: erst groß und weit oben, dann kleiner.
 * [occlusion] bekommt Schriftgröße und Oberkante (Anteile der Höhe) und liefert die Bedeckung der Ziffern 0..1.
 * Passt nichts, steht die Uhr groß da und die Personen treten nicht davor; so ist sie immer lesbar.
 * [minTop]: Die Oberkante liegt mindestens so tief, etwa unter der Lasche der Live-Aktivitäten.
 */
fun placeClock(
    occlusion: ((fontSize: Float, top: Float) -> Float)?,
    sizes: List<Float> = listOf(0.30f, 0.27f, 0.24f, 0.21f, 0.18f),
    tops: List<Float> = listOf(0.06f, 0.04f, 0.02f, 0.08f, 0.10f),
    maxOcclusion: Float = 0.12f,
    minTop: Float = 0f,
): ClockPlacement {
    val allowed = tops.map { maxOf(it, minTop) }.distinct()
    if (occlusion != null) {
        for (size in sizes) for (top in allowed) {
            if (occlusion(size, top) <= maxOcclusion) return ClockPlacement(size, top, depth = true)
        }
    }
    return ClockPlacement(sizes.first(), maxOf(tops.first(), minTop), depth = false)
}
