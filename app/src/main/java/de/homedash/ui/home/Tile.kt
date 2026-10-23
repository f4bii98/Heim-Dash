package de.homedash.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.data.Device
import de.homedash.data.DeviceKind
import de.homedash.data.statusText
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.theme.HdColors
import de.homedash.ui.theme.LocalDimens

private val colorSpec = tween<Color>(220)

@Composable
fun DeviceTile(
    device: Device,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimens = LocalDimens.current
    val shape = RoundedCornerShape(dimens.tileRadius)
    val fill by animateColorAsState(if (device.isOn) HdColors.TileOn else HdColors.GlassFill, colorSpec, label = "fill")
    val title by animateColorAsState(if (device.isOn) HdColors.TextOnLight else HdColors.TextPrimary, colorSpec, label = "title")
    val subtitle by animateColorAsState(
        if (device.isOn) HdColors.TextOnLightSecondary else HdColors.TextSecondary, colorSpec, label = "subtitle",
    )
    val iconBg by animateColorAsState(
        if (device.isOn) device.kind.color.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.12f), colorSpec, label = "iconBg",
    )
    val iconTint by animateColorAsState(if (device.isOn) device.kind.color else Color.White, colorSpec, label = "iconTint")

    Row(
        modifier = modifier
            .height(dimens.tileHeight)
            .pressable(onLongClick = onOpenDetail, onClick = onToggle)
            .glass(shape, fill)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(dimens.tileHeight - 24.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(device.kind.icon), contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                device.name,
                style = MaterialTheme.typography.labelLarge,
                color = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                device.statusText(),
                style = MaterialTheme.typography.labelMedium,
                color = subtitle,
                maxLines = 1,
            )
        }
    }
}

/** Großansicht eines Geräts, geöffnet per langem Tippen. */
@Composable
fun DeviceDetail(
    device: Device,
    onToggle: () -> Unit,
    onLevel: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painterResource(device.kind.icon),
            contentDescription = null,
            tint = if (device.isOn) device.kind.color else Color.White,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(device.name, style = MaterialTheme.typography.headlineMedium)
        if (!device.kind.hasLevel) {
            Text(device.statusText(), style = MaterialTheme.typography.bodyLarge, color = HdColors.TextSecondary)
        }
        Spacer(Modifier.height(28.dp))
        if (device.kind.hasLevel) {
            LevelSlider(
                value = if (device.isOn) device.level else 0,
                color = if (device.kind == DeviceKind.Light) device.kind.color else Color.White,
                onChange = onLevel,
            )
        } else {
            BigToggle(device, onToggle)
        }
    }
}

@Composable
private fun BigToggle(device: Device, onToggle: () -> Unit) {
    val fill by animateColorAsState(if (device.isOn) device.kind.color else HdColors.GlassFillStrong, colorSpec, label = "toggle")
    Box(
        Modifier
            .size(160.dp)
            .pressable(onClick = onToggle)
            .glass(CircleShape, fill),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (device.isOn) "Ein" else "Aus",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (device.isOn) HdColors.TextOnLight else HdColors.TextPrimary,
        )
    }
}

/** Senkrechter Regler wie bei Apple: ziehen oder antippen. */
@Composable
fun LevelSlider(value: Int, color: Color, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    var heightPx by remember { mutableIntStateOf(1) }
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val fraction by animateFloatAsState(
        targetValue = value / 100f,
        animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessHigh),
        label = "level",
    )
    var dragValue by remember { mutableIntStateOf(value) }

    Box(
        modifier
            .width(150.dp)
            .height(360.dp)
            .glass(RoundedCornerShape(48.dp), HdColors.GlassFillStrong)
            .onSizeChanged { heightPx = it.height }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    change((100 * (1f - offset.y / heightPx)).toInt().coerceIn(0, 100))
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragValue = current },
                    onVerticalDrag = { pointer, dy ->
                        pointer.consume()
                        dragValue = (dragValue - dy / heightPx * 100).toInt().coerceIn(0, 100)
                        change(dragValue)
                    },
                )
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(fraction)
                .background(color),
        )
        Text(
            "$value %",
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            color = if (fraction > 0.88f) HdColors.TextOnLight else HdColors.TextPrimary,
        )
    }
}

@Composable
fun SceneChip(name: String, icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(48.dp)
            .pressable(onClick = onClick)
            .glass(RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(name, style = MaterialTheme.typography.labelLarge)
    }
}

/** Raster aus Kacheln ohne Lazy-Layout: wenige Elemente, kein Scroll-Konflikt mit Gesten. */
@Composable
fun TileGrid(
    devices: List<Device>,
    columns: Int,
    onToggle: (Device) -> Unit,
    onOpenDetail: (Device) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = LocalDimens.current.gap
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        devices.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { device ->
                    DeviceTile(
                        device = device,
                        onToggle = { onToggle(device) },
                        onOpenDetail = { onOpenDetail(device) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun DetailOverlay(device: Device?, onDismiss: () -> Unit, content: @Composable (Device) -> Unit) {
    if (device == null) return
    Box(
        Modifier
            .fillMaxSize()
            .background(HdColors.Scrim)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
            content(device)
        }
    }
}
