package de.heimdash.ui.faces

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import de.heimdash.data.AmbientPhoto
import de.heimdash.data.AmbientPhotos
import de.heimdash.data.PhotoAlbum
import de.heimdash.data.placeClock
import de.heimdash.ui.island.rememberRestTabClearance
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val ProbeSize = 0.30f
/** Versalhöhe von Inter als Anteil der Schriftgröße. */
private const val CapHeight = 0.73f
private val ambientTime = DateTimeFormatter.ofPattern("H:mm")
private val ambientDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

/**
 * Sperrbildschirm im Apple-Stil für „Im Raum“: Foto randlos, oben mittig Datum und große Uhrzeit. Sind Personen
 * freigestellt, stehen sie vor der Uhr (Tiefeneffekt), aber nur so weit, dass die Ziffern lesbar bleiben: Die Uhr wird
 * dafür kleiner oder rückt nach oben; reicht das nicht, entfällt der Effekt. Mehrere Fotos blenden alle [intervalMs] über.
 * [backdrop] liegt zwischen Foto und Uhr bzw. Personen (etwa die Weihnachtsdeko), die Personen stehen immer davor.
 */
@Composable
fun AmbientPhotoView(
    files: List<File>,
    modifier: Modifier = Modifier,
    album: PhotoAlbum = AmbientPhotos,
    intervalMs: Long = 60_000,
    backdrop: @Composable () -> Unit = {},
) {
    val current by rememberSlideshow(files, album, intervalMs)
    val now by rememberNow()
    val measurer = rememberTextMeasurer()
    // Unter der Ruhe-Lasche der Live-Aktivitäten bleiben Datum und Uhr frei. Ist sie zu sehen, rückt die Uhr mit mehr
    // Abstand darunter, und das Datum wandert unter die Uhrzeit ([dateBelow], weich überblendet).
    val (tracked, clearance) = rememberRestTabClearance(gap = 64.dp)
    val dateBelow by animateFloatAsState(
        if (de.heimdash.ui.island.LiveTabInsets.restBottomPx > 0f) 1f else 0f, tween(700, easing = FastOutSlowInEasing), label = "dateBelow",
    )
    Crossfade(current, modifier.fillMaxSize().then(tracked).background(Color.Black), tween(1_600), label = "ambient") { shown ->
        val photo = shown ?: return@Crossfade
        // Getrennte Ebenen, damit eine bewegte [backdrop] nur sich selbst neu zeichnet: Foto, Deko, Personen, darüber
        // die Uhr (und vor ihr noch einmal die Personen, wenn der Tiefeneffekt passt).
        Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val (dstOffset, dstSize) = cover(photo)
            drawImage(photo.photo, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.High)
        }
        Box(Modifier.fillMaxSize()) { backdrop() }
        photo.subject?.let { subject ->
            // Personen vor der Deko, auch wenn sie vor der Uhr nicht stehen dürfen (dann bleibt die Uhr vor ihnen).
            Canvas(Modifier.fillMaxSize()) {
                val (dstOffset, dstSize) = cover(photo)
                drawImage(subject, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.High)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val (dstOffset, dstSize) = cover(photo)
            // Leichter Schleier oben, damit Weiß auch auf hellem Himmel lesbar bleibt.
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), 0.5f to Color.Transparent))

            val shadow = Shadow(Color.Black.copy(alpha = 0.22f), Offset(0f, size.height * 0.004f), size.height * 0.02f)
            val date = measurer.measure(
                now.format(ambientDate),
                TextStyle(
                    fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = (size.height * 0.036f).toSp(),
                    color = Color.White.copy(alpha = 0.92f), shadow = shadow,
                ),
            )
            fun time(fontSize: Float) = measurer.measure(
                now.format(ambientTime),
                TextStyle(
                    fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = (size.height * fontSize).toSp(),
                    letterSpacing = (-0.02).em, fontFeatureSettings = "tnum", color = Color.White.copy(alpha = 0.95f), shadow = shadow,
                ),
            )
            // Einmal messen, die übrigen Größen skalieren linear.
            val probe = time(ProbeSize)
            val coverage = photo.coverage.takeIf { photo.subject != null }
            val place = placeClock(
                coverage?.let { c ->
                    { fontSize, top ->
                        val k = fontSize / ProbeSize
                        val w = probe.size.width * k
                        // Ziffernkasten: von der Versalhöhe bis zur Grundlinie, ohne den leeren Zeilenabstand.
                        val baseline = size.height * top + date.size.height * 0.7f * (1f - dateBelow) + probe.firstBaseline * k
                        val glyphTop = baseline - size.height * fontSize * CapHeight
                        val left = (size.width - w) / 2
                        c.average(
                            (left - dstOffset.x) / dstSize.width, (glyphTop - dstOffset.y) / dstSize.height,
                            (left + w - dstOffset.x) / dstSize.width, (baseline - dstOffset.y) / dstSize.height,
                        )
                    }
                },
                minTop = clearance / size.height,
            )
            val time = if (place.fontSize == ProbeSize) probe else time(place.fontSize)
            // Mit Ruhe-Lasche oben: Uhr und Datum rutschen ins untere Drittel, damit sie die Gesichter nicht verdecken;
            // das Datum steht dann unter der Uhrzeit. Dazwischen weich verschoben.
            val dateGap = size.height * 0.012f
            val lowTop = size.height * LowClockBottom - (time.lastBaseline + dateGap + date.size.height)
            val top = size.height * place.top * (1f - dateBelow) + lowTop * dateBelow
            if (dateBelow > 0f) {
                // Unten etwas dunkler, damit Weiß auch auf hellen Kleidern lesbar bleibt.
                drawRect(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f * dateBelow)),
                )
            }
            val timeY = top + date.size.height * 0.7f * (1f - dateBelow)
            val dateY = top * (1f - dateBelow) + (timeY + time.lastBaseline + dateGap) * dateBelow
            drawText(date, topLeft = Offset((size.width - date.size.width) / 2, dateY))
            drawText(time, topLeft = Offset((size.width - time.size.width) / 2, timeY))

            // Personen nur dann vor der Uhr, wenn die Ziffern dabei lesbar bleiben; unten nie (dort ist sie frei).
            if (place.depth && dateBelow < 0.5f) photo.subject?.let { drawImage(it, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.High) }
        }
        }
    }
}

/**
 * Füllt die Fläche randlos. Waagrecht mittig auf den Gesichtern; senkrecht so, dass die Köpfe etwa bei einem Viertel
 * der Höhe beginnen und mit der unteren Hälfte der Uhrzeit überlappen.
 */
internal fun DrawScope.cover(photo: AmbientPhoto): Pair<IntOffset, IntSize> {
    val pw = photo.photo.width.toFloat()
    val ph = photo.photo.height.toFloat()
    val scale = max(size.width / pw, size.height / ph)
    val dw = pw * scale
    val dh = ph * scale
    val x = (size.width / 2 - photo.facesCenterX * dw).coerceIn(size.width - dw, 0f)
    val y = (size.height * 0.24f - photo.facesTop * dh).coerceIn(size.height - dh, 0f)
    return IntOffset(x.roundToInt(), y.roundToInt()) to IntSize(dw.roundToInt(), dh.roundToInt())
}

/**
 * Diashow über [files]: das aktuelle Foto aus [album], alle [intervalMs] das nächste. Das nächste wird schon während der
 * Wartezeit aufbereitet, damit es ohne Pause überblendet. Nicht lesbare Dateien werden übersprungen.
 */
@Composable
fun rememberSlideshow(files: List<File>, album: PhotoAlbum, intervalMs: Long): State<AmbientPhoto?> =
    produceState<AmbientPhoto?>(null, files, album, intervalMs) {
        if (files.isEmpty()) {
            value = null
            return@produceState
        }
        var index = 0
        suspend fun loadFrom(start: Int): Pair<Int, AmbientPhoto>? {
            for (k in files.indices) {
                val i = (start + k) % files.size
                album.load(files[i])?.let { return i to it }
            }
            return null
        }
        val first = loadFrom(0) ?: return@produceState
        index = first.first
        value = first.second
        if (files.size < 2) return@produceState
        while (true) {
            val started = System.currentTimeMillis()
            val next = loadFrom(index + 1) ?: return@produceState
            delay((intervalMs - (System.currentTimeMillis() - started)).coerceAtLeast(0))
            index = next.first
            value = next.second
        }
    }

/** Unterkante von Uhr und Datum, wenn sie der Ruhe-Lasche ins untere Drittel ausweichen, als Anteil der Höhe. */
private const val LowClockBottom = 0.93f
