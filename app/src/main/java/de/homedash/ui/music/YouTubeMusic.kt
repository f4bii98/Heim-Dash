package de.homedash.ui.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun HomeAssistantMusicApp(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Color(0xFF131724))) {
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 80.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilterChip(HaMusic.dashboardMode, { HaMusic.dashboard(true) }, label = { Text("YouTube Music") })
            FilterChip(!HaMusic.dashboardMode, { HaMusic.dashboard(false) }, label = { Text("Spotify / Tablet-Apps") })
        }
        if (HaMusic.dashboardMode) YouTubeMusicScreen(Modifier.weight(1f))
        else DeviceMusicApp(Modifier.weight(1f))
    }
}

@Composable
private fun YouTubeMusicScreen(modifier: Modifier) {
    var showSetup by remember { mutableStateOf(false) }
    val player = HaMusic.selected
    Column(modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("YouTube Music", fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (HaMusic.youtubePlayers.size > 1) {
                var choosing by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { choosing = true }) { Text(player?.name ?: "Konto wählen") }
                    DropdownMenu(choosing, { choosing = false }) {
                        HaMusic.youtubePlayers.forEach { candidate -> DropdownMenuItem(text = { Text(candidate.name) }, onClick = { HaMusic.select(candidate.id); choosing = false }) }
                    }
                }
            }
            TextButton(onClick = { showSetup = !showSetup }) { Text(if (showSetup) "Zur Musik" else "Einrichtung") }
        }
        if (showSetup || player == null || HomeAssistant.status != HaStatus.Connected) {
            MusicSetup(Modifier.weight(1f), HomeAssistant.status)
        } else key(player.id) {
            Library(player, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MusicSetup(modifier: Modifier, status: HaStatus) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { TabletAudio.start() }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Text(if (status != HaStatus.Connected) "Home Assistant: ${status.label}" else "YouTube Music einrichten", fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
        item { Text("Verbinde Home Assistant unter Einstellungen → Home Assistant. Richte dort anschließend die separate Integration yTube Music Player mit deinem Konto ein. Danach erscheinen deine Bibliothek und Suche hier.") }
        item { Text("Tablet-Wiedergabe", fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }
        item { Text("Installiere zusätzlich Home-Dash Tablet Player auf deinem Home-Assistant-Server. Füge die Integration unter Geräte & Dienste hinzu und übernimm diese Tablet-ID:") }
        item { SelectionContainer { Text(TabletAudio.id, fontSize = 18.sp) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else TabletAudio.start()
                }, enabled = HomeAssistant.configured) { Text(if (TabletAudio.enabled) "Verbindung erneut prüfen" else "Tablet-Wiedergabe aktivieren") }
                if (TabletAudio.enabled) OutlinedButton(onClick = TabletAudio::stop) { Text("Deaktivieren") }
            }
        }
        item { Text(if (TabletAudio.connected) "Tablet verbunden. Wähle es im yTube Music Player als Ausgabegerät aus." else "${if (TabletAudio.enabled) "Warte auf Verbindung." else "Tablet-Wiedergabe ist aus."} Alternativ kannst du einen vorhandenen Lautsprecher als Ausgabe wählen.") }
        TabletAudio.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
        item { Text("Die YouTube-Anmeldung erfolgt einmalig auf dem Server. Home-Dash benötigt keine YouTube-App und keine Google-Sitzungsdaten. Die externe Integration nutzt inoffizielle Schnittstellen und kann bei Änderungen am Dienst ausfallen. Einrichtung und rechtliche Hinweise: docs/MUSIC.md im Home-Dash-Repository.", color = Color.White.copy(alpha = 0.65f)) }
    }
}

@Composable
private fun Library(player: HaMusicPlayer, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<MusicNode?>(null) }
    var history by remember { mutableStateOf<List<MusicNode>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("songs") }
    var searching by remember { mutableStateOf(false) }

    fun load(node: MusicNode?, back: Boolean = false) {
        job?.cancel()
        job = scope.launch {
            loading = true; error = null
            try {
                val next = HaMusic.browse(player.id, node)
                history = when { back -> history.dropLast(1); node == null -> emptyList(); else -> history + listOfNotNull(page) }
                page = next
                searching = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Bibliothek konnte nicht geladen werden. Prüfe die Anmeldung der yTube-Music-Integration und versuche es erneut." }
            finally { loading = false }
        }
    }
    fun action(block: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true; error = null
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Musikbefehl fehlgeschlagen. Prüfe Verbindung und Ausgabegerät." }
            finally { busy = false }
        }
    }
    LaunchedEffect(player.id) { load(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            MusicArtwork(player.artwork, Modifier.size(72.dp))
            Column(Modifier.weight(1f)) {
                Text(player.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(player.artist.ifBlank { if (player.available) "Bereit" else "Player nicht verfügbar" }, maxLines = 1)
            }
            IconButton(onClick = { action { HaMusic.action(player.id, "media_previous_track") } }, enabled = !busy && player.available && player.supports(HaMediaFeature.PREVIOUS)) { Icon(painterResource(R.drawable.ic_skip_previous), "Vorheriger Titel") }
            IconButton(onClick = { action { HaMusic.action(player.id, if (player.playing) "media_pause" else "media_play") } }, enabled = !busy && player.available && player.supports(if (player.playing) HaMediaFeature.PAUSE else HaMediaFeature.PLAY)) { Icon(painterResource(if (player.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (player.playing) "Pause" else "Abspielen") }
            IconButton(onClick = { action { HaMusic.action(player.id, "media_next_track") } }, enabled = !busy && player.available && player.supports(HaMediaFeature.NEXT)) { Icon(painterResource(R.drawable.ic_skip_next), "Nächster Titel") }
            var output by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { output = true }, enabled = !busy && player.sources.isNotEmpty()) { Text(player.source.ifBlank { "Ausgabe wählen" }) }
                DropdownMenu(output, { output = false }) {
                    player.sources.forEach { source -> DropdownMenuItem(text = { Text(source) }, onClick = { output = false; action { HaMusic.action(player.id, "select_source", JSONObject().put("source", source)) } }) }
                }
            }
        }
        if (player.attributes.optDouble("media_duration", 0.0) > 0) {
            val duration = player.attributes.optDouble("media_duration")
            var seek by remember(player.title) { mutableStateOf<Float?>(null) }
            Slider(value = seek ?: (player.attributes.optDouble("media_position", 0.0) / duration).toFloat().coerceIn(0f, 1f), onValueChange = { seek = it },
                onValueChangeFinished = { val value = seek; seek = null; if (value != null) action { HaMusic.action(player.id, "media_seek", JSONObject().put("seek_position", value * duration)) } }, enabled = !busy && player.available && player.supports(HaMediaFeature.SEEK))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (player.supports(HaMediaFeature.VOLUME)) {
                Text("Lautstärke", fontSize = 14.sp)
                var volume by remember { mutableStateOf<Float?>(null) }
                Slider(value = volume ?: player.attributes.optDouble("volume_level", 1.0).toFloat().coerceIn(0f, 1f),
                    onValueChange = { volume = it }, onValueChangeFinished = {
                        val value = volume; volume = null
                        if (value != null) action { HaMusic.action(player.id, "volume_set", JSONObject().put("volume_level", value.toDouble())) }
                    }, enabled = !busy && player.available, modifier = Modifier.weight(1f))
            } else Spacer(Modifier.weight(1f))
            if (player.supports(HaMediaFeature.SHUFFLE)) {
                val shuffle = player.attributes.optBoolean("shuffle")
                FilterChip(shuffle, { action { HaMusic.action(player.id, "shuffle_set", JSONObject().put("shuffle", !shuffle)) } }, enabled = !busy && player.available, label = { Text("Zufall") })
            }
            if (player.supports(HaMediaFeature.REPEAT)) {
                val repeat = player.attributes.optString("repeat", "off")
                TextButton(onClick = { action { HaMusic.action(player.id, "repeat_set", JSONObject().put("repeat", when (repeat) { "off" -> "all"; "all" -> "one"; else -> "off" })) } }, enabled = !busy && player.available) {
                    Text(when (repeat) { "one" -> "Einen wiederholen"; "all" -> "Alle wiederholen"; else -> "Wiederholen aus" })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it.take(160) }, Modifier.weight(1f), label = { Text("Titel, Künstler, Alben oder Playlists suchen") }, singleLine = true)
            Button(onClick = {
                job?.cancel()
                job = scope.launch {
                    loading = true; error = null
                    try { val result = HaMusic.search(player.id, query, filter); page = result; history = emptyList(); searching = true }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Suche fehlgeschlagen. Prüfe die YouTube-Anmeldung in Home Assistant." }
                    finally { loading = false }
                }
            }, enabled = query.isNotBlank() && !loading) { Text("Suchen") }
            TextButton(onClick = { load(null) }, enabled = !loading) { Text("Bibliothek") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("songs" to "Titel", "albums" to "Alben", "artists" to "Künstler", "playlists" to "Playlists").forEach { (value, label) ->
                FilterChip(filter == value, { filter = value }, label = { Text(label) })
            }
            Spacer(Modifier.weight(1f))
            if (history.isNotEmpty()) TextButton(onClick = { load(history.last(), back = true) }, enabled = !loading) { Text("Zurück") }
        }
        error?.let { message -> Row(verticalAlignment = Alignment.CenterVertically) { Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f)); TextButton(onClick = { load(if (searching) null else page) }) { Text("Erneut laden") } } }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(page?.title ?: "Bibliothek", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        val items = page?.children.orEmpty()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (items.isEmpty() && !loading && error == null) item { Text("Noch keine Einträge. Wähle eine andere Kategorie oder suche nach Musik.") }
            items(items) { node ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MusicArtwork(node.thumbnail, Modifier.size(52.dp))
                    Column(Modifier.weight(1f)) {
                        Text(node.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        if (node.expandable) TextButton(onClick = { load(node) }, enabled = !loading) { Text("Ansehen") }
                    }
                    if (node.playable) FilledTonalButton(onClick = { action { HaMusic.play(player.id, node) } }, enabled = !busy && player.available && !loading) { Text("Abspielen") }
                }
            }
        }
    }
}

@Composable
internal fun MusicArtwork(path: String?, modifier: Modifier) {
    val art by produceState<ImageBitmap?>(null, path) { value = null; if (path != null) value = HomeAssistant.musicArtwork(path) }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        val bitmap = art
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.5f))
    }
}

/** The launcher and all music faces show the same HA player as the library view. */
@Composable
fun HomeAssistantMusicWidget(modifier: Modifier = Modifier) {
    val player = HaMusic.selected
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Box(modifier.background(Color(0xFF24243C))) {
        MusicArtwork(player?.artwork, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.65f)).padding(16.dp)) {
            Text(player?.title ?: "YouTube Music", fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(if (error) "Befehl fehlgeschlagen" else player?.artist?.ifBlank { player.source } ?: "In Musik einrichten", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (player != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                fun send(service: String) {
                    if (busy) return
                    scope.launch {
                        busy = true; error = false
                        try { HaMusic.action(player.id, service) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                    }
                }
                IconButton(onClick = { send("media_previous_track") }, enabled = !busy && player.available && player.supports(HaMediaFeature.PREVIOUS)) { Icon(painterResource(R.drawable.ic_skip_previous), "Vorheriger Titel") }
                IconButton(onClick = { send(if (player.playing) "media_pause" else "media_play") }, enabled = !busy && player.available && player.supports(if (player.playing) HaMediaFeature.PAUSE else HaMediaFeature.PLAY)) { Icon(painterResource(if (player.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (player.playing) "Pause" else "Abspielen") }
                IconButton(onClick = { send("media_next_track") }, enabled = !busy && player.available && player.supports(HaMediaFeature.NEXT)) { Icon(painterResource(R.drawable.ic_skip_next), "Nächster Titel") }
            }
        }
    }
}
