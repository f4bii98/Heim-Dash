package de.heimdash.data.spotify

import de.heimdash.ui.AppText
import de.heimdash.R
import android.net.Uri
import android.util.Base64
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.data.ytmusic.MusicPage
import de.heimdash.data.ytmusic.readBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** Deliberately not a data class: its toString must never expose tokens. */
class SpotifyAccount(val clientId: String, val accessToken: String, val refreshToken: String, val expiresAt: Long, val name: String, val userId: String) {
    fun toJson(): String = JSONObject().put("clientId", clientId).put("access", accessToken).put("refresh", refreshToken)
        .put("expires", expiresAt).put("name", name).put("user", userId).toString()
    fun copy(accessToken: String, refreshToken: String, expiresAt: Long) = SpotifyAccount(clientId, accessToken, refreshToken, expiresAt, name, userId)
    companion object {
        fun fromJson(value: String) = JSONObject(value).run {
            SpotifyAccount(getString("clientId"), getString("access"), getString("refresh"), getLong("expires"), getString("name"), optString("user"))
        }
    }
}

/** A Web API answer that is not 2xx; [reason] is Spotify's machine-readable code where present, e.g. NO_ACTIVE_DEVICE. */
class SpotifyException(val status: Int, val reason: String?) : Exception("Spotify HTTP $status ${reason.orEmpty()}")

/** Authorization Code with PKCE: no client secret on the tablet, the user signs in on Spotify's own pages. */
object SpotifyAuth {
    const val REDIRECT_URI = "de.heimdash://spotify-callback"
    private const val SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing " +
        "user-library-read user-read-recently-played playlist-read-private playlist-read-collaborative"

    class PendingLogin(val url: String, val verifier: String, val state: String)

    fun begin(clientId: String): PendingLogin {
        val verifier = random(64)
        val state = random(16)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .build().toString()
        return PendingLogin(url, verifier, state)
    }

    /** Spotify's own sign-in and consent pages, plus the identity providers it links to. */
    fun allowedLoginUrl(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443)) return false
        val host = uri.host ?: return false
        return host == "accounts.spotify.com" || host == "www.spotify.com" || host == "challenge.spotify.com" || host == "spotify.com" ||
            host == "accounts.google.com" || host == "appleid.apple.com" || host == "www.facebook.com" || host == "m.facebook.com"
    }

    internal fun random(bytes: Int): String {
        val data = ByteArray(bytes).also(SecureRandom()::nextBytes)
        return Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}

/**
 * Local Web API client. Library and search come from the API; audio plays via Spotify Connect on a device the
 * account already knows: the Spotify app on this tablet, an Echo or any other speaker. Playback requires Premium.
 */
class SpotifyClient(account: SpotifyAccount, private val onRefreshed: (SpotifyAccount) -> Unit) {
    var account: SpotifyAccount = account
        private set
    private val refreshLock = Mutex()

    suspend fun me(): JSONObject = request("GET", "/me")

    suspend fun browse(id: String, continuation: String? = null): MusicPage {
        if (continuation != null) {
            val page = request("GET", continuation)
            return when {
                id == LIKED -> tracksPage(page) { it.optJSONObject("track") }
                id == ALBUMS -> page(page) { it.optJSONObject("album")?.let(::entry) }
                id == RECENT -> tracksPage(page) { it.optJSONObject("track") }
                id == NEW_RELEASES -> page(page.optJSONObject("albums") ?: page, ::entry)
                id == SHOWS -> page(page) { entry(it.optJSONObject("show")) }
                id.startsWith("spotify:playlist:") -> tracksPage(page) { it.optJSONObject("item") ?: it.optJSONObject("track") }
                id.startsWith("spotify:album:") -> albumTracks(page, null)
                else -> page(page, ::entry)
            }
        }
        return when {
            id == PLAYLISTS -> page(request("GET", "/me/playlists?limit=50"), ::entry)
            id == LIKED -> tracksPage(request("GET", "/me/tracks?limit=50")) { it.optJSONObject("track") }
            id == ALBUMS -> page(request("GET", "/me/albums?limit=50")) { it.optJSONObject("album")?.let(::entry) }
            // Recently played has cursor pages; the first 50 are enough for a quick pick.
            id == RECENT -> tracksPage(request("GET", "/me/player/recently-played?limit=50")) { it.optJSONObject("track") }.copy(continuation = null)
            id == NEW_RELEASES -> page(request("GET", "/browse/new-releases?limit=50").optJSONObject("albums") ?: JSONObject(), ::entry)
            id == SHOWS -> page(request("GET", "/me/shows?limit=50")) { entry(it.optJSONObject("show")) }
            id.startsWith("spotify:playlist:") -> try {
                tracksPage(request("GET", "/playlists/${id.substringAfterLast(':')}/items?limit=50")) { it.optJSONObject("item") ?: it.optJSONObject("track") }
            } catch (e: SpotifyException) {
                // Since 2026 only owned or collaborative playlists list their titles. Playing the playlist still works.
                if (e.status == 403 || e.status == 404) MusicPage(emptyList()) else throw e
            }
            id.startsWith("spotify:album:") -> request("GET", "/albums/${id.substringAfterLast(':')}").let { album ->
                albumTracks(album.optJSONObject("tracks") ?: JSONObject(), image(album), album)
            }
            id.startsWith("spotify:artist:") -> page(request("GET", "/artists/${id.substringAfterLast(':')}/albums?include_groups=album,single&limit=50"), ::entry)
            else -> MusicPage(emptyList())
        }
    }

    /** Search returns at most 10 per type since 2026; the continuation is the next offset. */
    suspend fun search(query: String, continuation: String? = null): MusicPage {
        val offset = continuation?.toIntOrNull() ?: 0
        val root = request("GET", "/search?type=track,artist,album,playlist&limit=10&offset=$offset&q=" + Uri.encode(query))
        val entries = listOf("tracks", "artists", "albums", "playlists").flatMap { type ->
            root.optJSONObject(type)?.optJSONArray("items").objects().mapNotNull(::entry)
        }
        val more = listOf("tracks", "artists", "albums", "playlists").any { root.optJSONObject(it)?.optString("next")?.takeIf { n -> n.isNotBlank() && n != "null" } != null }
        return MusicPage(entries, if (more && offset < 90) (offset + 10).toString() else null)
    }

    suspend fun player(): JSONObject? = request("GET", "/me/player?additional_types=track").takeIf { it.length() > 0 }
    suspend fun devices(): List<SpotifyDevice> = request("GET", "/me/player/devices").optJSONArray("devices").objects().mapNotNull { d ->
        val id = d.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
        SpotifyDevice(id, d.optString("name"), d.optString("type"), d.optBoolean("is_active"), d.optInt("volume_percent", -1).takeIf { it >= 0 }, d.optBoolean("supports_volume", true))
    }
    suspend fun queue(): List<MusicEntry> = request("GET", "/me/player/queue").optJSONArray("queue").objects().mapNotNull(::entry)

    suspend fun play(deviceId: String?, contextUri: String?, uris: List<String>?, offsetUri: String?) {
        val body = JSONObject()
        if (contextUri != null) body.put("context_uri", contextUri)
        if (uris != null) body.put("uris", JSONArray(uris))
        if (offsetUri != null) body.put("offset", JSONObject().put("uri", offsetUri))
        request("PUT", "/me/player/play" + deviceQuery(deviceId), if (body.length() == 0) null else body)
    }
    suspend fun pause() = request("PUT", "/me/player/pause")
    suspend fun next() = request("POST", "/me/player/next")
    suspend fun previous() = request("POST", "/me/player/previous")
    suspend fun seek(ms: Long) = request("PUT", "/me/player/seek?position_ms=$ms")
    suspend fun shuffle(on: Boolean) = request("PUT", "/me/player/shuffle?state=$on")
    suspend fun repeat(on: Boolean) = request("PUT", "/me/player/repeat?state=" + if (on) "context" else "off")
    suspend fun volume(percent: Int) = request("PUT", "/me/player/volume?volume_percent=${percent.coerceIn(0, 100)}")
    suspend fun transfer(deviceId: String, play: Boolean) = request("PUT", "/me/player", JSONObject().put("device_ids", JSONArray(listOf(deviceId))).put("play", play))

    private fun deviceQuery(id: String?) = if (id == null) "" else "?device_id=" + Uri.encode(id)

    private suspend fun token(forceRefresh: Boolean = false): String = refreshLock.withLock {
        val current = account
        if (!forceRefresh && current.expiresAt - System.currentTimeMillis() > 60_000) return current.accessToken
        val json = withContext(Dispatchers.IO) {
            val body = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", current.refreshToken).add("client_id", current.clientId).build()
            http.newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(body).build()).execute().use { response ->
                val text = response.body.byteStream().readBounded(64 * 1024).toString(Charsets.UTF_8)
                if (!response.isSuccessful) throw SpotifyException(if (response.code == 400) 401 else response.code, runCatching { JSONObject(text).optString("error") }.getOrNull())
                JSONObject(text)
            }
        }
        val next = current.copy(
            accessToken = json.getString("access_token"),
            // Spotify may rotate the refresh token; keep the old one if it does not.
            refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: current.refreshToken,
            expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000,
        )
        account = next
        onRefreshed(next)
        next.accessToken
    }

    private suspend fun request(method: String, path: String, body: JSONObject? = null, retried: Boolean = false): JSONObject {
        val url = if (path.startsWith("https://")) path.also { require(it.startsWith("https://api.spotify.com/v1/")) } else "https://api.spotify.com/v1$path"
        val bearer = token(forceRefresh = retried)
        return withContext(Dispatchers.IO) {
            val payload = when {
                body != null -> body.toString().toRequestBody(JSON)
                method == "GET" -> null
                else -> ByteArray(0).toRequestBody(null)
            }
            val request = Request.Builder().url(url).header("Authorization", "Bearer $bearer").method(method, payload).build()
            http.newCall(request).execute().use { response ->
                val text = response.body.byteStream().readBounded(4 * 1024 * 1024).toString(Charsets.UTF_8)
                when {
                    response.code == 401 && !retried -> null
                    !response.isSuccessful -> {
                        val error = runCatching { JSONObject(text).optJSONObject("error") }.getOrNull()
                        throw SpotifyException(response.code, error?.optString("reason")?.takeIf { it.isNotBlank() } ?: error?.optString("message"))
                    }
                    text.isBlank() -> JSONObject()
                    else -> runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                }
            }
        } ?: request(method, path, body, retried = true)
    }

    companion object {
        const val PLAYLISTS = "library:playlists"
        const val LIKED = "library:liked"
        const val ALBUMS = "library:albums"
        const val RECENT = "library:recent"
        const val NEW_RELEASES = "browse:new-releases"
        const val SHOWS = "library:shows"
        private val JSON = "application/json".toMediaType()
        internal val http = OkHttpClient.Builder().followRedirects(false).callTimeout(20, TimeUnit.SECONDS).build()

        /** Exchanges the one-time code from the redirect for tokens. */
        suspend fun exchange(clientId: String, code: String, verifier: String): JSONObject = withContext(Dispatchers.IO) {
            val body = FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("redirect_uri", SpotifyAuth.REDIRECT_URI)
                .add("client_id", clientId).add("code_verifier", verifier).build()
            http.newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(body).build()).execute().use { response ->
                val text = response.body.byteStream().readBounded(64 * 1024).toString(Charsets.UTF_8)
                if (!response.isSuccessful) throw SpotifyException(response.code, runCatching { JSONObject(text).optString("error_description") }.getOrNull())
                JSONObject(text)
            }
        }

        fun entry(item: JSONObject?): MusicEntry? {
            if (item == null) return null
            val uri = item.optString("uri").takeIf { it.startsWith("spotify:") } ?: return null
            val name = item.optString("name").takeIf { it.isNotBlank() } ?: return null
            val artists = item.optJSONArray("artists").objects().joinToString(", ") { it.optString("name") }
            return when (item.optString("type")) {
                "track" -> MusicEntry(uri, name, listOf(artists, item.optJSONObject("album")?.optString("name").orEmpty()).filter(String::isNotBlank).joinToString(" · "),
                    image(item.optJSONObject("album")), video = item.optBoolean("is_playable", true), params = item.optLong("duration_ms").toString())
                "album" -> MusicEntry(uri, name, listOf(AppText.get(R.string.music_kind_album), artists).filter(String::isNotBlank).joinToString(" · "), image(item))
                "playlist" -> MusicEntry(uri, name, listOf(AppText.get(R.string.music_kind_playlist), item.optJSONObject("owner")?.optString("display_name").orEmpty()).filter { it.isNotBlank() && it != "null" }.joinToString(" · "), image(item))
                "artist" -> MusicEntry(uri, name, AppText.get(R.string.music_kind_artist), image(item))
                "show" -> MusicEntry(uri, name, listOf(AppText.get(R.string.music_kind_podcast), item.optString("publisher")).filter(String::isNotBlank).joinToString(" · "), image(item))
                else -> null
            }
        }

        private fun image(item: JSONObject?): String? = item?.optJSONArray("images").objects().firstOrNull()?.optString("url")?.takeIf { it.startsWith("https://") }

        private fun page(root: JSONObject, map: (JSONObject) -> MusicEntry?) =
            MusicPage(root.optJSONArray("items").objects().mapNotNull(map), root.optString("next").takeIf { it.startsWith("https://api.spotify.com/") })

        private fun tracksPage(root: JSONObject, track: (JSONObject) -> JSONObject?) = page(root) { entry(track(it))?.takeIf { e -> e.id.startsWith("spotify:track:") } }

        /** Album track lists omit the cover; it comes from the album itself. */
        private fun albumTracks(tracks: JSONObject, artwork: String?, album: JSONObject? = null) = page(tracks) { track ->
            if (album != null && !track.has("album")) track.put("album", JSONObject().put("name", album.optString("name")).put("images", album.optJSONArray("images") ?: JSONArray()))
            entry(track)?.let { if (it.artwork == null && artwork != null) it.copy(artwork = artwork) else it }
        }

        fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}

data class SpotifyDevice(val id: String, val name: String, val type: String, val active: Boolean, val volume: Int?, val supportsVolume: Boolean)
