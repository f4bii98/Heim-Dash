package de.heimdash.data

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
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
    Spotify("Spotify"),
    MusicAssistant("Music Assistant");

    val connected get() = when (this) {
        YouTubeMusic -> DirectMusic.connected
        Spotify -> de.heimdash.data.spotify.Spotify.connected
        MusicAssistant -> de.heimdash.data.MusicAssistant.connected
    }
    /** Music Assistant hat kein Konto im Tablet; seine Dienste meldet man in Music Assistant selbst an. */
    val accountName get() = when (this) {
        YouTubeMusic -> DirectMusic.accountName
        Spotify -> de.heimdash.data.spotify.Spotify.accountName
        MusicAssistant -> if (connected) "Home Assistant" else null
    }
}

/** Welcher Dienst in Musik-App, Kachel und Face gezeigt wird. */
object MusicServices {
    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences("music", Context.MODE_PRIVATE) }
    var preferred by mutableStateOf(MusicService.YouTubeMusic)
        private set
    private var owner: String? = null

    fun init(context: Context) {
        this.context = context.applicationContext
        DirectMusic.init(context)
        Spotify.init(context)
        MusicAssistant.init(context)
        preferred = MusicService.entries.firstOrNull { it.name == prefs.getString("service", null) } ?: MusicService.YouTubeMusic
        LastPlayed.init(context)
        // Wer angemeldet ist, bestimmt das Musikkonto; die Haushaltsansicht behält das bisherige.
        val people = ProfileStore.of(context)
        MainScope().launch {
            snapshotFlow { ProfileAccounts.ownerFor(people.active, people.profiles, owner) }.collect {
                owner = it
                if (!DirectMusic.playing && !DirectMusic.loading && DirectMusic.current == null) DirectMusic.switchTo(it)
                Spotify.switchTo(it)
            }
        }
    }

    /** Beide Dienste auf das Konto von [profileId]; auch fürs Einrichten einer anderen Person. */
    fun switchTo(profileId: String?) {
        DirectMusic.switchTo(profileId)
        Spotify.switchTo(profileId)
    }

    /** Das Konto, das für das angemeldete Profil gilt. */
    fun followActive() {
        val people = ProfileStore.of(context)
        switchTo(ProfileAccounts.ownerFor(people.active, people.profiles, owner))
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
