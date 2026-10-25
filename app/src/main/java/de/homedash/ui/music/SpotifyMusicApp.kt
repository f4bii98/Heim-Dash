package de.homedash.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.spotify.Spotify
import de.homedash.data.spotify.SpotifyClient
import de.homedash.data.spotify.SpotifyDevice
import de.homedash.data.ytmusic.MusicPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class SpotifyRoute(val title: String, val id: String = SpotifyClient.PLAYLISTS, val query: String? = null)

/** Hält den Spotify-Zustand aktuell, solange die aufrufende Ansicht sichtbar ist. */
@Composable
fun WatchSpotify() {
    DisposableEffect(Unit) {
        val release = Spotify.watch()
        onDispose { release() }
    }
}

/**
 * Spotify-Bibliothek und Suche nativ in HeimDash. Abgespielt wird per Spotify Connect auf dem gewählten Gerät:
 * Spotify-App auf dem Tablet, ein Echo oder ein anderer Lautsprecher.
 */
@Composable
fun SpotifyMusicApp(modifier: Modifier = Modifier, switcher: (@Composable () -> Unit)? = null) {
    WatchSpotify()
    var login by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var route by remember { mutableStateOf(SpotifyRoute("Playlists")) }
    var history by remember { mutableStateOf<List<SpotifyRoute>>(emptyList()) }
    var page by remember { mutableStateOf(MusicPage(emptyList())) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var moreJob by remember { mutableStateOf<Job?>(null) }
    val account = Spotify.accountName
    fun navigate(next: SpotifyRoute) { history = history + route; route = next; showQueue = false }
    fun search() { if (query.isNotBlank()) navigate(SpotifyRoute("Suchergebnisse", "search", query.trim())) }
    /** Playlists, Alben und Künstler spielt Spotify als Kontext mit eigener Warteschlange. */
    val contextUri = route.id.takeIf { it.startsWith("spotify:playlist:") || it.startsWith("spotify:album:") }
    LaunchedEffect(route, account, refresh) {
        moreJob?.cancel()
        page = MusicPage(emptyList()); failure = null
        val client = Spotify.client
        if (client == null) { loading = false; return@LaunchedEffect }
        loading = true
        try { page = if (route.query != null) client.search(route.query!!) else client.browse(route.id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failure = "Spotify konnte nicht geladen werden. Prüfe die Verbindung; bei abgelaufener Sitzung melde dich erneut an." }
        finally { loading = false }
    }
    Column(modifier.fillMaxSize().background(Color(0xFF121614)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (login || account == null) {
            SpotifyConnect(onDone = { login = false; refresh++ }, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { switcher?.invoke() ?: Text("Spotify", fontSize = 28.sp, fontWeight = FontWeight.Bold) }
            Box {
                var profile by remember { mutableStateOf(false) }
                Box(Modifier.size(44.dp).clip(CircleShape).background(SpotifyGreen).clickable { profile = true }, contentAlignment = Alignment.Center) {
                    Text(account.trim().take(1).uppercase(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                }
                DropdownMenu(profile, { profile = false }) {
                    Text(account, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 260.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    HorizontalDivider()
                    DropdownMenuItem({ Text("Neu anmelden") }, { profile = false; login = true })
                    DropdownMenuItem({ Text("Abmelden") }, { profile = false; signOut = true })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(query, { query = it.take(200) }, Modifier.weight(1f), placeholder = { Text("Titel, Künstler, Alben, Playlists") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }))
            Button(onClick = ::search, enabled = query.isNotBlank()) { Text("Suchen") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Playlists" to SpotifyClient.PLAYLISTS, "Lieblingssongs" to SpotifyClient.LIKED, "Alben" to SpotifyClient.ALBUMS, "Zuletzt gehört" to SpotifyClient.RECENT).forEach { (label, id) ->
                FilterChip(route.id == id && !showQueue && !showDevices, { history = emptyList(); route = SpotifyRoute(label, id); showQueue = false; showDevices = false }, label = { Text(label) })
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showDevices = !showDevices; showQueue = false; if (showDevices) Spotify.refreshDevices() }) { Text(Spotify.device?.name?.let { "Gerät: $it" } ?: "Gerät wählen") }
            TextButton(onClick = { showQueue = !showQueue; showDevices = false; if (showQueue) Spotify.loadQueue() }) { Text("Warteschlange") }
        }
        when {
            showDevices -> DevicePicker(Modifier.weight(1f))
            showQueue -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Spotify.current?.let { item { Text("Läuft gerade", Modifier.padding(6.dp), fontWeight = FontWeight.SemiBold); MusicEntryRow(it, selected = true, onOpen = {}) } }
                if (Spotify.queue.isNotEmpty()) item { Text("Als Nächstes", Modifier.padding(6.dp), fontWeight = FontWeight.SemiBold) }
                items(Spotify.queue) { entry -> MusicEntryRow(entry, selected = false, onOpen = {}) }
                if (Spotify.current == null && Spotify.queue.isEmpty()) item { Text("Wähle einen Titel oder starte eine Playlist.", Modifier.padding(20.dp)) }
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (history.isNotEmpty()) TextButton(onClick = { route = history.last(); history = history.dropLast(1) }) { Text("Zurück") }
                    Text(route.title, Modifier.weight(1f), fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val tracks = page.entries.filter { it.id.startsWith("spotify:track:") && it.video }
                    when {
                        contextUri != null || route.id.startsWith("spotify:artist:") -> TextButton(onClick = { Spotify.playContext(route.id) }) { Text("Abspielen") }
                        tracks.isNotEmpty() -> TextButton(onClick = { Spotify.play(tracks.first(), tracks, null) }) { Text("Abspielen") }
                    }
                }
                failure?.let { Row(verticalAlignment = Alignment.CenterVertically) { Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error); TextButton(onClick = { refresh++ }) { Text("Erneut laden") } } }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = SpotifyGreen)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(page.entries) { _, entry ->
                        MusicEntryRow(entry.copy(video = entry.id.startsWith("spotify:track:")), selected = Spotify.current?.id == entry.id, onOpen = {
                            if (entry.id.startsWith("spotify:track:")) Spotify.play(entry, page.entries, contextUri)
                            else navigate(SpotifyRoute(entry.title, entry.id))
                        })
                    }
                    if (!loading && failure == null && page.entries.isEmpty()) item {
                        Text(
                            if (route.id.startsWith("spotify:playlist:")) "Spotify zeigt die Titel nur bei eigenen Playlists. Mit „Abspielen“ startet die ganze Playlist."
                            else "Hier sind noch keine Einträge. Suche nach Musik oder wähle eine andere Kategorie.",
                            Modifier.padding(18.dp),
                        )
                    }
                    if (page.continuation != null) item {
                        TextButton(onClick = {
                            val expected = route
                            val continuation = page.continuation ?: return@TextButton
                            val client = Spotify.client ?: return@TextButton
                            loading = true
                            moreJob = scope.launch {
                                try {
                                    val next = if (expected.query != null) client.search(expected.query, continuation) else client.browse(expected.id, continuation)
                                    if (route == expected) page = MusicPage(page.entries + next.entries, next.continuation?.takeUnless { it == continuation })
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { failure = "Weitere Einträge konnten nicht geladen werden." }
                                finally { if (route == expected) loading = false }
                            }
                        }, enabled = !loading) { Text("Mehr laden") }
                    }
                }
            }
        }
        Spotify.error?.let { message ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x33E5484D)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), fontSize = 14.sp)
                if (Spotify.device == null && Spotify.appInstalled) TextButton(onClick = { Spotify.openApp() }) { Text("Spotify öffnen") }
                TextButton(onClick = { showDevices = true; showQueue = false; Spotify.refreshDevices() }) { Text("Geräte") }
            }
        }
        if (Spotify.current != null) SpotifyPlayerBar()
    }
    if (signOut) AlertDialog(onDismissRequest = { signOut = false }, title = { Text("Spotify abmelden?") }, text = { Text("Der gespeicherte Kontozugang wird von diesem Tablet gelöscht. Laufende Musik spielt auf ihrem Gerät weiter.") },
        confirmButton = { TextButton(onClick = { Spotify.logout(); signOut = false }) { Text("Abmelden") } }, dismissButton = { TextButton(onClick = { signOut = false }) { Text("Abbrechen") } })
}

/** Spotify-Connect-Geräte des Kontos: Tablet, Echos, Lautsprecher. Antippen verlegt die Wiedergabe. */
@Composable
private fun DevicePicker(modifier: Modifier) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wiedergabe auf", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = Spotify::refreshDevices) { Text("Aktualisieren") }
            }
        }
        items(Spotify.devices, key = { it.id }) { device -> DeviceRow(device, active = device.id == Spotify.device?.id) }
        item {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (Spotify.devices.isEmpty()) "Kein Gerät gefunden. Öffne Spotify auf dem Tablet oder sag „Alexa, öffne Spotify“, dann erscheint es hier."
                    else "Fehlt ein Gerät? Spotify zeigt nur Geräte, die gerade online sind.",
                    color = Color.White.copy(alpha = 0.7f),
                )
                if (Spotify.appInstalled) OutlinedButton(onClick = { Spotify.openApp() }) { Text("Spotify auf dem Tablet starten") }
            }
        }
    }
}

@Composable
private fun DeviceRow(device: SpotifyDevice, active: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = if (active) 0.14f else 0.05f))
            .clickable(enabled = !active) { Spotify.transfer(device) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(painterResource(if (device.type.equals("Speaker", true)) R.drawable.ic_speaker else if (device.type.equals("TV", true)) R.drawable.ic_tv else R.drawable.ic_music_note), null,
            tint = if (active) SpotifyGreen else Color.White)
        Column(Modifier.weight(1f)) {
            Text(device.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) SpotifyGreen else Color.White)
            Text(deviceType(device.type), fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
        }
        if (active) Text("Aktiv", color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
    }
}

private fun deviceType(type: String) = when (type.lowercase()) {
    "tablet" -> "Tablet"
    "smartphone" -> "Smartphone"
    "speaker" -> "Lautsprecher"
    "computer" -> "Computer"
    "tv" -> "Fernseher"
    "castvideo", "castaudio" -> "Chromecast"
    else -> type
}

@Composable
private fun SpotifyPlayerBar() {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DirectArtwork(Spotify.current?.artwork, Modifier.size(48.dp))
            Column(Modifier.weight(1f)) {
                Text(Spotify.current?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(Spotify.current?.subtitle, Spotify.device?.name).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            }
            Spotify.device?.takeIf { it.supportsVolume && it.volume != null }?.let { device ->
                var volume by remember(device.id) { mutableStateOf<Float?>(null) }
                Icon(painterResource(R.drawable.ic_speaker), null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.7f))
                Slider(value = volume ?: (device.volume!! / 100f), onValueChange = { volume = it }, onValueChangeFinished = { volume?.let { Spotify.setVolume((it * 100).toInt()) }; volume = null }, modifier = Modifier.width(140.dp))
            }
            FilterChip(Spotify.shuffle, Spotify::toggleShuffle, label = { Text("Zufall") })
            FilterChip(Spotify.repeat, Spotify::toggleRepeat, label = { Text("Wiederholen") })
            SpotifyTransport()
        }
        if (Spotify.duration > 0) {
            var scrubbing by remember { mutableStateOf<Float?>(null) }
            Slider(value = scrubbing ?: (Spotify.position.toFloat() / Spotify.duration).coerceIn(0f, 1f), onValueChange = { scrubbing = it },
                onValueChangeFinished = { scrubbing?.let { Spotify.seek((it * Spotify.duration).toLong()) }; scrubbing = null })
        }
    }
}

@Composable
private fun SpotifyTransport() {
    IconButton(onClick = Spotify::previous, enabled = Spotify.current != null) { Icon(painterResource(R.drawable.ic_skip_previous), "Vorheriger Titel") }
    IconButton(onClick = Spotify::toggle, enabled = Spotify.current != null) { Icon(painterResource(if (Spotify.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (Spotify.playing) "Pause" else "Abspielen") }
    IconButton(onClick = Spotify::next, enabled = Spotify.current != null) { Icon(painterResource(R.drawable.ic_skip_next), "Nächster Titel") }
}

@Composable
fun SpotifyWidget(modifier: Modifier = Modifier) {
    WatchSpotify()
    Box(modifier.background(Color(0xFF16201A))) {
        DirectArtwork(Spotify.current?.artwork, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp)) {
            Text(Spotify.current?.title ?: "Spotify", fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(Spotify.error ?: Spotify.current?.let { listOfNotNull(it.subtitle, Spotify.device?.name).joinToString(" · ") } ?: "Musik auswählen", fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (Spotify.current != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { SpotifyTransport() }
        }
    }
}
