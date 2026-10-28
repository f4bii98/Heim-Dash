package de.heimdash.ui.music

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.heimdash.R
import de.heimdash.data.ytmusic.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val artworkClient = OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).build()
private val artworkCache = android.util.LruCache<String, ImageBitmap>(24)
/** Cover von YouTube Music oder Spotify; ohne Bild (fehlt, lädt noch, Fehler) zeigt es [fallback] oder eine Note. */
@Composable
internal fun DirectArtwork(url: String?, modifier: Modifier, fallback: (@Composable () -> Unit)? = null) {
    val artwork by produceState<ImageBitmap?>(null, url) {
        value = null
        if (url != null) value = withContext(Dispatchers.IO) {
            artworkCache.get(url) ?: runCatching {
                val request = Request.Builder().url(url).build()
                val host = request.url.host
                require(request.url.isHttps && (host.endsWith(".googleusercontent.com") || host.endsWith(".ytimg.com") || host == "yt3.ggpht.com" ||
                    host.endsWith(".scdn.co") || host.endsWith(".spotifycdn.com")))
                artworkClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful)
                    val bytes = response.body.byteStream().readBounded(2 * 1024 * 1024)
                    require(bytes.size <= 2 * 1024 * 1024)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 768 || bounds.outHeight / sample > 768) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }
            }.getOrNull()?.also { artworkCache.put(url, it) }
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF292239)), contentAlignment = Alignment.Center) {
        artwork?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: fallback?.invoke()
            ?: Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.4f))
    }
}
