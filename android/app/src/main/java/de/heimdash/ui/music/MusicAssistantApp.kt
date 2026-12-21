package de.heimdash.ui.music

import de.heimdash.ui.AppText
import de.heimdash.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import de.heimdash.data.HaMusicPlayer
import de.heimdash.data.MusicAssistant

internal val MusicAssistantBlue = Color(0xFF18BCF2)

/** Hält Fortschritt und Bereiche von Music Assistant aktuell, solange die aufrufende Ansicht sichtbar ist. */
@Composable
fun WatchMusicAssistant() {
    DisposableEffect(Unit) {
        val release = MusicAssistant.watch()
        onDispose { release() }
    }
}

/** Zustand eines Music-Assistant-Players für die Ausgabewahl. */
internal fun HaMusicPlayer.stateLabel() = when {
    !available -> AppText.get(R.string.music_player_unreachable)
    playing -> listOf(AppText.get(R.string.music_player_playing), artist).filter { it.isNotBlank() }.joinToString(" · ")
    state == "paused" -> AppText.get(R.string.music_player_paused)
    else -> AppText.get(R.string.music_player_ready)
}
