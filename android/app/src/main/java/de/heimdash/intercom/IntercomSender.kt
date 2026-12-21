package de.heimdash.intercom

import de.heimdash.tr
import de.heimdash.R
import android.util.Log
import de.heimdash.data.HomeAssistant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Spielt eine Durchsage auf Lautsprechern ab, über `media_player.play_media` in Home Assistant.
 *
 * Die Datei braucht eine Adresse, die jeder Lautsprecher abrufen kann:
 * 1. Bevorzugt unter „Meine Medien“ in Home Assistant hochladen und deren signierte Adresse nehmen
 *    (`media_source/resolve_media`). Braucht Admin-Rechte; die Datei wird nach [KeepMs] wieder gelöscht.
 * 2. Sonst liefert das Tablet sie selbst im Heimnetz aus ([IntercomFileServer], Port [IntercomFileServer.Port]).
 *
 * Lautsprecher mit `announce` legen die Durchsage über laufende Musik; die übrigen (auch andere HeimDash-Tablets)
 * spielen sie wie einen Titel.
 */
object IntercomSender {
    private const val Tag = "Intercom"
    private const val KeepMs = 10 * 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val FilePrefix = "heimdash-durchsage-"
    private val cleaned = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Beim Start von HeimDash: Durchsagen in „Meine Medien“ löschen, die ein früherer Lauf hochgeladen, aber wegen
     * Absturz oder Neustart nicht mehr entfernt hat (das Löschen nach [KeepMs] hängt nur an einem Timer im Speicher).
     * Wartet bis zu zehn Minuten auf die Verbindung zu Home Assistant; ohne Admin-Rechte schlägt es still fehl.
     */
    fun cleanupStale() {
        if (!cleaned.compareAndSet(false, true)) return
        scope.launch {
            repeat(20) {
                if (HomeAssistant.status == de.heimdash.data.HaStatus.Connected) {
                    runCatching { removeStale() }.onFailure { Log.i(Tag, "Alte Durchsagen nicht aufgeräumt: ${it.message}") }
                    return@launch
                }
                delay(30_000)
            }
        }
    }

    private suspend fun removeStale() {
        val result = HomeAssistant.musicRequest(
            JSONObject().put("type", "media_source/browse_media").put("media_content_id", "media-source://media_source/local/."),
        ).optJSONObject("result") ?: return
        val children = result.optJSONArray("children") ?: return
        val cutoff = System.currentTimeMillis() - KeepMs
        for (i in 0 until children.length()) {
            val id = children.optJSONObject(i)?.optString("media_content_id").orEmpty()
            val name = id.substringAfterLast('/')
            if (!name.startsWith(FilePrefix)) continue
            val created = name.removePrefix(FilePrefix).substringBefore('.').toLongOrNull() ?: continue
            if (created > cutoff) continue
            runCatching { HomeAssistant.musicRequest(JSONObject().put("type", "media_source/local_source/remove").put("media_content_id", id)) }
                .onSuccess { Log.i(Tag, "Alte Durchsage entfernt: $name") }
        }
    }

    sealed interface Result {
        data object Sent : Result
        data class Failed(val message: String) : Result
    }

    suspend fun send(wav: ByteArray, speakers: List<IntercomSpeaker>): Result {
        if (speakers.isEmpty()) return Result.Failed(tr(R.string.ics_no_speaker))
        val url = runCatching { uploaded(wav) }.onFailure { Log.i(Tag, "Hochladen nicht möglich, Tablet liefert selbst aus: ${it.message}") }.getOrNull()
            ?: IntercomFileServer.offer(wav, KeepMs)
            ?: return Result.Failed(tr(R.string.ics_no_address))
        return try {
            val (announce, plain) = speakers.partition { it.announce }
            if (announce.isNotEmpty()) play(announce.map { it.entityId }, url, announce = true)
            if (plain.isNotEmpty()) play(plain.map { it.entityId }, url, announce = false)
            Result.Sent
        } catch (e: Exception) {
            Log.w(Tag, "Durchsage nicht abgespielt", e)
            Result.Failed(tr(R.string.ics_ha_not_played))
        }
    }

    /** Lädt hoch und liefert die abspielbare, vollständige Adresse. */
    private suspend fun uploaded(wav: ByteArray): String {
        val id = HomeAssistant.uploadLocalMedia("$FilePrefix${System.currentTimeMillis()}.wav", wav, "audio/wav")
        // Später wieder entfernen; „Meine Medien“ soll sich nicht mit Durchsagen füllen.
        scope.launch {
            delay(KeepMs)
            runCatching { HomeAssistant.musicRequest(JSONObject().put("type", "media_source/local_source/remove").put("media_content_id", id)) }
        }
        val resolved = HomeAssistant.musicRequest(
            JSONObject().put("type", "media_source/resolve_media").put("media_content_id", id).put("expires", KeepMs / 1000),
        )
        val path = resolved.optJSONObject("result")?.optString("url").orEmpty()
        return HomeAssistant.absoluteUrl(path) ?: error("Keine Adresse für $id")
    }

    private suspend fun play(entityIds: List<String>, url: String, announce: Boolean) {
        val data = JSONObject().put("media_content_id", url).put("media_content_type", "music")
        if (announce) data.put("announce", true)
        data.put("extra", JSONObject().put("title", tr(R.string.ics_announcement)).put("metadata", JSONObject().put("title", tr(R.string.ics_announcement))))
        HomeAssistant.musicRequest(
            JSONObject()
                .put("type", "call_service")
                .put("domain", "media_player")
                .put("service", "play_media")
                .put("target", JSONObject().put("entity_id", JSONArray(entityIds)))
                .put("service_data", data),
        )
    }
}

/**
 * Winziger HTTP-Server, der Durchsagen für die Lautsprecher im Heimnetz bereithält, wenn Home Assistant sie nicht
 * annimmt. Nur `GET /durchsage/<zufälliges Kürzel>.wav`; jede Datei verfällt nach ihrer Frist, ohne Dateien läuft der
 * Server nicht.
 */
internal object IntercomFileServer {
    const val Port = 6056
    private const val Tag = "IntercomServer"
    private class Offer(val bytes: ByteArray, val until: Long)
    private val offers = ConcurrentHashMap<String, Offer>()
    @Volatile private var server: ServerSocket? = null

    /** Stellt [bytes] bereit und liefert die Adresse, oder `null` ohne Netzwerkadresse. */
    fun offer(bytes: ByteArray, keepMs: Long): String? {
        val host = localAddress() ?: return null
        val now = System.currentTimeMillis()
        offers.entries.removeIf { it.value.until < now }
        val token = token()
        offers[token] = Offer(bytes, now + keepMs)
        start()
        // Ohne diesen Timer lauschte der Server nach Ablauf weiter, bis zufällig die nächste Verbindung käme.
        closer.schedule(object : java.util.TimerTask() { override fun run() = closeIfIdle() }, keepMs + 1_000)
        return "http://$host:$Port/durchsage/$token.wav"
    }

    private val closer = java.util.Timer("HeimDash-IntercomCloser", true)

    @Synchronized private fun closeIfIdle() {
        offers.entries.removeIf { it.value.until < System.currentTimeMillis() }
        if (offers.isNotEmpty()) return
        runCatching { server?.close() }
        server = null
    }

    @Synchronized private fun start() {
        if (server != null) return
        val socket = runCatching { ServerSocket(Port) }.onFailure { Log.w(Tag, "Port $Port belegt", it) }.getOrNull() ?: return
        server = socket
        Thread({
            try {
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    Thread({ serve(client) }, "HeimDash-IntercomClient").apply { isDaemon = true; start() }
                    offers.entries.removeIf { it.value.until < System.currentTimeMillis() }
                    if (offers.isEmpty()) break
                }
            } finally {
                runCatching { socket.close() }
                synchronized(this) { if (server === socket) server = null }
            }
        }, "HeimDash-IntercomServer").apply { isDaemon = true; start() }
    }

    private fun serve(client: Socket) = client.use { socket ->
        runCatching {
            socket.soTimeout = 10_000
            val line = socket.getInputStream().bufferedReader().readLine().orEmpty()
            val parts = line.split(' ')
            val method = parts.getOrNull(0)
            val path = parts.getOrNull(1).orEmpty()
            val token = Regex("^/durchsage/([a-z0-9]{24})\\.wav$").find(path)?.groupValues?.get(1)
            val offer = token?.let { offers[it] }?.takeIf { it.until >= System.currentTimeMillis() }
            val out = socket.getOutputStream()
            if (offer == null || (method != "GET" && method != "HEAD")) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            } else {
                out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nContent-Length: ${offer.bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
                if (method == "GET") out.write(offer.bytes)
            }
            out.flush()
        }
    }

    private fun token(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        return (1..24).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
}
