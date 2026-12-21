package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeState
import de.heimdash.data.ModularKeys
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.CircleIconButton
import de.heimdash.ui.components.EmptyState
import de.heimdash.ui.theme.HdColors
import java.util.Locale

/** Ein Eintrag der Auswahl: [key] wird auf den Platz gelegt (null leert ihn). */
private class PickOption(val key: String?, val name: String, val subtitle: String?, @DrawableRes val icon: Int?, val clock: Boolean? = null, val color: Color = Color.White)

private class PickSection(val title: String, val options: List<PickOption>)

/**
 * „Szene oder Gerät wählen“ wie bei HomeView: oben X und Titel, darunter ein Suchfeld, dann Rubriken mit Kacheln
 * (Sonstiges mit den Uhren und dem Home-Symbol, Kameras, Szenen und je Raum die Geräte). Antippen legt die Kachel
 * auf den Platz und schließt die Auswahl.
 */
@Composable
fun FaceTilePicker(home: HomeState, current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val allowed = { id: String -> home.remote == null || EntityAccess.isAllowed(id) }
    val cameras = cameraList()
    val sections = remember(home.devices.toList(), home.scenes.toList(), home.rooms.toList(), cameras) {
        buildList {
            add(
                PickSection(
                    AppText.get(R.string.face_other),
                    listOf(
                        PickOption(ModularKeys.ClockNumbers, AppText.get(R.string.face_clock_1), null, null, clock = true),
                        PickOption(ModularKeys.ClockTicks, AppText.get(R.string.face_clock_2), null, null, clock = false),
                        PickOption(ModularKeys.Home, AppText.get(R.string.face_home_tile), null, R.drawable.ic_home),
                        PickOption(ModularKeys.Plex, AppText.get(R.string.fdata_plex), AppText.get(R.string.plex_tile_hint), R.drawable.ic_play_arrow),
                        PickOption(null, AppText.get(R.string.face_empty), AppText.get(R.string.face_leave_free), R.drawable.ic_close),
                    ),
                ),
            )
            if (cameras.isNotEmpty()) add(PickSection(AppText.get(R.string.face_cameras), cameras.map { PickOption(ModularKeys.camera(it.id), it.name, AppText.get(R.string.face_camera), R.drawable.ic_videocam) }))
            val scenes = home.scenes.filter { allowed(it.id) }
            if (scenes.isNotEmpty()) add(PickSection(AppText.get(R.string.face_pf_scenes), scenes.map { PickOption(it.id, it.name, AppText.get(R.string.face_scene), it.icon) }))
            val devices = home.devices.filter { allowed(it.id) }
            home.rooms.forEach { room ->
                val inRoom = devices.filter { it.roomId == room.id }
                if (inRoom.isNotEmpty()) add(PickSection(room.name, inRoom.map { PickOption(it.id, it.name, room.name, it.kind.icon, color = it.kind.color) }))
            }
            val loose = devices.filter { d -> home.rooms.none { it.id == d.roomId } }
            if (loose.isNotEmpty()) add(PickSection(AppText.get(R.string.face_no_room), loose.map { PickOption(it.id, it.name, null, it.kind.icon, color = it.kind.color) }))
        }
    }
    val shown = remember(sections, query) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) sections
        else sections.mapNotNull { s ->
            val hits = s.options.filter { it.name.lowercase(Locale.getDefault()).contains(q) || it.subtitle?.lowercase(Locale.getDefault())?.contains(q) == true }
            hits.takeIf { it.isNotEmpty() }?.let { PickSection(s.title, it) }
        }
    }
    Column(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 40.dp, vertical = 24.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            CircleIconButton(R.drawable.ic_close, stringResource(R.string.face_close), onDismiss, Modifier.align(Alignment.CenterStart), size = 60.dp)
            Text(stringResource(R.string.face_pick_scene_device), Modifier.align(Alignment.Center).padding(horizontal = 76.dp), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth().height(60.dp).clip(SquircleShape(30.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_search), null, tint = HdColors.TextSecondary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(stringResource(R.string.face_scenes_or_devices), fontSize = 20.sp, color = HdColors.TextSecondary)
                BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 20.sp), cursorBrush = SolidColor(Color.White),
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(170.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            shown.forEach { section ->
                item(key = "h:" + section.title, span = { GridItemSpan(maxLineSpan) }) {
                    Text(section.title, Modifier.padding(top = 18.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                items(section.options, key = { section.title + ":" + (it.key ?: "-") }) { option ->
                    PickCell(option, selected = option.key == current) { onPick(option.key) }
                }
            }
            if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    R.drawable.ic_search,
                    stringResource(R.string.face_nothing_found),
                    Modifier.fillMaxWidth().padding(top = 24.dp),
                    hint = if (query.isBlank()) null else stringResource(R.string.face_try_other),
                )
            }
        }
    }
}

@Composable
private fun PickCell(option: PickOption, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.pressable(pressedScale = 0.93f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = if (option.clock != null) CircleShape else SquircleShape(32.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(if (option.clock != null) Color.Black else Color.White.copy(alpha = 0.1f))
                .then(if (selected) Modifier.border(3.dp, Color.White, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                option.clock != null -> ClockDial(
                    Modifier.fillMaxSize().padding(6.dp), style = if (option.clock) DialStyle.Minutes else DialStyle.Ticks, showSeconds = false,
                )
                option.icon != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(10.dp)) {
                    Icon(painterResource(option.icon), null, tint = if (option.color == DeviceKind.Light.color) option.color else Color.White, modifier = Modifier.size(52.dp))
                    if (option.subtitle != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(option.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Text(option.subtitle, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(option.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
