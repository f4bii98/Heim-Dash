package de.heimdash.ui.cameras

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.CameraEvent
import de.heimdash.data.CameraEventDay
import de.heimdash.data.CameraEventKind
import de.heimdash.data.CameraEventShots
import de.heimdash.data.CameraEvents
import de.heimdash.data.HomeAssistant
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.CircleIconButton
import de.heimdash.ui.components.EmptyState
import de.heimdash.ui.components.userMessage
import androidx.compose.ui.text.style.TextOverflow
import de.heimdash.ui.theme.HdColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.roundToInt

/** Ladezustand der Ereignisliste. */
private sealed interface EventsState {
    data object Loading : EventsState
    data class Failed(val message: String) : EventsState

    @Immutable
    data class Loaded(val days: List<CameraEventDay>, val shots: List<Long>, val hasSources: Boolean) : EventsState
}

/**
 * Ereignisliste einer Kamera wie bei HomeView: Kreuz, Kameraname, Abschnitte „Heute“ und „Gestern“ und je Ereignis
 * ein Vorschaubild, eine Beschreibung, die Uhrzeit und die Dauer. Die Ereignisse kommen aus der History der
 * Bewegungs-, Personen- und Klingel-Entitäten am Gerät der Kamera; Vorschaubilder hält das Tablet selbst fest,
 * wenn ein Ereignis beginnt (Home Assistant hebt keine alten Kamerabilder auf).
 */
@Composable
fun CameraEventList(camera: Camera, onClose: () -> Unit, modifier: Modifier = Modifier, asColumn: Boolean = false) {
    val state by produceState<EventsState>(EventsState.Loading, camera.id, HomeAssistant.status) {
        value = EventsState.Loading
        value = load(camera)
    }
    if (asColumn) {
        // Spalte neben dem Livebild: Titel links, Kreuz rechts; folgt der Kamera, die im Karussell vorne steht.
        Column(modifier.padding(top = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cam_events), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(camera.name, fontSize = 16.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CircleIconButton(R.drawable.ic_close, stringResource(R.string.cam_hide_events), onClose, size = 48.dp, useBackdrop = false)
            }
            EventsContent(camera, state, compact = true)
        }
        return
    }
    Column(modifier.fillMaxSize().padding(top = 20.dp)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
            CircleIconButton(R.drawable.ic_close, stringResource(R.string.cam_back_to_live), onClose, Modifier.align(Alignment.CenterStart), useBackdrop = false)
            Column(Modifier.align(Alignment.Center).padding(horizontal = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(camera.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.cam_events), fontSize = 17.sp, color = HdColors.TextSecondary, maxLines = 1)
            }
        }
        Spacer(Modifier.height(12.dp))
        EventsContent(camera, state, compact = false)
    }
}

@Composable
private fun EventsContent(camera: Camera, state: EventsState, compact: Boolean) {
        when (val s = state) {
            EventsState.Loading -> Hint(stringResource(R.string.cam_loading), null)
            is EventsState.Failed -> Hint(stringResource(R.string.cam_events_failed), s.message)
            is EventsState.Loaded -> when {
                !s.hasSources -> Hint(
                    stringResource(R.string.cam_no_events_available),
                    stringResource(R.string.cam_no_sensors),
                )
                s.days.isEmpty() -> Hint(stringResource(R.string.cam_no_events), stringResource(R.string.cam_nothing_happened, CameraEvents.DAYS * 24))
                else -> EventRows(camera, s, compact)
            }
        }
}

private suspend fun load(camera: Camera): EventsState {
    if (!camera.isHomeAssistant) {
        val now = Instant.now()
        return EventsState.Loaded(CameraEvents.byDay(CameraEvents.demo(camera.id, now), LocalDate.now()), emptyList(), hasSources = true)
    }
    if (HomeAssistant.status != de.heimdash.data.HaStatus.Connected) return EventsState.Failed(AppText.get(R.string.cam_ha_not_connected))
    if (HomeAssistant.cameraEventSources(camera.id).isEmpty()) return EventsState.Loaded(emptyList(), emptyList(), hasSources = false)
    return try {
        val events = HomeAssistant.cameraEvents(camera.id)
        EventsState.Loaded(CameraEvents.byDay(events, LocalDate.now()), CameraEventShots.times(camera.id), hasSources = true)
    } catch (e: Exception) {
        EventsState.Failed(userMessage(e, AppText.get(R.string.cam_ha_no_answer)))
    }
}

@Composable
private fun EventRows(camera: Camera, state: EventsState.Loaded, compact: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            contentPadding = if (compact) PaddingValues(start = 22.dp, end = 22.dp, bottom = 22.dp) else PaddingValues(start = 28.dp, end = 28.dp, bottom = 28.dp),
        ) {
            state.days.forEach { day ->
                item(key = "h" + day.title) {
                    Text(day.title, Modifier.padding(top = 22.dp, bottom = 10.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                items(day.events, key = { it.start.toEpochMilli().toString() + it.kind }) { event ->
                    EventRow(camera, event, CameraEventShots.match(state.shots, event.start), compact)
                }
            }
        }
    }
}

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val ThumbShape = SquircleShape(16.dp)

@Composable
private fun EventRow(camera: Camera, event: CameraEvent, shot: Long?, compact: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(camera, event.kind, shot, compact)
        Spacer(Modifier.size(if (compact) 14.dp else 18.dp))
        Column(Modifier.weight(1f)) {
            Text(event.kind.label, fontSize = if (compact) 17.sp else 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                TimeFormat.format(event.start.atZone(ZoneId.systemDefault())),
                fontSize = 16.sp, color = HdColors.TextSecondary,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Text(
            CameraEvents.durationText(event.durationSeconds),
            fontSize = 16.sp, color = HdColors.TextSecondary, textAlign = TextAlign.End,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/** Squircle mit dem festgehaltenen Standbild; ohne Bild ein Symbol für die Art des Ereignisses. */
@Composable
private fun Thumbnail(camera: Camera, kind: CameraEventKind, shot: Long?, compact: Boolean) {
    val image by produceState<ImageBitmap?>(null, camera.id, shot) {
        value = shot?.let { CameraEventShots.load(camera.id, it) }
    }
    Box(
        Modifier
            .size(width = if (compact) 104.dp else 128.dp, height = if (compact) 64.dp else 80.dp)
            .clip(ThumbShape)
            .background(Color(0xFF1F2A3D))
            .drawBehind {
                val img = image ?: return@drawBehind
                val scale = max(size.width / img.width, size.height / img.height)
                val w = (size.width / scale).roundToInt().coerceIn(1, img.width)
                val h = (size.height / scale).roundToInt().coerceIn(1, img.height)
                drawImage(img, IntOffset((img.width - w) / 2, (img.height - h) / 2), IntSize(w, h), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (image == null) Icon(painterResource(kind.icon), null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
    }
}

private val CameraEventKind.icon
    get() = when (this) {
        CameraEventKind.Doorbell -> R.drawable.ic_notifications_active
        CameraEventKind.Person -> R.drawable.ic_person
        CameraEventKind.Vehicle -> R.drawable.ic_directions_car
        CameraEventKind.Sound -> R.drawable.ic_hearing
        CameraEventKind.Animal, CameraEventKind.Motion -> R.drawable.ic_motion_sensor_active
    }

@Composable
private fun Hint(title: String, detail: String?) {
    EmptyState(R.drawable.ic_videocam, title, Modifier.fillMaxSize(), hint = detail)
}
