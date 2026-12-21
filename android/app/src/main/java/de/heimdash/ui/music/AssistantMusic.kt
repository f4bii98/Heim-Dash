package de.heimdash.ui.music

import de.heimdash.R
import de.heimdash.ui.AppText
import de.heimdash.assistant.ai.MusicControl
import de.heimdash.data.MusicServices

/**
 * Musik für die KI über denselben aktiven Dienst wie die Musik-App: das Konto der angemeldeten Person, sonst das
 * zuletzt gültige ([MusicServices.active]).
 */
object AssistantMusic : MusicControl {
    private var appContext: android.content.Context? = null
    fun init(context: android.content.Context) { appContext = context.applicationContext }

    override val volume: Int?
        get() = if (source?.service == de.heimdash.data.MusicService.Spotify) de.heimdash.data.spotify.Spotify.device?.volume
        else if (source?.service == de.heimdash.data.MusicService.MusicAssistant) de.heimdash.data.MusicAssistant.volume
        else appContext?.let { context ->
            val audio = context.getSystemService(android.media.AudioManager::class.java)
            audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        }

    override suspend fun setVolume(percent: Int): Boolean {
        if (source?.service == de.heimdash.data.MusicService.Spotify) return de.heimdash.data.spotify.Spotify.setVolumeAndWait(percent)
        if (source?.service == de.heimdash.data.MusicService.MusicAssistant) return de.heimdash.data.MusicAssistant.setVolumeAndWait(percent)
        val audio = appContext?.getSystemService(android.media.AudioManager::class.java) ?: return false
        if (audio.isVolumeFixed) return false
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, kotlin.math.round(max * percent / 100f).toInt(), 0)
        return true
    }

    private val source get() = MusicServices.active?.let(MusicSource::of)

    override val available get() = source != null

    override val status: String?
        get() {
            val source = source ?: return null
            val entry = source.current ?: return null
            val what = listOf(entry.title, entry.subtitle).filter { it.isNotBlank() }.joinToString(" – ")
            return AppText.get(if (source.playing) R.string.music_status_playing else R.string.music_status_paused, what, source.service.label)
        }

    override fun pause() { source?.takeIf { it.playing }?.toggle() }
    override fun resume() { source?.takeIf { !it.playing && it.current != null }?.toggle() }
    override fun next() { source?.next() }
    override fun previous() { source?.previous() }

    /**
     * Erster abspielbarer Treffer der Suche: ein Titel direkt, sonst das erste Album bzw. die erste Playlist als
     * Ganzes. Liefert, was jetzt läuft.
     */
    override suspend fun play(query: String): String? {
        val source = source ?: return null
        val route = MusicRoute(query, "search", query = query)
        val page = source.load(route)
        val track = page.entries.firstOrNull(source::isTrack)
        val first = page.entries.firstOrNull()
        if (track != null && (first == null || first == track || !isCollection(first))) {
            source.play(track, page, route)
            return describe(track.title, track.subtitle)
        }
        val collection = first ?: return null
        val inner = MusicRoute(collection.title, collection.id, collection.params)
        val content = source.load(inner)
        if (!source.canPlayAll(content, inner)) return track?.let { source.play(it, page, route); describe(it.title, it.subtitle) }
        source.playAll(content, inner, shuffled = false)
        return describe(collection.title, collection.subtitle)
    }

    /** Alben, Playlists und Interpreten haben bei keinem Dienst eine Titel-ID. */
    private fun isCollection(entry: de.heimdash.data.ytmusic.MusicEntry) = !entry.video && !entry.id.startsWith("spotify:track:")

    private fun describe(title: String, subtitle: String) = listOf(title, subtitle).filter { it.isNotBlank() }.joinToString(" – ")
}
