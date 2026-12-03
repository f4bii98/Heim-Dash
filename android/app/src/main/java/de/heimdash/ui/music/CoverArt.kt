package de.heimdash.ui.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import de.heimdash.data.ytmusic.readBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.heimdash.data.HomeAssistant
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Cover-Größen: so klein wie möglich laden, damit Raster und Listen auf dem Tablet flüssig bleiben. */
internal enum class CoverSize(val px: Int) { Row(160), Grid(400), Large(900) }

/**
 * Lädt Cover von YouTube- und Spotify-CDNs, skaliert beim Dekodieren herunter und hält sie in einem
 * nach Bytes begrenzten Speicher. Die Hintergrundfarben werden einmal pro Cover berechnet.
 */
internal object CoverArt {
    private val client = OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).build()
    private val bitmaps = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().byteCount
    }
    private val palettes = LruCache<String, Pair<Color, Color>>(96)

    /**
     * Große Flächen (Media-Face, Kachel) brauchen mehr als die 544 px, die Listen von YouTube Music liefern.
     * Die Google-Bildserver liefern dasselbe Bild über die Größenangabe am Ende auch größer.
     */
    fun sharper(url: String): String {
        val host = url.substringAfter("://").substringBefore('/')
        if (!host.endsWith(".googleusercontent.com") && !host.endsWith(".ggpht.com")) return url
        return url
            .replace(Regex("""=w\d+-h\d+([^/?#]*)$""")) { "=w1200-h1200${it.groupValues[1]}" }
            .replace(Regex("""=s\d+([^/?#]*)$""")) { "=s1200${it.groupValues[1]}" }
    }

    fun cached(url: String, size: CoverSize): ImageBitmap? = bitmaps.get("${size.px}|$url")

    suspend fun load(url: String, size: CoverSize): ImageBitmap? {
        cached(url, size)?.let { return it }
        // Music Assistant: Cover über den Bild-Proxy von Home Assistant.
        if (url.startsWith("/")) return HomeAssistant.musicArtwork(url)?.also { bitmaps.put("${size.px}|$url", it) }
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).build()
                require(trustedArtwork(request.url))
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful)
                    val bytes = response.body.byteStream().readBounded(2 * 1024 * 1024)
                    require(bytes.size <= 2 * 1024 * 1024)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= size.px && bounds.outHeight / (sample * 2) >= size.px) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }
            }.getOrNull()?.also { bitmaps.put("${size.px}|$url", it) }
        }
    }

    /** Oben und unten des Hintergrunds; ohne Cover die Farben des Ersatz-Covers, abgedunkelt. */
    suspend fun palette(url: String?, seed: String): Pair<Color, Color> {
        if (url == null) return fallback(seed)
        palettes.get(url)?.let { return it }
        val bitmap = load(url, CoverSize.Large) ?: return fallback(seed)
        return withContext(Dispatchers.Default) {
            val small = Bitmap.createScaledBitmap(bitmap.asAndroidBitmap(), 24, 24, true)
            val pixels = IntArray(24 * 24).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) }
            if (small !== bitmap.asAndroidBitmap()) small.recycle()
            val (top, bottom) = CoverColors.background(pixels)
            (Color(top) to Color(bottom)).also { palettes.put(url, it) }
        }
    }

    fun fallback(seed: String): Pair<Color, Color> {
        val (light, dark) = placeholderColors(seed)
        fun calm(c: Color, value: Float) = Color(CoverColors.tone(floatArrayOf(c.red, c.green, c.blue), value, 0.6f))
        return calm(light, 0.46f) to calm(dark, 0.2f)
    }
}

/**
 * Woher Cover geladen werden dürfen: die CDNs von YouTube (auch die Mix-Bilder auf gstatic/ggpht), Spotify und Apple Music, dazu der Bild-Proxy von
 * Music Assistant auf dem Rechner von Home Assistant.
 */
internal fun trustedArtwork(url: HttpUrl): Boolean {
    val host = url.host
    if (url.isHttps && (host.endsWith(".googleusercontent.com") || host.endsWith(".ytimg.com") || host.endsWith(".ggpht.com") || host == "www.gstatic.com" ||
            host.endsWith(".scdn.co") || host.endsWith(".spotifycdn.com") || host.endsWith(".mzstatic.com"))) return true
    val home = HomeAssistant.credentials?.url?.toHttpUrlOrNull() ?: return false
    return host == home.host && url.encodedPath == "/imageproxy"
}

/** Cover mit weichem Einblenden; ohne Bild oder beim Laden das [ArtworkPlaceholder]. Die Rundung gibt der Aufrufer vor. */
@Composable
internal fun Cover(url: String?, seed: String, size: CoverSize, modifier: Modifier = Modifier) {
    val bitmap by produceState(url?.let { CoverArt.cached(it, size) }, url, size) {
        value = url?.let { CoverArt.cached(it, size) ?: CoverArt.load(it, size) }
    }
    Box(modifier) {
        Crossfade(bitmap, animationSpec = tween(220), label = "cover") { image ->
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else ArtworkPlaceholder(seed, Modifier.fillMaxSize())
        }
    }
}
