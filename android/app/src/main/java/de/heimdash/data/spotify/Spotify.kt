package de.heimdash.data.spotify

import de.heimdash.data.ProfileAccounts
import de.heimdash.data.ProfileStore
import de.heimdash.data.slots
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.BuildConfig
import de.heimdash.data.SecretStore
import de.heimdash.data.ytmusic.MusicEntry
import kotlinx.coroutines.*
import org.json.JSONObject

/**
 * Main-thread Spotify state shared by the music app, widget and faces. Spotify itself plays the audio
 * (Spotify Connect); HeimDash browses the library, starts playback on a chosen device and mirrors its state.
 */
object Spotify {
    const val PACKAGE = "com.spotify.music"
    private lateinit var context: Context
    private lateinit var store: SecretStore
    private val prefs by lazy { context.getSharedPreferences("spotify", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var client: SpotifyClient? = null
        private set
    private var generation = 0
    /** Profil-ID, deren Konto gerade gilt; siehe [ProfileAccounts]. */
    private var owner: String? = null
    private fun entry(owner: String?) = owner?.let(ProfileAccounts::entry) ?: ProfileAccounts.Legacy

    /** Client ID of the user's own Spotify developer app; a build-time default comes from local.properties. */
    var clientId by mutableStateOf("")
        private set
    var accountName by mutableStateOf<String?>(null)
        private set
    val connected get() = accountName != null

    var current by mutableStateOf<MusicEntry?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var position by mutableStateOf(0L)
        private set
    var duration by mutableStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeat by mutableStateOf(false)
        private set
    var device by mutableStateOf<SpotifyDevice?>(null)
        private set
    var devices by mutableStateOf<List<SpotifyDevice>>(emptyList())
        private set
    var queue by mutableStateOf<List<MusicEntry>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        internal set

    private var watchers = 0
    private var pollJob: Job? = null
    private var pokeAt = 0L

    fun init(context: Context) {
        if (this::context.isInitialized) return
        this.context = context.applicationContext
        store = SecretStore(this.context, "spotify_account", "spotify_account_v1")
        clientId = prefs.getString("client_id", null) ?: BuildConfig.SPOTIFY_CLIENT_ID
        val people = ProfileStore.of(this.context)
        owner = ProfileAccounts.ownerFor(people.active, people.profiles, null)
        ProfileAccounts.migrate(store.slots(), owner)
        load(owner)?.let { account ->
            client = newClient(account)
            accountName = account.name
        }
    }

    private fun load(owner: String?) = store.load(entry(owner))?.let { runCatching { SpotifyAccount.fromJson(it) }.getOrNull() }

    /** Konto der Person [profileId] laden; der Player zeigt danach deren Spotify. */
    fun switchTo(profileId: String?) {
        if (!this::context.isInitialized || profileId == owner) return
        ProfileAccounts.migrate(store.slots(), profileId)
        val account = load(profileId)
        owner = profileId
        generation++
        client = account?.let(::newClient)
        accountName = account?.name
        clearPlayer()
        devices = emptyList()
        error = null
        if (client != null && watchers > 0) poke()
    }

    /** Kontoname einer beliebigen Person, ohne umzuschalten. */
    fun accountNameFor(profileId: String): String? = if (profileId == owner) accountName else load(profileId)?.name

    fun updateClientId(value: String) {
        clientId = value.trim()
        prefs.edit { putString("client_id", clientId) }
    }

    private fun newClient(account: SpotifyAccount): SpotifyClient {
        val expected = generation
        val slot = entry(owner)
        return SpotifyClient(account) { refreshed -> if (expected == generation) runCatching { store.save(refreshed.toJson(), slot) } }
    }

    /** Finishes the PKCE login with the code from the redirect and checks the account with /me. */
    suspend fun connect(code: String, verifier: String) {
        val expected = generation
        val id = clientId
        val tokens = SpotifyClient.exchange(id, code, verifier)
        val provisional = SpotifyAccount(id, tokens.getString("access_token"), tokens.getString("refresh_token"),
            System.currentTimeMillis() + tokens.optLong("expires_in", 3600) * 1000, "", "")
        val me = SpotifyClient(provisional) {}.me()
        val name = me.optString("display_name").takeIf { it.isNotBlank() && it != "null" } ?: me.optString("id", "Spotify")
        val account = SpotifyAccount(id, provisional.accessToken, provisional.refreshToken, provisional.expiresAt, name, me.optString("id"))
        // A cancelled login must not resurrect an account after logout.
        check(expected == generation)
        store.save(account.toJson(), entry(owner))
        generation++
        client = newClient(account)
        accountName = name
        error = null
        clearPlayer()
        if (watchers > 0) poke()
    }

    fun logout() {
        generation++
        store.remove(entry(owner))
        client = null
        accountName = null
        clearPlayer()
        devices = emptyList()
        error = null
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
        WebStorage.getInstance().deleteAllData()
    }

    private fun clearPlayer() {
        current = null; playing = false; position = 0; duration = 0; device = null; queue = emptyList()
    }

    /** Keeps the state fresh while at least one screen shows it. Returns the matching release. */
    fun watch(): () -> Unit {
        watchers++
        if (pollJob?.isActive != true) pollJob = scope.launch {
            var ticks = 0
            while (isActive) {
                val c = client
                // Ask Spotify every 4 s, sooner right after a command; in between the position runs locally.
                if (c != null && (ticks % 8 == 0 || SystemClock.elapsedRealtime() - pokeAt in 600..1200)) refresh(c)
                if (playing && duration > 0) position = (position + 500).coerceAtMost(duration)
                ticks++
                delay(500)
            }
        }
        var released = false
        return {
            if (!released) {
                released = true
                if (--watchers <= 0) { watchers = 0; pollJob?.cancel(); pollJob = null }
            }
        }
    }

    private fun poke() { pokeAt = SystemClock.elapsedRealtime() }

    private suspend fun refresh(c: SpotifyClient) {
        val expected = generation
        try {
            val state = c.player()
            if (expected != generation) return
            apply(state)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (expected == generation) handle(e, quiet = true) }
    }

    private fun apply(state: JSONObject?) {
        if (state == null) { playing = false; device = null; return }
        val item = state.optJSONObject("item")
        current = SpotifyClient.entry(item)
        duration = item?.optLong("duration_ms") ?: 0
        position = state.optLong("progress_ms")
        playing = state.optBoolean("is_playing")
        shuffle = state.optBoolean("shuffle_state")
        repeat = state.optString("repeat_state", "off") != "off"
        device = state.optJSONObject("device")?.let { d ->
            SpotifyDevice(d.optString("id"), d.optString("name"), d.optString("type"), true, d.optInt("volume_percent", -1).takeIf { it >= 0 }, d.optBoolean("supports_volume", true))
        }
    }

    fun refreshDevices() {
        val c = client ?: return
        scope.launch {
            try { devices = c.devices() } catch (e: CancellationException) { throw e } catch (e: Exception) { handle(e, quiet = true) }
        }
    }

    fun loadQueue() {
        val c = client ?: return
        scope.launch {
            try { queue = c.queue() } catch (e: CancellationException) { throw e } catch (e: Exception) { handle(e, quiet = true) }
        }
    }

    /**
     * Plays [entry] within its list. With a playlist/album/artist context Spotify keeps its own queue;
     * otherwise the visible tracks become the queue. Without an active device the tablet's Spotify app is preferred.
     */
    fun play(entry: MusicEntry, entries: List<MusicEntry>, contextUri: String?) {
        val tracks = entries.filter { it.id.startsWith("spotify:track:") && it.video }
        val uris = (if (entry in tracks) tracks else listOf(entry)).map { it.id }.take(100)
        command { c ->
            val target = targetDevice(c)
            try {
                if (entry.id.startsWith("spotify:track:")) c.play(target, contextUri, if (contextUri == null) uris else null, entry.id)
                else c.play(target, entry.id, null, null)
            } catch (e: SpotifyException) {
                // Liked Songs and some contexts do not accept an offset; fall back to the visible list.
                if (contextUri == null || e.status !in listOf(400, 403, 404) || e.reason == "PREMIUM_REQUIRED" || e.reason == "NO_ACTIVE_DEVICE") throw e
                c.play(target, null, uris, entry.id)
            }
            current = entry; playing = true; position = 0; duration = entry.params?.toLongOrNull() ?: 0
        }
    }

    /** Plays a whole playlist, album or artist from the start. */
    fun playContext(uri: String) = command { c -> c.play(targetDevice(c), uri, null, null); playing = true }

    private suspend fun targetDevice(c: SpotifyClient): String? {
        if (device != null) return null
        val list = c.devices().also { devices = it }
        list.firstOrNull { it.active }?.let { return null }
        // The Spotify app on this tablet reports itself as Tablet or Smartphone.
        return (list.firstOrNull { it.type.equals("Tablet", true) } ?: list.firstOrNull { it.type.equals("Smartphone", true) } ?: list.singleOrNull())?.id
            ?: throw SpotifyException(404, "NO_ACTIVE_DEVICE")
    }

    fun toggle() {
        val wasPlaying = playing
        command { c -> if (wasPlaying) c.pause() else c.play(targetDevice(c), null, null, null); playing = !wasPlaying }
    }
    fun next() = command { it.next() }
    fun previous() = command { c -> if (position > 3000) { c.seek(0); position = 0 } else c.previous() }
    fun seek(ms: Long) = command { c -> val target = ms.coerceIn(0, duration.coerceAtLeast(0)); c.seek(target); position = target }
    fun toggleShuffle() { val next = !shuffle; command { it.shuffle(next); shuffle = next } }
    fun toggleRepeat() { val next = !repeat; command { it.repeat(next); repeat = next } }
    suspend fun setVolumeAndWait(percent: Int): Boolean {
        val c = client ?: return false
        val target = device ?: return false
        if (!target.supportsVolume) return false
        val expected = generation
        c.volume(percent)
        if (expected != generation) return false
        device = device?.copy(volume = percent)
        return true
    }

    fun setVolume(percent: Int) = command { it.volume(percent); device = device?.copy(volume = percent) }
    fun transfer(target: SpotifyDevice) = command { c -> c.transfer(target.id, play = true); device = target.copy(active = true); playing = true }

    /** Opens the Spotify app so it registers as a Connect device; HeimDash stays the remote. */
    fun openApp(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE"))
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
    val appInstalled get() = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    private fun command(block: suspend (SpotifyClient) -> Unit) {
        val c = client ?: run { error = "Verbinde zuerst dein Spotify-Konto."; return }
        val expected = generation
        busy = true; error = null
        scope.launch {
            try { block(c) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (expected == generation) handle(e, quiet = false) }
            finally { busy = false; poke() }
        }
    }

    private fun handle(e: Exception, quiet: Boolean) {
        val api = e as? SpotifyException
        val message = when {
            api?.status == 401 -> "Die Spotify-Sitzung ist abgelaufen. Bitte melde dich erneut an."
            api?.reason == "PREMIUM_REQUIRED" || (api?.status == 403 && !quiet) -> "Spotify erlaubt die Steuerung nur mit Premium."
            api?.reason == "NO_ACTIVE_DEVICE" || api?.status == 404 -> "Kein Spotify-Gerät aktiv. Wähle einen Lautsprecher oder öffne Spotify auf dem Tablet."
            api?.status == 429 -> "Spotify bremst gerade die Anfragen. Versuche es gleich noch einmal."
            quiet -> return
            else -> "Spotify ist gerade nicht erreichbar. Prüfe die Internetverbindung."
        }
        // Quiet background refreshes only report a lost session.
        if (!quiet || api?.status == 401) error = message
    }
}
