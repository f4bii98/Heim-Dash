package de.heimdash.ui.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import de.heimdash.data.spotify.Spotify

/** Hält den Spotify-Zustand aktuell, solange die aufrufende Ansicht sichtbar ist. */
@Composable
fun WatchSpotify() {
    DisposableEffect(Unit) {
        val release = Spotify.watch()
        onDispose { release() }
    }
}

/** Gerätetyp aus der Spotify-API, auf Deutsch. */
internal fun spotifyDeviceType(type: String) = when (type.lowercase()) {
    "tablet" -> "Tablet"
    "smartphone" -> "Smartphone"
    "speaker" -> "Lautsprecher"
    "computer" -> "Computer"
    "tv" -> "Fernseher"
    "castvideo", "castaudio" -> "Chromecast"
    else -> type
}
