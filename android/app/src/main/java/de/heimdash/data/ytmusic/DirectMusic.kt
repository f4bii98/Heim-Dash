package de.heimdash.data.ytmusic

import de.heimdash.data.ProfileAccounts
import de.heimdash.data.ProfileStore
import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*

data class QueueTail(val browseId: String, val params: String?, val query: String?, val token: String)

/** Main-thread state shared by the native library, launcher, faces, and playback service. */
object DirectMusic {
    private lateinit var context: Context
    private lateinit var store: YouTubeAccountStore
    lateinit var client: YouTubeMusicClient
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var generation = 0
    /** Profil-ID, deren Konto gerade gilt; siehe [ProfileAccounts]. */
    var owner: String? by mutableStateOf(null)
        private set
    var accountName by mutableStateOf<String?>(null)
        private set
    var queue by mutableStateOf<List<MusicEntry>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set
    val current get() = queue.getOrNull(index)
    var playing by mutableStateOf(false)
        internal set
    var loading by mutableStateOf(false)
        internal set
    var position by mutableStateOf(0L)
        internal set
    var duration by mutableStateOf(0L)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    var shuffle by mutableStateOf(false)
        private set
    var repeat by mutableStateOf(false)
        private set
    internal var service: DirectMusicService? = null
    private var tail by mutableStateOf<QueueTail?>(null)
    private var queueJob: Job? = null
    private var queueRevision = 0
    val hasNext get() = index + 1 < queue.size || tail != null || repeat
    private var originalQueue: List<MusicEntry> = emptyList()
    val connected get() = accountName != null

    fun init(context: Context) {
        if (this::context.isInitialized) return
        this.context = context.applicationContext
        store = YouTubeAccountStore(this.context)
        client = YouTubeMusicClient(this.context)
        val people = ProfileStore.of(this.context)
        owner = ProfileAccounts.ownerFor(people.active, people.profiles, null)
        store.migrate(owner)
        store.load(owner)?.let { client.account(it); accountName = it.name }
    }

    /** Konto der Person [profileId] laden; die Wiedergabe des bisherigen Kontos endet. */
    fun switchTo(profileId: String?) {
        if (!this::context.isInitialized || profileId == owner) return
        store.migrate(profileId)
        val next = store.load(profileId)
        owner = profileId
        generation++
        queueJob?.cancel(); queueRevision++; tail = null
        service?.stopPlayback()
        queue = emptyList(); originalQueue = emptyList(); index = 0
        playing = false; loading = false; position = 0; duration = 0; error = null
        val old = client
        client = YouTubeMusicClient(context).also { c -> next?.let(c::account) }
        accountName = next?.name
        scope.launch { old.close() }
    }

    /** Kontoname einer beliebigen Person, ohne umzuschalten. */
    fun accountNameFor(profileId: String): String? = if (profileId == owner) accountName else store.load(profileId)?.name
    suspend fun connect(cookie: String, visitor: String?, dataSync: String?, authUser: String) {
        val expected = generation
        val candidate = YouTubeMusicClient(context)
        try {
            candidate.account(YouTubeAccount(cookie, "", visitor, dataSync, authUser))
            val name = candidate.accountName()
            val account = YouTubeAccount(cookie, name, visitor, dataSync, authUser)
            check(expected == generation)
            store.save(owner, account)
            // A cancelled login must not resurrect an account after logout.
            check(expected == generation)
            val old = client
            service?.stopPlayback()
            queueJob?.cancel(); queueRevision++; tail = null
            queue = emptyList(); originalQueue = emptyList(); index = 0
            position = 0; duration = 0; playing = false; loading = false
            client = candidate
            accountName = name
            error = null
            generation++
            scope.launch { old.close() }
        } catch (e: Exception) {
            withContext(NonCancellable) { candidate.close() }
            throw e
        }
    }
    fun logout() {
        generation++
        queueJob?.cancel(); queueRevision++; tail = null
        service?.stopPlayback()
        context.stopService(Intent(context, DirectMusicService::class.java))
        queue = emptyList(); originalQueue = emptyList(); index = 0
        playing = false; loading = false; position = 0; duration = 0; error = null
        store.clear(owner); accountName = null
        val old = client
        client = YouTubeMusicClient(context)
        scope.launch { old.close() }
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
        WebStorage.getInstance().deleteAllData()
    }
    fun play(entry: MusicEntry, entries: List<MusicEntry>, continuation: QueueTail? = null) {
        if (!connected) { error = "Verbinde zuerst dein YouTube-Music-Konto."; return }
        if (!entry.video) return
        queueJob?.cancel(); queueRevision++; tail = continuation
        val tracks = entries.filter { it.video }
        queue = if (entry in tracks) tracks else listOf(entry)
        originalQueue = queue
        shuffle = false
        index = queue.indexOfFirst { it === entry }.takeIf { it >= 0 } ?: queue.indexOf(entry).coerceAtLeast(0)
        start()
    }
    private fun start() {
        if (current == null) return
        error = null; loading = true; position = 0; duration = 0
        // Only called from the visible UI or an already running playback service.
        val active = service
        if (active != null) active.loadCurrent()
        else runCatching { ContextCompat.startForegroundService(context, Intent(context, DirectMusicService::class.java)) }
            .onFailure { loading = false; error = "Wiedergabe konnte nicht gestartet werden. Öffne Musik und versuche es erneut." }
    }
    fun next(automatic: Boolean = false) {
        if (queueJob?.isActive == true) return
        if (index + 1 < queue.size) { index++; start() }
        else if (tail != null) {
            val expected = queueRevision
            val provider = client
            loading = true; error = null
            queueJob = scope.launch {
                try {
                    // Some pages contain unavailable tracks; skip bounded empty pages.
                    var attempts = 0
                    while (tail != null && attempts++ < 10) {
                        val next = tail ?: break
                        val page = if (next.query != null) provider.search(next.query, next.token) else provider.browse(next.browseId, next.params, next.token)
                        ensureActive()
                        if (expected != queueRevision || provider !== client) return@launch
                        tail = page.continuation?.takeUnless { it == next.token }?.let { next.copy(token = it) }
                        val tracks = page.entries.filter { it.video }
                        if (tracks.isNotEmpty()) {
                            originalQueue = originalQueue + tracks
                            queue = queue + if (shuffle) tracks.shuffled() else tracks
                            index++; start()
                            return@launch
                        }
                    }
                    loading = false
                    if (tail != null) error = "Weitere Titel sind gerade nicht verfügbar. Tippe auf Weiter, um es erneut zu versuchen."
                    else if (repeat && queue.isNotEmpty()) { index = 0; start() }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    loading = false
                    error = "Die Playlist konnte nicht weitergeladen werden. Tippe auf Weiter, um es erneut zu versuchen."
                } finally { if (expected == queueRevision) queueJob = null }
            }
        } else if (repeat && queue.isNotEmpty()) { index = 0; start() }
        else if (automatic) { playing = false; loading = false }
    }
    fun previous() {
        queueJob?.cancel(); queueJob = null; queueRevision++
        if (position > 3000) { seek(0); return }
        if (index > 0) { index--; start() }
    }
    fun toggle() {
        if (loading) service?.pausePlayback()
        else if (service == null || error != null) start()
        else if (playing) service?.pausePlayback() else service?.resumePlayback()
    }
    fun seek(ms: Long) { service?.seek(ms.coerceIn(0, duration.coerceAtLeast(0))) }
    fun select(index: Int) { if (index in queue.indices) { queueJob?.cancel(); queueJob = null; queueRevision++; this.index = index; start() } }
    fun toggleRepeat() { repeat = !repeat }
    fun toggleShuffle() {
        val selected = current ?: return
        shuffle = !shuffle
        queue = if (shuffle) listOf(selected) + queue.filter { it !== selected }.shuffled() else originalQueue
        index = queue.indexOf(selected).coerceAtLeast(0)
    }
}
