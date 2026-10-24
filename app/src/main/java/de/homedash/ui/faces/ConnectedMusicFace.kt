package de.homedash.ui.faces

import android.media.session.PlaybackState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import de.homedash.ui.music.rememberDevicePlayback

@Composable
fun MusicFace(modifier: Modifier = Modifier) {
    if (de.homedash.data.HaMusic.dashboardMode) {
        BoxWithConstraints(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            de.homedash.ui.music.HomeAssistantMusicWidget(Modifier.size(minOf(maxWidth, maxHeight) * 0.9f).clip(RoundedCornerShape(28.dp)))
        }
        return
    }
    val playback = rememberDevicePlayback()
    val info = playback.current
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.9f
        Box(Modifier.size(side).clip(RoundedCornerShape(side * 0.06f)).background(Color(0xFF292239))) {
            val art = info?.art
            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(painterResource(R.drawable.ic_music_note), null, Modifier.align(Alignment.Center).size(120.dp), tint = Color.White.copy(alpha = 0.3f))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(28.dp)) {
                Text(info?.title ?: "Musik", fontSize = 36.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(info?.artist ?: "YouTube Music · Spotify", fontSize = 22.sp, maxLines = 1)
                if (info != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(info.app, Modifier.weight(1f))
                        IconButton(onClick = playback::previous, enabled = info.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) { Icon(painterResource(R.drawable.ic_skip_previous), "Vorheriger Titel") }
                        IconButton(onClick = playback::toggle, enabled = info.supports(PlaybackState.ACTION_PLAY_PAUSE or if (info.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY)) { Icon(painterResource(if (info.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (info.playing) "Pause" else "Abspielen") }
                        IconButton(onClick = playback::next, enabled = info.supports(PlaybackState.ACTION_SKIP_TO_NEXT)) { Icon(painterResource(R.drawable.ic_skip_next), "Nächster Titel") }
                    }
                } else {
                    TextButton(onClick = { if (playback.hasAccess) playback.openPlayer() else playback.requestAccess() }) {
                        Text(if (playback.hasAccess) "Musik-App öffnen" else "Musiksteuerung verbinden")
                    }
                }
            }
        }
        Text(playback.output, Modifier.align(Alignment.TopEnd).padding(28.dp), color = Color.White.copy(alpha = 0.6f))
    }
}
