package de.heimdash.ui.components

import de.heimdash.tr
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AccessType
import de.heimdash.ui.theme.HdColors

/** Grün für „ausgewählt“ in Auswahllisten. */
val SelectedGreen = Color(0xFF34C759)

/** Genau zwei Zustände: gefüllter grüner Haken oder leerer Kreis. */
@Composable
fun SelectionCheck(checked: Boolean, size: Dp = 28.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (checked) Modifier.background(SelectedGreen)
                else Modifier.border(2.dp, Color.White.copy(alpha = 0.45f), CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.cmn_selected), tint = Color.White, modifier = Modifier.size(size * 0.68f))
    }
}

/** Filter-Chip für Typen, Suche-Optionen usw.; aktiv als helle Kapsel. */
@Composable
fun SelectionChip(label: String, active: Boolean, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (active) HdColors.TileOn else Color.White.copy(alpha = 0.12f))
            .pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (active) HdColors.TextOnLight else Color.White
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/**
 * Eine auswählbare Zeile: Typ-Symbol, lesbarer Name, kleine graue Zusatzzeile (Gerät, Entity-ID) und rechts
 * der Haken. Die ganze Zeile ist die Tippfläche.
 */
@Composable
fun SelectableEntityRow(
    @DrawableRes icon: Int,
    name: String,
    detail: String?,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().pressable(pressedScale = 0.99f, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (checked) SelectedGreen.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = if (checked) Color.White else HdColors.TextSecondary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (dimmed) HdColors.TextSecondary else Color.White)
            if (detail != null) Text(detail, fontSize = 13.sp, color = HdColors.TextSecondary.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        SelectionCheck(checked, 26.dp)
    }
}

/** Symbol je Typ für Listen und Chips. */
@DrawableRes
fun AccessType.icon(): Int = when (this) {
    AccessType.Light -> R.drawable.ic_lightbulb
    AccessType.Switch -> R.drawable.ic_power
    AccessType.Outlet -> R.drawable.ic_eco
    AccessType.Cover -> R.drawable.ic_blinds
    AccessType.Climate -> R.drawable.ic_thermostat
    AccessType.Camera -> R.drawable.ic_videocam
    AccessType.Media -> R.drawable.ic_speaker
    AccessType.Lock -> R.drawable.ic_lock
    AccessType.Vacuum -> R.drawable.ic_robot_vacuum
    AccessType.Alarm -> R.drawable.ic_alarm_siren
    AccessType.Scene -> R.drawable.ic_wb_twilight
    AccessType.RoomClimate -> R.drawable.ic_device_thermostat
    AccessType.Motion -> R.drawable.ic_motion_sensor_active
    AccessType.Sensor -> R.drawable.ic_sensor_occupied
    AccessType.Info -> R.drawable.ic_partly_cloudy_day
    AccessType.Other -> R.drawable.ic_settings
}
