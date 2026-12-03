package de.heimdash.ui.music

import de.heimdash.ui.components.SquircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import de.heimdash.ui.components.SlidingSegmented
import de.heimdash.ui.components.AppHeader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import de.heimdash.data.MusicAssistant
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.GlassDialog
import de.heimdash.ui.theme.HdColors

/** Verlauf der Icon-Kachel je Dienst, hell oben, dunkel unten. */
/** Originallogo: Hintergrund und Farbe des Zeichens, wie der Dienst es selbst zeigt. */
internal val MusicService.logoBackground get() = when (this) {
    MusicService.YouTubeMusic -> Color.White
    MusicService.Spotify -> Color.Black
    MusicService.MusicAssistant -> Color(0xFF0E2A3B)
}
internal val MusicService.logoColor get() = when (this) {
    MusicService.YouTubeMusic -> Color(0xFFFF0000)
    MusicService.Spotify -> Color(0xFF1ED760)
    MusicService.MusicAssistant -> MusicAssistantBlue
}

internal val MusicService.logo get() = when (this) {
    MusicService.YouTubeMusic -> R.drawable.ic_logo_youtubemusic
    MusicService.Spotify -> R.drawable.ic_logo_spotify
    MusicService.MusicAssistant -> R.drawable.ic_logo_musicassistant
}

/** Icon-Kachel eines Musikdienstes im Stil eines App-Icons. */
@Composable
fun MusicServiceIcon(service: MusicService, size: Dp, modifier: Modifier = Modifier, round: Boolean = false) {
    Box(modifier.size(size).clip(if (round) CircleShape else SquircleShape(size * 0.27f)).background(service.logoBackground), contentAlignment = Alignment.Center) {
        Icon(painterResource(service.logo), service.label, tint = service.logoColor, modifier = Modifier.size(size * 0.7f))
    }
}

/**
 * Musik-App: zeigt den gewählten Dienst im Stil von Apple Music. Oben rechts wechselt ein dezentes
 * Segment zwischen YouTube Music, Spotify und Music Assistant; ein nicht verbundener Dienst zeigt den Weg zur Einrichtung.
 */
@Composable
fun MusicApp(modifier: Modifier = Modifier) {
    var connecting by remember { mutableStateOf<MusicService?>(null) }
    // Gewählt, aber evtl. noch nicht verbunden; sonst der aktive Dienst.
    var picked by remember { mutableStateOf<MusicService?>(null) }
    // Abmelden-Rückfrage als Glasdialog über der ganzen App; [lastSignOut] hält den Text beim Ausblenden.
    val signOut = remember { mutableStateOf<MusicService?>(null) }
    val lastSignOut = remember { mutableStateOf<MusicService?>(null) }
    // Ohne eigene Wahl der Dienst, den auch Kachel, Face und Kontrollzentrum zeigen.
    val shown = picked ?: ActiveMusic.service?.takeIf { it.connected } ?: MusicServices.active
    // Music Assistant meldet man in Home Assistant an; hier zeigt die Seite des Dienstes nur den Weg dorthin.
    fun connect(service: MusicService) { if (service == MusicService.MusicAssistant) picked = service else connecting = service }
    // Beim Dienstwechsel tauscht die ganze Ansicht; als bewegliche Komposition behält der Umschalter dabei seinen
    // Zustand, so gleitet die Auswahl weiter, statt neu einzublenden. Der Kontoplatz ist immer reserviert.
    val switch = remember {
        movableContentOf { current: MusicService, onPick: (MusicService) -> Unit, onAccount: () -> Unit ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ServiceSwitch(current, onPick)
                Spacer(Modifier.width(12.dp))
                AccountSlot(current, onAccount) { signOut.value = it; lastSignOut.value = it }
            }
        }
    }
    val trailing: @Composable RowScope.() -> Unit = {
        if (shown != null) switch(shown, { service -> picked = service; if (service.connected) MusicServices.select(service) }, { connect(shown) })
    }
    Box(modifier.fillMaxSize()) {
        val fill = Modifier.fillMaxSize()
        when {
            connecting == MusicService.YouTubeMusic -> YouTubeLogin(onDone = { connecting = null }, fill.background(Color(0xFF131724)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
            connecting == MusicService.Spotify -> SpotifyConnect(onDone = { connecting = null }, fill.background(Color(0xFF121614)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp))
            shown == null -> MusicWelcome(onConnect = ::connect, fill)
            !shown.connected -> NotConnected(shown, trailing, onConnect = { connect(shown) }, fill)
            // Neues Konto: frischer Zustand ohne Seiten des alten.
            else -> key(shown, shown.accountName) { MusicScreen(MusicSource.of(shown), trailing, fill) }
        }
        val leaving = signOut.value
        GlassDialog(
            visible = leaving != null,
            title = "${lastSignOut.value?.label.orEmpty()} abmelden?",
            text = if (lastSignOut.value == MusicService.Spotify) "Der gespeicherte Kontozugang wird von diesem Tablet gelöscht. Laufende Musik spielt auf ihrem Gerät weiter."
            else "Die Wiedergabe endet und der gespeicherte Kontozugang wird von diesem Tablet gelöscht.",
            confirmLabel = "Abmelden",
            destructive = true,
            onConfirm = {
                if (leaving == MusicService.Spotify) Spotify.logout() else if (leaving != null) DirectMusic.logout()
                signOut.value = null
            },
            onDismiss = { signOut.value = null },
        )
    }
}

/**
 * Dezente Dienstwahl: zwei runde Logos gleicher Größe in einer gläsernen Kapsel. Der helle Ring gleitet zum
 * gewählten Dienst, das andere Logo tritt zurück; nichts ändert Größe oder Lage.
 */
@Composable
private fun ServiceSwitch(selected: MusicService, onSelect: (MusicService) -> Unit) {
    val services = MusicService.entries
    SlidingSegmented(services.size, services.indexOf(selected), { onSelect(services[it]) }, track = Color.White.copy(alpha = 0.1f), indicator = Color.White.copy(alpha = 0.28f), gap = 2.dp) { i, active ->
        val dim by animateFloatAsState(if (active) 1f else 0.55f, tween(240), label = "serviceAlpha")
        val scale by animateFloatAsState(if (active) 1f else 0.86f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "serviceScale")
        Box(Modifier.size(44.dp).padding(3.dp).graphicsLayer { alpha = dim; scaleX = scale; scaleY = scale }) {
            MusicServiceIcon(services[i], 38.dp, round = true)
        }
    }
}

/**
 * Fester Platz rechts neben der Dienstwahl: das Kontobild, ohne Anmeldung ein gläserner Kreis zum Verbinden.
 * Gleiche Größe in beiden Fällen, damit die Dienstwahl beim Wechsel nicht verrutscht.
 */
@Composable
private fun AccountSlot(service: MusicService, onConnect: () -> Unit, onSignOut: (MusicService) -> Unit) {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Crossfade(service to service.connected, animationSpec = tween(220), label = "accountSlot") { (s, connected) ->
            if (connected) AccountButton(s, onRelogin = onConnect, onSignOut = { onSignOut(s) })
            else Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).pressable(pressedScale = 0.9f, onClick = onConnect), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_person), "${s.label} verbinden", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
            }
        }
    }
}

/** Rundes Kontobild mit Menü zum neu Anmelden und Abmelden; bei Music Assistant der Player mit seiner Auswahl. */
@Composable
private fun AccountButton(service: MusicService, onRelogin: () -> Unit, onSignOut: () -> Unit) {
    if (service == MusicService.MusicAssistant) return PlayerButton()
    val account = service.accountName ?: return
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(48.dp).clip(CircleShape).background(service.logoColor).pressable(pressedScale = 0.9f) { menu = true }, contentAlignment = Alignment.Center) {
            Text(account.trim().take(1).uppercase(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (service == MusicService.Spotify) Color.Black else Color.White)
        }
        DropdownMenu(menu, { menu = false }) {
            Text(account, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 260.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            HorizontalDivider()
            if (service == MusicService.YouTubeMusic) {
                val people = de.heimdash.data.ProfileStore.of(androidx.compose.ui.platform.LocalContext.current)
                people.profiles.forEach { person ->
                    val name = DirectMusic.accountNameFor(person.id)
                    if (name != null) DropdownMenuItem(
                        text = { Text("${if (DirectMusic.owner == person.id) "✓ " else ""}${person.displayName} · $name") },
                        onClick = { menu = false; DirectMusic.switchTo(person.id) },
                    )
                }
                HorizontalDivider()
            }
            DropdownMenuItem({ Text("Neu anmelden") }, { menu = false; onRelogin() })
            DropdownMenuItem({ Text("Abmelden") }, { menu = false; onSignOut() })
        }
    }
}

/** Music Assistant hat kein Konto im Tablet: der Knopf wählt, auf welchem Player die Musik läuft. */
@Composable
private fun PlayerButton() {
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).pressable(pressedScale = 0.9f) { menu = true }, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_speaker), "Player wählen", tint = Color.White, modifier = Modifier.size(26.dp))
        }
        DropdownMenu(menu, { menu = false }) {
            MusicAssistant.players.forEach { player ->
                DropdownMenuItem(
                    text = { Text("${if (player.id == MusicAssistant.player?.id) "✓ " else ""}${player.name}") },
                    enabled = player.available,
                    onClick = { menu = false; MusicAssistant.select(player) },
                )
            }
        }
    }
}

/** Freundlicher Hinweis, wenn der gewählte Dienst noch nicht verbunden ist. */
@Composable
private fun NotConnected(service: MusicService, trailing: @Composable RowScope.() -> Unit, onConnect: () -> Unit, modifier: Modifier) {
    val (light, dark) = placeholderColors(service.label)
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(lerp(light, Color.Black, 0.55f), lerp(dark, Color.Black, 0.75f))))) {
        AppHeader(title = null, actions = trailing)
        Column(Modifier.align(Alignment.Center).widthIn(max = 560.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MusicServiceIcon(service, 96.dp, Modifier.shadow(24.dp, SquircleShape(26.dp)))
            Spacer(Modifier.height(24.dp))
            Text("${service.label} ist noch nicht verbunden", fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                when (service) {
                    MusicService.Spotify -> "Melde dich einmal an. Abgespielt wird per Spotify Connect auf dem Tablet oder deinen Lautsprechern (Premium nötig)."
                    MusicService.YouTubeMusic -> "Melde dich einmal mit deinem Google-Konto an. Danach spielt die Musik direkt auf dem Tablet."
                    MusicService.MusicAssistant -> MUSIC_ASSISTANT_SETUP
                },
                fontSize = 18.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            // Verbunden wird Music Assistant in Home Assistant; einen Knopf dafür gibt es hier nicht.
            if (service == MusicService.MusicAssistant) return@Column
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
            Column(Modifier.fillMaxWidth().clip(SquircleShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
                MusicService.entries.forEachIndexed { i, service ->
                    if (i > 0) Box(Modifier.padding(start = 84.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
                    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = { onConnect(service) }).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        MusicServiceIcon(service, 48.dp)
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(service.label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text(service.playbackHint, fontSize = 15.sp, color = HdColors.TextSecondary)
                        }
                        Text("Verbinden", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF6AB8FF))
                    }
                }
            }
        }
    }
}

/** Wie der Dienst eingerichtet wird, wenn er noch fehlt. */
internal const val MUSIC_ASSISTANT_SETUP = "Richte Music Assistant in Home Assistant ein und melde dort Apple Music, Tidal oder andere Dienste an. " +
    "Sobald seine Player für das Tablet freigegeben sind, erscheinen sie hier."

/** Kurz, wo der Dienst abspielt. */
internal val MusicService.playbackHint get() = when (this) {
    MusicService.Spotify -> "Wiedergabe per Spotify Connect · Premium"
    MusicService.YouTubeMusic -> "Wiedergabe direkt auf dem Tablet"
    MusicService.MusicAssistant -> "Über Home Assistant auf deinen Lautsprechern"
}

/** Kachel und Face: zeigen den aktiven Dienst. */
@Composable
fun MusicWidget(modifier: Modifier = Modifier) {
    NowPlayingCard(modifier)
}
