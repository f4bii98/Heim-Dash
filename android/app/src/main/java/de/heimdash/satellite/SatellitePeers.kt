package de.heimdash.satellite

import android.os.SystemClock
import android.util.Log
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Wer sich mit dem Satelliten verbinden darf. Das ESPHome-Protokoll hat hier keine Verschlüsselung und keinen
 * Schlüssel; wer verbunden ist, kann das Mikrofon öffnen (`start_conversation`). Deshalb nur der Rechner, auf dem
 * Home Assistant läuft: die Adressen, zu denen der Host aus der HA-Adresse in HeimDash auflöst, dazu die
 * `internal_url` aus der HA-Konfiguration (falls HeimDash über eine externe Adresse oder einen Proxy verbunden ist).
 * Loopback ist immer erlaubt. Ohne bekannte HA-Adresse wird alles andere abgelehnt.
 *
 * Alle Aufrufe blockieren (DNS, kurze HA-Anfrage) und laufen deshalb nur auf dem Annahme-Thread, nie auf Main.
 */
internal object SatellitePeers {
    private const val Tag = "SatellitePeers"
    /** So lange gilt eine Auflösung, solange die Peers passen. */
    private const val CacheMs = 10 * 60_000L
    /** Passt ein Peer nicht, wird frühestens nach dieser Zeit neu aufgelöst (HA kann eine neue IP haben). */
    private const val RetryMs = 30_000L

    private class Entry(val key: String, val addresses: Set<InetAddress>, val at: Long)

    @Volatile private var cache: Entry? = null

    fun allowed(peer: InetAddress?): Boolean {
        peer ?: return false
        if (peer.isLoopbackAddress) return true
        val url = HomeAssistant.credentials?.url ?: return false
        val now = SystemClock.elapsedRealtime()
        val current = cache?.takeIf { it.key == url && now - it.at < CacheMs }
        if (current != null && matches(current.addresses, peer)) return true
        if (current != null && now - current.at < RetryMs) return false
        val fresh = Entry(url, resolve(url), now)
        cache = fresh
        Log.i(Tag, "Home Assistant unter ${fresh.addresses.joinToString { it.hostAddress.orEmpty() }}")
        return matches(fresh.addresses, peer)
    }

    private fun matches(addresses: Set<InetAddress>, peer: InetAddress): Boolean {
        val p = normalize(peer)
        return addresses.any { normalize(it) == p }
    }

    /** IPv4 in IPv6 (`::ffff:a.b.c.d`) wie IPv4 behandeln; Zonen-IDs bei link-local ignorieren. */
    private fun normalize(address: InetAddress): String {
        val bytes = address.address
        if (address is Inet6Address && bytes.size == 16 && (0 until 10).all { bytes[it] == 0.toByte() } &&
            bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
        ) return InetAddress.getByAddress(bytes.copyOfRange(12, 16)).hostAddress.orEmpty()
        return InetAddress.getByAddress(bytes).hostAddress.orEmpty()
    }

    private fun resolve(url: String): Set<InetAddress> {
        val hosts = listOfNotNull(url.toHttpUrlOrNull()?.host, internalHost()).distinct()
        return hosts.flatMapTo(HashSet()) { host ->
            runCatching { InetAddress.getAllByName(host).toList() }
                .onFailure { Log.w(Tag, "$host nicht auflösbar: ${it.message}") }
                .getOrDefault(emptyList())
        }
    }

    /** Host der `internal_url` aus `get_config`, solange HA verbunden ist; sonst `null`. */
    private fun internalHost(): String? {
        if (HomeAssistant.status != HaStatus.Connected) return null
        return runCatching {
            runBlocking {
                withTimeoutOrNull(3_000) { HomeAssistant.musicRequest(JSONObject().put("type", "get_config")) }
            }?.optJSONObject("result")?.optString("internal_url")?.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()?.host
        }.getOrNull()
    }
}
