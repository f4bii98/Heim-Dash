package de.heimdash.ui.panels

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import de.heimdash.assistant.ai.AnswerCard
import de.heimdash.data.recipes.PublicOnlyDns
import de.heimdash.data.recipes.metaImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/**
 * Lädt das Bild einer [AnswerCard.Image]: eine direkte Bildadresse oder das Vorschaubild einer Seite (bei Wikipedia
 * über die REST-Zusammenfassung, sonst `og:image`). Nur öffentliche https-Ziele ([PublicOnlyDns]), höchstens 8 MB,
 * verkleinert auf [MaxSide] Pixel; im Speicher bleiben die letzten Bilder, damit ein erneutes Öffnen nicht neu lädt.
 */
internal object AnswerImages {
    private const val MaxSide = 1200
    private const val MaxBytes = 8 * 1024 * 1024
    private const val Agent = "HeimDash/1.0 (Android-Tablet-App)"

    private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
        .dns(PublicOnlyDns).proxy(java.net.Proxy.NO_PROXY).followSslRedirects(false)
        .addNetworkInterceptor(PublicOnlyDns.Guard).build()

    private val memory = object : LruCache<AnswerCard.Image, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: AnswerCard.Image, value: ImageBitmap) = value.asAndroidBitmap().byteCount
    }

    fun cached(card: AnswerCard.Image): ImageBitmap? = memory.get(card)

    /** Das Bild oder `null`, wenn keins zu finden ist; Fehler bleiben still, die Karte entfällt dann. */
    suspend fun load(card: AnswerCard.Image): ImageBitmap? {
        memory.get(card)?.let { return it }
        return withContext(Dispatchers.IO) {
            val candidates = buildList {
                card.imageUrl?.let(::add)
                card.pageUrl?.let { page -> wikipediaSummary(page)?.let(::add) ?: pageImage(page)?.let(::add) }
            }
            candidates.firstNotNullOfOrNull { runCatching { decode(download(it)) }.getOrNull() }
        }?.also { memory.put(card, it) }
    }

    /** Titel eines Wikipedia-Artikels aus seiner Adresse; `null` bei anderen Seiten. */
    internal fun wikipediaTitle(page: String): Pair<String, String>? = runCatching {
        val uri = URI(page)
        val host = uri.host?.lowercase() ?: return null
        if (!host.endsWith(".wikipedia.org")) return null
        val path = uri.rawPath ?: return null
        if (!path.startsWith("/wiki/")) return null
        val title = URLDecoder.decode(path.removePrefix("/wiki/"), "UTF-8").takeIf { it.isNotBlank() } ?: return null
        host.replace(".m.wikipedia.org", ".wikipedia.org") to title
    }.getOrNull()

    private fun wikipediaSummary(page: String): String? {
        val (host, title) = wikipediaTitle(page) ?: return null
        return runCatching {
            val encoded = java.net.URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
            val json = get("https://$host/api/rest_v1/page/summary/$encoded").use { r ->
                check(r.isSuccessful)
                JSONObject(String(r.body.byteStream().upTo(256 * 1024)))
            }
            (json.optJSONObject("originalimage") ?: json.optJSONObject("thumbnail"))?.optString("source")?.takeIf { it.startsWith("https://") }
        }.getOrNull()
    }

    private fun pageImage(page: String): String? = runCatching {
        val html = get(page).use { r ->
            check(r.isSuccessful)
            String(r.body.byteStream().upTo(512 * 1024))
        }
        metaImage(html)?.let { URI(page).resolve(it.replace("&amp;", "&")).toString() }?.takeIf { it.startsWith("https://") }
    }.getOrNull()

    private fun download(url: String): ByteArray = get(url).use { r ->
        check(r.isSuccessful)
        val type = r.header("Content-Type").orEmpty()
        check(type.isEmpty() || type.startsWith("image/")) { "kein Bild" }
        val bytes = r.body.byteStream().upTo(MaxBytes + 1)
        check(bytes.size <= MaxBytes) { "zu groß" }
        bytes
    }

    private fun get(url: String) = run {
        require(url.startsWith("https://"))
        client.newCall(Request.Builder().url(url).header("User-Agent", Agent).build()).execute()
    }

    private fun decode(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MaxSide) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    private fun InputStream.upTo(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
