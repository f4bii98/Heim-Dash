package de.heimdash.ui.music

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.softEdges
import de.heimdash.ui.components.SlidingSegmented
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.AppChromeInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.MusicAssistant
import de.heimdash.data.MusicService
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.ytmusic.MusicEntry
import de.heimdash.data.ytmusic.MusicPage
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import de.heimdash.ui.theme.Inter

internal enum class MusicTab(@androidx.annotation.StringRes val label: Int) { NowPlaying(R.string.music_tab_now_playing), Discover(R.string.music_tab_discover), Library(R.string.music_tab_library), Search(R.string.music_tab_search) }
private enum class SidePanel { Cover, Queue, Output }

private val Ink = Color.White
private val InkSoft = Color.White.copy(alpha = 0.62f)
private val Glass = Color.White.copy(alpha = 0.1f)
private val GlassStrong = Color.White.copy(alpha = 0.18f)

/** Apple-Pink für YouTube Music, Spotify-Grün, Music-Assistant-Blau: nur für kleine Hinweise wie den laufenden Titel. */
private val MusicService.accent get() = when (this) {
    MusicService.Spotify -> SpotifyGreen
    MusicService.YouTubeMusic -> Color(0xFFFF375F)
    MusicService.MusicAssistant -> MusicAssistantBlue
}

/**
 * Musik-App im Stil von Apple Music für YouTube Music und Spotify: oben die Bereiche, rechts davon die
 * Dienstwahl ([trailing]). „Jetzt läuft“ zeigt das große Cover, die übrigen Bereiche Raster aus Covern.
 * Der Hintergrund ist ein ruhiger Verlauf aus den Farben des laufenden Covers.
 */
@Composable
internal fun MusicScreen(source: MusicSource, trailing: @Composable RowScope.() -> Unit, modifier: Modifier = Modifier) {
    if (source.service == MusicService.Spotify) WatchSpotify()
    if (source.service == MusicService.MusicAssistant) WatchMusicAssistant()
    var tab by rememberSaveable { mutableStateOf(if (source.current != null || (ActiveMusic.service == source.service && ActiveMusic.saved != null)) MusicTab.NowPlaying else MusicTab.Discover) }
    var stack by remember { mutableStateOf<List<MusicRoute>>(emptyList()) }
    var libraryIndex by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var searched by remember { mutableStateOf<MusicRoute?>(null) }
    val pages = remember(source) { mutableMapOf<MusicRoute, MusicPage>() }
    fun open(entry: MusicEntry) { stack = stack + MusicRoute(entry.title, entry.id, entry.params, subtitle = entry.subtitle, artwork = entry.artwork) }
    BackHandler(enabled = stack.isNotEmpty()) { stack = stack.dropLast(1) }

    val background = rememberMusicBackground(source.current, dim = tab != MusicTab.NowPlaying)
    Box(modifier.fillMaxSize().drawBehind(background.draw)) {
        // Der Inhalt reicht bis ganz oben und unten und läuft weich hinter Kopf und Rand in die Coverfarben aus.
        val top = with(LocalDensity.current) { MusicTop.toPx() }
        Box(Modifier.fillMaxSize().softEdges(top = { top }, background = background, bottom = 28.dp)) {
            Box(Modifier.fillMaxSize().padding(horizontal = ContentGutter)) {
                AnimatedContent(
                    tab to stack.lastOrNull(),
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    contentKey = { it.first to it.second },
                    label = "musicTab",
                ) { (shown, detail) ->
                    when {
                        shown == MusicTab.NowPlaying -> NowPlaying(source, onBrowse = { tab = MusicTab.Discover })
                        detail != null -> Detail(source, detail, pages, onBack = { stack = stack.dropLast(1) }, onOpen = ::open)
                        shown == MusicTab.Discover -> Discover(source, pages, onOpen = ::open, onShelf = { stack = stack + it })
                        shown == MusicTab.Library -> Library(source, pages, libraryIndex, { libraryIndex = it }, onOpen = ::open)
                        else -> Search(source, pages, query, { query = it }, searched, { searched = it }, onOpen = ::open)
                    }
                }
            }
        }
        // Neben dem Schließen-Knopf links und der Uhr rechts, die HeimDash über jede App legt.
        AppHeader(title = null, leading = { TabBar(tab) { stack = emptyList(); tab = it } }, actions = trailing)
        AnimatedVisibility(
            tab != MusicTab.NowPlaying && source.current != null,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 30.dp),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            MiniPlayer(source, onOpen = { stack = emptyList(); tab = MusicTab.NowPlaying })
        }
    }
}

/** Bis hier reicht der Kopf mit Reitern und Dienstwahl; der Inhalt beginnt darunter. */
private val MusicTop = AppChromeInsets.Header

/** Seitlicher Rand des Inhalts. */
private val ContentGutter = 40.dp

/** Lässt ein Element um [gutter] links und rechts über den Rand des Elternteils hinausreichen. */
private fun Modifier.bleed(gutter: Dp) = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
        ),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

/**
 * Verlauf aus den Coverfarben: einmal pro Cover berechnet, weich übergeblendet, nur im Zeichenschritt gelesen.
 * Derselbe Verlauf füllt auch die weichen Ränder der Listen.
 */
@Composable
private fun rememberMusicBackground(track: MusicEntry?, dim: Boolean): EdgeBackground.Custom {
    val seed = track?.title ?: "HeimDash"
    val colors by produceState(CoverArt.fallback(seed), track?.artwork, seed) { value = CoverArt.palette(track?.artwork, seed) }
    val top = animateColorAsState(colors.first, tween(900), label = "bgTop")
    val bottom = animateColorAsState(colors.second, tween(900), label = "bgBottom")
    val shade = animateFloatAsState(if (dim) 0.28f else 0f, tween(400), label = "bgDim")
    return remember {
        EdgeBackground.Custom {
            drawRect(Brush.linearGradient(listOf(top.value, bottom.value), Offset.Zero, Offset(size.width * 0.6f, size.height)))
            drawRect(Brush.radialGradient(listOf(top.value.copy(alpha = 0.55f), Color.Transparent), Offset(size.width * 0.18f, size.height * 0.2f), size.maxDimension * 0.6f))
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.05f + shade.value), Color.Black.copy(alpha = 0.3f + shade.value))))
        }
    }
}

/** Reiter mit gleitendem Highlight. */
@Composable
private fun TabBar(selected: MusicTab, onSelect: (MusicTab) -> Unit) {
    SlidingSegmented(MusicTab.entries.size, selected.ordinal, { onSelect(MusicTab.entries[it]) }, track = Glass, indicator = Color.White.copy(alpha = 0.92f), gap = 2.dp) { i, active ->
        val tab = MusicTab.entries[i]
        val ink by animateColorAsState(if (active) Color(0xFF1D1D21) else Ink, tween(200), label = "tab")
        Row(Modifier.padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tab == MusicTab.Search) {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp), tint = ink)
                Spacer(Modifier.width(6.dp))
            }
            Text(stringResource(tab.label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}

// ---------- Jetzt läuft ----------

@Composable
private fun NowPlaying(source: MusicSource, onBrowse: () -> Unit) {
    val track = source.current
    var panel by remember { mutableStateOf(SidePanel.Cover) }
    // YouTube Music spielt auf dem Tablet: dessen Lautstärke und Ausgabe; Spotify regelt sein Connect-Gerät.
    val output = if (source.service == MusicService.YouTubeMusic) rememberTabletOutput() else null
    if (track == null) {
        EmptyNowPlaying(source, onBrowse)
        return
    }
    // Auf niedrigen Bildschirmen rücken die Steuerelemente enger zusammen.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 600.dp
        Row(Modifier.fillMaxSize().padding(top = MusicTop + 12.dp).navigationBarsPadding().padding(bottom = if (compact) 24.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    panel,
                    transitionSpec = { (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith fadeOut(tween(160)) },
                    label = "nowPlayingPanel",
                ) { shown ->
                    when (shown) {
                        SidePanel.Cover -> BigCover(source, track)
                        SidePanel.Queue -> QueuePanel(source)
                        SidePanel.Output -> OutputPanel(source, output)
                    }
                }
            }
            Spacer(Modifier.width(56.dp))
            Controls(source, output, track, panel, compact, { panel = if (panel == it) SidePanel.Cover else it }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun EmptyNowPlaying(source: MusicSource, onBrowse: () -> Unit) {
    // Dieselbe Quelle wie Musikkachel, Media-Face und Kontrollzentrum: ohne geladenen Player der gemerkte Titel.
    val saved = if (ActiveMusic.service == source.service) ActiveMusic.saved else null
    Column(Modifier.fillMaxSize().padding(top = MusicTop, bottom = 40.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val art = Modifier.size(220.dp).shadow(30.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
        if (saved != null) Cover(saved.artwork, saved.title, CoverSize.Grid, art)
        else ArtworkPlaceholder(source.service.label, art)
        Spacer(Modifier.height(28.dp))
        Text(saved?.title ?: stringResource(R.string.music_nothing_playing), fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            source.error ?: saved?.subtitle?.ifBlank { null }?.let { stringResource(R.string.music_last_played_with, it) } ?: if (saved != null) stringResource(R.string.music_last_played) else stringResource(R.string.music_pick_hint),
            fontSize = 18.sp, color = InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (saved != null) PillButton(stringResource(R.string.music_resume), filled = true, icon = R.drawable.ic_play_arrow, onClick = ActiveMusic::toggle)
            PillButton(stringResource(R.string.music_discover_music), filled = saved == null, onClick = onBrowse)
        }
    }
}

@Composable
private fun BigCover(source: MusicSource, track: MusicEntry) {
    // Wie bei Apple: pausiert schrumpft das Cover leicht, beim Abspielen federt es zurück.
    val scale by animateFloatAsState(if (source.playing || source.loading) 1f else 0.86f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow), label = "coverScale")
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxHeight(0.94f)
            .aspectRatio(1f, matchHeightConstraintsFirst = true)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(40.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape),
    ) {
        Cover(track.artwork, track.title, CoverSize.Large, Modifier.fillMaxSize())
    }
}

@Composable
private fun Controls(source: MusicSource, output: TabletOutput?, track: MusicEntry, panel: SidePanel, compact: Boolean, onPanel: (SidePanel) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        AnimatedContent(track, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(150)) }, contentKey = { it.id }, label = "title") { shown ->
            Column {
                Text(shown.title, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(shown.subtitle.ifBlank { source.service.label }, fontSize = 22.sp, color = InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        source.error?.let { message ->
            Spacer(Modifier.height(14.dp))
            Text(message, Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x40E5484D)).padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp)
        }
        Spacer(Modifier.height(if (compact) 16.dp else 30.dp))
        MusicSlider(
            value = { if (source.duration > 0) source.position.toFloat() / source.duration else 0f },
            onCommit = { source.seek((it * source.duration).toLong()) },
            enabled = source.duration > 0,
        )
        TimeLabels(source)
        Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TransportButton(R.drawable.ic_skip_previous, stringResource(R.string.music_prev_track), 54.dp, onClick = source::previous)
            Box(Modifier.size(if (compact) 92.dp else 112.dp).pressable(pressedScale = 0.86f, onClick = source::toggle), contentAlignment = Alignment.Center) {
                if (source.loading) CircularProgressIndicator(Modifier.size(56.dp), color = Ink, strokeWidth = 4.dp)
                else Crossfade(source.playing, animationSpec = tween(160), label = "playPause") { playing ->
                    Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (playing) stringResource(R.string.music_pause) else stringResource(R.string.music_play), Modifier.size(if (compact) 66.dp else 80.dp), tint = Ink)
                }
            }
            TransportButton(R.drawable.ic_skip_next, stringResource(R.string.music_next_track), 54.dp, enabled = source.hasNext, onClick = source::next)
        }
        Spacer(Modifier.height(if (compact) 6.dp else 18.dp))
        Volume(source, output)
        Spacer(Modifier.height(if (compact) 12.dp else 26.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutputButton(source, output, active = panel == SidePanel.Output, Modifier.weight(1f)) { onPanel(SidePanel.Output) }
            RoundToggle(R.drawable.ic_shuffle, stringResource(R.string.music_shuffle), source.shuffle, onClick = source::toggleShuffle)
            RoundToggle(R.drawable.ic_repeat, stringResource(R.string.music_repeat), source.repeat, onClick = source::toggleRepeat)
            RoundToggle(R.drawable.ic_queue_music, stringResource(R.string.music_up_next), panel == SidePanel.Queue) { onPanel(SidePanel.Queue) }
        }
    }
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Eigener kleiner Abschnitt: nur er komponiert neu, einmal pro Sekunde. */
@Composable
private fun TimeLabels(source: MusicSource) {
    val second by remember(source) { derivedStateOf { source.position / 1000 } }
    val total = source.duration
    val style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth()) {
        Text(clock(second * 1000), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkSoft, style = style)
        Spacer(Modifier.weight(1f))
        Text(if (total > 0) "-" + clock(total - second * 1000) else "", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkSoft, style = style)
    }
}

@Composable
private fun TransportButton(icon: Int, label: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size + 40.dp).then(if (enabled) Modifier.pressable(pressedScale = 0.8f, onClick = onClick) else Modifier.alpha(0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, Modifier.size(size), tint = Ink)
    }
}

/**
 * Waagerechter Regler wie bei Apple: dünn, beim Ziehen dicker. Der Wert wird nur im Zeichenschritt
 * gelesen, damit der laufende Fortschritt nichts neu komponiert.
 */
@Composable
private fun MusicSlider(value: () -> Float, onCommit: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, onDrag: ((Float) -> Unit)? = null) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val thickness = animateDpAsState(if (drag != null) 14.dp else 7.dp, tween(150), label = "sliderThickness")
    val commit by rememberUpdatedState(onCommit)
    val live by rememberUpdatedState(onDrag)
    Box(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { commit((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let(commit); drag = null },
                    onDragCancel = { drag = null },
                ) { change, dx ->
                    change.consume()
                    val next = ((drag ?: 0f) + dx / size.width).coerceIn(0f, 1f)
                    drag = next
                    live?.invoke(next)
                }
            }
            .drawBehind {
                val h = thickness.value.toPx()
                val top = (size.height - h) / 2
                val fraction = (drag ?: value()).coerceIn(0f, 1f)
                drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
                drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(0f, top), Size(size.width * fraction, h), CornerRadius(h / 2))
            },
    )
}

@Composable
private fun Volume(source: MusicSource, output: TabletOutput?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_volume_down), null, Modifier.size(24.dp), tint = InkSoft)
        Spacer(Modifier.width(12.dp))
        if (output != null) {
            MusicSlider(value = { output.volume }, onCommit = output::set, onDrag = output::set, modifier = Modifier.weight(1f))
        } else if (source.service == MusicService.MusicAssistant) {
            MusicSlider(
                value = { (MusicAssistant.volume ?: 0) / 100f },
                onCommit = { MusicAssistant.setVolume((it * 100).toInt()) },
                enabled = MusicAssistant.volume != null,
                modifier = Modifier.weight(1f),
            )
        } else {
            val device = Spotify.device
            val usable = device != null && device.supportsVolume && device.volume != null
            MusicSlider(
                value = { (Spotify.device?.volume ?: 0) / 100f },
                onCommit = { Spotify.setVolume((it * 100).toInt()) },
                enabled = usable,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(painterResource(R.drawable.ic_volume_up), stringResource(R.string.music_volume), Modifier.size(24.dp), tint = InkSoft)
    }
}

/** Kreisrunder Umschalter: aktiv hell gefüllt mit dunklem Zeichen, sonst gläsern. */
@Composable
private fun RoundToggle(icon: Int, label: String, active: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.92f) else Glass, tween(200), label = "toggle")
    Box(Modifier.size(60.dp).clip(CircleShape).background(fill).pressable(pressedScale = 0.88f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(26.dp), tint = if (active) Color(0xFF1D1D21) else Ink)
    }
}

@Composable
private fun OutputButton(source: MusicSource, output: TabletOutput?, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = when {
        output != null -> output.external ?: stringResource(R.string.music_this_tablet)
        source.service == MusicService.MusicAssistant -> MusicAssistant.player?.name ?: stringResource(R.string.music_choose_player)
        else -> Spotify.device?.name ?: stringResource(R.string.music_choose_device)
    }
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.92f) else Glass, tween(200), label = "output")
    val ink = if (active) Color(0xFF1D1D21) else Ink
    Row(
        modifier.height(60.dp).clip(CircleShape).background(fill).pressable(pressedScale = 0.95f, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (output?.onBluetooth == true) {
            BluetoothConnectionIcons(output, ink, 22.dp)
            Spacer(Modifier.width(8.dp))
        }
        AudioOutputGlyph(ink, Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Ausgabe-Zeichen wie AirPlay-Audio: zwei Bögen über einem Dreieck. */
@Composable
internal fun AudioOutputGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
        val center = Offset(s / 2, s * 0.46f)
        drawArc(color, 135f, 270f, false, Offset(center.x - s * 0.42f, center.y - s * 0.42f), Size(s * 0.84f, s * 0.84f), style = stroke)
        drawArc(color, 140f, 260f, false, Offset(center.x - s * 0.22f, center.y - s * 0.22f), Size(s * 0.44f, s * 0.44f), style = stroke)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(s / 2, s * 0.6f); lineTo(s * 0.78f, s * 0.98f); lineTo(s * 0.22f, s * 0.98f); close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun PanelFrame(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxHeight(0.94f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold)
            action?.invoke()
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun QueuePanel(source: MusicSource) {
    LaunchedEffect(source) { source.refreshQueue() }
    val upNext = source.upNext
    PanelFrame(stringResource(R.string.music_up_next)) {
        if (upNext.isEmpty()) {
            Text(stringResource(R.string.music_queue_empty), fontSize = 17.sp, color = InkSoft)
            return@PanelFrame
        }
        if (source.service == MusicService.Spotify) Text(stringResource(R.string.music_queue_spotify), fontSize = 14.sp, color = InkSoft, modifier = Modifier.padding(bottom = 8.dp))
        if (source.service == MusicService.MusicAssistant) Text(stringResource(R.string.music_queue_mass), fontSize = 14.sp, color = InkSoft, modifier = Modifier.padding(bottom = 8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(upNext, key = { pos, (index, entry) -> "${index ?: pos}:${entry.id}" }) { _, (index, entry) ->
                TrackRow(entry, current = false, playing = false, accent = source.service.accent, modifier = Modifier.animateItem(), onClick = index?.let { { source.jumpTo(it) } })
            }
        }
    }
}

@Composable
private fun OutputPanel(source: MusicSource, output: TabletOutput?) {
    if (source.service == MusicService.MusicAssistant) {
        PanelFrame(stringResource(R.string.music_play_on)) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(MusicAssistant.players, key = { it.id }) { player ->
                    val active = player.id == MusicAssistant.player?.id
                    DeviceChoice(player.name, player.stateLabel(), active, R.drawable.ic_speaker) { if (player.available) MusicAssistant.select(player) }
                }
                item {
                    Text(
                        stringResource(R.string.music_mass_players_hint),
                        fontSize = 15.sp, color = InkSoft, modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    } else if (output == null) {
        LaunchedEffect(Unit) { Spotify.refreshDevices() }
        PanelFrame(stringResource(R.string.music_play_on), action = { PillButton(stringResource(R.string.music_refresh), onClick = Spotify::refreshDevices) }) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Spotify.devices, key = { it.id }) { device ->
                    val active = device.id == Spotify.device?.id
                    DeviceChoice(device.name, spotifyDeviceType(device.type), active, iconFor(device.type)) { if (!active) Spotify.transfer(device) }
                }
                item {
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (Spotify.devices.isEmpty()) stringResource(R.string.music_no_device)
                            else stringResource(R.string.music_missing_device),
                            fontSize = 15.sp, color = InkSoft,
                        )
                        if (Spotify.appInstalled) PillButton(stringResource(R.string.music_start_spotify), onClick = { Spotify.openApp() })
                    }
                }
            }
        }
    } else {
        PanelFrame(stringResource(R.string.music_play_on)) {
            DeviceChoice(stringResource(R.string.music_this_tablet), stringResource(R.string.music_tablet_speaker), output.external == null, R.drawable.ic_music_note) {}
            output.external?.let { name ->
                Spacer(Modifier.height(6.dp))
                DeviceChoice(name, stringResource(R.string.music_connected), true, R.drawable.ic_speaker) {}
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.music_yt_tablet_hint), fontSize = 15.sp, color = InkSoft)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(stringResource(R.string.music_connect_bt), filled = true, onClick = { output.openBluetooth() })
                if (android.os.Build.VERSION.SDK_INT >= 34) PillButton(stringResource(R.string.music_switch_output), onClick = { output.openPicker() })
            }
        }
    }
}

internal fun iconFor(type: String) = when {
    type.equals("Speaker", true) -> R.drawable.ic_speaker
    type.equals("TV", true) -> R.drawable.ic_tv
    else -> R.drawable.ic_music_note
}

@Composable
private fun DeviceChoice(name: String, detail: String, active: Boolean, icon: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (active) GlassStrong else Glass).pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(if (active) Color.White else Glass), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = if (active) Color(0xFF1D1D21) else Ink)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, fontSize = 14.sp, color = InkSoft, maxLines = 1)
        }
        if (active) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.music_active), Modifier.size(26.dp), tint = Ink)
    }
}

@Composable
private fun PillButton(label: String, filled: Boolean = false, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (filled) Color(0xFF1D1D21) else Ink
    Row(
        Modifier.height(52.dp).clip(CircleShape).background(if (filled) Color.White.copy(alpha = 0.92f) else GlassStrong)
            .then(if (enabled) Modifier.pressable(pressedScale = 0.94f, onClick = onClick) else Modifier.alpha(0.4f))
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = ink)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

// ---------- Mini-Player ----------

@Composable
private fun MiniPlayer(source: MusicSource, onOpen: () -> Unit) {
    val track = source.current ?: return
    Row(
        Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(0.6f)
            .height(80.dp)
            .shadow(24.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xF0262630))
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .drawBehind {
                val f = if (source.duration > 0) (source.position.toFloat() / source.duration).coerceIn(0f, 1f) else 0f
                drawRect(Color.White.copy(alpha = 0.7f), Offset(0f, size.height - 3.dp.toPx()), Size(size.width * f, 3.dp.toPx()))
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artwork, track.title, CoverSize.Row, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.subtitle, fontSize = 14.sp, color = InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(60.dp).pressable(pressedScale = 0.82f, onClick = source::toggle), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (source.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), if (source.playing) stringResource(R.string.music_pause) else stringResource(R.string.music_play), Modifier.size(36.dp), tint = Ink)
        }
        Box(Modifier.size(60.dp).then(if (source.hasNext) Modifier.pressable(pressedScale = 0.82f, onClick = source::next) else Modifier.alpha(0.35f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_skip_next), stringResource(R.string.music_next_track), Modifier.size(32.dp), tint = Ink)
        }
    }
}

// ---------- Seiten laden ----------

/** Lädt eine Seite samt Fortsetzungen; Ergebnisse bleiben in [cache], damit „Zurück“ nicht neu lädt. */
@Stable
private class PageLoader(private val source: MusicSource, val route: MusicRoute, private val cache: MutableMap<MusicRoute, MusicPage>, private val scope: CoroutineScope) {
    var page by mutableStateOf(cache[route] ?: MusicPage(emptyList()))
        private set
    var loading by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    val loaded get() = cache.containsKey(route)
    private var job: Job? = null
    private var generation = 0

    fun reload() = fetch(append = false)
    fun more() { if (page.continuation != null && !loading && failure == null) fetch(append = true) }

    private fun fetch(append: Boolean) {
        job?.cancel()
        val expected = ++generation
        val continuation = if (append) page.continuation else null
        loading = true; failure = null
        job = scope.launch {
            try {
                val next = source.load(route, continuation)
                if (expected != generation) return@launch
                page = if (append) MusicPage(page.entries + next.entries, next.continuation?.takeUnless { it == continuation }) else next
                cache[route] = page
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (expected == generation) failure = if (append) AppText.get(R.string.music_load_more_failed) else
                    AppText.get(R.string.music_load_failed)
            } finally { if (expected == generation) loading = false }
        }
    }
}

@Composable
private fun rememberPage(source: MusicSource, route: MusicRoute, cache: MutableMap<MusicRoute, MusicPage>): PageLoader {
    val scope = rememberCoroutineScope()
    val loader = remember(source, route) { PageLoader(source, route, cache, scope) }
    LaunchedEffect(loader) { if (!loader.loaded) loader.reload() }
    return loader
}

// ---------- Entdecken, Bibliothek, Suche ----------

@Composable
private fun Discover(source: MusicSource, cache: MutableMap<MusicRoute, MusicPage>, onOpen: (MusicEntry) -> Unit, onShelf: (MusicRoute) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = MusicTop + 12.dp, bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(30.dp)) {
        items(source.discover, key = { it.id }) { route -> Shelf(source, route, cache, onOpen, onShelf) }
    }
}

/** Ein Karussell auf „Entdecken“: Überschrift mit „Alle“ und eine Reihe Cover. */
@Composable
private fun Shelf(source: MusicSource, route: MusicRoute, cache: MutableMap<MusicRoute, MusicPage>, onOpen: (MusicEntry) -> Unit, onShelf: (MusicRoute) -> Unit) {
    val loader = rememberPage(source, route, cache)
    val entries = loader.page.entries
    if (entries.isEmpty() && !loader.loading && (loader.failure == null || route.optional)) return
    Column {
        Row(Modifier.fillMaxWidth().height(52.dp).pressable(pressedScale = 0.98f) { onShelf(route) }, verticalAlignment = Alignment.CenterVertically) {
            Text(route.title, Modifier.weight(1f, fill = false), fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.music_show_all), Modifier.size(30.dp), tint = InkSoft)
        }
        Spacer(Modifier.height(8.dp))
        when {
            loader.failure != null && entries.isEmpty() -> Failure(loader.failure!!, loader::reload)
            entries.isEmpty() -> LazyRow(Modifier.bleed(ContentGutter), contentPadding = PaddingValues(horizontal = ContentGutter), horizontalArrangement = Arrangement.spacedBy(22.dp), userScrollEnabled = false) {
                items(6) { Box(Modifier.size(184.dp).clip(RoundedCornerShape(14.dp)).background(Glass)) }
            }
            // Das Karussell läuft bis an den Bildschirmrand, der erste Eintrag beginnt bündig mit der Überschrift.
            else -> LazyRow(Modifier.bleed(ContentGutter), contentPadding = PaddingValues(horizontal = ContentGutter), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                itemsIndexed(entries.take(24), key = { i, e -> "$i:${e.id}" }) { _, entry ->
                    CoverCard(entry, source, Modifier.width(184.dp)) {
                        if (source.isTrack(entry)) source.play(entry, loader.page, route) else onOpen(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun Library(source: MusicSource, cache: MutableMap<MusicRoute, MusicPage>, selected: Int, onSelect: (Int) -> Unit, onOpen: (MusicEntry) -> Unit) {
    val route = source.library[selected.coerceIn(0, source.library.lastIndex)]
    val loader = rememberPage(source, route, cache)
    EntryGrid(source, loader, onOpen, top = MusicTop) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "chips", contentType = "chips") {
            Row(Modifier.padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                source.library.forEachIndexed { i, shelf -> Chip(shelf.title, i == selected) { onSelect(i) } }
            }
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.92f) else Glass, tween(200), label = "chip")
    Text(
        label,
        Modifier.height(48.dp).clip(CircleShape).background(fill).pressable(pressedScale = 0.94f, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color(0xFF1D1D21) else Ink,
    )
}

@Composable
private fun Search(
    source: MusicSource, cache: MutableMap<MusicRoute, MusicPage>, query: String, onQuery: (String) -> Unit,
    searched: MusicRoute?, onSearch: (MusicRoute?) -> Unit, onOpen: (MusicEntry) -> Unit,
) {
    val focus = LocalFocusManager.current
    fun submit() { if (query.isNotBlank()) { onSearch(MusicRoute(AppText.get(R.string.music_tab_search), "search", query = query.trim())); focus.clearFocus() } }
    Column(Modifier.fillMaxSize().padding(top = MusicTop)) {
        Row(
            Modifier.padding(top = 12.dp, bottom = 16.dp).widthIn(max = 720.dp).fillMaxWidth().height(60.dp).clip(CircleShape).background(GlassStrong).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(26.dp), tint = InkSoft)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(R.string.music_search_hint), fontSize = 19.sp, color = InkSoft)
                BasicTextField(
                    query, { onQuery(it.take(200)) }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(fontFamily = Inter, fontSize = 19.sp, color = Ink), cursorBrush = SolidColor(source.service.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit() }),
                )
            }
            if (query.isNotEmpty()) Box(Modifier.size(44.dp).pressable(pressedScale = 0.85f) { onQuery(""); onSearch(null) }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.music_clear_search), Modifier.size(22.dp), tint = InkSoft)
            }
        }
        if (searched == null) {
            Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(64.dp), tint = Color.White.copy(alpha = 0.3f))
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.music_search_in, source.service.label), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.music_search_what), fontSize = 17.sp, color = InkSoft)
            }
        } else key(searched) {
            EntryGrid(source, rememberPage(source, searched, cache), onOpen, Modifier.weight(1f))
        }
    }
}

/** Geöffnete Playlist, Album, Künstler oder ein „Alle“ von Entdecken: Kopf mit Cover und Abspielknöpfen, darunter die Einträge. */
@Composable
private fun Detail(source: MusicSource, route: MusicRoute, cache: MutableMap<MusicRoute, MusicPage>, onBack: () -> Unit, onOpen: (MusicEntry) -> Unit) {
    val loader = rememberPage(source, route, cache)
    val page = loader.page
    EntryGrid(source, loader, onOpen, top = MusicTop, emptyHint = if (route.id.startsWith("spotify:playlist:")) stringResource(R.string.music_spotify_playlist_hint) else null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "header", contentType = "header") {
            Column(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
                Row(Modifier.height(48.dp).clip(CircleShape).background(Glass).pressable(pressedScale = 0.94f, onClick = onBack).padding(start = 10.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_chevron_left), null, Modifier.size(28.dp), tint = Ink)
                    Text(stringResource(R.string.music_back), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    if (route.artwork != null || route.subtitle.isNotBlank()) {
                        Cover(route.artwork, route.title, CoverSize.Grid, Modifier.size(200.dp).shadow(24.dp, coverShape(route.id)).clip(coverShape(route.id)))
                        Spacer(Modifier.width(28.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(route.title, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (route.subtitle.isNotBlank()) Text(route.subtitle, fontSize = 19.sp, color = InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(18.dp))
                        val playable = source.canPlayAll(page, route)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PillButton(stringResource(R.string.music_play), filled = true, icon = R.drawable.ic_play_arrow, enabled = playable) { source.playAll(page, route, shuffled = false) }
                            PillButton(stringResource(R.string.music_shuffle_short), icon = R.drawable.ic_shuffle, enabled = playable) { source.playAll(page, route, shuffled = true) }
                        }
                    }
                }
            }
        }
    }
}

/** Künstler rund, alles andere mit abgerundeten Ecken wie bei Apple Music. */
private fun coverShape(id: String): Shape = if (id.startsWith("spotify:artist:") || id.startsWith("UC")) CircleShape else RoundedCornerShape(14.dp)

/**
 * Raster der Einträge: Alben, Playlists und Künstler als Cover mit Titel darunter, Titel als volle Zeilen.
 * Kurz vor dem Ende lädt es die nächste Seite selbst nach.
 */
@Composable
private fun EntryGrid(
    source: MusicSource, loader: PageLoader, onOpen: (MusicEntry) -> Unit, modifier: Modifier = Modifier,
    top: Dp = 0.dp, emptyHint: String? = null, header: LazyGridScope.() -> Unit = {},
) {
    val state = rememberLazyGridState()
    val page = loader.page
    val currentId = source.current?.id
    val nearEnd by remember { derivedStateOf { val info = state.layoutInfo; info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 8 } }
    LaunchedEffect(nearEnd, page.continuation) { if (nearEnd) loader.more() }
    LazyVerticalGrid(
        GridCells.Adaptive(184.dp), modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(top = top, bottom = 140.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        header()
        itemsIndexed(
            page.entries,
            key = { i, e -> "$i:${e.id}" },
            span = { _, e -> if (source.isTrack(e)) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
            contentType = { _, e -> if (source.isTrack(e)) "track" else "card" },
        ) { _, entry ->
            if (source.isTrack(entry)) {
                TrackRow(entry, current = entry.id == currentId, playing = source.playing, accent = source.service.accent) { source.play(entry, page, loader.route) }
            } else {
                CoverCard(entry, source, Modifier.padding(bottom = 22.dp)) { onOpen(entry) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "status", contentType = "status") {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                val failure = loader.failure
                when {
                    failure != null -> Failure(failure, if (page.entries.isEmpty()) loader::reload else loader::more)
                    loader.loading -> CircularProgressIndicator(Modifier.size(36.dp), color = Ink, strokeWidth = 3.dp)
                    page.entries.isEmpty() -> Text(emptyHint ?: stringResource(R.string.music_empty), fontSize = 17.sp, color = InkSoft)
                }
            }
        }
    }
}

@Composable
private fun Failure(message: String, onRetry: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Glass).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(message, Modifier.weight(1f, fill = false), fontSize = 16.sp)
        Spacer(Modifier.width(12.dp))
        PillButton(stringResource(R.string.music_retry), onClick = onRetry)
    }
}

/** Cover mit Titel und Untertitel darunter, wie im Raster von Apple Music. */
@Composable
private fun CoverCard(entry: MusicEntry, source: MusicSource, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = coverShape(entry.id)
    val round = shape == CircleShape
    Column(modifier.pressable(pressedScale = 0.95f, onClick = onClick), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).shadow(10.dp, shape).clip(shape)) {
            Cover(entry.artwork, entry.title, CoverSize.Grid, Modifier.fillMaxSize())
            if (source.isTrack(entry) && entry.id == source.current?.id) {
                Equalizer(source.playing, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(entry.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (entry.subtitle.isNotBlank()) Text(entry.subtitle, fontSize = 14.sp, color = InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Ein Titel als Zeile: kleines Cover, Titel, Interpret; der laufende Titel mit Equalizer und Akzentfarbe. */
@Composable
private fun TrackRow(entry: MusicEntry, current: Boolean, playing: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (current) GlassStrong else Color.Transparent)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(9.dp))) {
            Cover(entry.artwork, entry.title, CoverSize.Row, Modifier.fillMaxSize())
            if (current) Equalizer(playing, Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = if (current) accent else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.subtitle.isNotBlank()) Text(entry.subtitle, fontSize = 15.sp, color = InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
