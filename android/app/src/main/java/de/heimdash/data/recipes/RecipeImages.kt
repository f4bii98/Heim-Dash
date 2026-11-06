package de.heimdash.data.recipes

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import de.heimdash.assistant.intent.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Wann HeimDash Symbolbilder erzeugt (kostet bei OpenAI etwa einen Cent pro Bild). */
enum class ImageMode(val label: String) {
    Off("Nie"),
    Chosen("Für gewählte Rezepte"),
    All("Auch für Ideen"),
}

/** Was es zu einem Gericht an Bildquellen gibt. */
data class ImageRequest(
    val title: String,
    /** Eigenes Foto oder schon geladenes Bild. */
    val file: String? = null,
    val url: String? = null,
    /** Rezeptseite, deren `og:image` als Bild dienen kann. */
    val sourceUrl: String? = null,
    val prompt: String? = null,
    /** Darf ein Symbolbild erzeugt werden? */
    val generate: Boolean = false,
)

/** Ein gefundenes Bild; [generated] heißt Symbolbild. */
data class FoodImage(val bitmap: ImageBitmap, val file: String, val generated: Boolean)

/** Woher ein Bild kommen kann, in der Reihenfolge, in der [RecipeImages] sucht. */
internal enum class ImageSource { Own, Bundled, Stored, Url, Page, Wiki, Generated }

/**
 * Reihenfolge der Bildquellen für [request]. [bundled]: Die App bringt ein eigenes Bild mit (Beispielrezepte).
 * [lookupAllowed]: Die freien Quellen im Netz dürfen gerade gefragt werden. [canGenerate]: Ein Bildanbieter ist da
 * und die Wartezeit nach einem Fehler vorbei.
 */
internal fun imagePlan(request: ImageRequest, bundled: Boolean, lookupAllowed: Boolean, canGenerate: Boolean): List<ImageSource> = buildList {
    if (request.file != null) add(ImageSource.Own)
    if (bundled) add(ImageSource.Bundled)
    add(ImageSource.Stored)
    if (lookupAllowed) {
        if (request.url != null) add(ImageSource.Url)
        if (request.sourceUrl != null) add(ImageSource.Page)
        add(ImageSource.Wiki)
    }
    if (request.generate && canGenerate) add(ImageSource.Generated)
}

/**
 * Merkt sich Fehlschläge pro Schlüssel und sperrt danach für eine wachsende Wartezeit aus [delays], nie für immer.
 * Ein Erfolg setzt alles zurück.
 */
internal class RetryGate(private val delays: List<Long>, private val now: () -> Long = System::currentTimeMillis) {
    private class Failure(val count: Int, val retryAt: Long)
    private val failures = HashMap<String, Failure>()

    @Synchronized fun allowed(key: String): Boolean = failures[key]?.let { now() >= it.retryAt } ?: true

    @Synchronized fun failed(key: String) {
        val count = (failures[key]?.count ?: 0) + 1
        failures[key] = Failure(count, now() + delays[minOf(count, delays.size) - 1])
    }

    @Synchronized fun succeeded(key: String) {
        failures.remove(key)
    }
}

/**
 * Bilder für Rezepte, Reihenfolge siehe [imagePlan]: eigenes Foto, mitgeliefertes Bild, schon abgelegtes Bild, Bild aus
 * dem Netz, `og:image` der Quelle, Wikipedia, erzeugtes Symbolbild. Alles wird einmal heruntergeladen bzw. erzeugt und
 * als Datei abgelegt, Schlüssel ist der Titel; so bekommt das fertige Rezept dasselbe Bild wie seine Idee. Findet sich
 * nichts, wird es nach einer Wartezeit erneut versucht ([RetryGate]).
 */
object RecipeImages {
    private lateinit var dir: File
    private var assets: AssetManager? = null
    private var openAiKey: () -> String? = { null }
    /**
     * Bild- und Seiten-URLs stammen von der KI oder aus Webseiten. Deshalb nur öffentliche Adressen, damit nichts
     * ins Heimnetz geht (Home Assistant, Router). Die DNS-Prüfung greift bei Namen; IP-Adressen in der URL löst OkHttp
     * aber ohne DNS auf. Darum prüft der Netzwerk-Interceptor zusätzlich die tatsächliche Gegenstelle jeder Verbindung,
     * auch nach Weiterleitungen. Ohne Proxy, damit diese Gegenstelle wirklich der Zielserver ist.
     */
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
        .dns(PublicOnlyDns).proxy(java.net.Proxy.NO_PROXY).followSslRedirects(false)
        .addNetworkInterceptor(PublicOnlyDns.Guard).build()
    private val imageClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
    private val memory = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().byteCount
    }
    /** Pro Titel nur ein Ladevorgang zur Zeit; sonst erzeugen Karte und Vergleich dasselbe Bild doppelt. */
    private val locks = HashMap<String, Mutex>()
    /** Freie Quellen ohne Treffer: nicht bei jedem Neuzeichnen erneut im Netz suchen, aber später wieder. */
    private val lookups = RetryGate(listOf(10 * MINUTE, 60 * MINUTE, 6 * 60 * MINUTE))
    /** Fehlgeschlagenes Erzeugen (Netz, Kontingent, abgelehnt): nach einer Wartezeit erneut, nicht für immer gesperrt. */
    private val generation = RetryGate(listOf(5 * MINUTE, 30 * MINUTE, 2 * 60 * MINUTE, 12 * 60 * MINUTE))

    fun init(context: Context, openAiKey: () -> String?) {
        dir = File(context.filesDir, "recipe-images").apply { mkdirs() }
        assets = context.assets
        this.openAiKey = openAiKey
    }

    fun file(name: String): File = File(dir, name)

    fun cached(request: ImageRequest): ImageBitmap? =
        (request.file ?: bundled(request.title) ?: keyFile(request.title).takeIf { File(dir, it).exists() })?.let { memory.get(it) }

    /** Mitgeliefertes Bild zum Titel als Dateiname mit [AssetPrefix], sonst `null`. */
    private fun bundled(title: String): String? = bundledImages[titleKey(title)]?.let { AssetPrefix + it }
    private val bundledImages by lazy { SampleRecipes.images.mapKeys { titleKey(it.key) } }

    /** Gibt es gerade einen Bildanbieter? Ohne Schlüssel gilt das nicht als Fehler; mit Schlüssel geht es sofort los. */
    private fun canGenerate(): Boolean = !openAiKey().isNullOrBlank()

    suspend fun load(request: ImageRequest): FoodImage? {
        if (!::dir.isInitialized) return null
        request.file?.let { name -> decodeFile(name)?.let { return FoodImage(it, name, false) } }
        bundled(request.title)?.let { name -> decodeFile(name)?.let { return FoodImage(it, name, false) } }
        val key = titleKey(request.title)
        val lock = synchronized(locks) { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            val name = keyFile(request.title)
            val generatedMark = File(dir, "$name.generated")
            decodeFile(name)?.let { return@withLock FoodImage(it, name, generatedMark.exists()) }
            val plan = imagePlan(request, bundled = false, lookupAllowed = lookups.allowed(key), canGenerate = canGenerate() && generation.allowed(key))
            var bytes: ByteArray? = null
            if (ImageSource.Wiki in plan) {
                bytes = request.url?.let { download(it) }
                    ?: request.sourceUrl?.let { pageImage(it) }?.let { download(it) }
                    ?: wikiImage(request.title)?.let { download(it) }
                if (bytes == null) lookups.failed(key) else lookups.succeeded(key)
            }
            var generated = false
            if (bytes == null && ImageSource.Generated in plan) {
                bytes = generate(request)
                if (bytes == null) generation.failed(key) else generation.succeeded(key)
                generated = bytes != null
            }
            val bitmap = bytes?.let { store(it, name) } ?: return@withLock null
            if (generated) generatedMark.writeText("1")
            FoodImage(bitmap, name, generated)
        }
    }

    /** Eigenes Foto ablegen; liefert den Dateinamen. */
    suspend fun savePhoto(bitmap: Bitmap, title: String): String? = withContext(Dispatchers.IO) {
        val name = "photo-${sha(title + System.currentTimeMillis())}.jpg"
        runCatching {
            File(dir, name).outputStream().use { scaled(bitmap, 1400).compress(Bitmap.CompressFormat.JPEG, 88, it) }
            memory.remove(name)
            name
        }.getOrNull()
    }

    private fun titleKey(title: String) = Normalizer.fold(title.lowercase()).filter { it.isLetterOrDigit() }
    private fun keyFile(title: String) = "t-${sha(titleKey(title))}.jpg"

    private suspend fun decodeFile(name: String): ImageBitmap? {
        memory.get(name)?.let { return it }
        return withContext(Dispatchers.IO) {
            val bytes = if (name.startsWith(AssetPrefix)) {
                runCatching { assets?.open(name.removePrefix(AssetPrefix))?.use { it.readBytes() } }.getOrNull()
            } else {
                File(dir, name).takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
            } ?: return@withContext null
            runCatching { decode(bytes, 1100) }.getOrNull()?.also { memory.put(name, it) }
        }
    }

    private suspend fun store(bytes: ByteArray, name: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decode(bytes, 1100) ?: return@runCatching null
            File(dir, name).outputStream().use { bitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 86, it) }
            memory.put(name, bitmap)
            bitmap
        }.getOrNull()
    }

    private fun decode(bytes: ByteArray, maxSide: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    private fun scaled(bitmap: Bitmap, maxSide: Int): Bitmap {
        val side = maxOf(bitmap.width, bitmap.height)
        if (side <= maxSide) return bitmap
        val f = maxSide.toFloat() / side
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).toInt(), (bitmap.height * f).toInt(), true)
    }

    private suspend fun download(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            require(url.startsWith("https://"))
            client.newCall(Request.Builder().url(url).header("User-Agent", UserAgent).build()).execute().use { r ->
                check(r.isSuccessful)
                val type = r.header("Content-Type").orEmpty()
                check(type.isEmpty() || type.startsWith("image/"))
                r.body.byteStream().bounded(6 * 1024 * 1024)
            }
        }.getOrNull()
    }

    /** `og:image` bzw. `twitter:image` einer Rezeptseite. */
    private suspend fun pageImage(page: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            require(page.startsWith("https://"))
            val html = client.newCall(Request.Builder().url(page).header("User-Agent", UserAgent).build()).execute().use { r ->
                check(r.isSuccessful)
                // Die Meta-Angaben stehen im Kopf; der Rest der Seite wird nicht gebraucht.
                String(r.body.byteStream().upTo(512 * 1024))
            }
            metaImage(html)?.let { java.net.URI(page).resolve(it.replace("&amp;", "&")).toString() }?.takeIf { it.startsWith("https://") }
        }.getOrNull()
    }

    /**
     * Bild aus dem Wikipedia-Artikel zum Gericht, kostenlos und echt. Nur wenn der Artikel wirklich das Gericht ist
     * ([wikiMatches]); sonst käme zu „Ofen-Lachs mit Kartoffeln“ ein Foto von einem lebenden Lachs.
     */
    private suspend fun wikiImage(title: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val q = java.net.URLEncoder.encode(title, "UTF-8")
            val url = "https://de.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrsearch=$q" +
                "&gsrlimit=3&prop=pageimages&piprop=thumbnail&pithumbsize=1000"
            val json = client.newCall(Request.Builder().url(url).header("User-Agent", WikiAgent).build()).execute().use { r ->
                check(r.isSuccessful)
                JSONObject(String(r.body.byteStream().upTo(256 * 1024)))
            }
            val pages = json.optJSONObject("query")?.optJSONArray("pages") ?: return@runCatching null
            val dish = titleKey(title)
            (0 until pages.length()).mapNotNull { pages.optJSONObject(it) }.sortedBy { it.optInt("index") }.firstNotNullOfOrNull { page ->
                page.optJSONObject("thumbnail")?.optString("source")
                    ?.takeIf { it.startsWith("https://") && !it.contains(".svg") && wikiMatches(dish, titleKey(page.optString("title"))) }
            }
        }.getOrNull()
    }

    /** Erzeugt ein Symbolbild über die OpenAI-Bild-API; `null` ohne Schlüssel oder bei Fehlern (die ins Log gehen). */
    private suspend fun generate(request: ImageRequest): ByteArray? = withContext(Dispatchers.IO) {
        val key = openAiKey()?.takeIf { it.isNotBlank() } ?: return@withContext null
        val prompt = "Appetizing food photograph of the dish \"${request.title}\"" +
            (request.prompt?.let { ": $it" } ?: "") +
            ". Served on a plate, soft natural window light, shallow depth of field, home kitchen table, no text, no people."
        runCatching {
            val body = JSONObject().put("model", "gpt-image-1").put("prompt", prompt).put("size", "1024x1024").put("quality", "low").put("n", 1)
            imageClient.newCall(
                Request.Builder().url("https://api.openai.com/v1/images/generations").header("Authorization", "Bearer $key")
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
            ).execute().use { r ->
                val text = r.body.string()
                // Fehlermeldung von OpenAI (z. B. Organisation nicht verifiziert, Kontingent aufgebraucht) fürs Log.
                check(r.isSuccessful) { "HTTP ${r.code}: ${runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrDefault(text.take(200))}" }
                val data = JSONObject(text).getJSONArray("data").getJSONObject(0)
                Base64.decode(data.getString("b64_json"), Base64.DEFAULT)
            }
        }.onFailure { Log.w(Tag, "Symbolbild für „${request.title}“ fehlgeschlagen: ${it.message}") }.getOrNull()
    }

    private fun sha(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    /** Dateinamen mit diesem Präfix liegen in den App-Assets, nicht im App-Speicher. */
    private const val AssetPrefix = "asset:"
    private const val MINUTE = 60_000L
    private const val Tag = "RecipeImages"
    private const val UserAgent = "Mozilla/5.0 (Linux; Android 15; Tablet) HeimDash"
    /** Wikimedia möchte erkennbare Programme statt Browser-Kennungen. */
    private const val WikiAgent = "HeimDash/1.0 (Android-Tablet-App; https://github.com/f4bii98/Home-Dash)"
}

/**
 * Passt ein Wikipedia-Artikel zum Gericht? Beide als gefaltete Schlüssel ohne Leerzeichen. Gleich, oder einer
 * enthält den anderen und deckt mindestens 60 % davon ab: „spaghettibolognese“ passt zu „spaghettibolognesesauce“, „lachs“
 * aber nicht zu „ofenlachsmitzitronenkartoffeln“.
 */
internal fun wikiMatches(dish: String, article: String): Boolean {
    if (dish.length < 4 || article.length < 4) return false
    if (dish == article) return true
    if (!dish.contains(article) && !article.contains(dish)) return false
    return minOf(dish.length, article.length).toFloat() / maxOf(dish.length, article.length) >= 0.6f
}

/** Löst nur zu öffentlichen Adressen auf; private, lokale und Link-Local-Bereiche gelten als nicht vorhanden. */
internal object PublicOnlyDns : okhttp3.Dns {
    override fun lookup(hostname: String): List<java.net.InetAddress> {
        val host = hostname.lowercase()
        if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") || host.endsWith(".internal"))
            throw java.net.UnknownHostException("Nur öffentliche Adressen")
        val addresses = okhttp3.Dns.SYSTEM.lookup(hostname)
        if (addresses.isEmpty() || addresses.any { !isPublic(it) }) throw java.net.UnknownHostException("Nur öffentliche Adressen")
        return addresses
    }

    /** Bricht jede Verbindung ab, deren Gegenstelle keine öffentliche Adresse ist, auch bei IP-Adressen in der URL. */
    val Guard = okhttp3.Interceptor { chain ->
        val address = chain.connection()?.route()?.socketAddress?.address
        if (address == null || !isPublic(address)) throw java.io.IOException("Nur öffentliche Adressen")
        chain.proceed(chain.request())
    }

    fun isPublic(a: java.net.InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) return false
        val b = a.address
        if (b.size == 4) {
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            if (first == 100 && second in 64..127) return false // CGNAT
            if (first == 0 || first >= 240) return false
        } else if (b.size == 16) {
            if ((b[0].toInt() and 0xFE) == 0xFC) return false // ULA fc00::/7
            // IPv4-gemappte Adressen wie ::ffff:192.168.1.1
            if (b.take(10).all { it.toInt() == 0 } && b[10].toInt() == -1 && b[11].toInt() == -1)
                return isPublic(java.net.InetAddress.getByAddress(b.copyOfRange(12, 16)))
        }
        return true
    }
}

/** Bild-URL aus den Meta-Angaben einer HTML-Seite. */
internal fun metaImage(html: String): String? {
    val patterns = listOf(
        Regex("""<meta[^>]+(?:property|name)\s*=\s*["'](?:og:image(?::secure_url)?|twitter:image)["'][^>]*content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
        Regex("""<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]*(?:property|name)\s*=\s*["'](?:og:image(?::secure_url)?|twitter:image)["']""", RegexOption.IGNORE_CASE),
    )
    return patterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1)?.trim() }?.takeIf { it.isNotEmpty() }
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

private fun InputStream.bounded(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        check(out.size() <= limit) { "zu groß" }
    }
    return out.toByteArray()
}
