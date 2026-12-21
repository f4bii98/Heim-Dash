package de.heimdash.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

/** Ein laufender oder pausierter Plex-Stream, gelesen aus einer `media_player.plex_*`-Entität von Home Assistant. */
data class PlexStream(val user: String, val title: String, val device: String, val playing: Boolean)

/** Ergebnis der Erreichbarkeitsprüfung: [millis] ist die Dauer des Verbindungsaufbaus, null heißt nicht erreichbar. */
data class Reachability(val millis: Long?) {
    val reachable get() = millis != null
}

object ServerStatus {
    /** Standardport von Plex, wenn die Adresse keinen nennt. */
    const val PlexPort = 32400

    /** Entitäten aus Home Assistant in Streams umwandeln; nur Plex-Player, die gerade spielen oder pausiert sind. */
    fun streams(players: List<JSONObject>): List<PlexStream> = players.mapNotNull { e ->
        val id = e.optString("entity_id")
        val state = e.optString("state")
        if (!id.startsWith("media_player.plex") || (state != "playing" && state != "paused")) return@mapNotNull null
        val attrs = e.optJSONObject("attributes") ?: JSONObject()
        val show = attrs.optString("media_series_title").takeIf { it.isNotBlank() }
        val title = attrs.optString("media_title").ifBlank { return@mapNotNull null }
        PlexStream(
            user = attrs.optString("username").ifBlank { attrs.optString("session_username") },
            title = if (show != null) "$show – $title" else title,
            device = attrs.optString("friendly_name").removePrefix("Plex (").removeSuffix(")"),
            playing = state == "playing",
        )
    }.sortedWith(compareByDescending<PlexStream> { it.playing }.thenBy { it.user })

    /** Zerlegt „host“, „host:port“ oder eine URL in Host und Port; null bei leerer oder unbrauchbarer Eingabe. */
    fun parseAddress(raw: String): Pair<String, Int>? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val https = text.startsWith("https://")
        val rest = text.removePrefix("https://").removePrefix("http://").substringBefore('/')
        val host = rest.substringBeforeLast(':', rest).takeIf { it.isNotBlank() } ?: return null
        val explicit = if (':' in rest) rest.substringAfterLast(':').toIntOrNull() else null
        if (':' in rest && explicit == null) return null
        val port = explicit ?: when {
            https -> 443
            text.startsWith("http://") -> 80
            else -> PlexPort
        }
        return host to port
    }

    /** Baut eine TCP-Verbindung zu [address] auf. Kein ICMP-Ping, der geht auf Android nicht zuverlässig. */
    suspend fun check(address: String, timeoutMs: Int = 4_000): Reachability {
        val (host, port) = parseAddress(address) ?: return Reachability(null)
        return withContext(Dispatchers.IO) {
            val start = System.nanoTime()
            val ok = runCatching { Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) } }.isSuccess
            Reachability(if (ok) (System.nanoTime() - start) / 1_000_000 else null)
        }
    }
}
