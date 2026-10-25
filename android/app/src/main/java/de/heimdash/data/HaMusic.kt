package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Bit flags in Home Assistant's media_player protocol. */
object HaMediaFeature {
    const val PAUSE = 1
    const val SEEK = 2
    const val VOLUME = 4
    const val PREVIOUS = 16
    const val NEXT = 32
    const val PLAY = 16384
    const val SHUFFLE = 32768
    const val REPEAT = 262144
}

/** Public Home Assistant media-player protocol. No YouTube API, cookies or stream extraction. */
data class MusicNode(val id: String, val type: String, val title: String, val thumbnail: String?, val playable: Boolean, val expandable: Boolean, val children: List<MusicNode>) {
    companion object {
        fun parse(json: JSONObject): MusicNode = MusicNode(
            json.opt("media_content_id")?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty(),
            json.optString("media_content_type"), json.optString("title"),
            json.optString("thumbnail").takeIf { it.isNotBlank() && it != "null" },
            json.optBoolean("can_play"), json.optBoolean("can_expand"),
            json.optJSONArray("children")?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(::parse) } }.orEmpty(),
        )
    }
}

data class HaMusicPlayer(val id: String, val name: String, val platform: String, val state: String, val attributes: JSONObject) {
    val available get() = state !in listOf("unknown", "unavailable")
    val playing get() = state == "playing"
    val title get() = attributes.optString("media_title").ifBlank { name }
    val artist get() = attributes.optString("media_artist")
    val artwork get() = attributes.optString("entity_picture").takeIf { it.isNotBlank() }
    val sources get() = attributes.optJSONArray("source_list")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
    val source get() = attributes.optString("source")
    fun supports(feature: Int) = attributes.optInt("supported_features") and feature != 0
}

object HaMusic {
    private lateinit var prefs: android.content.SharedPreferences
    var players by mutableStateOf<List<HaMusicPlayer>>(emptyList())
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set
    var dashboardMode by mutableStateOf(true)
        private set
    private val searchLock = Mutex()
    val youtubePlayers get() = players.filter { it.platform == "ytube_music_player" }
    val selected get() = youtubePlayers.firstOrNull { it.id == selectedId } ?: youtubePlayers.firstOrNull()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("ha_music", Context.MODE_PRIVATE)
        selectedId = prefs.getString("entity", null)
        dashboardMode = prefs.getBoolean("dashboard", true)
    }
    fun select(id: String) { selectedId = id; prefs.edit().putString("entity", id).apply() }
    fun dashboard(enabled: Boolean) { dashboardMode = enabled; prefs.edit().putBoolean("dashboard", enabled).apply() }
    internal fun publish(states: Collection<JSONObject>, platforms: Map<String, String>) {
        players = states.filter { it.optString("entity_id").startsWith("media_player.") }.map {
            val id = it.getString("entity_id")
            val attrs = it.optJSONObject("attributes") ?: JSONObject()
            HaMusicPlayer(id, attrs.optString("friendly_name", id), platforms[id].orEmpty(), it.optString("state"), attrs)
        }.sortedBy { it.name }
    }
    internal fun clear() { players = emptyList() }

    suspend fun browse(entity: String, node: MusicNode? = null): MusicNode {
        val request = JSONObject().put("type", "media_player/browse_media").put("entity_id", entity)
        if (node != null) request.put("media_content_type", node.type).put("media_content_id", node.id)
        return MusicNode.parse(HomeAssistant.musicRequest(request).getJSONObject("result"))
    }
    suspend fun search(entity: String, query: String, filter: String): MusicNode = searchLock.withLock {
        require(query.isNotBlank())
        action(entity, "search", JSONObject().put("query", query.trim()).put("filter", filter).put("limit", 40), "ytube_music_player")
        // The provider's search action sets a server-side query; its standard browse endpoint returns the results.
        browse(entity, MusicNode("", "search", query, null, false, true, emptyList()))
    }
    suspend fun action(entity: String, service: String, data: JSONObject = JSONObject(), domain: String = "media_player") {
        HomeAssistant.musicRequest(JSONObject().put("type", "call_service").put("domain", domain).put("service", service).put("target", JSONObject().put("entity_id", entity)).put("service_data", data))
    }
    suspend fun play(entity: String, node: MusicNode) {
        require(node.playable)
        action(entity, "play_media", JSONObject().put("media_content_id", node.id).put("media_content_type", node.type))
    }
}
