package de.heimdash.ui.music

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.ytmusic.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private data class MusicRoute(val title: String, val id: String = "FEmusic_library_landing", val params: String? = null, val query: String? = null)

/** YouTube Music direkt auf dem Tablet; [switcher] ersetzt den Titel, wenn mehrere Dienste verbunden sind. */
@Composable
fun YouTubeMusicApp(modifier: Modifier = Modifier, switcher: (@Composable () -> Unit)? = null) {
    var login by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var route by remember { mutableStateOf(MusicRoute("Bibliothek")) }
    var history by remember { mutableStateOf<List<MusicRoute>>(emptyList()) }
    var page by remember { mutableStateOf(MusicPage(emptyList())) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    var relogin by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var moreJob by remember { mutableStateOf<Job?>(null) }
    val account = DirectMusic.accountName
    fun navigate(next: MusicRoute) { history = history + route; route = next; showQueue = false }
    fun queueTail() = page.continuation?.let { QueueTail(route.id, route.params, route.query, it) }
    fun search() { if (query.isNotBlank()) navigate(MusicRoute("Suchergebnisse", query = query.trim())) }
    LaunchedEffect(route, account, refresh) {
        moreJob?.cancel()
        page = MusicPage(emptyList()); failure = null
        if (account == null) { loading = false; return@LaunchedEffect }
        loading = true
        try { page = if (route.query != null) DirectMusic.client.search(route.query!!) else DirectMusic.client.browse(route.id, route.params) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failure = "Musik konnte nicht geladen werden. Prüfe die Verbindung; bei abgelaufener Sitzung melde dich erneut an." }
        finally { loading = false }
    }
    Column(modifier.fillMaxSize().background(Color(0xFF131724)).padding(start = 28.dp, end = 28.dp, top = 80.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (login) {
            YouTubeLogin(onDone = { login = false; refresh++ }, Modifier.weight(1f))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { switcher?.invoke() ?: Text("YouTube Music", fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                if (account != null) Box {
                    var profile by remember { mutableStateOf(false) }
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFFB04FD8)).clickable { profile = true }, contentAlignment = Alignment.Center) {
                        Text(account.trim().take(1).uppercase(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                    DropdownMenu(profile, { profile = false }) {
                        Text(account, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 260.dp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        HorizontalDivider()
                        DropdownMenuItem({ Text("Neu anmelden") }, { profile = false; relogin = true })
                        DropdownMenuItem({ Text("Abmelden") }, { profile = false; signOut = true })
                    }
                }
            }
            if (account == null) {
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(72.dp), tint = Color(0xFFFF7A8E))
                    Spacer(Modifier.height(16.dp))
                    Text("Deine Musik. Direkt hier.", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                    Text("Suche, Bibliothek und Playlists auf deinem Tablet.", Modifier.padding(12.dp))
                    Button(onClick = { login = true }) { Text("YouTube Music verbinden") }
                    Text("Inoffizieller YouTube-Music-Client · Google kann eine erneute Anmeldung verlangen.", Modifier.padding(top = 18.dp), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(query, { query = it.take(200) }, Modifier.weight(1f), placeholder = { Text("Titel, Künstler, Alben, Playlists") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }))
                    Button(onClick = ::search, enabled = query.isNotBlank()) { Text("Suchen") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Bibliothek" to "FEmusic_library_landing", "Playlists" to "FEmusic_liked_playlists", "Lieblingstitel" to "VLLM", "Alben" to "FEmusic_liked_albums").forEach { (label, id) ->
                        FilterChip(route.id == id && route.query == null && !showQueue, { navigate(MusicRoute(label, id)) }, label = { Text(label) })
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showQueue = !showQueue }) { Text("Warteschlange (${DirectMusic.queue.size})") }
                }
                if (showQueue) {
                    LazyColumn(Modifier.weight(1f)) {
                        itemsIndexed(DirectMusic.queue) { index, entry -> MusicEntryRow(entry, selected = index == DirectMusic.index, onOpen = { DirectMusic.select(index) }) }
                        if (DirectMusic.queue.isEmpty()) item { Text("Wähle einen Titel oder starte eine Playlist.", Modifier.padding(20.dp)) }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (history.isNotEmpty()) TextButton(onClick = { route = history.last(); history = history.dropLast(1) }) { Text("Zurück") }
                        Text(route.title, Modifier.weight(1f), fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val tracks = page.entries.filter { it.video }
                        if (tracks.isNotEmpty()) TextButton(onClick = { DirectMusic.play(tracks.first(), tracks, queueTail()) }) { Text("Abspielen") }
                    }
                    failure?.let { Row(verticalAlignment = Alignment.CenterVertically) { Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error); TextButton(onClick = { refresh++ }) { Text("Erneut laden") } } }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(page.entries) { _, entry ->
                            MusicEntryRow(entry, selected = DirectMusic.current?.id == entry.id, onOpen = {
                                if (entry.video) DirectMusic.play(entry, page.entries, queueTail()) else navigate(MusicRoute(entry.title, entry.id, entry.params))
                            })
                        }
                        if (!loading && failure == null && page.entries.isEmpty()) item { Text("Hier sind noch keine Einträge. Suche nach Musik oder wähle eine andere Kategorie.", Modifier.padding(18.dp)) }
                        if (page.continuation != null) item {
                            TextButton(onClick = {
                                val expected = route
                                val continuation = page.continuation ?: return@TextButton
                                loading = true
                                moreJob = scope.launch {
                                    try {
                                        val next = if (expected.query != null) DirectMusic.client.search(expected.query, continuation) else DirectMusic.client.browse(expected.id, expected.params, continuation)
                                        if (route == expected) page = MusicPage((page.entries + next.entries), next.continuation?.takeUnless { it == continuation })
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { failure = "Weitere Einträge konnten nicht geladen werden." }
                                    finally { if (route == expected) loading = false }
                                }
                            }, enabled = !loading) { Text("Mehr laden") }
                        }
                    }
                }
            }
            if (DirectMusic.current != null) NativePlayerBar()
        }
    }
    if (signOut) AlertDialog(onDismissRequest = { signOut = false }, title = { Text("YouTube Music abmelden?") }, text = { Text("Die Wiedergabe endet und der gespeicherte Kontozugang wird von diesem Tablet gelöscht.") },
        confirmButton = { TextButton(onClick = { DirectMusic.logout(); signOut = false }) { Text("Abmelden") } }, dismissButton = { TextButton(onClick = { signOut = false }) { Text("Abbrechen") } })
    if (relogin) AlertDialog(onDismissRequest = { relogin = false }, title = { Text("Neu bei YouTube Music anmelden?") }, text = { Text("Das aktuelle Konto bleibt verbunden, bis die neue Anmeldung erfolgreich ist.") },
        confirmButton = { TextButton(onClick = { relogin = false; login = true }) { Text("Neu anmelden") } }, dismissButton = { TextButton(onClick = { relogin = false }) { Text("Abbrechen") } })
}

@Composable
internal fun MusicEntryRow(entry: MusicEntry, selected: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = if (selected) 0.12f else 0.04f)).clickable(onClick = onOpen).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DirectArtwork(entry.artwork, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium); Text(entry.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f)) }
        Icon(painterResource(if (entry.video) R.drawable.ic_play_arrow else R.drawable.ic_music_note), if (entry.video) "Abspielen" else "Öffnen")
    }
}

@Composable
private fun NativePlayerBar() {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DirectArtwork(DirectMusic.current?.artwork, Modifier.size(48.dp))
            Column(Modifier.weight(1f)) { Text(DirectMusic.current?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(DirectMusic.error ?: if (DirectMusic.loading) "Wird geladen …" else DirectMusic.current?.subtitle.orEmpty(), maxLines = 2, fontSize = 12.sp, color = if (DirectMusic.error != null) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.6f)) }
            FilterChip(DirectMusic.shuffle, DirectMusic::toggleShuffle, label = { Text("Zufall") })
            FilterChip(DirectMusic.repeat, DirectMusic::toggleRepeat, label = { Text("Wiederholen") })
            NativeTransport()
        }
        if (DirectMusic.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (DirectMusic.duration > 0) {
            var scrubbing by remember { mutableStateOf<Float?>(null) }
            Slider(value = scrubbing ?: (DirectMusic.position.toFloat() / DirectMusic.duration).coerceIn(0f, 1f), onValueChange = { scrubbing = it }, onValueChangeFinished = { scrubbing?.let { DirectMusic.seek((it * DirectMusic.duration).toLong()) }; scrubbing = null })
        }
    }
}

@Composable
private fun NativeTransport() {
    IconButton(onClick = DirectMusic::previous, enabled = DirectMusic.current != null) { Icon(painterResource(R.drawable.ic_skip_previous), "Vorheriger Titel") }
    IconButton(onClick = DirectMusic::toggle, enabled = DirectMusic.current != null) { Icon(painterResource(if (DirectMusic.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (DirectMusic.playing) "Pause" else "Abspielen") }
    IconButton(onClick = { DirectMusic.next() }, enabled = DirectMusic.hasNext) { Icon(painterResource(R.drawable.ic_skip_next), "Nächster Titel") }
}

@Composable
fun DirectMusicWidget(modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFF24243C))) {
        DirectArtwork(DirectMusic.current?.artwork, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp)) {
            Text(DirectMusic.current?.title ?: "YouTube Music", fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(DirectMusic.error ?: if (DirectMusic.loading) "Wird geladen …" else DirectMusic.current?.subtitle ?: if (DirectMusic.connected) "Musik auswählen" else "Musikdienst in der Musik-App verbinden", fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (DirectMusic.current != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { NativeTransport() }
        }
    }
}

private val artworkClient = OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).build()
private val artworkCache = android.util.LruCache<String, ImageBitmap>(24)
@Composable
internal fun DirectArtwork(url: String?, modifier: Modifier) {
    val artwork by produceState<ImageBitmap?>(null, url) {
        value = null
        if (url != null) value = withContext(Dispatchers.IO) {
            artworkCache.get(url) ?: runCatching {
                val request = Request.Builder().url(url).build()
                val host = request.url.host
                require(request.url.isHttps && (host.endsWith(".googleusercontent.com") || host.endsWith(".ytimg.com") || host == "yt3.ggpht.com" ||
                    host.endsWith(".scdn.co") || host.endsWith(".spotifycdn.com")))
                artworkClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful)
                    val bytes = response.body.byteStream().readBounded(2 * 1024 * 1024)
                    require(bytes.size <= 2 * 1024 * 1024)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 768 || bounds.outHeight / sample > 768) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }
            }.getOrNull()?.also { artworkCache.put(url, it) }
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF292239)), contentAlignment = Alignment.Center) {
        artwork?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(painterResource(R.drawable.ic_music_note), null, tint = Color.White.copy(alpha = 0.4f))
    }
}
