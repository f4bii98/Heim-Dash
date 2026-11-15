package de.heimdash.ui.home

import de.heimdash.ui.components.SquircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.ui.components.BackdropHost
import de.heimdash.ui.components.frostedBackground
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.LocalDimens

@Composable
fun HomeScreen(home: HomeState, modifier: Modifier = Modifier, onOpenLevel: (String) -> Unit = {}) {
    val dimens = LocalDimens.current
    var roomId by remember { mutableStateOf<String?>(null) }
    var detailId by remember { mutableStateOf<String?>(null) }

    val blur by animateDpAsState(if (detailId != null) 28.dp else 0.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "blur")

    Box(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().blur(blur)) {
            if (dimens.hasSidebar) {
                RoomSidebar(home, roomId, onSelect = { roomId = it }, Modifier.width(dimens.sidebarWidth).fillMaxHeight())
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = dimens.gutter, vertical = dimens.gutter)
                    .padding(top = if (dimens.hasSidebar) 0.dp else 64.dp),
            ) {
                if (!dimens.hasSidebar) {
                    RoomTabs(home, roomId, onSelect = { roomId = it })
                    Spacer(Modifier.height(16.dp))
                }
                AnimatedContent(
                    targetState = roomId,
                    transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut() },
                    label = "room",
                ) { room ->
                    Column {
                        val title = home.rooms.firstOrNull { it.id == room }?.name ?: "Zuhause"
                        Text(title, style = MaterialTheme.typography.headlineLarge)
                        Text(summary(home, room), style = MaterialTheme.typography.bodyLarge, color = HdColors.TextSecondary)
                        Spacer(Modifier.height(20.dp))
                        if (room == null) {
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
                        if (room == null) {
                            home.rooms.forEach { r ->
                                val temp = roomTemp(home, r.id)
                                Text(if (temp != null) "${r.name} · $temp" else r.name, style = MaterialTheme.typography.titleMedium, color = HdColors.TextSecondary)
                                Spacer(Modifier.height(10.dp))
                                TileGrid(
                                    devices = home.devicesIn(r.id),
                                    columns = dimens.columns,
                                    onToggle = { if (it.kind.tapOpensDetail) onOpenLevel(it.id) else home.toggle(it.id) },
                                    onOpenDetail = { if (it.kind.hasDetail) onOpenLevel(it.id) else detailId = it.id },
                                )
                                Spacer(Modifier.height(24.dp))
                            }
                        } else {
                            TileGrid(
                                devices = home.devicesIn(room),
                                columns = dimens.columns,
                                onToggle = { if (it.kind.tapOpensDetail) onOpenLevel(it.id) else home.toggle(it.id) },
                                onOpenDetail = { if (it.kind.hasDetail) onOpenLevel(it.id) else detailId = it.id },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = detailId != null,
            enter = fadeIn() + scaleIn(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            DetailOverlay(device = detailId?.let(home::device), onDismiss = { detailId = null }) { device ->
                DeviceDetail(
                    device = device,
                    onToggle = { home.toggle(device.id) },
                    onLevel = { home.setLevel(device.id, it) },
                )
            }
        }
    }
}

/** Raumtemperatur aus Sensor oder Thermostat, z. B. „21,4°“; null ohne Messwert. */
private fun roomTemp(home: HomeState, roomId: String): String? =
    de.heimdash.data.roomTemperature(roomId, home.climateSensors, home.devices) { home.remote == null || de.heimdash.data.EntityAccess.isAllowed(it) }
        ?.let { de.heimdash.data.formatRoomTemp(it) }

private fun summary(home: HomeState, roomId: String?): String {
    val devices = home.devicesIn(roomId)
    val lights = devices.count { it.kind == DeviceKind.Light && it.isOn }
    val temp = roomId?.let { roomTemp(home, it) } ?: devices.firstOrNull { it.kind == DeviceKind.Climate }?.reading
    return listOfNotNull(
        when (lights) {
            0 -> "Alle Lichter aus"
            1 -> "1 Licht an"
            else -> "$lights Lichter an"
        },
        temp,
    ).joinToString(" · ")
}

@Composable
private fun RoomSidebar(home: HomeState, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.18f))
            .padding(top = 72.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RoomEntry("Zuhause", selected == null) { onSelect(null) }
        home.rooms.forEach { room ->
            RoomEntry(room.name, selected == room.id) { onSelect(room.id) }
        }
    }
}

@Composable
private fun RoomEntry(name: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) HdColors.GlassFillStrong else Color.Transparent, label = "room")
    Text(
        name,
        style = MaterialTheme.typography.titleMedium,
        color = if (selected) HdColors.TextPrimary else HdColors.TextSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .background(bg)
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun RoomTabs(home: HomeState, selected: String?, onSelect: (String?) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Tab("Zuhause", selected == null) { onSelect(null) }
        home.rooms.forEach { room -> Tab(room.name, selected == room.id) { onSelect(room.id) } }
    }
}

@Composable
private fun Tab(name: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) HdColors.TileOn else HdColors.GlassFill, label = "tab")
    Text(
        name,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) HdColors.TextOnLight else HdColors.TextPrimary,
        modifier = Modifier
            .clip(SquircleShape(20.dp))
            .background(bg)
            .pressable(onClick = onClick)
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
