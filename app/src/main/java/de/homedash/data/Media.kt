package de.homedash.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Ein Titel mit generiertem Cover (Farbverlauf), solange keine Bilder aus Home Assistant kommen. */
data class Track(val title: String, val artist: String, val album: String, val lengthSec: Int, val cover: List<Color>)

/** Demo-Wiedergabe auf dem Küchenlautsprecher, nach dem Modell einer `media_player.*`-Entität. */
class NowPlaying {
    val queue = listOf(
        Track("Sonnenaufgang", "Lumen", "Morgenlicht", 214, listOf(Color(0xFFFFB36B), Color(0xFFE5486F), Color(0xFF5B3BC2))),
        Track("Nachtzug", "Kobalt", "Fernweh", 251, listOf(Color(0xFF1C2A6B), Color(0xFF2E8BC0), Color(0xFF9BE3DE))),
        Track("Grüner Tee", "Moos", "Stille Räume", 187, listOf(Color(0xFFB8E27A), Color(0xFF3E9B66), Color(0xFF15402E))),
    )
    var index by mutableStateOf(0)
        private set
    var playing by mutableStateOf(true)
        private set
    val speaker = "Küche · Lautsprecher"
    val track get() = queue[index]

    fun toggle() {
        playing = !playing
    }

    fun next() {
        index = (index + 1) % queue.size
    }

    fun previous() {
        index = (index - 1 + queue.size) % queue.size
    }
}
