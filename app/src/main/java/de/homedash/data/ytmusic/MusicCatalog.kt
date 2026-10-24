package de.homedash.data.ytmusic

import org.json.JSONArray
import org.json.JSONObject

/** Provider-independent UI values. No account cookies or signed stream URLs in models. */
data class MusicEntry(val id: String, val title: String, val subtitle: String = "", val artwork: String? = null, val video: Boolean = false, val params: String? = null)
data class MusicPage(val entries: List<MusicEntry>, val continuation: String? = null)

/** YouTube's renderers vary between accounts; read structural keys, never translated labels. */
object MusicCatalog {
    fun parse(root: JSONObject): MusicPage {
        val entries = mutableListOf<MusicEntry>()
        var continuation: String? = null
        fun visit(value: Any?, depth: Int) {
            if (depth > 45) return
            when (value) {
                is JSONArray -> for (i in 0 until value.length()) visit(value.opt(i), depth + 1)
                is JSONObject -> {
                    val renderer = value.optJSONObject("musicResponsiveListItemRenderer")
                        ?: value.optJSONObject("musicTwoRowItemRenderer")
                    if (renderer != null) {
                        entry(renderer)?.let(entries::add)
                        return
                    }
                    // Continuations inside a carousel's "more" menu are not the page continuation.
                    value.optJSONObject("nextContinuationData")?.optString("continuation")?.takeIf(String::isNotBlank)?.let { continuation = it }
                    value.optJSONObject("continuationCommand")?.optString("token")?.takeIf(String::isNotBlank)?.let { continuation = it }
                    value.keys().forEach { key ->
                        if (key !in setOf("menu", "header", "trackingParams", "frameworkUpdates")) visit(value.opt(key), depth + 1)
                    }
                }
            }
        }
        visit(root, 0)
        return MusicPage(entries, continuation)
    }

    private fun entry(row: JSONObject): MusicEntry? {
        val flex = row.optJSONArray("flexColumns")
        val titleBlock = row.optJSONObject("title") ?: flex?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        val title = text(titleBlock)
        if (title.isBlank()) return null
        val subtitle = row.optJSONObject("subtitle")?.let(::text)
            ?: (1 until (flex?.length() ?: 0)).mapNotNull { flex?.optJSONObject(it)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.let(::text) }.filter(String::isNotBlank).joinToString(" · ")
        val endpoint = row.optJSONObject("navigationEndpoint") ?: titleBlock?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")
        val browse = endpoint?.optJSONObject("browseEndpoint")
        // Browse rows can also contain a play overlay. Keep albums/playlists expandable.
        val browseId = browse?.optString("browseId")?.takeIf(String::isNotBlank)
        val videoId = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf(String::isNotBlank)
            ?: endpoint?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf(String::isNotBlank)
            ?: findObject(row.optJSONObject("overlay"), "watchEndpoint")?.optString("videoId")?.takeIf(String::isNotBlank)
        val id = browseId ?: videoId ?: return null
        val thumbnailRoot = row.optJSONObject("thumbnail") ?: row.optJSONObject("thumbnailRenderer")
        val thumbnails = findArray(thumbnailRoot, "thumbnails")
        val artwork = thumbnails?.optJSONObject(thumbnails.length() - 1)?.optString("url")?.takeIf { it.startsWith("https://") }?.let(::largeArtwork)
        return MusicEntry(id, title, subtitle, artwork, browseId == null && videoId != null, browse?.optString("params")?.takeIf(String::isNotBlank))
    }

    /** List renderers ship 60–120 px thumbnails; the same image is served larger by changing the size suffix. */
    fun largeArtwork(url: String): String = url
        .replace(Regex("""=w\d+-h\d+([^/?#]*)$""")) { "=w544-h544${it.groupValues[1]}" }
        .replace(Regex("""=s\d+([^/?#]*)$""")) { "=s544${it.groupValues[1]}" }
        .replace(Regex("""/(default|mqdefault)\.jpg""")) { "/hqdefault.jpg" }

    fun text(value: JSONObject?): String = value?.optString("simpleText")?.takeIf(String::isNotBlank)
        ?: value?.optJSONArray("runs")?.let { runs -> (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()

    fun findObject(value: Any?, key: String, depth: Int = 0): JSONObject? {
        if (depth > 45) return null
        when (value) {
            is JSONObject -> {
                value.optJSONObject(key)?.let { return it }
                value.keys().forEach { findObject(value.opt(it), key, depth + 1)?.let { found -> return found } }
            }
            is JSONArray -> for (i in 0 until value.length()) findObject(value.opt(i), key, depth + 1)?.let { return it }
        }
        return null
    }
    private fun findArray(value: Any?, key: String, depth: Int = 0): JSONArray? {
        if (depth > 25) return null
        when (value) {
            is JSONObject -> {
                value.optJSONArray(key)?.let { return it }
                value.keys().forEach { findArray(value.opt(it), key, depth + 1)?.let { found -> return found } }
            }
            is JSONArray -> for (i in 0 until value.length()) findArray(value.opt(i), key, depth + 1)?.let { return it }
        }
        return null
    }
}
