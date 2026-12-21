package de.heimdash.ui.music

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.LastPlayed
import de.heimdash.data.MusicAssistant
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.ui.components.pressable

/**
 * Spotify, YouTube Music und Music Assistant hinter einer Oberfläche: der Dienst, der gerade spielt, sonst der zuletzt
 * aktive, sonst der in der Musik-App gewählte. Ohne laufenden Player steht der gemerkte Titel aus [LastPlayed].
 */
internal object ActiveMusic {
    val service: MusicService? get() = when {
        DirectMusic.connected && DirectMusic.playing -> MusicService.YouTubeMusic
        Spotify.connected && Spotify.playing -> MusicService.Spotify
        MusicAssistant.playing -> MusicService.MusicAssistant
        else -> LastPlayed.latest?.service ?: MusicServices.active
    }

    /** Titel im Player des Dienstes, falls einer geladen ist. */
    private val live: MusicEntry? get() = when (service) {
        MusicService.Spotify -> Spotify.current
        MusicService.YouTubeMusic -> DirectMusic.current
        MusicService.MusicAssistant -> MusicAssistant.current
        null -> null
    }
    val saved: MusicEntry? get() = service?.let { LastPlayed.tracks[it]?.entry }
    val track: MusicEntry? get() = live ?: saved
    val playing get() = when (service) {
        MusicService.Spotify -> Spotify.playing
        MusicService.YouTubeMusic -> DirectMusic.playing
        MusicService.MusicAssistant -> MusicAssistant.playing
        null -> false
    }
    /** Vor und zurück gibt es nur mit geladenem Player; der gemerkte Titel kennt keine Warteschlange. */
    val hasPrevious get() = live != null
    val hasNext get() = live != null && if (service == MusicService.YouTubeMusic) DirectMusic.hasNext else true

    /** Zweite Zeile: Fehler, Ladezustand oder Interpret, bei Spotify mit dem Connect-Gerät. */
    val status: String get() = when (service) {
        null -> AppText.get(R.string.music_card_connect)
        MusicService.YouTubeMusic -> DirectMusic.error ?: if (DirectMusic.loading) AppText.get(R.string.music_loading) else track?.subtitle ?: AppText.get(R.string.music_card_pick)
        MusicService.Spotify -> Spotify.error ?: track?.let { listOfNotNull(it.subtitle.ifBlank { null }, Spotify.device?.name).joinToString(" · ") } ?: AppText.get(R.string.music_card_pick)
        MusicService.MusicAssistant -> MusicAssistant.error ?: track?.let { listOfNotNull(it.subtitle.ifBlank { null }, MusicAssistant.player?.name).joinToString(" · ") } ?: AppText.get(R.string.music_card_pick)
    }

    /** Nur im Zeichnen gelesen, damit der Fortschritt nicht die Kachel neu komponiert. */
    fun progress(): Float {
        if (live == null) return 0f
        val (position, duration) = when (service) {
            MusicService.Spotify -> Spotify.position to Spotify.duration
            MusicService.YouTubeMusic -> DirectMusic.position to DirectMusic.duration
            MusicService.MusicAssistant -> MusicAssistant.position to MusicAssistant.duration
            null -> 0L to 0L
        }
        return if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    }

    /** Pause oder Fortsetzen; ohne geladenen Player startet der gemerkte Titel beim Dienst neu. */
    fun toggle() {
        when (service) {
            MusicService.YouTubeMusic -> when {
                DirectMusic.current == null -> saved?.let { DirectMusic.play(it, listOf(it)) }
                // Am Ende der Warteschlange setzt Play den letzten Titel von vorn an.
                !DirectMusic.playing && !DirectMusic.loading && DirectMusic.duration > 0 && DirectMusic.position >= DirectMusic.duration - 1000 ->
                    DirectMusic.select(DirectMusic.index)
                else -> DirectMusic.toggle()
            }
            MusicService.Spotify -> when {
                // Ohne aktives Connect-Gerät gibt es keinen Stand zum Fortsetzen: den Titel neu starten.
                !Spotify.playing && Spotify.device == null -> (Spotify.current ?: saved)?.let { Spotify.play(it, listOf(it), null) } ?: Spotify.toggle()
                else -> Spotify.toggle()
            }
            // Der gemerkte Titel ist eine URI von Music Assistant und lässt sich direkt neu starten.
            MusicService.MusicAssistant -> if (MusicAssistant.current == null) saved?.let { MusicAssistant.play(listOf(it)) } else MusicAssistant.toggle()
            null -> Unit
        }
    }
    fun next() {
        when (service) {
            MusicService.Spotify -> Spotify.next()
            MusicService.YouTubeMusic -> DirectMusic.next()
            MusicService.MusicAssistant -> MusicAssistant.next()
            null -> Unit
        }
    }
    fun previous() {
        when (service) {
            MusicService.Spotify -> Spotify.previous()
            MusicService.YouTubeMusic -> DirectMusic.previous()
            MusicService.MusicAssistant -> MusicAssistant.previous()
            null -> Unit
        }
    }
}

/**
 * Musikkachel für Startbildschirm und Faces: Cover formatfüllend, unten Titel, Interpret, Fortschritt
 * und Steuerung. Pausiert oder beendet bleibt der letzte Titel mit Play stehen. Die Rundung gibt der
 * Aufrufer per `clip` vor, damit sie zu den Nachbarkacheln passt. [scale] vergrößert Schrift und Knöpfe
 * für die großen Face-Plätze.
 */
@Composable
fun NowPlayingCard(modifier: Modifier = Modifier, scale: Float = 1f) {
    val service = ActiveMusic.service
    // Spotify mitlesen, solange es angezeigt wird oder auf YouTube Music gerade nichts läuft.
    if (service == MusicService.Spotify || (Spotify.connected && !DirectMusic.playing)) WatchSpotify()
    if (service == MusicService.MusicAssistant) WatchMusicAssistant()
    val track = ActiveMusic.track
    val scrim = remember { Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.8f)) }
    var choosing by remember { mutableStateOf(false) }
    Box(modifier) {
        if (track != null) {
            DirectArtwork(track.artwork, Modifier.fillMaxSize()) { CoverPlaceholder(service, Modifier.fillMaxSize()) }
        } else {
            // Leerzustand: Logo des verbundenen Dienstes oder eine Note, wenn noch keiner verbunden ist.
            CoverPlaceholder(service, Modifier.fillMaxSize(), glyph = false)
            Box(Modifier.fillMaxSize().padding(bottom = 56.dp * scale), contentAlignment = Alignment.Center) {
                if (service != null) MusicServiceIcon(service, 64.dp * scale)
                else Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(56.dp * scale))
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
                track?.title ?: if (service != null) stringResource(R.string.music_card_idle) else stringResource(R.string.music_title),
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
                    TransportButton(R.drawable.ic_skip_previous, stringResource(R.string.music_prev_track), 44.dp * scale, enabled = ActiveMusic.hasPrevious, onClick = ActiveMusic::previous)
                    TransportButton(
                        if (ActiveMusic.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (ActiveMusic.playing) stringResource(R.string.music_pause) else stringResource(R.string.music_play),
                        52.dp * scale, filled = true, onClick = ActiveMusic::toggle,
                    )
                    TransportButton(R.drawable.ic_skip_next, stringResource(R.string.music_next_track), 44.dp * scale, enabled = ActiveMusic.hasNext, onClick = ActiveMusic::next)
                }
            }
        }
        // Geräteauswahl wie AirPlay: oben rechts, öffnet die Ausgaben als Ebene über der Kachel.
        if (!choosing) OutputButton(36.dp * scale, onClick = { choosing = true }, Modifier.align(Alignment.TopEnd).padding(10.dp * scale))
        AnimatedVisibility(choosing, Modifier.matchParentSize(), enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            OutputChooser(service, onClose = { choosing = false }, Modifier.fillMaxSize(), scale = scale.coerceAtMost(1.15f))
        }
    }
}

/** Grundfarbe des Ersatz-Covers je Dienst. */
private val MusicService?.coverTint get() = when (this) {
    MusicService.YouTubeMusic -> Color(0xFFFF3B5C)
    MusicService.Spotify -> Color(0xFF1ED760)
    MusicService.MusicAssistant -> MusicAssistantBlue
    null -> Color(0xFFFA2D48)
}

/**
 * Ersatz-Cover wie bei Apple Music: schräger grauer Verlauf, leicht im Ton des Dienstes, mit Note.
 * Die Rundung kommt wie beim echten Cover vom Aufrufer.
 */
@Composable
internal fun CoverPlaceholder(service: MusicService?, modifier: Modifier = Modifier, glyph: Boolean = true) {
    val brush = remember(service) {
        val tint = service.coverTint
        Brush.linearGradient(listOf(lerp(Color(0xFF6A6A76), tint, 0.42f), lerp(Color(0xFF1C1C24), tint, 0.16f)), start = Offset.Zero, end = Offset.Infinite)
    }
    Box(modifier.background(brush), contentAlignment = Alignment.Center) {
        if (glyph) Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.62f), modifier = Modifier.fillMaxSize(0.38f))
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

/**
 * Musik im Kontrollzentrum wie bei HomeView: oben kleines Cover, Titel, Interpret und der Ausgabe-Knopf, darunter
 * Fortschritt und Zurück / Play / Weiter. Der Hintergrund (Glas) kommt vom Aufrufer.
 */
@Composable
fun CompactNowPlaying(modifier: Modifier = Modifier) {
    val service = ActiveMusic.service
    if (service == MusicService.Spotify || (Spotify.connected && !DirectMusic.playing)) WatchSpotify()
    if (service == MusicService.MusicAssistant) WatchMusicAssistant()
    val track = ActiveMusic.track
    var choosing by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // Schmal (wie ein 2×2-Modul bei Apple) steht der Titel unter Cover und Ausgabe-Knopf, damit er lesbar bleibt.
        val stacked = maxWidth < 320.dp
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            val title = @Composable { m: Modifier ->
                Column(m) {
                    Text(
                        track?.title ?: if (service != null) stringResource(R.string.music_card_idle) else stringResource(R.string.music_title),
                        fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        ActiveMusic.status, fontSize = 15.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (stacked) {
                Column {
                    Row(verticalAlignment = Alignment.Top) {
                        val cover = Modifier.size(56.dp).clip(de.heimdash.ui.components.SquircleShape(12.dp))
                        if (track != null) DirectArtwork(track.artwork, cover) { CoverPlaceholder(service, Modifier.fillMaxSize()) }
                        else CoverPlaceholder(service, cover)
                        Spacer(Modifier.weight(1f))
                        OutputButton(40.dp, onClick = { choosing = true })
                    }
                    Spacer(Modifier.height(10.dp))
                    title(Modifier.fillMaxWidth())
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                val cover = Modifier.size(60.dp).clip(de.heimdash.ui.components.SquircleShape(12.dp))
                if (track != null) DirectArtwork(track.artwork, cover) { CoverPlaceholder(service, Modifier.fillMaxSize()) }
                else CoverPlaceholder(service, cover)
                Spacer(Modifier.width(12.dp))
                title(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OutputButton(44.dp, onClick = { choosing = true })
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .drawBehind {
                        drawRect(Color.White.copy(alpha = 0.22f))
                        drawRect(Color.White.copy(alpha = 0.9f), size = Size(size.width * ActiveMusic.progress(), size.height))
                    },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                TransportButton(R.drawable.ic_skip_previous, stringResource(R.string.music_prev_track), if (stacked) 46.dp else 52.dp, enabled = ActiveMusic.hasPrevious, onClick = ActiveMusic::previous)
                TransportButton(
                    if (ActiveMusic.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (ActiveMusic.playing) stringResource(R.string.music_pause) else stringResource(R.string.music_play),
                    if (stacked) 54.dp else 60.dp, enabled = track != null, onClick = ActiveMusic::toggle,
                )
                TransportButton(R.drawable.ic_skip_next, stringResource(R.string.music_next_track), if (stacked) 46.dp else 52.dp, enabled = ActiveMusic.hasNext, onClick = ActiveMusic::next)
            }
        }
        AnimatedVisibility(choosing, Modifier.matchParentSize(), enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            OutputChooser(service, onClose = { choosing = false }, Modifier.fillMaxSize())
        }
    }
}
