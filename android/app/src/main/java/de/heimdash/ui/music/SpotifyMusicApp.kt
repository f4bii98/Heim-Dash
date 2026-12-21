package de.heimdash.ui.music

import de.heimdash.ui.AppText
import de.heimdash.R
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
    "tablet" -> AppText.get(R.string.music_dev_tablet)
    "smartphone" -> AppText.get(R.string.music_dev_phone)
    "speaker" -> AppText.get(R.string.music_dev_speaker)
    "computer" -> AppText.get(R.string.music_dev_computer)
    "tv" -> AppText.get(R.string.music_dev_tv)
    "castvideo", "castaudio" -> AppText.get(R.string.music_dev_cast)
    else -> type
}
