package de.heimdash.ui.music

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.ui.components.pressable

/** Spotify und YouTube Music hinter einer Oberfläche: immer der aktive Dienst aus [MusicServices]. */
private object ActiveMusic {
    val service get() = MusicServices.active
    val track: MusicEntry? get() = when (service) {
        MusicService.Spotify -> Spotify.current
        MusicService.YouTubeMusic -> DirectMusic.current
        null -> null
    }
    val playing get() = when (service) {
        MusicService.Spotify -> Spotify.playing
        MusicService.YouTubeMusic -> DirectMusic.playing
        null -> false
    }
    val hasNext get() = if (service == MusicService.YouTubeMusic) DirectMusic.hasNext else track != null

    /** Zweite Zeile: Fehler, Ladezustand oder Interpret, bei Spotify mit dem Connect-Gerät. */
    val status: String get() = when (service) {
        null -> "YouTube Music oder Spotify in der Musik-App verbinden"
        MusicService.YouTubeMusic -> DirectMusic.error ?: if (DirectMusic.loading) "Wird geladen …" else DirectMusic.current?.subtitle ?: "Musik in der Musik-App auswählen"
        MusicService.Spotify -> Spotify.error ?: Spotify.current?.let { listOfNotNull(it.subtitle.ifBlank { null }, Spotify.device?.name).joinToString(" · ") } ?: "Musik in der Musik-App auswählen"
    }

    /** Nur im Zeichnen gelesen, damit der Fortschritt nicht die Kachel neu komponiert. */
    fun progress(): Float {
        val (position, duration) = when (service) {
            MusicService.Spotify -> Spotify.position to Spotify.duration
            MusicService.YouTubeMusic -> DirectMusic.position to DirectMusic.duration
            null -> 0L to 0L
        }
        return if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    }

    fun toggle() {
        when (service) {
            MusicService.Spotify -> Spotify.toggle()
            MusicService.YouTubeMusic -> DirectMusic.toggle()
            null -> Unit
        }
    }
    fun next() {
        when (service) {
            MusicService.Spotify -> Spotify.next()
            MusicService.YouTubeMusic -> DirectMusic.next()
            null -> Unit
        }
    }
    fun previous() {
        when (service) {
            MusicService.Spotify -> Spotify.previous()
            MusicService.YouTubeMusic -> DirectMusic.previous()
            null -> Unit
        }
    }
}

/**
 * Musikkachel für Startbildschirm und Faces: Cover formatfüllend, unten Titel, Interpret, Fortschritt
 * und Steuerung. Die Rundung gibt der Aufrufer per `clip` vor, damit sie zu den Nachbarkacheln passt.
 * [scale] vergrößert Schrift und Knöpfe für die großen Face-Plätze.
 */
@Composable
fun NowPlayingCard(modifier: Modifier = Modifier, scale: Float = 1f) {
    val service = ActiveMusic.service
    if (service == MusicService.Spotify) WatchSpotify()
    val track = ActiveMusic.track
    val scrim = remember { Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.8f)) }
    Box(modifier.background(if (service == MusicService.Spotify) Color(0xFF16201A) else Color(0xFF24243C))) {
        if (track != null) {
            DirectArtwork(track.artwork, Modifier.fillMaxSize())
        } else {
            // Leerzustand: Logo des verbundenen Dienstes oder eine Note, wenn noch keiner verbunden ist.
            Box(Modifier.fillMaxSize().padding(bottom = 56.dp * scale), contentAlignment = Alignment.Center) {
                if (service != null) MusicServiceIcon(service, 64.dp * scale)
                else Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(56.dp * scale))
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(scrim)
                .padding(start = 18.dp * scale, end = 18.dp * scale, top = 28.dp * scale, bottom = 12.dp * scale),
        ) {
            Text(
                track?.title ?: if (service != null) "Gerade läuft nichts" else "Musik",
                fontSize = 20.sp * scale, lineHeight = 24.sp * scale, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                ActiveMusic.status, fontSize = 14.sp * scale, lineHeight = 18.sp * scale, color = Color.White.copy(alpha = 0.75f),
                maxLines = if (track != null) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            if (track != null) {
                Spacer(Modifier.height(10.dp * scale))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp * scale)
                        .clip(CircleShape)
                        .drawBehind {
                            drawRect(Color.White.copy(alpha = 0.25f))
                            drawRect(Color.White, size = Size(size.width * ActiveMusic.progress(), size.height))
                        },
                )
                Spacer(Modifier.height(6.dp * scale))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TransportButton(R.drawable.ic_skip_previous, "Vorheriger Titel", 44.dp * scale, onClick = ActiveMusic::previous)
                    TransportButton(
                        if (ActiveMusic.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (ActiveMusic.playing) "Pause" else "Abspielen",
                        52.dp * scale, filled = true, onClick = ActiveMusic::toggle,
                    )
                    TransportButton(R.drawable.ic_skip_next, "Nächster Titel", 44.dp * scale, enabled = ActiveMusic.hasNext, onClick = ActiveMusic::next)
                }
            }
        }
    }
}

@Composable
private fun TransportButton(@DrawableRes icon: Int, label: String, size: Dp, filled: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .then(if (enabled) Modifier.pressable(pressedScale = 0.85f, onClick = onClick) else Modifier.alpha(0.4f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}
