package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.data.ytmusic.MusicPage
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

/**
 * Music Assistant über Home Assistant: dessen Player erscheinen in HA als `media_player` der Plattform
 * `music_assistant`. Bibliothek und Suche laufen über das öffentliche Medienprotokoll von HA
 * (browse_media, search_media), die Wiedergabe über die Player selbst. Konten wie Apple Music oder Tidal
 * richtet man in Music Assistant ein; HeimDash braucht keine eigene Anmeldung.
 */
object MusicAssistant {
    const val PLATFORM = "music_assistant"
    private lateinit var prefs: android.content.SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Freigegebene Player von Music Assistant; ohne HA-Verbindung leer. */
    val players get() = HaMusic.players.filter { it.platform == PLATFORM }
    var selectedId by mutableStateOf<String?>(null)
        private set

    /** Der gewählte Player, sonst einer, der gerade spielt, sonst der erste erreichbare. */
    val player: HaMusicPlayer?
        get() = players.filter { it.available }.let { list -> list.firstOrNull { it.id == selectedId } ?: list.firstOrNull { it.playing } ?: list.firstOrNull() }

    val connected get() = players.any { it.available }

    var error by mutableStateOf<String?>(null)
        private set
    /** Der nächste Titel aus der Warteschlange von Music Assistant; mehr verrät `get_queue` nicht. */
    var next by mutableStateOf<MusicEntry?>(null)
        private set
    /** Bereiche der Bibliothek aus der Wurzel von browse_media, damit keine Kennungen fest verdrahtet sind. */
    var sections by mutableStateOf<List<MusicNode>>(emptyList())
        private set
    /** Tickt beim Abspielen, damit der Fortschritt zwischen den Zustandsmeldungen weiterläuft. */
    private var clock by mutableLongStateOf(System.currentTimeMillis())
    private var watchers by mutableIntStateOf(0)
    private var tickJob: Job? = null

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("music_assistant", Context.MODE_PRIVATE)
        selectedId = prefs.getString("player", null)
    }

    /** Wechselt den Player; was gerade läuft, nimmt die Warteschlange von Music Assistant mit. */
    fun select(target: HaMusicPlayer) {
        val previous = player
        selectedId = target.id
        prefs.edit { putString("player", target.id) }
        next = null
        if (previous == null || previous.id == target.id || !previous.playing) return
        scope.launch {
            runCatching { HaMusic.action(target.id, "transfer_queue", JSONObject().put("source_player", previous.id).put("auto_play", true), PLATFORM) }
                .onSuccess { error = null }
                .onFailure { error = message(it) }
        }
    }

    private val attributes get() = player?.attributes
    val current: MusicEntry?
        get() {
            val p = player ?: return null
            val title = p.attributes.optString("media_title").ifBlank { return null }
            val subtitle = listOf(p.artist, p.attributes.optString("media_album_name")).filter { it.isNotBlank() }.joinToString(" · ")
            return MusicEntry(p.attributes.optString("media_content_id").ifBlank { title }, title, subtitle, p.artwork, video = true)
        }
    val playing get() = player?.playing == true
    val loading get() = player?.state == "buffering"
    val duration get() = ((attributes?.optDouble("media_duration")?.takeUnless { it.isNaN() } ?: 0.0) * 1000).toLong()
    val position: Long
        get() {
            val attrs = attributes ?: return 0
            val base = ((attrs.optDouble("media_position").takeUnless { it.isNaN() } ?: 0.0) * 1000).toLong()
            if (!playing) return base
            val since = runCatching { OffsetDateTime.parse(attrs.optString("media_position_updated_at")).toInstant().toEpochMilli() }.getOrNull() ?: return base
            val total = duration
            return (base + (clock - since).coerceAtLeast(0)).let { if (total > 0) it.coerceAtMost(total) else it }
        }
    val shuffle get() = attributes?.optBoolean("shuffle") == true
    val repeat get() = attributes?.optString("repeat").let { it != null && it != "off" && it.isNotBlank() }
    /** Lautstärke des Players in Prozent, falls er sie meldet. */
    val volume: Int?
        get() = attributes?.optDouble("volume_level")?.takeUnless { it.isNaN() || player?.supports(HaMediaFeature.VOLUME) != true }?.let { (it * 100).toInt() }

    /** Hält Fortschritt und Warteschlange aktuell, solange eine Ansicht Music Assistant zeigt. */
    fun watch(): () -> Unit {
        watchers++
        if (tickJob?.isActive != true) tickJob = scope.launch {
            while (watchers > 0) {
                clock = System.currentTimeMillis()
                delay(500)
            }
        }
        if (sections.isEmpty()) scope.launch { loadSections() }
        return { watchers = (watchers - 1).coerceAtLeast(0) }
    }

    /** Fehler einer Aktion als Hinweis zeigen, statt die App abstürzen zu lassen. */
    private fun command(block: suspend (String) -> Unit) {
        val id = player?.id ?: return
        scope.launch {
            runCatching { block(id) }
                .onSuccess { error = null }
                .onFailure { error = message(it) }
        }
    }

    /** Abgelaufene Anmeldungen bei Apple Music & Co. melden sich über Music Assistant mit dessen Text. */
    private fun message(error: Throwable) = error.message?.takeIf { it.isNotBlank() }?.let { "Music Assistant: $it" } ?: tr(R.string.ma_no_answer)

    fun toggle() = command { HaMusic.action(it, "media_play_pause") }
    fun next() = command { HaMusic.action(it, "media_next_track"); delay(800); loadQueue() }
    fun previous() = command { HaMusic.action(it, "media_previous_track") }
    fun seek(ms: Long) = command { HaMusic.action(it, "media_seek", JSONObject().put("seek_position", ms / 1000.0)) }
    fun toggleShuffle() { val value = !shuffle; command { HaMusic.action(it, "shuffle_set", JSONObject().put("shuffle", value)) } }
    fun toggleRepeat() { val value = if (repeat) "off" else "all"; command { HaMusic.action(it, "repeat_set", JSONObject().put("repeat", value)) } }
    fun setVolume(percent: Int) = command { HaMusic.action(it, "volume_set", JSONObject().put("volume_level", percent.coerceIn(0, 100) / 100.0)) }

    suspend fun setVolumeAndWait(percent: Int): Boolean {
        val id = player?.id ?: return false
        return runCatching { HaMusic.action(id, "volume_set", JSONObject().put("volume_level", percent.coerceIn(0, 100) / 100.0)) }.isSuccess
    }

    fun loadQueue() {
        val id = player?.id ?: return
        scope.launch {
            next = runCatching {
                val response = serviceResponse("music_assistant", "get_queue", id, JSONObject())
                response.optJSONObject(id)?.optJSONObject("next_item")?.let(::queueEntry)
            }.getOrNull()
        }
    }

    private fun queueEntry(item: JSONObject): MusicEntry? {
        val media = item.optJSONObject("media_item")
        val title = media?.optString("name")?.ifBlank { null } ?: item.optString("name").ifBlank { return null }
        val artists = media?.optJSONArray("artists")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifBlank { null } } }.orEmpty()
        val image = media?.optString("image")?.takeIf { it.startsWith("http") || it.startsWith("/") }
        return MusicEntry(media?.optString("uri")?.ifBlank { null } ?: item.optString("queue_item_id"), title, artists.joinToString(", "), image, video = true)
    }

    private suspend fun loadSections() {
        val id = player?.id ?: return
        sections = runCatching { HaMusic.browse(id).children.filter { it.expandable } }.getOrDefault(emptyList())
    }

    suspend fun browse(id: String, type: String?): MusicPage {
        val entity = player?.id ?: return MusicPage(emptyList())
        val node = if (id.isBlank()) null else MusicNode(id, type.orEmpty(), "", null, false, true, emptyList())
        return page(HaMusic.browse(entity, node).children)
    }

    /** Suche über `media_player.search_media`, das Music Assistant für alle seine Dienste beantwortet. */
    suspend fun search(query: String): MusicPage {
        val entity = player?.id ?: return MusicPage(emptyList())
        val response = serviceResponse("media_player", "search_media", entity, JSONObject().put("search_query", query.trim()))
        val result = response.optJSONObject(entity)?.optJSONArray("result") ?: JSONArray()
        return page((0 until result.length()).mapNotNull { result.optJSONObject(it)?.let(MusicNode::parse) })
    }

    private fun page(nodes: List<MusicNode>) = MusicPage(nodes.filter { it.playable || it.expandable }.map(::entry))

    /** [MusicEntry.params] trägt den Medientyp, [MusicEntry.video] markiert einzelne Titel. */
    private fun entry(node: MusicNode) = MusicEntry(node.id, node.title, "", node.thumbnail, video = node.playable && !node.expandable, params = node.type)

    /** Spielt [entries] ab dem ersten als neue Warteschlange; ohne MA-Dienst bleibt nur der eine Titel. */
    fun play(entries: List<MusicEntry>) {
        val first = entries.firstOrNull() ?: return
        command { id ->
            runCatching {
                HaMusic.action(id, "play_media", JSONObject().put("media_id", JSONArray(entries.map { it.id })).put("enqueue", "replace"), PLATFORM)
            }.getOrElse {
                HaMusic.action(id, "play_media", JSONObject().put("media_content_id", first.id).put("media_content_type", first.params ?: "music").put("enqueue", "replace"))
            }
            delay(800)
            loadQueue()
        }
    }

    /** Album, Playlist oder Interpret als Ganzes. */
    fun playContext(id: String, type: String?, shuffled: Boolean) = command { entity ->
        if (shuffled != shuffle) HaMusic.action(entity, "shuffle_set", JSONObject().put("shuffle", shuffled))
        HaMusic.action(entity, "play_media", JSONObject().put("media_content_id", id).put("media_content_type", type ?: "music").put("enqueue", "replace"))
        delay(800)
        loadQueue()
    }

    private suspend fun serviceResponse(domain: String, service: String, entity: String, data: JSONObject): JSONObject {
        val result = HomeAssistant.musicRequest(
            JSONObject()
                .put("type", "call_service")
                .put("domain", domain)
                .put("service", service)
                .put("target", JSONObject().put("entity_id", entity))
                .put("service_data", data)
                .put("return_response", true),
        )
        return result.optJSONObject("result")?.optJSONObject("response") ?: error("Antwort fehlt")
    }
}
