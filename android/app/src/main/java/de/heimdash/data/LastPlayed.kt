package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.data.ytmusic.MusicEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Zuletzt gespielter Titel eines Dienstes; [at] ist der letzte Wiedergabestart. */
data class LastTrack(val service: MusicService, val entry: MusicEntry, val at: Long)

internal fun encodeLastTrack(track: LastTrack): String = JSONObject()
    .put("id", track.entry.id)
    .put("title", track.entry.title)
    .put("subtitle", track.entry.subtitle)
    .put("artwork", track.entry.artwork)
    .put("video", track.entry.video)
    .put("params", track.entry.params)
    .put("at", track.at)
    .toString()

internal fun decodeLastTrack(service: MusicService, raw: String?): LastTrack? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val o = JSONObject(raw)
        val id = o.getString("id").takeIf { it.isNotBlank() } ?: return null
        val entry = MusicEntry(
            id = id,
            title = o.optString("title"),
            subtitle = o.optString("subtitle"),
            artwork = o.optString("artwork").takeIf { o.has("artwork") && !o.isNull("artwork") && it.isNotBlank() },
            video = o.optBoolean("video"),
            params = o.optString("params").takeIf { o.has("params") && !o.isNull("params") },
        )
        LastTrack(service, entry, o.optLong("at"))
    }.getOrNull()
}

/** Der zuletzt gestartete Titel unter den Diensten, die [usable] zulässt. */
internal fun latestTrack(tracks: Collection<LastTrack>, usable: (MusicService) -> Boolean): LastTrack? =
    tracks.filter { usable(it.service) }.maxByOrNull { it.at }

/**
 * Merkt sich je Dienst den zuletzt gespielten Titel, damit Kachel und Face nach Pause, Ende oder
 * Neustart weiter Titel und Cover zeigen und von dort fortsetzen können.
 */
object LastPlayed {
    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences("last_played", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var tracks by mutableStateOf<Map<MusicService, LastTrack>>(emptyMap())
        private set

    /** Der zuletzt aktive Dienst mit seinem Titel, nur unter den verbundenen. */
    val latest: LastTrack? get() = latestTrack(tracks.values) { it.connected }

    fun init(context: Context) {
        if (this::context.isInitialized) return
        this.context = context.applicationContext
        tracks = MusicService.entries.mapNotNull { decodeLastTrack(it, prefs.getString(it.name, null)) }.associateBy { it.service }
        follow(MusicService.YouTubeMusic) { Triple(DirectMusic.connected, DirectMusic.current, DirectMusic.playing) }
        follow(MusicService.Spotify) { Triple(Spotify.connected, Spotify.current, Spotify.playing) }
        // Die Player verschwinden bei jeder Neuverbindung kurz; vergessen erst, wenn HA ganz getrennt ist.
        follow(MusicService.MusicAssistant) { Triple(HomeAssistant.configured, MusicAssistant.current, MusicAssistant.playing) }
        follow(MusicService.MusicAssistant) { Triple(MusicAssistant.connected, MusicAssistant.current, MusicAssistant.playing) }
    }

    /** Schreibt nur bei Titelwechsel oder Wiedergabestart, nicht bei Fortschritts-Ticks. */
    private fun follow(service: MusicService, state: () -> Triple<Boolean, MusicEntry?, Boolean>) {
        scope.launch {
            snapshotFlow(state).distinctUntilChanged { a, b -> a.first == b.first && a.second?.id == b.second?.id && a.third == b.third }.collect { (connected, entry, playing) ->
                when {
                    !connected -> forget(service)
                    entry != null && playing -> store(LastTrack(service, entry, System.currentTimeMillis()))
                }
            }
        }
    }

    private fun store(track: LastTrack) {
        tracks = tracks + (track.service to track)
        prefs.edit { putString(track.service.name, encodeLastTrack(track)) }
    }

    /** Nach dem Abmelden gehört der Titel nicht mehr zum Konto. */
    private fun forget(service: MusicService) {
        if (service !in tracks) return
        tracks = tracks - service
        prefs.edit { remove(service.name) }
    }
}
