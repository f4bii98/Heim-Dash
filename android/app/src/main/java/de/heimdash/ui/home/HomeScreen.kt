package de.heimdash.ui.home

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.data.Room
import de.heimdash.ui.components.AppChromeInsets
import de.heimdash.ui.components.BackdropHost
import de.heimdash.ui.components.EmptyState
import de.heimdash.ui.components.FrostTint
import de.heimdash.ui.components.HdMotion
import de.heimdash.ui.components.LocalBackdrop
import de.heimdash.ui.components.LocalGlassFrame
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.frostedBackground
import de.heimdash.ui.components.glassOrigin
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.components.slidingHighlight
import de.heimdash.ui.components.softEdges
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.LocalDimens
import kotlin.math.roundToInt

@Composable
fun HomeScreen(home: HomeState, modifier: Modifier = Modifier, onOpenLevel: (String) -> Unit = {}) {
    val dimens = LocalDimens.current
    var roomId by remember { mutableStateOf<String?>(null) }
    var detailId by remember { mutableStateOf<String?>(null) }
    // Technische Bereiche ohne Kacheln („Services“, „Toggles“) sind keine Räume.
    val rooms = home.rooms.filter { r -> home.devices.any { it.roomId == r.id } }
    val shownRoom = roomId?.takeIf { id -> rooms.any { it.id == id } }
    val scroll = rememberScrollState()

    Box(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            if (dimens.hasSidebar && rooms.isNotEmpty()) {
                RoomSidebar(rooms, shownRoom, onSelect = { roomId = it }, Modifier.width(dimens.sidebarWidth).fillMaxHeight())
            }
            if (rooms.isEmpty()) {
                EmptyState(
                    R.drawable.ic_home,
                    stringResource(R.string.home_no_devices),
                    Modifier.weight(1f).fillMaxHeight(),
                    hint = stringResource(R.string.home_no_rooms_hint),
                )
            } else {
                val density = LocalDensity.current
                val headerPx = with(density) { (AppChromeInsets.Top + AppChromeInsets.Bar).toPx() }
                val ramp = with(density) { 24.dp.toPx() }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // Der Inhalt läuft weich unter Schließen-Kreuz und Uhr aus, statt hart darunter zu scrollen.
                        .softEdges(top = { headerPx }, bottom = 28.dp, strength = { scroll.value / ramp }),
                ) {
                    HomeContent(home, rooms, shownRoom, onSelectRoom = { roomId = it }, scroll, onOpenLevel, onOpenDetail = { detailId = it })
                }
            }
        }

        DetailScrim(visible = detailId != null)
        AnimatedVisibility(
            visible = detailId != null,
            enter = fadeIn(HdMotion.standard()) + scaleIn(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.9f),
            exit = fadeOut(HdMotion.quick()) + scaleOut(HdMotion.quick(), targetScale = 0.95f),
        ) {
            DetailOverlay(device = detailId?.let(home::device), onDismiss = { detailId = null }) { device ->
                DeviceDetail(
                    device = device,
                    name = displayName(device.name, home.roomName(device.roomId)),
                    onToggle = { home.toggle(device.id) },
                    onLevel = { home.setLevel(device.id, it) },
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    home: HomeState,
    rooms: List<Room>,
    roomId: String?,
    onSelectRoom: (String?) -> Unit,
    scroll: ScrollState,
    onOpenLevel: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val dimens = LocalDimens.current
    val toggle: (Device) -> Unit = { if (it.kind.tapOpensDetail) onOpenLevel(it.id) else home.toggle(it.id) }
    val detail: (Device) -> Unit = { if (it.kind.hasDetail) onOpenLevel(it.id) else onOpenDetail(it.id) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = dimens.gutter, vertical = dimens.gutter)
            .padding(top = if (dimens.hasSidebar) 0.dp else 64.dp),
    ) {
        if (!dimens.hasSidebar) {
            RoomTabs(rooms, roomId, onSelect = onSelectRoom)
            Spacer(Modifier.height(16.dp))
        }
        AnimatedContent(
            targetState = roomId,
            transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut() },
            label = "room",
        ) { room ->
            Column {
                val title = rooms.firstOrNull { it.id == room }?.name ?: stringResource(R.string.home_home)
                Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                summary(home, room)?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(20.dp))
                if (room == null) {
                    if (home.scenes.isNotEmpty()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(dimens.gap),
                        ) {
                            home.scenes.forEach { scene ->
                                SceneChip(scene.name, scene.icon, onClick = { home.activate(scene) })
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                    rooms.forEach { r ->
                        val temp = roomTemp(home, r.id)
                        Text(
                            if (temp != null) "${r.name} · $temp" else r.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = HdColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        TileGrid(home.devicesIn(r.id), dimens.columns, toggle, detail, roomName = r.name)
                        Spacer(Modifier.height(24.dp))
                    }
                } else {
                    TileGrid(home.devicesIn(room), dimens.columns, toggle, detail, roomName = home.roomName(room))
                }
            }
        }
    }
}

/**
 * Abdunkelung hinter der Kachel-Großansicht: blendet das vorab unscharfe Hintergrundbild samt Tönung über die
 * Kacheln, statt den ganzen Bildschirm in jedem Frame live weichzuzeichnen.
 */
@Composable
private fun DetailScrim(visible: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, HdMotion.standard(), label = "detailScrim")
    if (alpha == 0f) return
    val backdrop = LocalBackdrop.current
    val frame = LocalGlassFrame.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.glassOrigin(frame) }
            .drawBehind {
                val a = alpha
                val img = backdrop?.blurred
                if (img != null) {
                    drawImage(
                        img,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(img.width, img.height),
                        dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                        dstSize = backdrop.size,
                        alpha = a * 0.9f,
                        filterQuality = FilterQuality.Low,
                    )
                }
                drawRect(FrostTint.copy(alpha = FrostTint.alpha * a))
            },
    )
}

/** Raumtemperatur aus Sensor oder Thermostat, z. B. „21,4°“; null ohne Messwert. */
private fun roomTemp(home: HomeState, roomId: String): String? =
    de.heimdash.data.roomTemperature(roomId, home.climateSensors, home.devices) { home.remote == null || de.heimdash.data.EntityAccess.isAllowed(it) }
        ?.let { de.heimdash.data.formatRoomTemp(it) }

/** „2 Lichter an · 21,4°“; Räume ohne Lichter nennen nur die Temperatur, ganz ohne beides null. */
private fun summary(home: HomeState, roomId: String?): String? {
    val devices = home.devicesIn(roomId)
    val lights = devices.filter { it.kind == DeviceKind.Light }
    val on = lights.count { it.isOn }
    val temp = roomId?.let { roomTemp(home, it) } ?: devices.firstOrNull { it.kind == DeviceKind.Climate }?.reading
    return listOfNotNull(
        when {
            lights.isEmpty() -> null
            on == 0 -> AppText.get(R.string.home_all_lights_off)
            on == 1 -> AppText.get(R.string.home_one_light_on)
            else -> AppText.get(R.string.home_lights_on, on)
        },
        temp,
    ).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun RoomSidebar(rooms: List<Room>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) {
    val bounds = remember { mutableStateMapOf<String?, Rect>() }
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.18f))
            .verticalScroll(rememberScrollState())
            .padding(top = 72.dp, start = 16.dp, end = 16.dp, bottom = 24.dp)
            .slidingHighlight(selected to bounds[selected], HdColors.GlassFillStrong, radius = 14.dp) { bounds[selected] },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RoomEntry(stringResource(R.string.home_home), selected == null, Modifier.onGloballyPositioned { bounds[null] = it.boundsInParent() }) { onSelect(null) }
        rooms.forEach { room ->
            RoomEntry(room.name, selected == room.id, Modifier.onGloballyPositioned { bounds[room.id] = it.boundsInParent() }) { onSelect(room.id) }
        }
    }
}

@Composable
private fun RoomEntry(name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink by animateColorAsState(if (selected) HdColors.TextPrimary else HdColors.TextSecondary, HdMotion.standard(), label = "roomInk")
    Text(
        name,
        style = MaterialTheme.typography.titleMedium,
        color = ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun RoomTabs(rooms: List<Room>, selected: String?, onSelect: (String?) -> Unit) {
    val bounds = remember { mutableStateMapOf<String?, Rect>() }
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .slidingHighlight(selected to bounds[selected], HdColors.TileOn, radius = 20.dp) { bounds[selected] },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Tab(stringResource(R.string.home_home), selected == null, Modifier.onGloballyPositioned { bounds[null] = it.boundsInParent() }) { onSelect(null) }
        rooms.forEach { room ->
            Tab(room.name, selected == room.id, Modifier.onGloballyPositioned { bounds[room.id] = it.boundsInParent() }) { onSelect(room.id) }
        }
    }
}

@Composable
private fun Tab(name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink by animateColorAsState(if (selected) HdColors.TextOnLight else HdColors.TextPrimary, HdMotion.standard(), label = "tabInk")
    Text(
        name,
        style = MaterialTheme.typography.labelLarge,
        color = ink,
        maxLines = 1,
        modifier = modifier
            .clip(SquircleShape(20.dp))
            // Das Glas der Tabs liegt über der gleitenden hellen Auswahl und ist darauf kaum zu sehen.
            .background(HdColors.GlassFill)
            .pressable(onClick = onClick)
            .heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Preview(name = "Groß (12″ quer)", device = "spec:width=1280dp,height=800dp,dpi=320")
@Preview(name = "Mittel (hochkant)", device = "spec:width=800dp,height=1280dp,dpi=320")
@Preview(name = "Kompakt", device = "spec:width=411dp,height=891dp,dpi=420")
@Composable
private fun HomeScreenPreview() {
    HeimDashTheme {
        BackdropHost(rememberBackdrop(), Modifier.fillMaxSize()) {
            HomeScreen(remember { HomeState() }, Modifier.frostedBackground())
        }
    }
}
