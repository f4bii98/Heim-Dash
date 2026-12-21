package de.heimdash.ui.music

import de.heimdash.ui.AppText
import de.heimdash.R
import de.heimdash.data.MusicAssistant
import de.heimdash.data.MusicService
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.spotify.SpotifyClient
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.data.ytmusic.MusicPage
import de.heimdash.data.ytmusic.QueueTail

/** Eine Seite der Musik-App: Bibliotheksbereich, geöffnetes Album bzw. Playlist oder Suchergebnis. */
internal data class MusicRoute(
    val title: String,
    val id: String,
    val params: String? = null,
    val query: String? = null,
    val subtitle: String = "",
    val artwork: String? = null,
    /** Zusatzbereich auf „Entdecken“, der je nach Konto oder Region fehlen kann: bei Fehlern still ausblenden. */
    val optional: Boolean = false,
)

/**
 * YouTube Music, Spotify und Music Assistant hinter einer Schnittstelle, damit „Jetzt läuft“, Bibliothek und Suche
 * für alle Dienste dieselbe Oberfläche nutzen. Alle Werte lesen den Compose-Zustand der Datenschicht.
 */
internal sealed interface MusicSource {
    val service: MusicService
    val current: MusicEntry?
    val playing: Boolean
    val loading: Boolean
    val position: Long
    val duration: Long
    val shuffle: Boolean
    val repeat: Boolean
    val error: String?
    val hasNext: Boolean
    /** Titel nach dem laufenden, in Abspielreihenfolge, mit der Position zum Anspringen (null: nicht anspringbar). */
    val upNext: List<Pair<Int?, MusicEntry>>
    /** Zeilen auf „Entdecken“, je ein Karussell. */
    val discover: List<MusicRoute>
    /** Bereiche der Bibliothek, oben als Auswahl. */
    val library: List<MusicRoute>

    fun toggle()
    fun next()
    fun previous()
    fun seek(ms: Long)
    fun toggleShuffle()
    fun toggleRepeat()
    fun jumpTo(index: Int)
    fun refreshQueue() {}
    suspend fun load(route: MusicRoute, continuation: String? = null): MusicPage
    fun isTrack(entry: MusicEntry): Boolean
    /** Spielt [entry] und reiht die übrigen Titel der Seite dahinter ein. */
    fun play(entry: MusicEntry, page: MusicPage, route: MusicRoute)
    /** Ganze Seite abspielen; ohne Titel (z. B. fremde Spotify-Playlists) der Kontext selbst. */
    fun playAll(page: MusicPage, route: MusicRoute, shuffled: Boolean)
    fun canPlayAll(page: MusicPage, route: MusicRoute): Boolean

    data object YouTube : MusicSource {
        override val service = MusicService.YouTubeMusic
        override val current get() = DirectMusic.current
        override val playing get() = DirectMusic.playing
        override val loading get() = DirectMusic.loading
        override val position get() = DirectMusic.position
        override val duration get() = DirectMusic.duration
        override val shuffle get() = DirectMusic.shuffle
        override val repeat get() = DirectMusic.repeat
        override val error get() = DirectMusic.error
        override val hasNext get() = DirectMusic.hasNext
        override val upNext get() = DirectMusic.queue.withIndex().drop(DirectMusic.index + 1).map { (i, e) -> i to e }
        override val discover = listOf(
            MusicRoute(AppText.get(R.string.music_sec_recently_played), "FEmusic_history"),
            MusicRoute(AppText.get(R.string.music_sec_for_you), "FEmusic_home"),
            MusicRoute(AppText.get(R.string.music_sec_mixes), "FEmusic_mixed_for_you", optional = true),
            MusicRoute(AppText.get(R.string.music_sec_new_releases), "FEmusic_new_releases_albums", optional = true),
            MusicRoute(AppText.get(R.string.music_sec_charts), "FEmusic_charts", optional = true),
            MusicRoute(AppText.get(R.string.music_sec_your_playlists), "FEmusic_liked_playlists"),
            MusicRoute(AppText.get(R.string.music_sec_liked_tracks), "VLLM", optional = true),
            MusicRoute(AppText.get(R.string.music_sec_podcasts), "FEmusic_non_music_audio", optional = true),
        )
        override val library = listOf(
            MusicRoute(AppText.get(R.string.music_sec_playlists), "FEmusic_liked_playlists"),
            MusicRoute(AppText.get(R.string.music_sec_albums), "FEmusic_liked_albums"),
            MusicRoute(AppText.get(R.string.music_sec_liked_tracks), "VLLM"),
            MusicRoute(AppText.get(R.string.music_sec_overview), "FEmusic_library_landing"),
        )
        override fun toggle() = DirectMusic.toggle()
        override fun next() = DirectMusic.next()
        override fun previous() = DirectMusic.previous()
        override fun seek(ms: Long) = DirectMusic.seek(ms)
        override fun toggleShuffle() = DirectMusic.toggleShuffle()
        override fun toggleRepeat() = DirectMusic.toggleRepeat()
        override fun jumpTo(index: Int) = DirectMusic.select(index)
        override suspend fun load(route: MusicRoute, continuation: String?) =
            if (route.query != null) DirectMusic.client.search(route.query, continuation) else DirectMusic.client.browse(route.id, route.params, continuation)
        override fun isTrack(entry: MusicEntry) = entry.video
        private fun tail(page: MusicPage, route: MusicRoute) = page.continuation?.let { QueueTail(route.id, route.params, route.query, it) }
        override fun play(entry: MusicEntry, page: MusicPage, route: MusicRoute) = DirectMusic.play(entry, page.entries, tail(page, route))
        override fun canPlayAll(page: MusicPage, route: MusicRoute) = page.entries.any { it.video }
        override fun playAll(page: MusicPage, route: MusicRoute, shuffled: Boolean) {
            val tracks = page.entries.filter { it.video }.ifEmpty { return }
            DirectMusic.play(if (shuffled) tracks.random() else tracks.first(), tracks, tail(page, route))
            if (shuffled) DirectMusic.toggleShuffle()
        }
    }

    data object SpotifyConnect : MusicSource {
        override val service = MusicService.Spotify
        override val current get() = Spotify.current
        override val playing get() = Spotify.playing
        override val loading get() = Spotify.busy && Spotify.current == null
        override val position get() = Spotify.position
        override val duration get() = Spotify.duration
        override val shuffle get() = Spotify.shuffle
        override val repeat get() = Spotify.repeat
        override val error get() = Spotify.error
        override val hasNext get() = Spotify.current != null
        // Die Spotify-API kann die Warteschlange nur zeigen, nicht anspringen.
        override val upNext get() = Spotify.queue.map { null to it }
        override val discover = listOf(
            MusicRoute(AppText.get(R.string.music_sec_recently_heard), SpotifyClient.RECENT),
            MusicRoute(AppText.get(R.string.music_sec_your_playlists), SpotifyClient.PLAYLISTS),
            MusicRoute(AppText.get(R.string.music_sec_new_releases), SpotifyClient.NEW_RELEASES, optional = true),
            MusicRoute(AppText.get(R.string.music_sec_liked_songs), SpotifyClient.LIKED, optional = true),
            MusicRoute(AppText.get(R.string.music_sec_your_albums), SpotifyClient.ALBUMS),
            MusicRoute(AppText.get(R.string.music_sec_your_podcasts), SpotifyClient.SHOWS, optional = true),
        )
        override val library = listOf(
            MusicRoute(AppText.get(R.string.music_sec_playlists), SpotifyClient.PLAYLISTS),
            MusicRoute(AppText.get(R.string.music_sec_albums), SpotifyClient.ALBUMS),
            MusicRoute(AppText.get(R.string.music_sec_liked_songs), SpotifyClient.LIKED),
            MusicRoute(AppText.get(R.string.music_sec_recently_heard), SpotifyClient.RECENT),
        )
        override fun toggle() = Spotify.toggle()
        override fun next() = Spotify.next()
        override fun previous() = Spotify.previous()
        override fun seek(ms: Long) = Spotify.seek(ms)
        override fun toggleShuffle() = Spotify.toggleShuffle()
        override fun toggleRepeat() = Spotify.toggleRepeat()
        override fun jumpTo(index: Int) = Unit
        override fun refreshQueue() = Spotify.loadQueue()
        override suspend fun load(route: MusicRoute, continuation: String?): MusicPage {
            val client = Spotify.client ?: return MusicPage(emptyList())
            return if (route.query != null) client.search(route.query, continuation) else client.browse(route.id, continuation)
        }
        override fun isTrack(entry: MusicEntry) = entry.id.startsWith("spotify:track:")
        /** Playlists und Alben spielt Spotify als Kontext mit eigener Warteschlange. */
        private fun contextOf(route: MusicRoute) = route.id.takeIf { it.startsWith("spotify:playlist:") || it.startsWith("spotify:album:") || it.startsWith("spotify:show:") }
        override fun play(entry: MusicEntry, page: MusicPage, route: MusicRoute) =
            Spotify.play(entry.copy(video = true), page.entries.map { if (isTrack(it)) it.copy(video = true) else it }, contextOf(route))
        override fun canPlayAll(page: MusicPage, route: MusicRoute) =
            contextOf(route) != null || route.id.startsWith("spotify:artist:") || page.entries.any(::isTrack)
        override fun playAll(page: MusicPage, route: MusicRoute, shuffled: Boolean) {
            if (shuffled != Spotify.shuffle) Spotify.toggleShuffle()
            val context = contextOf(route) ?: route.id.takeIf { it.startsWith("spotify:artist:") }
            if (context != null) { Spotify.playContext(context); return }
            val tracks = page.entries.filter(::isTrack).map { it.copy(video = true) }.ifEmpty { return }
            Spotify.play(if (shuffled) tracks.random() else tracks.first(), tracks, null)
        }
    }

    /**
     * Music Assistant über Home Assistant: spielt auf seinen Playern, die Bereiche kommen aus dessen Bibliothek.
     * [MusicRoute.params] trägt den Medientyp, den browse_media zum Öffnen braucht.
     */
    data object Mass : MusicSource {
        override val service = MusicService.MusicAssistant
        override val current get() = MusicAssistant.current
        override val playing get() = MusicAssistant.playing
        override val loading get() = MusicAssistant.loading
        override val position get() = MusicAssistant.position
        override val duration get() = MusicAssistant.duration
        override val shuffle get() = MusicAssistant.shuffle
        override val repeat get() = MusicAssistant.repeat
        override val error get() = MusicAssistant.error
        override val hasNext get() = MusicAssistant.current != null
        override val upNext get() = listOfNotNull(MusicAssistant.next).map { null to it }
        // Bis die Bereiche geladen sind, zeigt die Wurzel sie als Kacheln zum Öffnen.
        override val discover get() = MusicAssistant.sections.map { MusicRoute(sectionTitle(it.title), it.id, it.type) }
            .ifEmpty { listOf(MusicRoute(AppText.get(R.string.music_sec_overview), "")) }
        override val library get() = discover
        override fun toggle() = MusicAssistant.toggle()
        override fun next() = MusicAssistant.next()
        override fun previous() = MusicAssistant.previous()
        override fun seek(ms: Long) = MusicAssistant.seek(ms)
        override fun toggleShuffle() = MusicAssistant.toggleShuffle()
        override fun toggleRepeat() = MusicAssistant.toggleRepeat()
        override fun jumpTo(index: Int) = Unit
        override fun refreshQueue() = MusicAssistant.loadQueue()
        /** Music Assistant benennt seine Bereiche englisch. */
        private fun sectionTitle(title: String) = when (title.lowercase()) {
            "artists" -> AppText.get(R.string.music_sec_artists)
            "albums" -> AppText.get(R.string.music_sec_albums)
            "tracks" -> AppText.get(R.string.music_sec_tracks)
            "radio", "radios" -> AppText.get(R.string.music_sec_radio)
            "audiobooks" -> AppText.get(R.string.music_sec_audiobooks)
            else -> title
        }
        override suspend fun load(route: MusicRoute, continuation: String?): MusicPage =
            if (route.query != null) MusicAssistant.search(route.query) else MusicAssistant.browse(route.id, route.params)
        override fun isTrack(entry: MusicEntry) = entry.video
        private fun isContext(route: MusicRoute) = route.query == null && route.params in setOf("album", "playlist", "artist")
        override fun play(entry: MusicEntry, page: MusicPage, route: MusicRoute) {
            val tracks = page.entries.filter(::isTrack)
            MusicAssistant.play(tracks.dropWhile { it != entry }.ifEmpty { listOf(entry) })
        }
        override fun canPlayAll(page: MusicPage, route: MusicRoute) = isContext(route) || page.entries.any(::isTrack)
        override fun playAll(page: MusicPage, route: MusicRoute, shuffled: Boolean) {
            if (isContext(route)) { MusicAssistant.playContext(route.id, route.params, shuffled); return }
            val tracks = page.entries.filter(::isTrack).ifEmpty { return }
            MusicAssistant.play(if (shuffled) tracks.shuffled() else tracks)
        }
    }

    companion object {
        fun of(service: MusicService): MusicSource = when (service) {
            MusicService.YouTubeMusic -> YouTube
            MusicService.Spotify -> SpotifyConnect
            MusicService.MusicAssistant -> Mass
        }
    }
}
