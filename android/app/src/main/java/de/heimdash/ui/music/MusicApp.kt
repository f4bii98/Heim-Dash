package de.heimdash.ui.music

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.NowPlaying
import de.heimdash.data.Track
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.drawCover
import de.heimdash.ui.theme.HeimDashTheme
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

/**
 * Musik-App: links das Cover groß, rechts Titel, Fortschritt zum Spulen, Steuerung und Lautstärke.
 * Der Listen-Knopf tauscht die rechte Seite gegen die Warteschlange mit allen Titeln und Covern;
 * Antippen spielt einen Titel sofort. Der Hintergrund leuchtet in den Farben des Covers.
 */
@Composable
fun DemoMusicApp(music: NowPlaying, modifier: Modifier = Modifier) {
    var showQueue by remember { mutableStateOf(false) }
    val cover = music.track.cover
    val top by animateColorAsState(lerp(cover[0], Color.Black, 0.45f), tween(800), label = "bgTop")
    val bottom by animateColorAsState(lerp(cover[2], Color.Black, 0.6f), tween(800), label = "bgBottom")
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(2000f, 1600f)))) {
        Row(
            Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 84.dp, bottom = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(
                music.track,
                transitionSpec = { (fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 0.94f)) togetherWith fadeOut(tween(250)) },
                label = "cover",
                modifier = Modifier.fillMaxHeight().aspectRatio(1f),
            ) { track ->
                val scale by animateFloatAsState(if (music.playing) 1f else 0.88f, tween(350), label = "coverScale")
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .shadow(30.dp, RoundedCornerShape(28.dp))
                        .clip(RoundedCornerShape(28.dp)),
                ) {
                    Canvas(Modifier.fillMaxSize()) { drawCover(track) }
                }
            }
            Spacer(Modifier.width(48.dp))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    showQueue,
                    transitionSpec = {
                        val dir = if (targetState) 1 else -1
                        (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * dir } + fadeOut())
                    },
                    label = "side",
                    modifier = Modifier.fillMaxSize(),
                ) { queue ->
                    if (queue) Queue(music, Modifier.fillMaxSize()) else Controls(music, Modifier.fillMaxSize())
                }
                Row(Modifier.align(Alignment.BottomEnd), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill(if (music.shuffle) stringResource(R.string.music_shuffle_on) else stringResource(R.string.music_shuffle_off), music.shuffle) { music.shuffle = !music.shuffle }
                    Pill(if (music.repeat) stringResource(R.string.music_repeat_on) else stringResource(R.string.music_repeat), music.repeat) { music.repeat = !music.repeat }
                    QueueButton(showQueue) { showQueue = !showQueue }
                }
            }
        }
    }
}

@Composable
private fun Controls(music: NowPlaying, modifier: Modifier) {
    val track = music.track
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(music.speaker.uppercase(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))
        Spacer(Modifier.height(10.dp))
        Text(track.title, fontSize = 44.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, fontSize = 26.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
        Text(track.album, fontSize = 18.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1)
        Spacer(Modifier.height(30.dp))
        Seekbar(music)
        Spacer(Modifier.height(26.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Transport(R.drawable.ic_skip_previous, stringResource(R.string.music_back), 58.dp, music::previous)
            Transport(if (music.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (music.playing) stringResource(R.string.music_pause) else stringResource(R.string.music_play), 84.dp, music::toggle)
            Transport(R.drawable.ic_skip_next, stringResource(R.string.music_next), 58.dp, music::next)
        }
        Spacer(Modifier.height(30.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_speaker), null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            DragBar(music.volume, { music.volume = it }, Modifier.weight(1f))
            Spacer(Modifier.width(14.dp))
            Text("${(music.volume * 100).toInt()} %", fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.width(48.dp))
        }
        Spacer(Modifier.height(70.dp))
    }
}

private fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun Seekbar(music: NowPlaying) {
    val length = music.track.lengthSec
    val shown by animateFloatAsState(music.elapsed / length.toFloat(), tween(1000, easing = LinearEasing), label = "seek")
    Column {
        DragBar(shown, { music.seek((it * length).toInt()) }, Modifier.fillMaxWidth(), height = 8.dp)
        Spacer(Modifier.height(8.dp))
        Row {
            Text(clock(music.elapsed), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
            Spacer(Modifier.weight(1f))
            Text("-" + clock(length - music.elapsed), fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
        }
    }
}

/** Waagerechter Regler: antippen oder ziehen. */
@Composable
private fun DragBar(value: Float, onChange: (Float) -> Unit, modifier: Modifier, height: Dp = 10.dp) {
    var width by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(value) }
    val grow by animateFloatAsState(if (dragging) 1.6f else 1f, tween(150), label = "grow")
    Box(
        modifier
            .height(28.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) { detectTapGestures { onChange((it.x / width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        drag = (it.x / width).coerceIn(0f, 1f)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dx ->
                    change.consume()
                    drag = (drag + dx / width).coerceIn(0f, 1f)
                    onChange(drag)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(height * grow).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).background(Color.White))
        }
    }
}

@Composable
private fun Transport(icon: Int, label: String, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size + 24.dp).pressable(pressedScale = 0.82f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(size))
    }
}

@Composable
private fun Pill(label: String, active: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.14f), tween(200), label = "pill")
    Text(
        label,
        Modifier.height(52.dp).clip(CircleShape).background(fill).pressable(pressedScale = 0.92f, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color(0xFF1D1D21) else Color.White,
    )
}

/** Listen-Knopf mit gezeichnetem Symbol: drei Zeilen mit Punkt davor. */
@Composable
private fun QueueButton(active: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.14f), tween(200), label = "queue")
    val ink = if (active) Color(0xFF1D1D21) else Color.White
    Box(Modifier.size(52.dp).clip(CircleShape).background(fill).pressable(pressedScale = 0.9f, onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val s = size.width
            for (i in 0 until 3) {
                val y = s * (0.22f + i * 0.28f)
                drawCircle(ink, s * 0.07f, Offset(s * 0.1f, y))
                drawLine(ink, Offset(s * 0.3f, y), Offset(s * 0.95f, y), s * 0.1f, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun Queue(music: NowPlaying, modifier: Modifier) {
    Column(modifier) {
        Text(stringResource(R.string.music_queue), fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.music_queue_speaker, music.queue.size, music.speaker), fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f))
        Spacer(Modifier.height(16.dp))
        val order = remember(music.index) { (0 until music.queue.size).map { (music.index + it) % music.queue.size } }
        LazyColumn(Modifier.weight(1f).padding(bottom = 64.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(order, key = { _, i -> i }) { pos, i ->
                if (pos == 1) {
                    Text(stringResource(R.string.music_up_next), Modifier.padding(top = 10.dp, bottom = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))
                }
                QueueRow(music.queue[i], current = pos == 0, playing = music.playing, Modifier.animateItem()) { music.play(i) }
            }
        }
    }
}

@Composable
private fun QueueRow(track: Track, current: Boolean, playing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (current) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(10.dp))) {
            Canvas(Modifier.fillMaxSize()) { drawCover(track) }
            if (current) Equalizer(playing, Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${track.artist} · ${track.album}", fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(clock(track.lengthSec), fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** Drei hüpfende Balken auf dem Cover des laufenden Titels. */
@Composable
internal fun Equalizer(playing: Boolean, modifier: Modifier) {
    val phase = if (playing && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "eq").animateFloat(0f, 1f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), label = "eqPhase")
    } else remember { mutableStateOf(0.25f) }
    Canvas(modifier.size(28.dp).background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(6.dp))) {
        val bw = size.width / 7
        for (i in 0 until 3) {
            val v = 0.3f + 0.7f * ((sin((phase.value * 2 * Math.PI + i * 2.1).toFloat()) + 1f) / 2f)
            val h = size.height * 0.7f * v
            drawRoundRect(Color.White, Offset(bw * (1 + i * 2), size.height * 0.85f - h), Size(bw, h), CornerRadius(bw / 2))
        }
    }
}

@Preview(name = "Musik-App", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun MusicAppPreview() {
    HeimDashTheme { Box { DemoMusicApp(NowPlaying()) } }
}
