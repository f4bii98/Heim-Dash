package de.homedash.ui.music

import android.media.session.PlaybackState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.MusicApp as MusicProvider

/** Official music apps own login and audio; Home-Dash controls their Android media sessions. */
@Composable
fun DeviceMusicApp(modifier: Modifier = Modifier) {
    val playback = rememberDevicePlayback()
    val info = playback.current
    var showQueue by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF25233D), Color(0xFF10121C))))) {
        val compact = maxWidth < 900.dp
        Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 84.dp, bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Musik", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                FilterChip(selected = playback.selectedApp == null, onClick = { playback.select(null) }, label = { Text("Automatisch") })
                listOf(MusicProvider.YouTubeMusic, MusicProvider.Spotify).forEach { app ->
                    FilterChip(selected = playback.selectedApp == app, onClick = { playback.select(app) }, label = { Text(app.label) })
                }
            }
            if (!playback.hasAccess) {
                Text("Musiksteuerung verbinden", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text("Erlaube Home-Dash den Benachrichtigungszugriff, um YouTube Music und Spotify im Hintergrund zu steuern.")
                Button(onClick = playback::requestAccess) { Text("Zugriff erlauben") }
            } else if (info == null) {
                Text(playback.selectedApp?.let { if (playback.isInstalled(it)) "${it.label}: noch keine Wiedergabe" else "${it.label} ist noch nicht installiert" } ?: "Wähle deinen Musikdienst", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text("Öffne die Musik-App, melde dich an und starte einen Titel. Kehre anschließend über Home zu Home-Dash zurück. Hier steuerst du die laufende Musik.")
            }
            if (info != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 200.dp else 300.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                        val art = info.art
                        if (art != null) Image(art, "Albumcover", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(96.dp), tint = Color.White.copy(alpha = 0.5f))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${info.app} · ${playback.output}", color = Color.White.copy(alpha = 0.65f))
                        Text(info.title, fontSize = if (compact) 28.sp else 38.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(info.artist, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (info.durationMs > 0) {
                            var dragging by remember(info.title, info.artist, info.durationMs) { mutableStateOf<Float?>(null) }
                            Slider(
                                value = dragging ?: (info.positionMs.toFloat() / info.durationMs).coerceIn(0f, 1f),
                                onValueChange = { dragging = it },
                                onValueChangeFinished = { dragging?.let { playback.seek((it * info.durationMs).toLong()) }; dragging = null },
                                enabled = info.supports(PlaybackState.ACTION_SEEK_TO),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(time(info.positionMs))
                                Text(time(info.durationMs))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            MediaButton(R.drawable.ic_skip_previous, "Vorheriger Titel", info.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS), playback::previous)
                            MediaButton(if (info.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (info.playing) "Pause" else "Abspielen", info.supports(PlaybackState.ACTION_PLAY_PAUSE or if (info.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY), playback::toggle)
                            MediaButton(R.drawable.ic_skip_next, "Nächster Titel", info.supports(PlaybackState.ACTION_SKIP_TO_NEXT), playback::next)
                        }
                        TextButton(onClick = { showQueue = !showQueue }) { Text(if (showQueue) "Warteschlange ausblenden" else "Warteschlange anzeigen") }
                    }
                }
                if (showQueue) {
                    Text("Warteschlange", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (playback.queue.isEmpty()) Text("${info.app} stellt keine Warteschlange bereit. Weitere Musik wählst du direkt in der App aus.")
                    playback.queue.forEach { item ->
                        OutlinedButton(onClick = { playback.playQueueItem(item.id) }, enabled = item.id != -1L && info.supports(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(4.dp)) {
                                Text((if (item.id == playback.activeQueueId) "▶ " else "") + item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (item.artist.isNotBlank()) Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(MusicProvider.YouTubeMusic, MusicProvider.Spotify).forEach { app ->
                    OutlinedButton(onClick = { playback.open(app) }) {
                        Text(if (playback.isInstalled(app)) "${app.label} öffnen" else "${app.label} installieren")
                    }
                }
            }
            Text("Anmeldung, Suche und Playlist-Auswahl erfolgen in der Musik-App. Für Musik im Hintergrund benötigt YouTube Music ein Premium-Abo.", color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
            playback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun MediaButton(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(64.dp)) {
        Icon(painterResource(icon), label, Modifier.size(40.dp), tint = Color.White.copy(alpha = if (enabled) 1f else 0.3f))
    }
}

private fun time(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
