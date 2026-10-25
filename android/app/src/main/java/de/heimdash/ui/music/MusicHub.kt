package de.heimdash.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.ui.components.pressable
import de.heimdash.ui.settings.Segmented
import de.heimdash.ui.theme.HdColors

/** Verlauf der Icon-Kachel je Dienst, hell oben, dunkel unten. */
/** Originallogo: Hintergrund und Farbe des Zeichens, wie der Dienst es selbst zeigt. */
internal val MusicService.logoBackground get() = when (this) {
    MusicService.YouTubeMusic -> Color.White
    MusicService.Spotify -> Color.Black
}
internal val MusicService.logoColor get() = when (this) {
    MusicService.YouTubeMusic -> Color(0xFFFF0000)
    MusicService.Spotify -> Color(0xFF1ED760)
}

internal val MusicService.logo get() = when (this) {
    MusicService.YouTubeMusic -> R.drawable.ic_logo_youtubemusic
    MusicService.Spotify -> R.drawable.ic_logo_spotify
}

/** Icon-Kachel eines Musikdienstes im Stil eines App-Icons. */
@Composable
fun MusicServiceIcon(service: MusicService, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(service.logoBackground), contentAlignment = Alignment.Center) {
        Icon(painterResource(service.logo), service.label, tint = service.logoColor, modifier = Modifier.size(size * 0.7f))
    }
}

/** Musik-App: zeigt den gewählten Dienst; sind beide verbunden, wechselt man oben zwischen ihnen. */
@Composable
fun MusicApp(modifier: Modifier = Modifier) {
    var connecting by remember { mutableStateOf<MusicService?>(null) }
    val active = MusicServices.active
    val switcher: (@Composable () -> Unit)? = if (MusicServices.connected.size > 1) ({
        val services = MusicService.entries
        Segmented(services.map { it.label }, services.indexOf(active), onSelect = { MusicServices.select(services[it]) })
    }) else null
    when {
        connecting == MusicService.YouTubeMusic -> YouTubeLogin(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF131724)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
        connecting == MusicService.Spotify -> SpotifyConnect(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF121614)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
        active == MusicService.YouTubeMusic -> YouTubeMusicApp(modifier, switcher)
        active == MusicService.Spotify -> SpotifyMusicApp(modifier, switcher)
        else -> MusicWelcome(onConnect = { connecting = it }, modifier)
    }
}

@Composable
private fun MusicWelcome(onConnect: (MusicService) -> Unit, modifier: Modifier) {
    Box(modifier.fillMaxSize().background(Color(0xFF131724)).padding(40.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
            Text("Deine Musik. Direkt hier.", fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text("Verbinde einen Musikdienst. Suche, Playlists und Steuerung bleiben in HeimDash.", fontSize = 18.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
                MusicService.entries.forEachIndexed { i, service ->
                    if (i > 0) Box(Modifier.padding(start = 84.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
                    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = { onConnect(service) }).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        MusicServiceIcon(service, 48.dp)
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(service.label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (service == MusicService.Spotify) "Wiedergabe per Spotify Connect · Premium" else "Wiedergabe direkt auf dem Tablet", fontSize = 15.sp, color = HdColors.TextSecondary)
                        }
                        Text("Verbinden", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF6AB8FF))
                    }
                }
            }
        }
    }
}

/** Kachel und Face: zeigen den aktiven Dienst. */
@Composable
fun MusicWidget(modifier: Modifier = Modifier) {
    if (MusicServices.active == MusicService.Spotify) SpotifyWidget(modifier) else DirectMusicWidget(modifier)
}
