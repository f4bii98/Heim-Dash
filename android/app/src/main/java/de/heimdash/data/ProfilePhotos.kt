package de.heimdash.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Profilbilder: quadratisch, 512 px, als JPEG mit AES-GCM verschlüsselt im App-Speicher. Sie verlassen das Tablet nie
 * und landen weder in der Galerie noch in Backups. Jedes neue Bild bekommt einen neuen Namen, alte werden gelöscht.
 */
class ProfilePhotos private constructor(context: Context) {
    private val dir = File(context.noBackupFilesDir, "profile_photos").apply { mkdirs() }
    private val cache = LruCache<String, Bitmap>(16)

    /** Speichert [bitmap] (schon quadratisch zugeschnitten) und gibt den Namen für [Profile.photo] zurück. */
    fun save(bitmap: Bitmap): String {
        val name = UUID.randomUUID().toString()
        val jpeg = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, keystoreKey(KeyAlias)) }
        File(dir, name).writeBytes(cipher.iv + cipher.doFinal(jpeg))
        cache.put(name, bitmap)
        return name
    }

    /** Entschlüsselt das Bild; `null`, wenn es fehlt oder nicht lesbar ist. Nicht auf dem Hauptthread aufrufen. */
    fun load(name: String): Bitmap? = cache.get(name) ?: runCatching {
        val sealed = File(dir, name).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keystoreKey(KeyAlias), GCMParameterSpec(128, sealed, 0, 12))
        }
        val jpeg = cipher.doFinal(sealed, 12, sealed.size - 12)
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
    }.getOrNull()?.also { cache.put(name, it) }

    /** Schon entschlüsselt, ohne zu warten. */
    fun cached(name: String): Bitmap? = cache.get(name)

    fun delete(name: String) {
        cache.remove(name)
        File(dir, name).delete()
    }

    companion object {
        const val Size = 512
        private const val KeyAlias = "heimdash_profile_photos"
        private var instance: ProfilePhotos? = null

        fun of(context: Context): ProfilePhotos = instance ?: ProfilePhotos(context.applicationContext).also { instance = it }

        /**
         * Schneidet aus [source] den Ausschnitt [crop] (Anteile 0..1 der Bildbreite und -höhe) aus, quadratisch auf
         * [Size] Pixel. [mirror] spiegelt waagrecht, wie man sich von der Frontkamera kennt.
         */
        fun crop(source: Bitmap, crop: RectF, mirror: Boolean = false): Bitmap {
            val left = crop.left * source.width
            val top = crop.top * source.height
            val side = crop.width() * source.width
            val matrix = Matrix().apply {
                postTranslate(-left, -top)
                postScale(Size / side, Size / side)
                if (mirror) postScale(-1f, 1f, Size / 2f, Size / 2f)
            }
            return Bitmap.createBitmap(Size, Size, Bitmap.Config.ARGB_8888).also { out ->
                android.graphics.Canvas(out).drawBitmap(source, matrix, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            }
        }
    }
}
