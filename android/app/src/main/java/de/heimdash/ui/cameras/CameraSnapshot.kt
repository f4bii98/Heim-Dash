package de.heimdash.ui.cameras

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import de.heimdash.R
import de.heimdash.data.HomeAssistant
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Ob Kamerabilder gerade nachgeladen werden dürfen. Der Startbildschirm setzt es nur für das sichtbare Face
 * und nur, solange der Bildschirm nicht abgedunkelt ist. Ohne Live-Betrieb, etwa in den Vorschauen im
 * Editor, lädt eine Kachel höchstens ein Bild und bleibt dann stehen.
 */
val LocalCamerasLive = compositionLocalOf { true }

/**
 * Wann je Kamera zuletzt ein Bild ankam (SystemClock.elapsedRealtime). Die Live-Ansicht zeigt daraus
 * „Zuletzt aktualisiert vor 4 s“; gelesen wird nur in den Texten, die das anzeigen.
 */
object CameraFrames {
    val loadedAt = androidx.compose.runtime.mutableStateMapOf<String, Long>()
}

/** Zuletzt geladenes Bild je Kamera, damit Face, Vorschau und Vollansicht nicht leer anfangen. */
private val latest = ConcurrentHashMap<String, ImageBitmap>()

private enum class SnapshotStatus { Loading, Shown, Offline }

/**
 * Bild und Überblendung einer Kachel. Gelesen wird beides nur beim Zeichnen: ein neues Bild
 * zeichnet die Kachel neu, komponiert aber weder sie noch das Face darum herum neu.
 */
@Stable
private class SnapshotHolder(initial: ImageBitmap?) {
    var image by mutableStateOf(initial)
    var previous: ImageBitmap? = null
    val fade = Animatable(1f)
    var status by mutableStateOf(if (initial != null) SnapshotStatus.Shown else SnapshotStatus.Loading)

    suspend fun show(next: ImageBitmap, animate: Boolean) {
        previous = image.takeIf { animate }
        image = next
        status = SnapshotStatus.Shown
        if (animate) {
            fade.snapTo(0f)
            fade.animateTo(1f, tween(450))
        }
        previous = null
    }
}

/**
 * Standbild einer Kamera aus Home Assistant, alle [refreshMs] neu geladen und weich überblendet.
 * Gespart wird, wo es geht: geladen wird nur bei [LocalCamerasLive] und laufender App, dekodiert auf
 * höchstens [maxSize] Pixel. Antwortet die Kamera nicht, bleibt das letzte Bild gedämpft mit Hinweis stehen.
 * [fit] zeigt das ganze Bild mit Rändern (Vollansicht, damit Datum und Uhrzeit im Bild nicht abgeschnitten werden),
 * sonst füllt es die Fläche wie ContentScale.Crop (Kacheln).
 */
@Composable
fun CameraSnapshot(entityId: String, modifier: Modifier = Modifier, refreshMs: Long = 10_000, maxSize: Int = 720, fit: Boolean = false) {
    val live = LocalCamerasLive.current
    val animate = !LocalReducedMotion.current
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = resumed.isAtLeast(Lifecycle.State.RESUMED)
    val available = HomeAssistant.cameras.firstOrNull { it.id == entityId }?.available != false
    val holder = remember(entityId) { SnapshotHolder(latest[entityId]) }

    LaunchedEffect(entityId, live, running, available, refreshMs, maxSize) {
        holder.fade.snapTo(1f)
        if (!available) {
            holder.status = SnapshotStatus.Offline
            return@LaunchedEffect
        }
        if (!running || (!live && holder.image != null)) return@LaunchedEffect
        var failures = 0
        while (true) {
            val next = HomeAssistant.cameraSnapshot(entityId, maxSize)
            if (next != null) {
                failures = 0
                latest[entityId] = next
                CameraFrames.loadedAt[entityId] = android.os.SystemClock.elapsedRealtime()
                holder.show(next, animate)
            } else {
                failures++
                // Ein einzelner Aussetzer zeigt noch nichts an; erst beim zweiten gilt die Kamera als offline.
                if (holder.image == null || failures >= 2) holder.status = SnapshotStatus.Offline
            }
            if (!live) break
            // Nach Fehlern seltener fragen, höchstens einmal pro Minute.
            delay(if (failures == 0) refreshMs else (refreshMs shl failures.coerceAtMost(3)).coerceAtMost(60_000))
        }
    }

    Box(
        modifier
            .background(PlaceholderFill)
            .drawBehind {
                val image = holder.image ?: return@drawBehind
                val dim = if (holder.status == SnapshotStatus.Offline) 0.45f else 1f
                val fade = holder.fade.value
                holder.previous?.let { if (fade < 1f) drawFrame(it, dim, fit) }
                drawFrame(image, fade * dim, fit)
            },
    ) {
        when (holder.status) {
            SnapshotStatus.Shown -> Unit
            SnapshotStatus.Loading -> SnapshotHint(stringResource(R.string.cam_loading), Modifier.align(Alignment.Center))
            SnapshotStatus.Offline ->
                if (holder.image == null) {
                    SnapshotHint(stringResource(R.string.cam_offline_full), Modifier.align(Alignment.Center))
                } else {
                    OfflineBadge(Modifier.align(Alignment.TopEnd).padding(10.dp))
                }
        }
    }
}

private val PlaceholderFill = Color(0xFF1A2232)

/** Ganzes Bild mittig eingepasst wie ContentScale.Fit ([fit]), sonst wie ContentScale.Crop zugeschnitten. */
private fun DrawScope.drawFrame(image: ImageBitmap, alpha: Float, fit: Boolean) {
    if (size.width <= 0f || size.height <= 0f) return
    if (fit) {
        val scale = min(size.width / image.width, size.height / image.height)
        val w = (image.width * scale).roundToInt()
        val h = (image.height * scale).roundToInt()
        drawImage(
            image,
            dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
            dstSize = IntSize(w, h),
            alpha = alpha,
        )
        return
    }
    val scale = max(size.width / image.width, size.height / image.height)
    val srcW = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val srcH = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - srcW) / 2, (image.height - srcH) / 2),
        srcSize = IntSize(srcW, srcH),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
    )
}

@Composable
private fun SnapshotHint(text: String, modifier: Modifier) {
    Column(modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(painterResource(R.drawable.ic_videocam), null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(30.dp))
        Spacer(Modifier.size(6.dp))
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary)
    }
}

@Composable
private fun OfflineBadge(modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(HdColors.SystemOrange, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.cam_offline), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
