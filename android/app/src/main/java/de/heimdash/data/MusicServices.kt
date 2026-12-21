package de.heimdash.data

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.core.content.edit
import java.security.KeyStore
import de.heimdash.data.spotify.Spotify

/** Musikdienste, die HeimDash direkt anbindet. */
enum class MusicService(val label: String) {
    Spotify("Spotify"),
    MusicAssistant("Music Assistant");

    val connected get() = when (this) {
        Spotify -> de.heimdash.data.spotify.Spotify.connected
        MusicAssistant -> de.heimdash.data.MusicAssistant.connected
    }
    /** Music Assistant hat kein Konto im Tablet; seine Dienste meldet man in Music Assistant selbst an. */
    val accountName get() = when (this) {
        Spotify -> de.heimdash.data.spotify.Spotify.accountName
        MusicAssistant -> if (connected) "Home Assistant" else null
    }
}

/** Welcher Dienst in Musik-App, Kachel und Face gezeigt wird. */
object MusicServices {
    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences("music", Context.MODE_PRIVATE) }
    var preferred by mutableStateOf(MusicService.Spotify)
        private set
    private var owner: String? = null

    /**
     * Frühere Versionen konnten ein YouTube-Music-Konto speichern. Diese Version hat die Anbindung nicht mehr;
     * beim ersten Start werden Zugangsdaten, Schlüssel, Web-Sitzung und gemerkte Titel einmalig gelöscht.
     */
    private fun removeLegacyYouTube() {
        if (prefs.getBoolean("youtube_removed", false)) return
        runCatching { context.deleteSharedPreferences("youtube_account") }
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("youtube_account_v1") }
        runCatching { CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() } }
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching { context.getSharedPreferences("last_played", Context.MODE_PRIVATE).edit { remove("YouTubeMusic") } }
        val oldChoice = prefs.getString("service", null) == "YouTubeMusic"
        prefs.edit {
            if (oldChoice) remove("service")
            putBoolean("youtube_removed", true)
        }
    }

    fun init(context: Context) {
        this.context = context.applicationContext
        removeLegacyYouTube()
        Spotify.init(context)
        MusicAssistant.init(context)
        preferred = MusicService.entries.firstOrNull { it.name == prefs.getString("service", null) } ?: MusicService.Spotify
        LastPlayed.init(context)
        // Wer angemeldet ist, bestimmt das Musikkonto; die Haushaltsansicht behält das bisherige.
        val people = ProfileStore.of(context)
        MainScope().launch {
            snapshotFlow { ProfileAccounts.ownerFor(people.active, people.profiles, owner) }.collect {
                owner = it
                Spotify.switchTo(it)
            }
        }
    }

    /** Der Dienst auf das Konto von [profileId]; auch fürs Einrichten einer anderen Person. */
    fun switchTo(profileId: String?) {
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
