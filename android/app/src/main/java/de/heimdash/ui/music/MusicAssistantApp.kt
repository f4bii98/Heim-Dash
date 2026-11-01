package de.heimdash.ui.music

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
    !available -> "Nicht erreichbar"
    playing -> listOf("Spielt", artist).filter { it.isNotBlank() }.joinToString(" · ")
    state == "paused" -> "Pausiert"
    else -> "Bereit"
}
