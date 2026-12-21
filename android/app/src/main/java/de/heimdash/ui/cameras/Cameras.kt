package de.heimdash.ui.cameras

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.DeviceKind
import de.heimdash.data.HaCamera
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.statusText
import de.heimdash.ui.components.LocalReducedMotion
import de.heimdash.ui.components.CircleIconButton
import de.heimdash.ui.components.EmptyState
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.components.HdMotion
import de.heimdash.ui.home.displayName
import de.heimdash.ui.theme.HdType
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.home.DeviceGlyph
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import de.heimdash.ui.components.SquircleShape
import kotlinx.coroutines.launch
import kotlin.math.abs
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

enum class CameraScene { Porch, Driveway, Garden, Terrace }

/** Ein Knopf unter dem Kamerabild: ein Gerät schalten oder den Türsummer drücken. */
sealed interface CameraShortcut {
    data class Device(val id: String) : CameraShortcut
    data object Buzzer : CameraShortcut
}

/**
 * Demo-Kamera oder Kamera aus Home Assistant. Bei der Demo ist [lightId] das Licht, das im Bild leuchtet,
 * [lamp] seine Lage (Anteile der Bildfläche).
 */
data class Camera(
    val id: String,
    val name: String,
    val scene: CameraScene,
    val lightId: String?,
    val lamp: Offset,
    val shortcuts: List<CameraShortcut>,
    /** Kann Gegensprechen; nur dann erscheint der gelbe Mikrofon-Knopf. */
    val talk: Boolean = false,
) {
    /** Echte Kamera: das Bild kommt über `camera_proxy` statt gemalt. */
    val isHomeAssistant get() = id.startsWith("camera.")
}

val DemoCameras get() = listOf(
    Camera("door", AppText.get(R.string.cam_demo_door), CameraScene.Porch, "l8", Offset(0.9f, 0.2f), listOf(CameraShortcut.Device("l8"), CameraShortcut.Buzzer, CameraShortcut.Device("k1")), talk = true),
    Camera("drive", AppText.get(R.string.cam_demo_driveway), CameraScene.Driveway, "l8", Offset(0.18f, 0.3f), listOf(CameraShortcut.Device("l8"), CameraShortcut.Device("k1"))),
    Camera("garden", AppText.get(R.string.cam_demo_garden), CameraScene.Garden, "l9", Offset(0.78f, 0.36f), listOf(CameraShortcut.Device("l9"), CameraShortcut.Device("s1"))),
    Camera("terrace", AppText.get(R.string.cam_demo_terrace), CameraScene.Terrace, "l9", Offset(0.5f, 0.12f), listOf(CameraShortcut.Device("l9"), CameraShortcut.Device("b1"))),
)

private fun haCamera(c: HaCamera) =
    Camera(c.id, c.name, CameraScene.Porch, null, Offset.Zero, HomeAssistant.cameraShortcutIds(c.id).map { CameraShortcut.Device(it) })

/** Die Kamera an der Haustür, die beim Klingeln erscheint: mit Home Assistant die passende Kamera, sonst die Demo. */
fun doorbellCamera(): Camera = HomeAssistant.doorbellCameraId()?.let(::camera) ?: DemoCameras.first()

/** Kameras für Kacheln und Raster: mit Home Assistant dessen Kameras, sonst die Demo. */
fun cameraList(): List<Camera> = if (HomeAssistant.configured) HomeAssistant.cameras.map(::haCamera) else DemoCameras

/** Karte eines Saugroboters (`camera.*_map`): steht im Raster, zählt aber nicht als Kamera. */
val Camera.isVacuumMap get() = isHomeAssistant && id.endsWith("_map")

fun camera(id: String) = cameraList().firstOrNull { it.id == id }
    ?: DemoCameras.firstOrNull { it.id == id }
    ?: if (id.startsWith("camera.")) haCamera(HaCamera(id, id.substringAfter('.'), true)) else DemoCameras.first()

private val stamp get() = de.heimdash.ui.AppFormat.date("yMMddHms")
private val Navy = Color(0xFF0D1626)

// ---------------------------------------------------------------- Bild

/**
 * Gemaltes Live-Bild mit laufendem Zeitstempel. Pflanzen wiegen sich leicht, nachts wird es dunkel
 * und das verknüpfte Außenlicht leuchtet sichtbar im Bild, sobald es eingeschaltet ist.
 */
@Composable
fun CameraFeed(camera: Camera, home: HomeState, modifier: Modifier = Modifier, showStamp: Boolean = true, fit: Boolean = showStamp) {
    if (camera.isHomeAssistant) {
        // Vollansicht fast live und ganz sichtbar ([fit]), Kacheln ruhiger, kleiner dekodiert und randlos
        if (showStamp) CameraSnapshot(camera.id, modifier, refreshMs = 2_000, maxSize = 1600, fit = fit)
        else CameraSnapshot(camera.id, modifier)
        return
    }
    val reduced = LocalReducedMotion.current
    val sway = if (reduced) remember { mutableStateOf(0f) } else
        rememberInfiniteTransition(label = "sway").animateFloat(0f, 1f, infiniteRepeatable(tween(6_000), RepeatMode.Restart), label = "phase")
    val now by rememberNow(everySecond = showStamp)
    val night = now.hour < 7 || now.hour >= 19
    val lightOn = camera.lightId?.let(home::device)?.isOn == true
    val glow by animateFloatAsState(if (lightOn) 1f else 0f, tween(500), label = "lamp")
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val t = sway.value * 2 * PI.toFloat()
            when (camera.scene) {
                CameraScene.Porch -> drawPorch(t)
                CameraScene.Driveway -> drawDriveway(t)
                CameraScene.Garden -> drawGarden(t)
                CameraScene.Terrace -> drawTerrace(t)
            }
            if (night) drawRect(Color(0xFF050A18).copy(alpha = 0.62f))
            if (glow > 0f) {
                val c = Offset(size.width * camera.lamp.x, size.height * camera.lamp.y)
                val r = size.maxDimension * if (night) 0.55f else 0.3f
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD58A).copy(alpha = (if (night) 0.6f else 0.3f) * glow), Color.Transparent), c, r), r, c)
                drawCircle(Color(0xFFFFF1C9).copy(alpha = glow), size.minDimension * 0.018f, c)
            }
            // Weitwinkel-Vignette wie bei einer Türkamera
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.4f)), center, size.maxDimension * 0.75f))
        }
        if (showStamp) {
            Text(
                now.format(stamp),
                Modifier.align(Alignment.BottomEnd).padding(14.dp),
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.8f),
                style = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
            )
        }
    }
}

private fun DrawScope.sky(top: Color = Color(0xFF8CC4F2), bottom: Color = Color(0xFFEAF4FB), until: Float = 0.5f) {
    drawRect(Brush.verticalGradient(listOf(top, bottom), endY = size.height * until))
}

private fun DrawScope.poly(color: Color, vararg pts: Float) {
    val w = size.width
    val h = size.height
    drawPath(Path().apply {
        moveTo(pts[0] * w, pts[1] * h)
        for (i in 2 until pts.size step 2) lineTo(pts[i] * w, pts[i + 1] * h)
        close()
    }, color)
}

/** Busch aus mehreren Kreisen, der sich mit [t] leicht zur Seite neigt. */
private fun DrawScope.bush(x: Float, y: Float, r: Float, t: Float, leaf: Color, flower: Color? = null) {
    val w = size.width
    val h = size.height
    val dx = sin(t + x * 7f) * r * 0.06f
    val blobs = listOf(0f to 0f, -0.6f to 0.2f, 0.6f to 0.2f, -0.3f to -0.4f, 0.35f to -0.35f)
    blobs.forEachIndexed { i, (bx, by) ->
        drawCircle(lerp(leaf, Color.Black, 0.1f * (i % 2)), r * h * 0.55f, Offset(x * w + bx * r * h + dx * h * (1 - by), y * h + by * r * h))
    }
    if (flower != null) {
        for (i in 0 until 9) {
            val a = i * 2.4f
            drawCircle(flower, r * h * 0.09f, Offset(x * w + sin(a) * r * h * 0.7f + dx * h, y * h + kotlin.math.cos(a) * r * h * 0.45f - r * h * 0.1f))
        }
    }
}

private fun DrawScope.tree(x: Float, y: Float, r: Float, t: Float) {
    val w = size.width
    val h = size.height
    drawLine(Color(0xFF6B5444), Offset(x * w, y * h), Offset(x * w, (y + r * 1.4f) * h), strokeWidth = r * h * 0.18f)
    val dx = sin(t + x * 5f) * r * h * 0.05f
    drawCircle(Color(0xFF5E9E5A), r * h, Offset(x * w + dx, y * h))
    drawCircle(Color(0xFF79B86E), r * h * 0.6f, Offset(x * w - r * h * 0.3f + dx, y * h - r * h * 0.3f))
}

private fun DrawScope.drawPorch(t: Float) {
    sky()
    for (i in 0 until 7) tree(0.05f + i * 0.13f, 0.36f + (i % 3) * 0.02f, 0.08f, t)
    drawRect(Color(0xFF8DBF72), Offset(0f, size.height * 0.46f), Size(size.width, size.height * 0.54f))
    poly(Color(0xFFD8D4CC), 0.36f, 1f, 0.8f, 1f, 0.58f, 0.46f, 0.53f, 0.46f)
    poly(Color(0xFFE9EEF3), 0.78f, 0.1f, 1f, 0f, 1f, 1f, 0.78f, 0.86f)
    drawRect(Color(0xFF9FB6C9), Offset(size.width * 0.84f, size.height * 0.3f), Size(size.width * 0.1f, size.height * 0.22f))
    drawRect(Color.White, Offset(size.width * 0.885f, size.height * 0.3f), Size(size.width * 0.008f, size.height * 0.22f))
    poly(Color(0xFFF4F4F2), 0f, 0f, 1f, 0f, 0.78f, 0.12f, 0.3f, 0.16f, 0f, 0.22f)
    for (i in 0 until 6) {
        val x = 0.08f + i * 0.13f
        drawLine(Color(0xFFD5D5D0), Offset(size.width * x, 0f), Offset(size.width * (x + 0.04f), size.height * 0.15f), strokeWidth = 3f)
    }
    drawRect(Color(0xFFF7F7F5), Offset(size.width * 0.55f, size.height * 0.15f), Size(size.width * 0.035f, size.height * 0.55f))
    bush(0.12f, 0.78f, 0.16f, t, Color(0xFF4E8A48), Color(0xFFF2A7C4))
    bush(0.3f, 0.92f, 0.1f, t, Color(0xFF3F7A3D))
    bush(0.72f, 0.88f, 0.09f, t, Color(0xFF4E8A48), Color(0xFFFFC36B))
}

private fun DrawScope.drawDriveway(t: Float) {
    sky(until = 0.4f)
    poly(Color(0xFFE6DCCF), 0.05f, 0.42f, 0.55f, 0.42f, 0.55f, 0.08f, 0.3f, 0f, 0.05f, 0.08f)
    poly(Color(0xFF8A5A44), 0.02f, 0.1f, 0.3f, -0.04f, 0.58f, 0.1f, 0.55f, 0.13f, 0.3f, 0.01f, 0.05f, 0.13f)
    drawRect(Color(0xFF5B4A3F), Offset(size.width * 0.24f, size.height * 0.22f), Size(size.width * 0.1f, size.height * 0.2f))
    for (i in 0 until 4) tree(0.65f + i * 0.1f, 0.3f, 0.09f, t)
    drawRect(Color(0xFF7FB36A), Offset(0f, size.height * 0.42f), Size(size.width, size.height * 0.58f))
    poly(Color(0xFFB9B4AC), 0.1f, 0.42f, 0.62f, 0.42f, 1f, 1f, -0.2f, 1f)
    for (i in 1 until 6) {
        val y = 0.42f + i * i * 0.022f
        drawLine(Color(0xFFA6A098), Offset(0f, size.height * y), Offset(size.width, size.height * y), strokeWidth = 2f)
    }
    // Auto
    val w = size.width
    val h = size.height
    drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(w * 0.2f, h * 0.83f), Size(w * 0.48f, h * 0.05f), CornerRadius(w * 0.03f))
    drawRoundRect(Color(0xFFEEF0F2), Offset(w * 0.2f, h * 0.64f), Size(w * 0.48f, h * 0.18f), CornerRadius(w * 0.04f))
    poly(Color(0xFFE2E5E9), 0.28f, 0.65f, 0.34f, 0.5f, 0.56f, 0.5f, 0.63f, 0.65f)
    poly(Color(0xFF3B4A5C), 0.31f, 0.64f, 0.355f, 0.53f, 0.44f, 0.53f, 0.44f, 0.64f)
    poly(Color(0xFF3B4A5C), 0.455f, 0.64f, 0.455f, 0.53f, 0.545f, 0.53f, 0.6f, 0.64f)
    for (x in listOf(0.29f, 0.59f)) {
        drawCircle(Color(0xFF22262B), h * 0.06f, Offset(w * x, h * 0.82f))
        drawCircle(Color(0xFF9AA1A9), h * 0.025f, Offset(w * x, h * 0.82f))
    }
    bush(0.85f, 0.7f, 0.12f, t, Color(0xFF4E8A48), Color(0xFFE85D8A))
}

private fun DrawScope.drawGarden(t: Float) {
    sky(Color(0xFF7DB9EA), Color(0xFFDCEFFA), 0.45f)
    for (i in 0 until 6) tree(0.08f + i * 0.17f, 0.3f + (i % 2) * 0.04f, 0.11f, t)
    drawRect(Color(0xFF86C06A), Offset(0f, size.height * 0.44f), Size(size.width, size.height * 0.56f))
    // Zaun
    for (i in 0 until 26) {
        val x = i / 25f
        drawRect(Color(0xFFD9C3A3), Offset(size.width * x, size.height * 0.38f), Size(size.width * 0.018f, size.height * 0.1f))
    }
    drawRect(Color(0xFFC9AF8A), Offset(0f, size.height * 0.41f), Size(size.width, size.height * 0.012f))
    // Beet und Weg
    poly(Color(0xFF7B5A43), 0f, 0.62f, 0.45f, 0.58f, 0.5f, 0.7f, 0f, 0.78f)
    for (i in 0 until 7) bush(0.04f + i * 0.065f, 0.62f + i * 0.008f, 0.05f, t, Color(0xFF4E8A48), listOf(Color(0xFFE85D8A), Color(0xFFFFD34D), Color(0xFFB07CFF))[i % 3])
    poly(Color(0xFFE3DBCF), 0.62f, 1f, 0.86f, 1f, 0.7f, 0.46f, 0.66f, 0.46f)
    bush(0.92f, 0.62f, 0.13f, t, Color(0xFF3F7A3D))
}

private fun DrawScope.drawTerrace(t: Float) {
    sky(Color(0xFF9CCBF0), Color(0xFFF1F7FB), 0.35f)
    for (i in 0 until 5) tree(0.1f + i * 0.2f, 0.24f, 0.1f, t)
    drawRect(Color(0xFF8DBF72), Offset(0f, size.height * 0.32f), Size(size.width, size.height * 0.2f))
    // Holzdielen in Fluchtperspektive
    poly(Color(0xFFB98A5E), -0.3f, 1f, 1.3f, 1f, 0.8f, 0.48f, 0.2f, 0.48f)
    for (i in 0..12) {
        val x0 = -0.3f + i * 1.6f / 12f
        val x1 = 0.2f + i * 0.6f / 12f
        drawLine(Color(0xFF9C6F48), Offset(size.width * x0, size.height), Offset(size.width * x1, size.height * 0.48f), strokeWidth = 2f)
    }
    val w = size.width
    val h = size.height
    // Tisch und Stühle
    drawOval(Color.Black.copy(alpha = 0.2f), Offset(w * 0.33f, h * 0.8f), Size(w * 0.34f, h * 0.07f))
    drawOval(Color(0xFFF2EEE8), Offset(w * 0.32f, h * 0.6f), Size(w * 0.36f, h * 0.1f))
    drawLine(Color(0xFF6B6B6B), Offset(w * 0.5f, h * 0.68f), Offset(w * 0.5f, h * 0.82f), strokeWidth = w * 0.012f)
    for (x in listOf(0.22f, 0.7f)) {
        drawRoundRect(Color(0xFF4A4F57), Offset(w * x, h * 0.58f), Size(w * 0.08f, h * 0.22f), CornerRadius(w * 0.02f))
    }
    bush(0.08f, 0.66f, 0.14f, t, Color(0xFF4E8A48), Color(0xFFFF8A5C))
    bush(0.92f, 0.7f, 0.12f, t, Color(0xFF3F7A3D))
}

// ---------------------------------------------------------------- Übersicht

/** Raster mit allen Kameras; Antippen öffnet die Vollansicht. */
@Composable
fun CameraGrid(home: HomeState, onOpen: (Camera) -> Unit, modifier: Modifier = Modifier, gap: Dp = 14.dp) {
    val cameras = cameraList()
    if (cameras.isEmpty()) {
        EmptyState(
            R.drawable.ic_videocam,
            stringResource(R.string.cam_none),
            modifier.fillMaxSize(),
            hint = stringResource(R.string.cam_none_hint),
        )
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        cameras.chunked(2).forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { cam ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressable(pressedScale = 0.97f, onClick = { onOpen(cam) })
                            .clip(RoundedCornerShape(28.dp)),
                    ) {
                        CameraFeed(cam, home, Modifier.fillMaxSize(), showStamp = false)
                        // „LIVE“ nur bei echtem Bewegtbild; Kameras aus Home Assistant sind Standbilder.
                        if (!cam.isHomeAssistant) LiveBadge(Modifier.align(Alignment.TopStart).padding(14.dp))
                        Text(
                            cam.name,
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f))))
                                .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 14.dp),
                            fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Face mit allen Kameras im Raster. */
@Composable
fun CamerasFace(home: HomeState, onOpen: (Camera) -> Unit, modifier: Modifier = Modifier) {
    CameraGrid(home, onOpen, modifier.fillMaxSize().background(Navy).padding(20.dp))
}

/**
 * Kamera-App und Overlay: ohne gewählte Kamera das Raster, sonst die Live-Ansicht, aus der der Listen-Knopf
 * die Ereignisliste öffnet. Das Kreuz der Live-Ansicht führt zurück zum Raster, wenn es von dort kam.
 */
@Composable
fun CameraBrowser(home: HomeState, initial: String?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    var events by rememberSaveable { mutableStateOf(false) }
    val cameFromGrid = remember { initial == null }
    Box(modifier.fillMaxSize().background(Navy)) {
        AnimatedContent(
            targetState = selected to events,
            transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith fadeOut(tween(160)) },
            contentKey = { (id, list) -> if (id == null) "grid" else if (list) "events" else "live" },
            label = "camera",
        ) { (id, showEvents) ->
            when {
                id == null -> Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassCloseButton(onClose, useBackdrop = false)
                        Spacer(Modifier.width(18.dp))
                        Column {
                            Text(stringResource(R.string.cam_cameras), style = HdType.LargeTitle)
                            val count = cameraList().count { !it.isVacuumMap }
                            val noun = pluralStringResource(R.plurals.cam_noun, count)
                            Text(if (HomeAssistant.configured) "$count $noun" else stringResource(R.string.cam_count_demo, count, noun), fontSize = 16.sp, color = HdColors.TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    CameraGrid(home, onOpen = { selected = it.id }, Modifier.weight(1f).padding(bottom = 18.dp))
                }
                showEvents -> CameraEventList(camera(id), onClose = { events = false })
                else -> CameraView(
                    camera(id), home,
                    onClose = { if (cameFromGrid) selected = null else onClose() },
                    onShowAll = { selected = null },
                    onShowEvents = { events = true },
                    onCameraChange = { selected = it },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Live-Ansicht

/**
 * Live-Ansicht wie bei HomeView: oben Schließen, Kameraname mit „Live“ bzw. „Zuletzt aktualisiert vor 4 s“ und Ton.
 * In der Mitte das Bild als Squircle-Karte, die Nachbarkameras links und rechts angeschnitten; seitlich wischen
 * wechselt die Kamera und rastet mit einer Feder ein. Unten links alle Kameras, mittig der gelbe Knopf zum
 * Gegensprechen (nur wenn die Kamera das kann), rechts die Ereignisliste. Kurzbefehle für verknüpfte Geräte
 * (Außenlicht, Summer, Türschloss) stehen links und rechts neben dem Mikrofon.
 */
@Composable
fun CameraView(
    camera: Camera,
    home: HomeState,
    onClose: () -> Unit,
    onShowAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onShowEvents: (() -> Unit)? = null,
    onCameraChange: (String) -> Unit = {},
) {
    val cameras = remember(camera.id) { cameraList().ifEmpty { listOf(camera) }.let { if (it.none { c -> c.id == camera.id }) listOf(camera) + it else it } }
    val pager = rememberPagerState(initialPage = cameras.indexOfFirst { it.id == camera.id }.coerceAtLeast(0)) { cameras.size }
    val current = cameras[pager.currentPage.coerceIn(cameras.indices)]
    val change by rememberUpdatedState(onCameraChange)
    // Erst nach dem Einrasten melden: so bleibt der Pager stehen, statt mit der neuen Startkamera neu aufgebaut zu werden.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { change(cameras[it].id) } }
    var muted by remember { mutableStateOf(false) }
    var talking by remember(current.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    // Auf breiten Bildschirmen (16:10 quer) steht die Ereignisliste als Spalte neben dem Livebild, sonst ersetzt sie es.
    var listOpen by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize().background(Navy)) {
    val wide = maxWidth >= 840.dp
    val columnWidth = (maxWidth * 0.32f).coerceIn(340.dp, 440.dp)
    Row(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 20.dp)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
            GlassCloseButton(onClose, Modifier.align(Alignment.CenterStart), useBackdrop = false)
            Column(Modifier.align(Alignment.Center).padding(horizontal = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(current.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (talking) Text(stringResource(R.string.cam_talk_active), fontSize = 17.sp, color = Yellow)
                else CameraFreshness(current, fontSize = 17.sp)
            }
            Box(Modifier.align(Alignment.CenterEnd), contentAlignment = Alignment.Center) {
                CircleIconButton(R.drawable.ic_speaker, if (muted) stringResource(R.string.cam_sound_on) else stringResource(R.string.cam_sound_off), { muted = !muted }, useBackdrop = false)
                if (muted) Canvas(Modifier.size(26.dp)) {
                    drawLine(Color.White, Offset(0f, 0f), Offset(size.width, size.height), size.width * 0.1f, StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Karte im Seitenverhältnis 16:9, so groß wie möglich; die Nachbarn behalten mindestens 8 % je Seite.
            val cardWidth = minOf(maxWidth * 0.84f, maxHeight * 16f / 9f)
            val side = (maxWidth - cardWidth) / 2
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = side),
                pageSpacing = 18.dp,
                flingBehavior = PagerDefaults.flingBehavior(
                    pager,
                    snapAnimationSpec = if (reduced) tween(1) else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                ),
                key = { cameras[it].id },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val cam = cameras[page]
                val settled = pager.settledPage == page
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Nachbarn etwas kleiner und dunkler; gelesen nur hier, damit Wischen nicht neu komponiert.
                            val off = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                            val s = 1f - 0.08f * off
                            scaleX = s
                            scaleY = s
                            alpha = 1f - 0.45f * off
                        }
                        .then(
                            if (settled) Modifier
                            else Modifier.pressable(pressedScale = 0.97f) { scope.launch { pager.animateScrollToPage(page) } },
                        )
                        .clip(CardShape),
                ) {
                    CameraFeed(cam, home, Modifier.fillMaxSize(), showStamp = settled)
                    if (settled) {
                        CameraLiveBadge(cam, Modifier.align(Alignment.TopStart).padding(18.dp))
                        val wave by animateFloatAsState(if (talking) 1f else 0f, tween(250), label = "wave")
                        if (wave > 0f) TalkWave(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp).graphicsLayer { alpha = wave })
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val shortcuts = current.shortcuts.filter { it !is CameraShortcut.Device || home.device(it.id) != null }
        Box(Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 28.dp)) {
            if (onShowAll != null) {
                RoundButton(R.drawable.ic_videocam, stringResource(R.string.cam_all), Modifier.align(Alignment.CenterStart), size = 72.dp, grid = true, onClick = onShowAll)
            }
            Row(
                Modifier.align(Alignment.Center).padding(horizontal = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Mit Mikrofon: Kurzbefehle zu beiden Seiten, das Mikrofon genau in der Mitte.
                val left = if (current.talk) shortcuts.take(shortcuts.size / 2) else shortcuts
                val right = if (current.talk) shortcuts.drop(shortcuts.size / 2) else emptyList()
                left.forEach { ShortcutChip(it, home) }
                if (current.talk) TalkButton(talking) { talking = !talking }
                right.forEach { ShortcutChip(it, home) }
            }
            if (onShowEvents != null || wide) {
                RoundButton(
                    R.drawable.ic_list, if (listOpen && wide) stringResource(R.string.cam_hide_events) else stringResource(R.string.cam_events),
                    Modifier.align(Alignment.CenterEnd), size = 72.dp, selected = listOpen && wide,
                ) { if (wide) listOpen = !listOpen else onShowEvents?.invoke() }
            }
        }
    }
    AnimatedVisibility(
        visible = wide && listOpen,
        enter = expandHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Start) + fadeIn(tween(220)),
        exit = shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), shrinkTowards = Alignment.Start) + fadeOut(tween(160)),
    ) {
        CameraEventList(
            current,
            onClose = { listOpen = false },
            asColumn = true,
            modifier = Modifier
                .width(columnWidth)
                .fillMaxHeight()
                .padding(top = 20.dp, bottom = 20.dp, end = 20.dp)
                .clip(SquircleShape(32.dp))
                .background(Color.White.copy(alpha = 0.06f)),
        )
    }
    }
    }
}

private val CardShape = SquircleShape(36.dp)
private val Yellow = HdColors.SystemYellow

/**
 * „Live“ bei gemalten Demo-Bildern, bei Standbildern aus Home Assistant ehrlich „Standbild · vor 4 s“.
 * Tickt einmal pro Sekunde und komponiert dabei nur diesen Text neu.
 */
@Composable
fun CameraFreshness(camera: Camera, modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 17.sp, color: Color = HdColors.TextSecondary) {
    if (!camera.isHomeAssistant) {
        Text(stringResource(R.string.cam_live), modifier, fontSize = fontSize, color = color)
        return
    }
    val available = HomeAssistant.cameras.firstOrNull { it.id == camera.id }?.available != false
    val loaded = CameraFrames.loadedAt[camera.id]
    val now by produceState(SystemClock.elapsedRealtime(), loaded) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    val text = when {
        !available -> stringResource(R.string.cam_offline)
        loaded == null -> stringResource(R.string.cam_loading)
        else -> stringResource(R.string.cam_still_dot) + agoText(((now - loaded) / 1_000).coerceAtLeast(0))
    }
    Text(text, modifier, fontSize = fontSize, color = color, maxLines = 1, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
}

/** „vor 4 s“, „vor 3 min“, „vor 2 h“. */
internal fun agoText(seconds: Long): String = when {
    seconds < 60 -> AppText.get(R.string.cam_ago_s, seconds)
    seconds < 3600 -> AppText.get(R.string.cam_ago_min, seconds / 60)
    else -> AppText.get(R.string.cam_ago_h, seconds / 3600)
}

/**
 * „● LIVE“ nur bei echtem Bewegtbild (die gemalten Demo-Bilder). Kameras aus Home Assistant liefern Standbilder;
 * das sagt der Untertitel („Standbild · vor 4 s“), eine Plakette wäre gelogen.
 */
@Composable
private fun CameraLiveBadge(camera: Camera, modifier: Modifier = Modifier) {
    if (!camera.isHomeAssistant) LiveBadge(modifier)
}

@Composable
private fun ShortcutChip(shortcut: CameraShortcut, home: HomeState) {
    when (shortcut) {
        is CameraShortcut.Device -> {
            val device = home.device(shortcut.id) ?: return
            val label = when (device.kind) {
                DeviceKind.Lock -> if (device.isOn) AppText.get(R.string.cam_open_door) else AppText.get(R.string.cam_lock_door)
                else -> displayName(device.name)
            }
            // Ein Schloss „an“ heißt verriegelt; hervorgehoben wird, was gerade wirkt (Licht an, Tür offen).
            val active = if (device.kind == DeviceKind.Lock) !device.isOn else device.isOn
            Chip(
                label = label,
                status = device.statusText(),
                active = active,
                onClick = { home.toggle(device.id) },
            ) { tint -> DeviceGlyph(device.kind, device.isOn, tint, 30.dp, device.level) }
        }
        CameraShortcut.Buzzer -> {
            var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
            val buzzing = home.buzzingUntil > now
            LaunchedEffect(home.buzzingUntil) {
                while (home.buzzingUntil > SystemClock.uptimeMillis()) {
                    now = SystemClock.uptimeMillis()
                    delay(200)
                }
                now = SystemClock.uptimeMillis()
            }
            Chip(
                label = "Summer",
                status = if (buzzing) AppText.get(R.string.cam_buzzing) else AppText.get(R.string.cam_tap_opens),
                active = buzzing,
                onClick = {
                    now = SystemClock.uptimeMillis()
                    home.buzz(now)
                },
            ) { tint -> BuzzerGlyph(buzzing, tint) }
        }
    }
}

@Composable
private fun Chip(label: String, status: String, active: Boolean, onClick: () -> Unit, icon: @Composable (Color) -> Unit) {
    val fill by animateColorAsState(if (active) HdColors.TileOn else HdColors.GlassFillStrong, tween(220), label = "chip")
    val tint by animateColorAsState(if (active) Color(0xFFF2A100) else Color.White, tween(220), label = "chipIcon")
    Row(
        Modifier
            .height(76.dp)
            .pressable(onClick = onClick)
            .glass(RoundedCornerShape(26.dp), fill, useBackdrop = false)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(tint)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (active) HdColors.TextOnLight else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, fontSize = 14.sp, color = if (active) HdColors.TextOnLightSecondary else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Glocke, die beim Summen hin und her schwingt. */
@Composable
private fun BuzzerGlyph(buzzing: Boolean, tint: Color) {
    val shake = if (buzzing && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "buzz").animateFloat(-1f, 1f, infiniteRepeatable(tween(90), RepeatMode.Reverse), label = "shake")
    } else remember { mutableStateOf(0f) }
    Canvas(Modifier.size(30.dp).graphicsLayer { rotationZ = shake.value * 14f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f) }) {
        val s = size.minDimension
        drawPath(Path().apply {
            moveTo(s * 0.5f, s * 0.1f)
            cubicTo(s * 0.2f, s * 0.12f, s * 0.24f, s * 0.5f, s * 0.14f, s * 0.74f)
            lineTo(s * 0.86f, s * 0.74f)
            cubicTo(s * 0.76f, s * 0.5f, s * 0.8f, s * 0.12f, s * 0.5f, s * 0.1f)
            close()
        }, tint)
        drawCircle(tint, s * 0.09f, Offset(s * 0.5f, s * 0.84f))
        if (buzzing) for (side in listOf(-1f, 1f)) {
            drawLine(tint, Offset(s * (0.5f + side * 0.44f), s * 0.3f), Offset(s * (0.5f + side * 0.5f), s * 0.5f), s * 0.06f, StrokeCap.Round)
        }
    }
}

@Composable
private fun TalkButton(talking: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (talking) HdColors.SystemRed else HdColors.SystemYellow, tween(HdMotion.Quick + 40), label = "talk")
    Box(
        Modifier.size(84.dp).pressable(pressedScale = 0.9f, onClick = onClick).clip(CircleShape).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_mic), if (talking) stringResource(R.string.cam_talk_end) else stringResource(R.string.cam_talk), tint = if (talking) Color.White else Color(0xFF2B2300), modifier = Modifier.size(40.dp))
    }
}

/** Pegelbalken, solange gesprochen wird. */
@Composable
private fun TalkWave(modifier: Modifier = Modifier) {
    val phase = if (LocalReducedMotion.current) remember { mutableStateOf(0.3f) } else
        rememberInfiniteTransition(label = "talk").animateFloat(0f, 1f, infiniteRepeatable(tween(900)), label = "level")
    Canvas(modifier.size(width = 180.dp, height = 44.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.45f))) {
        val bars = 13
        val bw = size.width / (bars * 2f)
        for (i in 0 until bars) {
            val v = 0.25f + 0.75f * ((sin((phase.value * 2 * PI + i * 0.9).toFloat()) + 1f) / 2f) * (1f - kotlin.math.abs(i - bars / 2) / (bars / 2f + 1f))
            val h = size.height * 0.7f * v
            drawRoundRect(HdColors.SystemYellow, Offset(bw * (i * 2 + 0.5f), (size.height - h) / 2), Size(bw, h), CornerRadius(bw / 2))
        }
    }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    val dot = if (LocalReducedMotion.current) remember { mutableStateOf(1f) } else
        rememberInfiniteTransition(label = "live").animateFloat(1f, 0.25f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dot")
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).graphicsLayer { alpha = dot.value }.background(HdColors.SystemRed, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text("LIVE", fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

/** Runder Glasknopf; [grid] zeigt statt des Icons vier Kästchen, [crossed] streicht das Icon durch. */
@Composable
fun RoundButton(
    icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    crossed: Boolean = false,
    grid: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).pressable(pressedScale = 0.9f, onClick = onClick)
            .glass(CircleShape, if (selected) Color.White.copy(alpha = 0.34f) else HdColors.GlassFillStrong, useBackdrop = false),
        contentAlignment = Alignment.Center,
    ) {
        if (grid) {
            Canvas(Modifier.size(size * 0.4f)) {
                val g = this.size.width * 0.12f
                val c = (this.size.width - g) / 2
                for (x in 0..1) for (y in 0..1) {
                    drawRoundRect(Color.White, Offset(x * (c + g), y * (c + g)), Size(c, c), CornerRadius(c * 0.3f))
                }
            }
        } else {
            Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(size * 0.46f))
            if (crossed) {
                Canvas(Modifier.size(size * 0.5f)) {
                    drawLine(Color.White, Offset(0f, 0f), Offset(this.size.width, this.size.height), this.size.width * 0.1f, StrokeCap.Round)
                }
            }
        }
    }
}

@Preview(name = "Kamera", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CameraViewPreview() {
    HeimDashTheme { CameraView(DemoCameras.first(), HomeState(), onClose = {}, onShowAll = {}, onShowEvents = {}) }
}

@Preview(name = "Kamera", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun CameraGridPreview() {
    HeimDashTheme { Box { CamerasFace(HomeState(), onOpen = {}) } }
}
