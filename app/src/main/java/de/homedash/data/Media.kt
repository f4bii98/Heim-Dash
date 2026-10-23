package de.homedash.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Wie das generierte Cover gemalt wird. */
enum class CoverStyle { Orbs, Stripes, Waves, Grid, Sun }

/** Ein Titel mit generiertem Cover (Farbverlauf), solange keine Bilder aus Home Assistant kommen. */
data class Track(
    val title: String,
    val artist: String,
    val album: String,
    val lengthSec: Int,
    val cover: List<Color>,
    val style: CoverStyle = CoverStyle.Orbs,
)

/** Demo-Wiedergabe auf dem Küchenlautsprecher, nach dem Modell einer `media_player.*`-Entität. */
class NowPlaying {
    val queue = listOf(
        Track("Sonnenaufgang", "Lumen", "Morgenlicht", 214, listOf(Color(0xFFFFB36B), Color(0xFFE5486F), Color(0xFF5B3BC2)), CoverStyle.Sun),
        Track("Nachtzug", "Kobalt", "Fernweh", 251, listOf(Color(0xFF1C2A6B), Color(0xFF2E8BC0), Color(0xFF9BE3DE)), CoverStyle.Stripes),
        Track("Grüner Tee", "Moos", "Stille Räume", 187, listOf(Color(0xFFB8E27A), Color(0xFF3E9B66), Color(0xFF15402E)), CoverStyle.Orbs),
        Track("Neonregen", "Die Pastelle", "Stadtlichter", 203, listOf(Color(0xFFFF5EAE), Color(0xFF7A3CFF), Color(0xFF13072E)), CoverStyle.Grid),
        Track("Ebbe & Flut", "Salzwasser", "Küste", 236, listOf(Color(0xFF9BE7FF), Color(0xFF2A7FD4), Color(0xFF0B2A5C)), CoverStyle.Waves),
        Track("Honig", "Mira Sol", "Goldene Stunde", 198, listOf(Color(0xFFFFE08A), Color(0xFFF2A33A), Color(0xFF8C3B12)), CoverStyle.Sun),
        Track("Papierflieger", "Kobalt", "Fernweh", 222, listOf(Color(0xFFF4F1EA), Color(0xFFE85D4A), Color(0xFF243B6B)), CoverStyle.Stripes),
        Track("Sternenstaub", "Lumen", "Nachtblau", 265, listOf(Color(0xFF2B1B5C), Color(0xFFB46CE0), Color(0xFFFFD1F0)), CoverStyle.Orbs),
    )
    var index by mutableIntStateOf(0)
        private set
    var playing by mutableStateOf(true)
        private set

    /** Abgelaufene Sekunden im aktuellen Titel. */
    var elapsed by mutableIntStateOf(0)
        private set
    var volume by mutableFloatStateOf(0.6f)
    var shuffle by mutableStateOf(false)
    var repeat by mutableStateOf(true)
    val speaker = "Küche · Lautsprecher"
    val track get() = queue[index]

    /** Die nächsten Titel nach dem aktuellen, in Wiedergabe-Reihenfolge. */
    val upNext get() = (1 until queue.size).map { queue[(index + it) % queue.size] }

    fun toggle() {
        playing = !playing
    }

    fun play(i: Int) {
        index = i.coerceIn(queue.indices)
        elapsed = 0
        playing = true
    }

    fun next() = play((index + 1) % queue.size)

    /** Nach den ersten Sekunden springt Zurück an den Titelanfang, wie bei jedem Player. */
    fun previous() = if (elapsed > 3) seek(0) else play((index - 1 + queue.size) % queue.size)

    fun seek(sec: Int) {
        elapsed = sec.coerceIn(0, track.lengthSec)
    }

    /** Eine Sekunde weiter; am Titelende folgt der nächste. */
    fun tick() {
        if (!playing) return
        if (++elapsed >= track.lengthSec) next()
    }
}
