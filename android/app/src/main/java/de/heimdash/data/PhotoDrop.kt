package de.heimdash.data

import de.heimdash.tr
import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import de.heimdash.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Wohin gesendete Fotos kommen. [intervals] in Sekunden, für die Diashow. */
enum class DropTarget(val id: String, @StringRes val labelRes: Int, @StringRes val hintRes: Int, val album: PhotoAlbum, val intervals: List<Int>, val defaultInterval: Int) {
    Lock("raum", R.string.pd_lock, R.string.pd_lock_hint, AmbientPhotos, listOf(30, 60, 5 * 60, 15 * 60, 60 * 60), 60),
    Face("face", R.string.pd_face, R.string.pd_face_hint, FacePhotos, listOf(8, 12, 30, 60, 5 * 60), 12),
    Wallpaper("hintergrund", R.string.pd_wallpaper, R.string.pd_wallpaper_hint, WallpaperPhotos, listOf(15 * 60, 60 * 60, 6 * 60 * 60, 24 * 60 * 60), 60 * 60),
    ;

    val label: String get() = tr(labelRes)
    val hint: String get() = tr(hintRes)

    companion object {
        fun byId(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/**
 * „Fotos senden“: Ein Handy im selben WLAN schickt Fotos ans Tablet, für Sperrbildschirm, Foto-Face oder Hintergrund.
 *
 * Echtes AirDrop geht auf Android nicht: Das iPhone findet Empfänger nur über AWDL, Apples eigenes WLAN-Protokoll,
 * und dafür gibt es auf Android keinen Treiber. Stattdessen läuft hier ein kleiner HTTP-Server im Heimnetz. Das Handy
 * scannt den QR-Code in den Einstellungen und öffnet die Upload-Seite (`assets/photodrop.html`) im Browser; ein
 * iOS-Kurzbefehl kann dieselbe Adresse aus dem Teilen-Menü aufrufen.
 *
 * Jede Anfrage braucht den geheimen Schlüssel aus dem QR-Code, sonst könnte jeder im WLAN Bilder aufs Tablet legen.
 * Der Server läuft nur, solange „Fotos empfangen“ an ist. Die Fotos bleiben auf dem Tablet.
 */
object PhotoDrop {
    private const val Tag = "PhotoDrop"
    const val Port = 8766
    private const val MaxBytes = 60L * 1024 * 1024
    private const val MaxPhotos = 300

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clients = Executors.newFixedThreadPool(4) { Thread(it, "HeimDash-PhotoDrop").apply { isDaemon = true } }
    @Volatile private var server: ServerSocket? = null
    private val counter = AtomicInteger()

    var enabled by mutableStateOf(false)
        private set

    var serving by mutableStateOf(false)
        private set

    /** z. B. „192.168.1.42:8766“, solange der Server läuft und das Tablet im WLAN ist. */
    var address by mutableStateOf<String?>(null)
        private set

    /** Zuletzt empfangen, für die Einstellungen, z. B. „3 Fotos · Hintergrund“. */
    var lastReceived by mutableStateOf<String?>(null)
        private set

    private var token by mutableStateOf("")
    private val intervals = mutableStateMapOf<DropTarget, Int>()

    /** Adresse der Upload-Seite samt Schlüssel, für den QR-Code. */
    val url: String? get() = address?.let { "http://$it/?k=$token" }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val prefs = prefs()
        token = prefs.getString(KeyToken, null) ?: newTokenValue().also { prefs.edit { putString(KeyToken, it) } }
        DropTarget.entries.forEach { t -> prefs.getInt(KeyInterval + t.id, 0).takeIf { it > 0 }?.let { intervals[t] = it } }
        enabled = prefs.getBoolean(KeyEnabled, false)
        refreshAlbums()
        if (enabled) start()
    }

    fun updateEnabled(on: Boolean) {
        enabled = on
        prefs().edit { putBoolean(KeyEnabled, on) }
        if (on) start() else stop()
    }

    /** Neuer Schlüssel: Alte QR-Codes, Lesezeichen und Kurzbefehle gehen danach nicht mehr. */
    fun renewKey() {
        token = newTokenValue()
        prefs().edit { putString(KeyToken, token) }
    }

    /** Liest die Adresse neu, etwa nach einem WLAN-Wechsel. */
    fun refreshAddress() {
        if (serving) address = localAddress()?.let { "$it:$Port" }
    }

    fun interval(target: DropTarget): Int = intervals[target] ?: target.defaultInterval

    fun setInterval(target: DropTarget, seconds: Int) {
        intervals[target] = seconds
        prefs().edit { putInt(KeyInterval + target.id, seconds) }
    }

    /** Löscht alle Fotos eines Ziels. */
    fun clear(target: DropTarget) {
        target.album.dir(app).listFiles()?.forEach { it.delete() }
        refresh(target)
    }

    fun refreshAlbums() = DropTarget.entries.forEach(::refresh)

    private fun refresh(target: DropTarget) {
        scope.launch { runCatching { target.album.refresh(app) } }
    }

    private fun prefs() = app.getSharedPreferences("photodrop", Context.MODE_PRIVATE)
    private const val KeyEnabled = "enabled"
    private const val KeyToken = "token"
    private const val KeyInterval = "interval_"

    private fun newTokenValue(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..16).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    // ------------------------------------------------------------------ Server

    private fun start() {
        if (server != null) return
        Thread({
            var own: ServerSocket? = null
            try {
                val socket = ServerSocket(Port)
                own = socket
                synchronized(this) {
                    // Schnell aus und wieder an: Ist der Server inzwischen nicht mehr gewollt, gleich wieder schließen.
                    if (!enabled) { socket.close(); return@Thread }
                    server = socket
                }
                address = localAddress()?.let { "$it:$Port" }
                serving = true
                Log.i(Tag, "Fotos empfangen unter http://${address ?: "<tablet>:$Port"}/")
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    clients.execute { serve(client) }
                }
            } catch (e: Exception) {
                Log.w(Tag, "Foto-Empfang ließ sich nicht starten", e)
            } finally {
                // Nur den eigenen Server austragen; sonst verlöre ein inzwischen neu gestarteter seine Referenz und
                // ließe sich nicht mehr schließen.
                synchronized(this) {
                    if (server === own) { server = null; serving = false }
                }
            }
        }, "HeimDash-PhotoDropServer").apply {
            isDaemon = true
            start()
        }
    }

    private fun stop() {
        synchronized(this) {
            runCatching { server?.close() }
            server = null
        }
        serving = false
        address = null
    }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun serve(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 30_000
            val input = socket.getInputStream().buffered(64 * 1024)
            val out = socket.getOutputStream()
            try {
                val request = DropHttp.readHead(input) ?: return
                handle(request, input, out)
            } catch (_: TooLarge) {
                runCatching { error(out, "413 Payload Too Large", tr(R.string.pd_too_big, MaxBytes / 1024 / 1024)) }
            } catch (e: Exception) {
                Log.w(Tag, "Anfrage fehlgeschlagen", e)
                runCatching { error(out, "400 Bad Request", tr(R.string.pd_failed, e.message)) }
            }
        }
    }

    private fun handle(request: DropRequest, input: InputStream, out: OutputStream) {
        if (request.method == "OPTIONS") {
            DropHttp.respond(out, "204 No Content", "text/plain", ByteArray(0))
            return
        }
        if (!authorized(request.query["k"])) {
            if (request.path == "/" && request.method == "GET") {
                DropHttp.respond(out, "403 Forbidden", "text/html; charset=utf-8", page())
            } else {
                error(out, "403 Forbidden", tr(R.string.pd_key_old))
            }
            return
        }
        val target = DropTarget.byId(request.query["t"])
        when (request.method to request.path) {
            "GET" to "/", "GET" to "/index.html" -> DropHttp.respond(out, "200 OK", "text/html; charset=utf-8", page())
            "GET" to "/api/state" -> DropHttp.respond(out, "200 OK", "application/json; charset=utf-8", state().toByteArray())
            "GET" to "/photo" -> photo(out, target, request.query["n"])
            "GET" to "/wallpaper" -> wallpaper(out)
            "GET" to "/inter.ttf" -> raw(out, R.font.inter, "font/ttf")
            "POST" to "/upload", "PUT" to "/upload" -> upload(request, input, out, target ?: DropTarget.Lock)
            "POST" to "/delete" -> {
                val file = target?.let { fileIn(it, request.query["n"]) }
                if (target == null || file == null || !file.delete()) return error(out, "404 Not Found", tr(R.string.pd_not_found))
                refresh(target)
                ok(out)
            }
            "POST" to "/clear" -> {
                if (target == null) return error(out, "400 Bad Request", tr(R.string.pd_no_target))
                clear(target)
                ok(out)
            }
            else -> error(out, "404 Not Found", "Unbekannt: ${request.method} ${request.path}")
        }
    }

    private fun authorized(key: String?): Boolean =
        key != null && token.isNotEmpty() && MessageDigest.isEqual(key.toByteArray(), token.toByteArray())

    private fun upload(request: DropRequest, input: InputStream, out: OutputStream, target: DropTarget) {
        val dir = target.album.dir(app).apply { mkdirs() }
        if ((dir.listFiles()?.size ?: 0) >= MaxPhotos) {
            return error(out, "507 Insufficient Storage", tr(R.string.pd_full, MaxPhotos, target.label))
        }
        // Erst unter einem Namen ohne Bildendung ablegen, damit keine Diashow eine halbe Datei liest.
        val part = File(dir, ".upload-${System.nanoTime()}.part")
        try {
            FileOutputStream(part).use { DropHttp.copyBody(request, input, it, MaxBytes) }
            val head = ByteArray(16)
            val read = part.inputStream().use { it.read(head) }
            val extension = DropHttp.sniffExtension(head.copyOf(maxOf(read, 0)))
                ?: return error(out, "415 Unsupported Media Type", tr(R.string.pd_not_photo))
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
            val name = "$stamp-${"%04d".format(counter.incrementAndGet() % 10_000)}.$extension"
            if (!part.renameTo(File(dir, name))) throw java.io.IOException("Speichern fehlgeschlagen")
            Log.i(Tag, "Foto für ${target.label} empfangen: $name")
            noteReceived(target)
            refresh(target)
            DropHttp.respond(out, "200 OK", "application/json; charset=utf-8", "{\"ok\":true,\"name\":${DropHttp.json(name)}}".toByteArray())
        } finally {
            part.delete()
        }
    }

    private var receivedTarget: DropTarget? = null
    private var receivedCount = 0
    private var receivedAt = 0L

    /** Fasst Fotos zusammen, die kurz nacheinander kommen, zu einer Meldung. */
    @Synchronized
    private fun noteReceived(target: DropTarget) {
        val now = System.currentTimeMillis()
        if (target != receivedTarget || now - receivedAt > 60_000) receivedCount = 0
        receivedTarget = target
        receivedAt = now
        receivedCount++
        lastReceived = (if (receivedCount == 1) tr(R.string.photo_one) else tr(R.string.photo_n, receivedCount)) + " · ${target.label}"
    }

    private fun fileIn(target: DropTarget, name: String?): File? {
        if (name.isNullOrEmpty() || name.contains('/') || name.contains('\\') || name.startsWith('.')) return null
        return File(target.album.dir(app), name).takeIf { it.isFile && it.extension.lowercase() in PhotoExtensions }
    }

    private fun photo(out: OutputStream, target: DropTarget?, name: String?) {
        val file = target?.let { fileIn(it, name) } ?: return error(out, "404 Not Found", tr(R.string.pd_not_found))
        send(out, file)
    }

    private fun send(out: OutputStream, file: File) {
        val type = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
        out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${file.length()}\r\nConnection: close\r\nCache-Control: private, max-age=86400\r\n\r\n".toByteArray())
        file.inputStream().use { it.copyTo(out, 64 * 1024) }
        out.flush()
    }

    /** Hintergrund für die Upload-Seite, damit sie aussieht wie HeimDash: das neueste eigene Bild, sonst das eingebaute. */
    private fun wallpaper(out: OutputStream) {
        val own = WallpaperPhotos.files.lastOrNull()?.takeIf { it.isFile }
        if (own != null) return send(out, own)
        raw(out, R.drawable.wallpaper_glass, "image/webp")
    }

    private fun raw(out: OutputStream, res: Int, type: String) {
        val bytes = app.resources.openRawResource(res).use { it.readBytes() }
        out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: private, max-age=86400\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun state(): String = DropTarget.entries.joinToString(",", "{\"targets\":[", "]}") { t ->
        val names = t.album.dir(app).listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in PhotoExtensions }
            .map { it.name }.sorted()
        "{\"id\":${DropHttp.json(t.id)},\"label\":${DropHttp.json(t.label)},\"hint\":${DropHttp.json(t.hint)}," +
            "\"photos\":${names.joinToString(",", "[", "]") { DropHttp.json(it) }}}"
    }

    private fun page(): ByteArray = app.assets.open("photodrop.html").use { it.readBytes() }

    private fun ok(out: OutputStream) = DropHttp.respond(out, "200 OK", "application/json; charset=utf-8", "{\"ok\":true}".toByteArray())

    private fun error(out: OutputStream, status: String, message: String) =
        DropHttp.respond(out, status, "application/json; charset=utf-8", "{\"ok\":false,\"error\":${DropHttp.json(message)}}".toByteArray())
}
