package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic

/** Musikdienste, die HeimDash direkt anbindet. */
enum class MusicService(val label: String) {
    YouTubeMusic("YouTube Music"),
    Spotify("Spotify");

    val connected get() = when (this) {
        YouTubeMusic -> DirectMusic.connected
        Spotify -> de.heimdash.data.spotify.Spotify.connected
    }
    val accountName get() = when (this) {
        YouTubeMusic -> DirectMusic.accountName
        Spotify -> de.heimdash.data.spotify.Spotify.accountName
    }
}

/** Welcher Dienst in Musik-App, Kachel und Face gezeigt wird. */
object MusicServices {
    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences("music", Context.MODE_PRIVATE) }
    var preferred by mutableStateOf(MusicService.YouTubeMusic)
        private set

    fun init(context: Context) {
        this.context = context.applicationContext
        DirectMusic.init(context)
        Spotify.init(context)
        preferred = MusicService.entries.firstOrNull { it.name == prefs.getString("service", null) } ?: MusicService.YouTubeMusic
        LastPlayed.init(context)
    }

    fun select(service: MusicService) {
        preferred = service
        prefs.edit { putString("service", service.name) }
    }

    /** Der bevorzugte Dienst, solange er verbunden ist; sonst der andere verbundene. */
    val active: MusicService?
        get() = preferred.takeIf { it.connected } ?: MusicService.entries.firstOrNull { it.connected }

    val connected get() = MusicService.entries.filter { it.connected }
}
