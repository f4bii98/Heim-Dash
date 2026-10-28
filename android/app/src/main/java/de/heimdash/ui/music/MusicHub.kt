package de.heimdash.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.ui.components.pressable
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

/**
 * Musik-App: zeigt den gewählten Dienst im Stil von Apple Music. Oben rechts wechselt ein dezentes
 * Segment zwischen YouTube Music und Spotify; ein nicht verbundener Dienst zeigt den Weg zur Einrichtung.
 */
@Composable
fun MusicApp(modifier: Modifier = Modifier) {
    var connecting by remember { mutableStateOf<MusicService?>(null) }
    // Gewählt, aber evtl. noch nicht verbunden; sonst der aktive Dienst.
    var picked by remember { mutableStateOf<MusicService?>(null) }
    val shown = picked ?: MusicServices.active
    val trailing: @Composable RowScope.() -> Unit = {
        if (shown != null) {
            ServiceSwitch(shown) { service -> picked = service; if (service.connected) MusicServices.select(service) }
            if (shown.connected) {
                Spacer(Modifier.width(12.dp))
                AccountButton(shown, onRelogin = { connecting = shown })
            }
        }
    }
    when {
        connecting == MusicService.YouTubeMusic -> YouTubeLogin(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF131724)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
        connecting == MusicService.Spotify -> SpotifyConnect(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF121614)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
        shown == null -> MusicWelcome(onConnect = { connecting = it }, modifier)
        !shown.connected -> NotConnected(shown, trailing, onConnect = { connecting = shown }, modifier)
        // Neues Konto: frischer Zustand ohne Seiten des alten.
        else -> key(shown, shown.accountName) { MusicScreen(MusicSource.of(shown), trailing, modifier) }
    }
}

/** Dezente Dienstwahl: kleine Logos in einer gläsernen Kapsel, der gewählte Dienst hell hinterlegt. */
@Composable
private fun ServiceSwitch(selected: MusicService, onSelect: (MusicService) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MusicService.entries.forEach { service ->
            val active = service == selected
            Row(
                Modifier.height(44.dp).clip(CircleShape).background(if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                    .pressable(pressedScale = 0.94f) { onSelect(service) }.padding(start = 6.dp, end = if (active) 14.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicServiceIcon(service, 32.dp, Modifier.alpha(if (active) 1f else 0.6f))
                // Nur der gewählte Dienst trägt seinen Namen, damit die Leiste ruhig bleibt.
                if (active) {
                    Spacer(Modifier.width(8.dp))
                    Text(service.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Rundes Kontobild mit Menü zum neu Anmelden und Abmelden. */
@Composable
private fun AccountButton(service: MusicService, onRelogin: () -> Unit) {
    val account = service.accountName ?: return
    var menu by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(48.dp).clip(CircleShape).background(service.logoColor).pressable(pressedScale = 0.9f) { menu = true }, contentAlignment = Alignment.Center) {
            Text(account.trim().take(1).uppercase(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (service == MusicService.Spotify) Color.Black else Color.White)
        }
        DropdownMenu(menu, { menu = false }) {
            Text(account, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 260.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            HorizontalDivider()
            DropdownMenuItem({ Text("Neu anmelden") }, { menu = false; onRelogin() })
            DropdownMenuItem({ Text("Abmelden") }, { menu = false; signOut = true })
        }
    }
    if (signOut) AlertDialog(
        onDismissRequest = { signOut = false },
        title = { Text("${service.label} abmelden?") },
        text = {
            Text(if (service == MusicService.Spotify) "Der gespeicherte Kontozugang wird von diesem Tablet gelöscht. Laufende Musik spielt auf ihrem Gerät weiter."
            else "Die Wiedergabe endet und der gespeicherte Kontozugang wird von diesem Tablet gelöscht.")
        },
        confirmButton = { TextButton(onClick = { if (service == MusicService.Spotify) Spotify.logout() else DirectMusic.logout(); signOut = false }) { Text("Abmelden") } },
        dismissButton = { TextButton(onClick = { signOut = false }) { Text("Abbrechen") } },
    )
}

/** Freundlicher Hinweis, wenn der gewählte Dienst noch nicht verbunden ist. */
@Composable
private fun NotConnected(service: MusicService, trailing: @Composable RowScope.() -> Unit, onConnect: () -> Unit, modifier: Modifier) {
    val (light, dark) = placeholderColors(service.label)
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(lerp(light, Color.Black, 0.55f), lerp(dark, Color.Black, 0.75f))))) {
        Row(Modifier.fillMaxWidth().padding(start = 92.dp, end = 120.dp, top = 20.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Column(Modifier.align(Alignment.Center).widthIn(max = 560.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MusicServiceIcon(service, 96.dp, Modifier.shadow(24.dp, RoundedCornerShape(26.dp)))
            Spacer(Modifier.height(24.dp))
            Text("${service.label} ist noch nicht verbunden", fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                if (service == MusicService.Spotify) "Melde dich einmal an. Abgespielt wird per Spotify Connect auf dem Tablet oder deinen Lautsprechern (Premium nötig)."
                else "Melde dich einmal mit deinem Google-Konto an. Danach spielt die Musik direkt auf dem Tablet.",
                fontSize = 18.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Text(
                "${service.label} verbinden",
                Modifier.height(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.92f)).pressable(pressedScale = 0.94f, onClick = onConnect).padding(horizontal = 28.dp, vertical = 16.dp),
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextOnLight,
            )
        }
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
    NowPlayingCard(modifier)
}
