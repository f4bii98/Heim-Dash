package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.island.rememberRestTabClearance
import de.heimdash.ui.components.SquircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.CoverStyle
import de.heimdash.data.FaceColor
import de.heimdash.data.FaceFont
import de.heimdash.data.DropTarget
import de.heimdash.data.FacePhotos
import de.heimdash.data.PhotoDrop
import de.heimdash.data.NowPlaying
import de.heimdash.data.Track
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

// ---------------------------------------------------------------- Musik

/**
 * Cover-Face: das Album groß als abgerundetes Quadrat auf Schwarz, Titel und Interpret unten links
 * über dem Bild. Dahinter leuchten die Farben des Covers weich nach und atmen, solange Musik läuft.
 * Ein Titelwechsel blendet das neue Cover mit leichtem Heranzoomen ein.
 */
@Composable
fun DemoMusicFace(music: NowPlaying, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val glow by if (music.playing && !reduced) {
        rememberInfiniteTransition(label = "glow").animateFloat(
            0.75f, 1f, infiniteRepeatable(tween(4_000), RepeatMode.Reverse), label = "breath",
        )
    } else {
        animateFloatAsState(0.55f, tween(800), label = "rest")
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val cover = music.track.cover
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    listOf(cover[1].copy(alpha = 0.45f * glow), cover[2].copy(alpha = 0.18f * glow), Color.Transparent),
                    center = center,
                    radius = size.maxDimension * 0.6f,
                ),
            )
        }
        val side = minOf(maxWidth, maxHeight) * 0.9f
        AnimatedContent(
            targetState = music.track,
            transitionSpec = {
                (fadeIn(tween(500)) + scaleIn(tween(500), initialScale = 0.94f)) togetherWith fadeOut(tween(300))
            },
            label = "cover",
        ) { track ->
            Box(Modifier.size(side).clip(SquircleShape(side * 0.06f))) {
                Canvas(Modifier.fillMaxSize()) { drawCover(track) }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                        .padding(start = 32.dp, end = 32.dp, top = 60.dp, bottom = 28.dp),
                ) {
                    Text(track.title, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, fontSize = 24.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressLine(music.elapsed / track.lengthSec.toFloat(), Modifier.weight(1f))
                        Spacer(Modifier.size(20.dp))
                        MediaButton(R.drawable.ic_skip_previous, 44.dp) { music.previous() }
                        MediaButton(if (music.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, 56.dp) { music.toggle() }
                        MediaButton(R.drawable.ic_skip_next, 44.dp) { music.next() }
                    }
                }
            }
        }
        Text(music.speaker, Modifier.align(Alignment.TopEnd).padding(28.dp), fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun ProgressLine(fraction: Float, modifier: Modifier) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(1000, easing = LinearEasing), label = "progress")
    Box(modifier.height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(Color.White))
    }
}

@Composable
private fun MediaButton(icon: Int, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(Modifier.size(size + 12.dp).pressable(pressedScale = 0.85f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(size))
    }
}

/** Generiertes Cover in den Farben des Titels; [Track.style] wählt das Motiv. */
fun DrawScope.drawCover(track: Track) {
    val (a, b, c) = track.cover
    val w = size.width
    val h = size.height
    drawRect(Brush.linearGradient(listOf(a, b, c), Offset.Zero, Offset(w, h)))
    when (track.style) {
        CoverStyle.Orbs -> {
            drawCircle(Brush.radialGradient(listOf(lerp(a, Color.White, 0.4f), Color.Transparent), Offset(w * 0.3f, h * 0.32f), w * 0.36f), w * 0.36f, Offset(w * 0.3f, h * 0.32f))
            drawCircle(c.copy(alpha = 0.45f), w * 0.28f, Offset(w * 0.78f, h * 0.7f))
            drawCircle(Color.White.copy(alpha = 0.12f), w * 0.12f, Offset(w * 0.66f, h * 0.28f))
        }
        CoverStyle.Stripes -> for (i in 0 until 7) {
            val y = h * (0.12f + i * 0.11f)
            drawRect(lerp(a, c, i / 6f).copy(alpha = 0.75f), Offset(w * 0.08f * (i % 3), y), androidx.compose.ui.geometry.Size(w * (0.6f + 0.05f * i), h * 0.06f))
        }
        CoverStyle.Waves -> for (i in 0 until 6) {
            val path = Path()
            val base = h * (0.35f + i * 0.11f)
            path.moveTo(0f, h)
            for (k in 0..40) {
                val x = w * k / 40f
                path.lineTo(x, base + sin(k / 40f * 9f + i * 0.8f) * h * 0.03f)
            }
            path.lineTo(w, h)
            path.close()
            drawPath(path, lerp(b, c, i / 5f).copy(alpha = 0.55f))
        }
        CoverStyle.Grid -> {
            val n = 6
            for (x in 0 until n) for (y in 0 until n) {
                val on = (x * 7 + y * 3) % 5 < 2
                if (on) drawCircle(lerp(a, Color.White, 0.3f).copy(alpha = 0.8f), w / n * 0.28f, Offset(w * (x + 0.5f) / n, h * (y + 0.5f) / n))
            }
            drawCircle(c.copy(alpha = 0.5f), w * 0.3f, Offset(w * 0.5f, h * 0.5f))
        }
        CoverStyle.Sun -> {
            drawCircle(lerp(a, Color.White, 0.5f), w * 0.22f, Offset(w * 0.5f, h * 0.55f))
            drawRect(c.copy(alpha = 0.85f), Offset(0f, h * 0.62f), androidx.compose.ui.geometry.Size(w, h * 0.38f))
            for (i in 0 until 4) drawRect(lerp(b, c, 0.5f).copy(alpha = 0.6f), Offset(w * (0.2f + i * 0.04f), h * (0.68f + i * 0.07f)), androidx.compose.ui.geometry.Size(w * (0.6f - i * 0.08f), h * 0.02f))
        }
    }
}

// ---------------------------------------------------------------- Fotorahmen

private data class Landscape(
    val skyTop: Color,
    val skyBottom: Color,
    val sun: Color,
    val sunY: Float,
    val far: Color,
    val near: Color,
    val ground: Color,
)

/** Demo-Fotos als gemalte Landschaften, bis ein Medienordner aus Home Assistant angebunden ist. */
private val photos = listOf(
    Landscape(Color(0xFF2B5DA8), Color(0xFFF2B27A), Color(0xFFFFE3A3), 0.58f, Color(0xFF6A6E9C), Color(0xFF34385E), Color(0xFF1E2140)),
    Landscape(Color(0xFF7FC3EC), Color(0xFFD8EEF7), Color(0xFFFFFFFF), 0.18f, Color(0xFF8DB5A0), Color(0xFF3F7A5A), Color(0xFF2C5A3F)),
    Landscape(Color(0xFF1A1033), Color(0xFFE0567A), Color(0xFFFFB199), 0.62f, Color(0xFF5A2C5E), Color(0xFF2E1736), Color(0xFF170C1E)),
    Landscape(Color(0xFFB9D7E8), Color(0xFFF4E9DA), Color(0xFFFFF6E0), 0.3f, Color(0xFFC3CBD6), Color(0xFF8C98A8), Color(0xFFE9EEF2)),
)

private val photoTime = DateTimeFormatter.ofPattern("HH:mm")
private val photoDate get() = de.heimdash.ui.AppFormat.date("EEEEdMMMM")

/**
 * Fotos mit zwei Stilen:
 * - „Tiefe“: das Foto randlos, die große Uhrzeit oben steht hinter den vorderen Hügeln, wie beim
 *   Tiefeneffekt von Apple, wo das Motiv vor die Uhr tritt
 * - „Rahmen“: großes Bild mit abgerundeten Ecken auf Schwarz, Uhrzeit und Datum unten rechts
 * Alle [intervalMs] blendet das nächste Foto über; dabei zoomt und gleitet es langsam (Ken-Burns-Effekt).
 */
@Composable
fun PhotoFace(
    modifier: Modifier = Modifier,
    style: Int = 0,
    color: FaceColor? = null,
    font: FaceFont = FaceFont.Standard,
    intervalMs: Int = 12_000,
) {
    // Eigene Fotos kommen über Einstellungen → Fotos senden; bis dahin die gemalten Landschaften.
    val own = if (LocalInspectionMode.current) emptyList() else FacePhotos.files
    if (own.isNotEmpty()) OwnPhotoFace(own, modifier, style, color, font, PhotoDrop.interval(DropTarget.Face) * 1_000)
    else DemoPhotoFace(modifier, style, color, font, intervalMs)
}

/**
 * Eigene Fotos als Diashow. „Tiefe“: randlos, die Uhr oben; sind Personen freigestellt und verdecken die Ziffern kaum,
 * treten sie vor die Uhr. „Rahmen“: abgerundet auf Schwarz, Uhrzeit unten rechts. Jedes Foto gleitet langsam.
 */
@Composable
private fun OwnPhotoFace(files: List<File>, modifier: Modifier, style: Int, color: FaceColor?, font: FaceFont, intervalMs: Int) {
    val reduced = LocalReducedMotion.current
    val current by rememberSlideshow(files, FacePhotos, intervalMs.toLong())
    val now by rememberNow()
    val depth = style == 0
    val measurer = rememberTextMeasurer()
    // Unter der Ruhe-Lasche der Live-Aktivitäten bleiben Datum und Uhr frei.
    val (tracked, clearance) = rememberRestTabClearance()
    Box(modifier.fillMaxSize().then(tracked).background(Color.Black).padding(if (depth) 0.dp else 24.dp)) {
        AnimatedContent(
            targetState = current,
            transitionSpec = { fadeIn(tween(1_600)) togetherWith fadeOut(tween(1_600)) },
            label = "ownPhoto",
        ) { photo ->
            if (photo == null) return@AnimatedContent
            val drift = remember(photo) { Animatable(0f) }
            LaunchedEffect(photo) { if (!reduced) drift.animateTo(1f, tween(intervalMs + 1_600, easing = LinearEasing)) }
            val dir = if (System.identityHashCode(photo) % 2 == 0) 1f else -1f
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clip(SquircleShape(if (depth) 0.dp else 36.dp))
                    .graphicsLayer {
                        val p = drift.value
                        val s = 1.02f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        translationX = dir * (p - 0.5f) * size.width * 0.03f
                        translationY = (0.5f - p) * size.height * 0.015f
                    },
            ) {
                val (dstOffset, dstSize) = cover(photo)
                drawImage(photo.photo, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.High)
                if (!depth) return@Canvas
                // Nur die obere Hälfte: Darunter ist der Verlauf ohnehin durchsichtig, kostete aber eine halbe Bildschirmfläche GPU.
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent), endY = size.height * 0.5f),
                    size = size.copy(height = size.height * 0.5f),
                )
                val tint = color?.base ?: Color.White
                val text = measurer.measure(
                    now.format(photoTime),
                    androidx.compose.ui.text.TextStyle(
                        fontFamily = font.family(), fontWeight = font.weight(FontWeight.SemiBold),
                        fontSize = (size.height * 0.30f).toSp(), fontFeatureSettings = "tnum", color = tint,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.32f), Offset(0f, 6f), 32f),
                    ),
                )
                val date = measurer.measure(
                    now.format(photoDate).uppercase(Locale.getDefault()),
                    androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontSize = (size.height * 0.032f).toSp(), fontWeight = FontWeight.Bold, color = tint, letterSpacing = 0.1.em),
                )
                val shift = (clearance - size.height * 0.05f).coerceAtLeast(0f)
                val textTop = Offset((size.width - text.size.width) / 2, size.height * 0.08f + shift)
                drawText(date, topLeft = Offset((size.width - date.size.width) / 2, size.height * 0.05f + shift))
                drawText(text, topLeft = textTop)
                // Personen nur vor die Uhr, wenn sie die Ziffern höchstens zu einem kleinen Teil verdecken.
                val subject = photo.subject
                val coverage = photo.coverage
                if (subject != null && coverage != null) {
                    val hidden = coverage.average(
                        (textTop.x - dstOffset.x) / dstSize.width, (textTop.y - dstOffset.y) / dstSize.height,
                        (textTop.x + text.size.width - dstOffset.x) / dstSize.width, (textTop.y + text.size.height - dstOffset.y) / dstSize.height,
                    )
                    if (hidden <= 0.2f) drawImage(subject, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.High)
                }
            }
        }
        if (!depth) {
            Column(Modifier.align(Alignment.BottomEnd).padding(36.dp), horizontalAlignment = Alignment.End) {
                Text(
                    now.format(photoTime), fontFamily = font.family(), fontSize = 64.sp,
                    fontWeight = font.weight(FontWeight.SemiBold), lineHeight = 66.sp, color = color?.base ?: Color.White,
                )
                Text(now.format(photoDate), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DemoPhotoFace(modifier: Modifier, style: Int, color: FaceColor?, font: FaceFont, intervalMs: Int) {
    val reduced = LocalReducedMotion.current
    var index by remember { mutableIntStateOf(0) }
    val drift = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            drift.snapTo(0f)
            if (reduced) delay(intervalMs.toLong()) else drift.animateTo(1f, tween(intervalMs, easing = LinearEasing))
            index = (index + 1) % photos.size
        }
    }
    val now by rememberNow()
    val depth = style == 0
    val measurer = rememberTextMeasurer()
    // Unter der Ruhe-Lasche der Live-Aktivitäten bleiben Datum und Uhr frei.
    val (tracked, clearance) = rememberRestTabClearance()
    Box(modifier.fillMaxSize().then(tracked).background(Color.Black).padding(if (depth) 0.dp else 24.dp)) {
        AnimatedContent(
            targetState = index,
            transitionSpec = { fadeIn(tween(1_600)) togetherWith fadeOut(tween(1_600)) },
            label = "photo",
        ) { i ->
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clip(SquircleShape(if (depth) 0.dp else 36.dp))
                    .graphicsLayer {
                        // Nur das aktuelle Foto bewegt sich; das ausblendende bleibt stehen.
                        val p = if (i == index) drift.value else 1f
                        val s = 1.04f + 0.08f * p
                        scaleX = s
                        scaleY = s
                        val dir = if (i % 2 == 0) 1f else -1f
                        translationX = dir * (p - 0.5f) * size.width * 0.04f
                        translationY = (0.5f - p) * size.height * 0.02f
                    },
            ) {
                val l = photos[i]
                if (!depth) {
                    drawLandscape(l)
                    return@Canvas
                }
                drawLandscape(l, back = true)
                // Dezenter Schleier oben und ein weicher Schatten, damit die helle Uhr auch auf hellem Himmel lesbar bleibt.
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent), endY = size.height * 0.55f),
                    size = size.copy(height = size.height * 0.55f),
                )
                val tint = color?.base ?: lerp(l.skyTop, Color.White, 0.6f)
                val text = measurer.measure(
                    now.format(photoTime),
                    androidx.compose.ui.text.TextStyle(
                        fontFamily = font.family(), fontWeight = font.weight(FontWeight.SemiBold),
                        fontSize = (size.height * 0.36f).toSp(), fontFeatureSettings = "tnum", color = tint,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.32f), Offset(0f, 6f), 32f),
                    ),
                )
                val date = measurer.measure(
                    now.format(photoDate).uppercase(Locale.getDefault()),
                    androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontSize = (size.height * 0.032f).toSp(), fontWeight = FontWeight.Bold, color = tint, letterSpacing = 0.1.em),
                )
                val shift = (clearance - size.height * 0.05f).coerceAtLeast(0f)
                drawText(date, topLeft = Offset((size.width - date.size.width) / 2, size.height * 0.05f + shift))
                drawText(text, topLeft = Offset((size.width - text.size.width) / 2, size.height * 0.08f + shift))
                drawLandscape(l, front = true)
            }
        }
        if (!depth) {
            Column(Modifier.align(Alignment.BottomEnd).padding(36.dp), horizontalAlignment = Alignment.End) {
                Text(
                    now.format(photoTime), fontFamily = font.family(), fontSize = 64.sp,
                    fontWeight = font.weight(FontWeight.SemiBold), lineHeight = 66.sp, color = color?.base ?: Color.White,
                )
                Text(now.format(photoDate), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        // Hinweis unten links, klein und zurückhaltend, weit weg von Datum und Uhr.
        Text(
            stringResource(R.string.face_sample_photos),
            Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 24.dp + LocalFaceSnowInset.current),
            fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1,
        )
    }
}

/**
 * Gemalte Landschaft. Für den Tiefeneffekt in zwei Teilen: [back] malt Himmel, Sonne und ferne Berge,
 * [front] die nahen Hügel, die über die Uhrzeit ragen. Ohne beides alles in einem.
 */
private fun DrawScope.drawLandscape(l: Landscape, back: Boolean = false, front: Boolean = false) {
    val w = size.width
    val h = size.height
    val all = !back && !front
    fun ridge(base: Float, amp: Float, freq: Float, phase: Float, color: Color) {
        val path = Path().apply {
            moveTo(0f, h)
            for (i in 0..64) {
                val x = w * i / 64f
                val t = i / 64f
                val y = h * base - h * amp * (sin(t * freq + phase) * 0.6f + sin(t * freq * 2.3f + phase * 1.7f) * 0.4f)
                lineTo(x, y)
            }
            lineTo(w, h)
            close()
        }
        drawPath(path, color)
    }
    if (all || back) {
        drawRect(Brush.verticalGradient(listOf(l.skyTop, l.skyBottom), endY = h * 0.75f))
        val sun = Offset(w * 0.68f, h * l.sunY)
        drawCircle(Brush.radialGradient(listOf(l.sun.copy(alpha = 0.55f), Color.Transparent), sun, h * 0.35f), h * 0.35f, sun)
        drawCircle(l.sun, h * 0.06f, sun)
        ridge(0.62f, 0.12f, 7f, 0.4f, l.far)
    }
    if (all) {
        ridge(0.74f, 0.08f, 5f, 2.1f, l.near)
        ridge(0.88f, 0.03f, 3f, 1.2f, l.ground)
    }
    if (front) {
        // Höher und steiler als im Rahmen-Stil, damit die Hügel die Ziffern unten anschneiden
        ridge(0.6f, 0.13f, 4.2f, 2.1f, l.near)
        ridge(0.86f, 0.05f, 3f, 1.2f, l.ground)
    }
}

@Preview(name = "Musik", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun MusicFacePreview() {
    HeimDashTheme { DemoMusicFace(NowPlaying()) }
}

@Preview(name = "Fotorahmen", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun PhotoFacePreview() {
    HeimDashTheme { PhotoFace() }
}
