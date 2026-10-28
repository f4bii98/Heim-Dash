package de.heimdash.ui.faces

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.data.faceDevices
import de.heimdash.ui.components.pressable
import de.heimdash.ui.settings.GroupDivider
import de.heimdash.ui.settings.InsetGroup
import de.heimdash.ui.settings.Segmented
import de.heimdash.ui.theme.HdColors

private val DeviceKind.label get() = when (this) {
    DeviceKind.Light -> "Licht"
    DeviceKind.Climate -> "Thermostat"
    DeviceKind.Lock -> "Schloss"
    DeviceKind.Blinds -> "Rollladen"
    DeviceKind.Fan -> "Lüfter"
    DeviceKind.Plug -> "Steckdose"
    DeviceKind.Tv -> "Fernseher"
    DeviceKind.Speaker -> "Lautsprecher"
}

/** Was das Face ohne eigene Auswahl zeigt, als Startpunkt für die eigene Auswahl. */
internal fun automaticSelection(devices: List<Device>): List<String> {
    val auto = faceDevices(devices, emptyList())
    return (listOfNotNull(auto.thermostat) + auto.tiles).map { it.id }
}

/** Gerät an- oder abwählen. Aus der automatischen Auswahl heraus geht es von deren Geräten aus. */
internal fun toggleDevice(selection: List<String>, id: String, devices: List<Device>): List<String> {
    val base = selection.ifEmpty { automaticSelection(devices) }
    return if (id in base) base - id else base + id
}

/** Verschiebt [id] in der Auswahl um [by] Plätze, begrenzt auf den Anfang und das Ende. */
internal fun moveDevice(selection: List<String>, id: String, by: Int): List<String> {
    val from = selection.indexOf(id)
    if (from < 0) return selection
    val to = (from + by).coerceIn(0, selection.lastIndex)
    return selection.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * Geräteauswahl des Home-Faces im Anpassen-Editor: oben Automatisch oder eigene Auswahl, darunter die
 * gewählten Geräte in Kachelreihenfolge zum Umsortieren und alle Geräte nach Raum zum An- und Abwählen.
 * Eine leere Auswahl ist „Automatisch“.
 */
@Composable
fun FaceDevicePicker(home: HomeState, selection: List<String>, onChange: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val custom = selection.isNotEmpty()
    val byId = home.devices.associateBy { it.id }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segmented(listOf("Automatisch", "Eigene Auswahl"), if (custom) 1 else 0) { i ->
            onChange(if (i == 0) emptyList() else selection.ifEmpty { automaticSelection(home.devices).ifEmpty { home.devices.take(6).map { it.id } } })
        }
        Hint(
            if (custom) "Das erste Thermostat bekommt die große Kachel. Was nicht mehr aufs Face passt, wird ausgeblendet."
            else "Zeigt die Favoriten aus Home Assistant. Ein Gerät antippen, um selbst auszuwählen.",
        )

        if (custom) {
            GroupTitle("Auf dem Face")
            InsetGroup {
                selection.forEachIndexed { i, id ->
                    if (i > 0) GroupDivider()
                    val device = byId[id]
                    DeviceRow(
                        title = device?.name ?: id,
                        subtitle = device?.let { "${home.roomName(it.roomId)} · ${it.kind.label}" } ?: "Gerade nicht verfügbar",
                        device = device,
                    ) {
                        OrderButton(up = true, enabled = i > 0) { onChange(moveDevice(selection, id, -1)) }
                        OrderButton(up = false, enabled = i < selection.lastIndex) { onChange(moveDevice(selection, id, 1)) }
                        Spacer(Modifier.width(6.dp))
                        Toggle(on = true) { onChange(selection - id) }
                    }
                }
            }
        }

        // Alle Geräte nach Raum; Geräte ohne bekannten Raum stehen am Ende.
        val groups = home.rooms.map { room -> room.name to home.devices.filter { it.roomId == room.id } } +
            ("Ohne Raum" to home.devices.filter { d -> home.rooms.none { it.id == d.roomId } })
        val shown = if (custom) selection.toSet() else automaticSelection(home.devices).toSet()
        groups.filter { it.second.isNotEmpty() }.forEach { (name, devices) ->
            GroupTitle(name)
            InsetGroup {
                devices.forEachIndexed { i, device ->
                    if (i > 0) GroupDivider()
                    DeviceRow(device.name, device.kind.label, device) {
                        Toggle(on = device.id in shown, dimmed = !custom) { onChange(toggleDevice(selection, device.id, home.devices)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 6.dp), fontSize = 15.sp, color = HdColors.TextSecondary)
}

@Composable
private fun GroupTitle(title: String) {
    Text(title.uppercase(), Modifier.padding(start = 6.dp, top = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
}

@Composable
private fun DeviceRow(title: String, subtitle: String, device: Device?, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            if (device != null) Icon(painterResource(device.kind.icon), contentDescription = null, tint = device.kind.color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Pfeil zum Umsortieren; am Anfang und Ende der Liste ausgegraut. */
@Composable
private fun OrderButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).then(if (enabled) Modifier.pressable(pressedScale = 0.85f, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = if (up) "Nach vorn" else "Nach hinten",
            tint = Color.White.copy(alpha = if (enabled) 0.9f else 0.25f),
            modifier = Modifier.size(22.dp).rotate(if (up) -90f else 90f),
        )
    }
}

/** Schalter wie in den iOS-Einstellungen. [dimmed] zeigt die automatische Auswahl, die man nur übernehmen kann. */
@Composable
private fun Toggle(on: Boolean, dimmed: Boolean = false, onClick: () -> Unit) {
    val track by animateColorAsState(
        when {
            !on -> Color.White.copy(alpha = 0.18f)
            dimmed -> HdColors.Lock.copy(alpha = 0.45f)
            else -> HdColors.Lock
        },
        tween(180), label = "toggle",
    )
    val thumb by animateDpAsState(if (on) 22.dp else 2.dp, spring(dampingRatio = 0.7f), label = "thumb")
    Box(
        Modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(track)
            .pressable(pressedScale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = thumb).size(28.dp).clip(CircleShape).background(Color.White))
    }
}
