package de.heimdash.ui.music

import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.HomeAssistant
import de.heimdash.data.MusicAssistant
import de.heimdash.data.MusicService
import de.heimdash.data.spotify.Spotify
import de.heimdash.ui.components.pressable

/** Runder Ausgabe-Knopf wie AirPlay für die Musikkacheln; gläsern, auf Fotos und Covern gut lesbar. */
@Composable
internal fun OutputButton(size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val output = rememberTabletOutput()
    Row(
        modifier.height(size).widthIn(min = size).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            .pressable(pressedScale = 0.85f, onClick = onClick).padding(horizontal = size * 0.2f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(size * 0.12f),
    ) {
        if (output.onBluetooth) BluetoothConnectionIcons(output, Color.White, size * 0.48f)
        AudioOutputGlyph(Color.White, Modifier.size(size * 0.52f))
    }
}

/** Bluetooth-Verbindung und Gerätetyp direkt neben der Ausgabeauswahl. */
@Composable
internal fun BluetoothConnectionIcons(output: TabletOutput, color: Color, size: Dp) {
    Icon(painterResource(R.drawable.ic_bluetooth), stringResource(R.string.music_bt_connected), tint = Color(0xFF64B5FF), modifier = Modifier.size(size))
    Icon(painterResource(output.deviceIcon), output.external ?: stringResource(R.string.music_bt_device), tint = color, modifier = Modifier.size(size))
}

/**
 * Wohin die Musik geht, als Ebene über der Kachel. Spotify wählt eines seiner Connect-Geräte, Music Assistant
 * einen seiner Player; YouTube Music
 * spielt auf dem Tablet, dessen Ton auf Wunsch ein Echo aus Home Assistant per Bluetooth übernimmt. Beim
 * ersten Mal koppelt man den Echo einmal, danach verbindet ein Tippen.
 */
@Composable
internal fun OutputChooser(service: MusicService?, onClose: () -> Unit, modifier: Modifier = Modifier, scale: Float = 1f) {
    var pairing by remember { mutableStateOf(false) }
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.88f))
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp * scale, vertical = 14.dp * scale),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (pairing) stringResource(R.string.music_pair_which) else stringResource(R.string.music_play_on),
                fontSize = 17.sp * scale, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            // Sichtbar ein kleiner Kreis, die Tippfläche ist mindestens 48 dp groß.
            Box(Modifier.size(maxOf(48.dp, 32.dp * scale)).pressable(pressedScale = 0.85f, onClick = onClose), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp * scale).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.music_close), tint = Color.White, modifier = Modifier.size(18.dp * scale))
                }
            }
        }
        Spacer(Modifier.height(8.dp * scale))
        if (service == MusicService.Spotify) SpotifyOutputs(onClose, scale)
        else if (service == MusicService.MusicAssistant) MusicAssistantOutputs(onClose, scale)
        else TabletOutputs(pairing, { pairing = true }, onClose, scale)
    }
}

/** Spotify Connect: die Geräte, die Spotify gerade online sieht. */
@Composable
private fun ColumnScope.SpotifyOutputs(onClose: () -> Unit, scale: Float) {
    LaunchedEffect(Unit) { Spotify.refreshDevices() }
    Spotify.devices.forEach { device ->
        val active = device.id == Spotify.device?.id
        OutputRow(iconFor(device.type), device.name, spotifyDeviceType(device.type), active, scale) {
            if (!active) Spotify.transfer(device)
            onClose()
        }
    }
    if (Spotify.devices.isEmpty()) Hint(stringResource(R.string.music_no_device_short), scale)
    if (Spotify.appInstalled) OutputRow(R.drawable.ic_add, stringResource(R.string.music_start_spotify), stringResource(R.string.music_start_spotify_sub), false, scale) { Spotify.openApp() }
}

/** Music Assistant: seine Player, die für das Tablet freigegeben sind. */
@Composable
private fun ColumnScope.MusicAssistantOutputs(onClose: () -> Unit, scale: Float) {
    MusicAssistant.players.forEach { player ->
        OutputRow(R.drawable.ic_speaker, player.name, player.stateLabel(), player.id == MusicAssistant.player?.id, scale) {
            if (player.available) MusicAssistant.select(player)
            onClose()
        }
    }
    if (MusicAssistant.players.isEmpty()) Hint(stringResource(R.string.music_no_player), scale)
}

/** YouTube Music spielt auf dem Tablet: Tablet-Lautsprecher oder ein Echo per Bluetooth über Home Assistant. */
@Composable
private fun ColumnScope.TabletOutputs(pairing: Boolean, onPair: () -> Unit, onClose: () -> Unit, scale: Float) {
    val playback = rememberDevicePlayback()
    val echos = HomeAssistant.echos
    val current = playback.lastEcho?.takeIf { playback.onBluetooth || playback.connecting != null }
    if (pairing) {
        Hint(stringResource(R.string.music_echo_waiting), scale)
        echos.forEach { echo ->
            OutputRow(R.drawable.ic_speaker, echo.name, echo.room, false, scale) {
                playback.pair(echo)
                onClose()
            }
        }
        return
    }
    OutputRow(R.drawable.ic_music_note, stringResource(R.string.music_this_tablet), null, current == null && !playback.onBluetooth, scale) {
        playback.playOnTablet()
        onClose()
    }
    // Ein anderer Bluetooth-Lautsprecher als ein Echo: anzeigen, gewechselt wird in den Einstellungen.
    if (playback.onBluetooth && current == null) OutputRow(R.drawable.ic_speaker, playback.output, stringResource(R.string.music_bluetooth), true, scale, onClick = playback::openBluetooth)
    echos.forEach { echo ->
        val waiting = playback.connecting == echo
        OutputRow(R.drawable.ic_speaker, echo.name, if (waiting) stringResource(R.string.music_connecting) else echo.room, current == echo, scale) {
            playback.playOn(echo)
            onClose()
        }
    }
    if (echos.isEmpty()) {
        Hint(stringResource(R.string.music_echo_hint), scale)
        OutputRow(R.drawable.ic_add, stringResource(R.string.music_bt_settings), null, false, scale, onClick = playback::openBluetooth)
    } else {
        OutputRow(R.drawable.ic_add, stringResource(R.string.music_pair_echo), stringResource(R.string.music_pair_once), false, scale, onClick = onPair)
    }
}

@Composable
private fun Hint(text: String, scale: Float) {
    Text(text, fontSize = 14.sp * scale, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 6.dp * scale))
}

@Composable
private fun OutputRow(@DrawableRes icon: Int, title: String, subtitle: String?, selected: Boolean, scale: Float, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp * scale))
            .background(Color.White.copy(alpha = if (selected) 0.2f else 0f))
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 10.dp * scale, vertical = 8.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp * scale))
        Spacer(Modifier.width(12.dp * scale))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp * scale, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, fontSize = 13.sp * scale, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (selected) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.music_selected), tint = Color.White, modifier = Modifier.size(20.dp * scale))
    }
}
