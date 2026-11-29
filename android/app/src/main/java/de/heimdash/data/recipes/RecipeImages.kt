package de.heimdash.data.recipes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit


/** Was es zu einem Gericht an Bildquellen gibt. */
data class ImageRequest(
    val title: String,
    /** Eigenes Foto oder schon geladenes Bild. */
    val file: String? = null,
    val url: String? = null,
    /** Rezeptseite, deren `og:image` als Bild dienen kann. */
    val sourceUrl: String? = null,
)

/** Ein gefundenes Bild und seine Datei im App-Speicher. */
data class FoodImage(val bitmap: ImageBitmap, val file: String)

/** Woher ein Bild kommen kann, in der Reihenfolge, in der [RecipeImages] sucht. */
internal enum class ImageSource { Own, Stored, Url, Page, PhotoSearch }

/**
 * Reihenfolge der Bildquellen für [request]. [lookupAllowed]: Das Netz darf gerade gefragt werden (nicht in der
 * Wartezeit nach einem Fehlschlag). Ohne Treffer bleibt der Platzhalter; KI-Bilder gibt es nicht.
 */
internal fun imagePlan(request: ImageRequest, lookupAllowed: Boolean): List<ImageSource> = buildList {
    if (request.file != null) add(ImageSource.Own)
    add(ImageSource.Stored)
    if (lookupAllowed) {
        if (request.url != null) add(ImageSource.Url)
        if (request.sourceUrl != null) add(ImageSource.Page)
        add(ImageSource.PhotoSearch)
    }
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

/** Ein Treffer der Fotosuche, noch nicht geladen. */
internal data class PhotoHit(val url: String, val width: Int, val height: Int, val title: String, val mime: String? = null)

/** Eine Suchanfrage und die Wörter, von denen ein Treffer genug im Titel tragen muss. */
internal data class PhotoQuery(val text: String, val words: List<String>)

/**
 * Suchanfragen für ein echtes Foto des Gerichts, von genau zu grob: der ganze Titel, dann die Hauptwörter
 * („Ofen-Lachs mit Zitronen-Kartoffeln“ → „Lachs Kartoffeln“), dann dieselben auf Englisch, weil die meisten
 * Fotos englisch beschriftet sind („salmon potatoes“). Ein einzelnes Wort allein wird nie gesucht; das brächte
 * zu „Lachs“ den lebenden Fisch.
 */
internal fun photoQueries(title: String): List<PhotoQuery> {
    val clean = title.replace(Regex("[\"„“”'()]"), " ").replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return emptyList()
    val parts = clean.split(Regex("\\s+(?:mit|und|an|auf|in|im|vom|von|nach|aus|dazu|&)\\s+", RegexOption.IGNORE_CASE))
    val heads = parts.mapNotNull { part -> part.split(' ').lastOrNull()?.split('-')?.lastOrNull()?.takeIf { it.length >= 3 } }.distinct()
    val out = LinkedHashMap<String, PhotoQuery>()
    fun add(text: String) {
        val words = significantWords(text)
        if (words.isNotEmpty()) out.putIfAbsent(text.lowercase(), PhotoQuery(text, words))
    }
    add(clean)
    if (heads.size >= 2) add(heads.joinToString(" "))
    val english = heads.map { FoodWords[it.lowercase()] }
    if (english.size >= 2 && english.all { it != null }) add(english.joinToString(" "))
    // Gerichte mit nur einem Hauptwort („Gulasch“, „Rotes Gemüse-Curry“): ganzer Titel ohne Bindestriche, bzw. Englisch.
    if (heads.size == 1) {
        add(clean.replace('-', ' '))
        val words = clean.replace('-', ' ').split(' ').mapNotNull { FoodWords[it.lowercase()] }
        if (words.size >= 2) add(words.joinToString(" "))
    }
    return out.values.toList()
}

/** Wörter, die etwas über das Gericht sagen (ohne Bindewörter und sehr kurze Wörter), klein geschrieben. */
internal fun significantWords(text: String): List<String> =
    text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in StopWords }.distinct()

/**
 * Passt ein Treffer? Bild als JPEG/PNG/WebP, kürzere Seite mindestens 400 px, Seitenverhältnis zwischen 0,6 und 2,
 * und der Titel trägt die Wörter der Anfrage: bei bis zu zwei Wörtern alle, sonst mindestens zwei Drittel.
 * Wörter werden am Anfang verglichen, damit „potatoes“ zu „potato“ und „Kartoffeln“ zu „Kartoffelkruste“ passt.
 */
internal fun photoFits(hit: PhotoHit, query: PhotoQuery): Boolean {
    if (!hit.url.startsWith("https://")) return false
    if (hit.mime != null && hit.mime !in setOf("image/jpeg", "image/png", "image/webp")) return false
    if (minOf(hit.width, hit.height) < 400) return false
    val ratio = hit.width.toFloat() / hit.height
    if (ratio < 0.6f || ratio > 2f) return false
    val title = hit.title.lowercase()
    val found = query.words.count { w -> title.contains(w.take(maxOf(4, w.length - 2))) }
    val needed = if (query.words.size <= 2) query.words.size else (query.words.size * 2 + 2) / 3
    return found >= needed
}

private val StopWords = setOf("mit", "und", "der", "die", "das", "dem", "den", "vom", "von", "nach", "aus", "auf", "dazu", "art", "with", "and", "the")

/** Häufige Wörter aus Gerichtstiteln auf Englisch, für die Fotosuche. Nur Hauptwörter, die allein ein Gericht tragen. */
internal val FoodWords = mapOf(
    "lachs" to "salmon", "forelle" to "trout", "fisch" to "fish", "kabeljau" to "cod", "thunfisch" to "tuna", "garnelen" to "shrimp",
    "hähnchen" to "chicken", "huhn" to "chicken", "hühnchen" to "chicken", "pute" to "turkey", "rind" to "beef", "schwein" to "pork",
    "steak" to "steak", "hackfleisch" to "minced meat", "frikadellen" to "meatballs", "bratwurst" to "bratwurst", "schnitzel" to "schnitzel",
    "kartoffeln" to "potatoes", "kartoffel" to "potato", "bratkartoffeln" to "fried potatoes", "pommes" to "fries", "püree" to "mashed potatoes",
    "reis" to "rice", "nudeln" to "pasta", "pasta" to "pasta", "spaghetti" to "spaghetti", "spätzle" to "spaetzle", "knödel" to "dumplings",
    "brot" to "bread", "salat" to "salad", "suppe" to "soup", "eintopf" to "stew", "curry" to "curry", "gemüse" to "vegetable",
    "auflauf" to "casserole", "gratin" to "gratin", "pfanne" to "stir fry", "bowl" to "bowl", "risotto" to "risotto", "lasagne" to "lasagna",
    "pizza" to "pizza", "quiche" to "quiche", "omelett" to "omelette", "pfannkuchen" to "pancakes", "linsen" to "lentils", "bohnen" to "beans",
    "kichererbsen" to "chickpeas", "tofu" to "tofu", "spinat" to "spinach", "brokkoli" to "broccoli", "blumenkohl" to "cauliflower",
    "kürbis" to "pumpkin", "pilze" to "mushrooms", "champignons" to "mushrooms", "tomaten" to "tomatoes", "zucchini" to "zucchini",
    "paprika" to "bell pepper", "süßkartoffel" to "sweet potato", "süßkartoffeln" to "sweet potatoes", "spargel" to "asparagus",
    "käse" to "cheese", "sauce" to "sauce", "soße" to "sauce", "kuchen" to "cake", "rotes" to "red", "grünes" to "green", "gelbes" to "yellow",
)

/**
 * Bilder für Rezepte, Reihenfolge siehe [imagePlan]: eigenes Foto, schon abgelegtes Bild, Bild-URL, `og:image` der
 * Quelle, Fotosuche im Netz (Wikimedia Commons, Openverse, Wikipedia-Artikelbild; alle ohne Schlüssel), sonst
 * Platzhalter. Jedes Bild wird einmal geladen und als Datei abgelegt, Schlüssel ist der Titel; so bekommt das fertige
 * Rezept dasselbe Bild wie seine Idee. Findet sich nichts, wird es nach einer Wartezeit erneut versucht ([RetryGate]).
 */
object RecipeImages {
    private lateinit var dir: File
    /**
     * Bild- und Seiten-URLs stammen von der KI, aus Webseiten oder Suchtreffern. Deshalb nur öffentliche Adressen,
     * damit nichts ins Heimnetz geht (Home Assistant, Router). Die DNS-Prüfung greift bei Namen; IP-Adressen in der URL
     * löst OkHttp aber ohne DNS auf. Darum prüft der Netzwerk-Interceptor zusätzlich die tatsächliche Gegenstelle jeder
     * Verbindung, auch nach Weiterleitungen. Ohne Proxy, damit diese Gegenstelle wirklich der Zielserver ist.
     */
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
        .dns(PublicOnlyDns).proxy(java.net.Proxy.NO_PROXY).followSslRedirects(false)
        .addNetworkInterceptor(PublicOnlyDns.Guard).build()
    private val memory = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().byteCount
    }
    /** Pro Titel nur ein Ladevorgang zur Zeit; sonst suchen Karte und Vergleich dasselbe Bild doppelt. */
    private val locks = HashMap<String, Mutex>()
    /** Ohne Treffer oder bei Fehlern nicht bei jedem Neuzeichnen erneut im Netz suchen, aber später wieder. */
    private val lookups = RetryGate(listOf(10 * MINUTE, 60 * MINUTE, 6 * 60 * MINUTE))

    fun init(context: Context) {
        dir = File(context.filesDir, "recipe-images").apply { mkdirs() }
    }

    fun file(name: String): File = File(dir, name)

    fun cached(request: ImageRequest): ImageBitmap? =
        (request.file ?: keyFile(request.title).takeIf { File(dir, it).exists() })?.let { memory.get(it) }

    suspend fun load(request: ImageRequest): FoodImage? {
        if (!::dir.isInitialized) return null
        request.file?.let { name -> decodeFile(name)?.let { return FoodImage(it, name) } }
        val key = titleKey(request.title)
        val lock = synchronized(locks) { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            val name = keyFile(request.title)
            dropGenerated(name)
            decodeFile(name)?.let { return@withLock FoodImage(it, name) }
            val plan = imagePlan(request, lookupAllowed = lookups.allowed(key))
            if (ImageSource.PhotoSearch !in plan) return@withLock null
            val bytes = request.url?.let { download(it) }
                ?: request.sourceUrl?.let { pageImage(it) }?.let { download(it) }
                ?: webPhoto(request.title)
            val bitmap = bytes?.let { store(it, name) }
            if (bitmap == null) lookups.failed(key) else lookups.succeeded(key)
            bitmap?.let { FoodImage(it, name) }
        }
    }

    /** Früher erzeugte KI-Symbolbilder verwerfen, damit stattdessen ein echtes Foto gesucht wird. */
    private suspend fun dropGenerated(name: String) = withContext(Dispatchers.IO) {
        val mark = File(dir, "$name.generated")
        if (mark.exists()) {
            File(dir, name).delete()
            mark.delete()
            memory.remove(name)
        }
    }

    /**
     * Echtes Foto des fertigen Gerichts aus dem Netz: pro Anfrage aus [photoQueries] erst Wikimedia Commons, dann
     * Openverse; zuletzt das Wikipedia-Artikelbild. Der erste Treffer, der [photoFits] erfüllt und sich als Bild mit
     * mindestens 400 px laden lässt, gewinnt.
     */
    private suspend fun webPhoto(title: String): ByteArray? {
        for (query in photoQueries(title)) {
            for (search in listOf(::commonsSearch, ::openverseSearch)) {
                val hits = search(query.text).filter { photoFits(it, query) }
                for (hit in hits.take(3)) download(hit.url, minSide = 400)?.let { return it }
            }
        }
        return wikiImage(title)?.let { download(it, minSide = 400) }
    }

    /** Dateisuche auf Wikimedia Commons (nur Rasterbilder), mit Vorschaubild in 1024 px Breite. */
    private suspend fun commonsSearch(query: String): List<PhotoHit> = withContext(Dispatchers.IO) {
        runCatching {
            val q = java.net.URLEncoder.encode("$query filetype:bitmap", "UTF-8")
            val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6" +
                "&gsrsearch=$q&gsrlimit=8&prop=imageinfo&iiprop=url|size|mime&iiurlwidth=1024"
            val json = getJson(url)
            val pages = json.optJSONObject("query")?.optJSONArray("pages") ?: return@runCatching emptyList()
            (0 until pages.length()).mapNotNull { pages.optJSONObject(it) }.sortedBy { it.optInt("index") }.mapNotNull { page ->
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                PhotoHit(
                    url = info.optString("thumburl").ifEmpty { info.optString("url") },
                    width = info.optInt("width"), height = info.optInt("height"),
                    title = page.optString("title").removePrefix("File:").substringBeforeLast('.'),
                    mime = info.optString("mime").ifEmpty { null },
                )
            }
        }.onFailure { Log.w(Tag, "Commons-Suche „$query“: ${it.message}") }.getOrDefault(emptyList())
    }

    /** Bildsuche bei Openverse (offene Fotos u. a. von Flickr), ohne Schlüssel. */
    private suspend fun openverseSearch(query: String): List<PhotoHit> = withContext(Dispatchers.IO) {
        runCatching {
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            val json = getJson("https://api.openverse.org/v1/images/?q=$q&page_size=8&category=photograph&mature=false")
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()
            (0 until results.length()).mapNotNull { results.optJSONObject(it) }.map { r ->
                PhotoHit(r.optString("url"), r.optInt("width"), r.optInt("height"), r.optString("title"))
            }
        }.onFailure { Log.w(Tag, "Openverse-Suche „$query“: ${it.message}") }.getOrDefault(emptyList())
    }

    private fun getJson(url: String): JSONObject =
        client.newCall(Request.Builder().url(url).header("User-Agent", WikiAgent).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            JSONObject(String(r.body.byteStream().upTo(512 * 1024)))
        }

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
            val bytes = File(dir, name).takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() } ?: return@withContext null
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

    /** Lädt ein Bild; `null`, wenn es keins ist oder die kürzere Seite unter [minSide] Pixeln liegt. */
    private suspend fun download(url: String, minSide: Int = 0): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            require(url.startsWith("https://"))
            val bytes = client.newCall(Request.Builder().url(url).header("User-Agent", if ("wiki" in url) WikiAgent else UserAgent).build()).execute().use { r ->
                check(r.isSuccessful)
                val type = r.header("Content-Type").orEmpty()
                check(type.isEmpty() || type.startsWith("image/"))
                r.body.byteStream().bounded(6 * 1024 * 1024)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            check(bounds.outWidth > 0 && minOf(bounds.outWidth, bounds.outHeight) >= minSide) { "kein passendes Bild" }
            bytes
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
     * Bild aus dem Wikipedia-Artikel zum Gericht, kostenlos und echt; letzter Versuch der Fotosuche. Nur wenn der Artikel wirklich das Gericht ist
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

    private fun sha(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    private const val MINUTE = 60_000L
    private const val Tag = "RecipeImages"
    private const val UserAgent = "Mozilla/5.0 (Linux; Android 15; Tablet) HeimDash"
    /** Wikimedia und Openverse möchten erkennbare Programme statt Browser-Kennungen. */
    private const val WikiAgent = "HeimDash/1.0 (Android-Tablet-App; https://github.com/f4bii98/Heim-Dash)"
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
