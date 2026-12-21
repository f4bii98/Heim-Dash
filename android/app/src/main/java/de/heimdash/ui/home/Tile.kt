package de.heimdash.ui.home

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.components.liquidPressScale
import de.heimdash.ui.components.SquircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.formatTemp
import de.heimdash.data.statusText
import de.heimdash.ui.components.HdMotion
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.liquidGlass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens

private val colorSpec = tween<Color>(HdMotion.Standard)

private val Spaces = Regex("""\s+""")

/**
 * Anzeigename aus dem rohen Namen in Home Assistant: Leerzeichen zusammengezogen, der Raumname vorn oder hinten
 * entfernt (die Kachel steht schon unter dem Raum) und der erste Buchstabe groß („licht Automat…“ → „Licht …“).
 */
fun displayName(raw: String, roomName: String? = null): String {
    var name = raw.replace(Spaces, " ").trim()
    val room = roomName?.replace(Spaces, " ")?.trim().orEmpty()
    if (room.isNotEmpty()) {
        val separators = " -–:·"
        if (name.startsWith(room, ignoreCase = true) && name.length > room.length && name[room.length] in separators) {
            name = name.substring(room.length).trimStart { it in separators }
        } else if (name.endsWith(room, ignoreCase = true) && name.length > room.length && name[name.length - room.length - 1] in separators) {
            name = name.substring(0, name.length - room.length).trimEnd { it in separators }
        }
    }
    if (name.isEmpty()) name = raw.trim()
    return name.replaceFirstChar { it.titlecase() }
}

/**
 * Passenderes Symbol als die Geräteart, wo Home Assistant nur „Schalter“ oder „Licht“ meldet: Reiskocher,
 * Fernseher oder 3D-Drucker an einer schaltbaren Steckdose, Schalter einer Kamera oder eines Saugroboters.
 * Erkannt an Entitäts-ID und Name; null = das animierte Standardsymbol der Art.
 */
fun deviceIconFor(device: Device): Int? {
    if (device.kind != DeviceKind.Plug && device.kind != DeviceKind.Light) return null
    val text = (device.id.substringAfter('.') + " " + device.name).lowercase()
    fun has(vararg words: String) = words.any { it in text }
    return when {
        has("reis", "rice", "kocher", "cooker") -> R.drawable.ic_pot
        has("fernseh", "_tv", " tv", "tv_", "television") -> R.drawable.ic_tv
        has("drucker", "printer", "3d") -> R.drawable.ic_widgets
        has("kaffee", "coffee", "espresso") -> R.drawable.ic_pot
        has("wasch", "washer", "washing", "trockner", "dryer", "spülmasch", "dishwasher") -> R.drawable.ic_water_drop
        device.kind == DeviceKind.Plug && has("autofo", "ir_lamp", "ir lamp", "ir-lampe", "ir lampe", "infrarot", "infrared", "kamera", "camera", "nachtsicht") -> R.drawable.ic_videocam
        device.kind == DeviceKind.Plug && has("sauger", "vacuum", "dreame", "roborock", "roomba", "mop", "teppich", "carpet") -> R.drawable.ic_robot_vacuum
        else -> null
    }
}

/**
 * Quadratische Gerätekachel: Icon oben, Name und Zustand darunter, zentriert.
 * Aus = Glas, an = hell mit farbigem Icon. Schriftgrößen skalieren mit der Kachel.
 */
@Composable
fun DeviceTile(
    device: Device,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = device.statusText(),
    name: String = displayName(device.name),
) {
    val shape = SquircleShape(LocalDimens.current.tileRadius)
    val fill by animateColorAsState(if (device.isOn) HdColors.TileOn else HdColors.GlassFill, colorSpec, label = "fill")
    val title by animateColorAsState(if (device.isOn) HdColors.TextOnLight else HdColors.TextPrimary, colorSpec, label = "title")
    val sub by animateColorAsState(if (device.isOn) HdColors.TextOnLightSecondary else HdColors.TextSecondary, colorSpec, label = "sub")
    val iconTint by animateColorAsState(if (device.isOn) device.kind.color else Color.White, colorSpec, label = "icon")

    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(pressedScale = liquidPressScale(0.95f), onLongClick = onOpenDetail, onClick = onToggle)
            .liquidGlass(LocalDimens.current.tileRadius, fill),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            val icon = deviceIconFor(device)
            if (icon != null) {
                Icon(painterResource(icon), null, tint = iconTint, modifier = Modifier.size((48 * unit).dp).padding((4 * unit).dp))
            } else {
                DeviceGlyph(device.kind, device.isOn, iconTint, (48 * unit).dp, device.level)
            }
            Spacer(Modifier.height((10 * unit).dp))
            Text(
                name,
                color = title,
                fontSize = (18 * unit).sp,
                lineHeight = (21 * unit).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                subtitle,
                color = sub,
                fontSize = (15 * unit).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Große Thermostat-Kachel: Solltemperatur als Zahl, Pfeile zum Verstellen. */
@Composable
fun ThermostatTile(
    device: Device,
    roomName: String,
    onAdjust: (Float) -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier.liquidGlass(LocalDimens.current.tileRadius + 4.dp),
    ) {
        val unit = maxWidth.value / 330f
        AnimatedContent(
            targetState = device.target,
            transitionSpec = {
                val up = targetState > initialState
                (slideInVertically { if (up) it / 3 else -it / 3 } + fadeIn()) togetherWith
                    (slideOutVertically { if (up) -it / 3 else it / 3 } + fadeOut())
            },
            modifier = Modifier.align(Alignment.Center).padding(bottom = (40 * unit).dp),
            label = "target",
        ) { target ->
            Text(
                formatTemp(target).removeSuffix("°"),
                fontFamily = InterDisplay,
                fontWeight = FontWeight.Medium,
                fontSize = (150 * unit).sp,
                letterSpacing = (-4 * unit).sp,
                color = if (device.isOn) Color.White else Color.White.copy(alpha = 0.55f),
                modifier = Modifier.pressable(pressedScale = 0.97f, onClick = onToggle),
            )
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = (18 * unit).dp, vertical = (18 * unit).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChevronButton(R.drawable.ic_expand_more, stringResource(R.string.home_cooler), (56 * unit).dp) { onAdjust(-0.5f) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.home_thermostat), fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(
                    "$roomName · ${device.reading ?: ""}",
                    fontSize = (15 * unit).sp,
                    color = HdColors.TextSecondary,
                    maxLines = 1,
                )
            }
            ChevronButton(R.drawable.ic_expand_less, stringResource(R.string.home_warmer), (56 * unit).dp) { onAdjust(0.5f) }
        }
    }
}

@Composable
private fun ChevronButton(icon: Int, label: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(Modifier.size(size.coerceAtLeast(48.dp)).pressable(pressedScale = 0.85f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

/** Großansicht eines Geräts, geöffnet per langem Tippen. */
@Composable
fun DeviceDetail(
    device: Device,
    onToggle: () -> Unit,
    onLevel: (Int) -> Unit,
    modifier: Modifier = Modifier,
    name: String = displayName(device.name),
) {
    Column(modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painterResource(deviceIconFor(device) ?: device.kind.icon),
            contentDescription = null,
            tint = if (device.isOn) device.kind.color else Color.White,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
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
            if (device.isOn) stringResource(R.string.home_on_short) else stringResource(R.string.home_off),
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
            .glass(SquircleShape(48.dp), HdColors.GlassFillStrong)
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
            .height(52.dp)
            .pressable(onClick = onClick)
            .glass(SquircleShape(26.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Raster aus quadratischen Kacheln ohne Lazy-Layout: wenige Elemente, kein Scroll-Konflikt mit Gesten. */
@Composable
fun TileGrid(
    devices: List<Device>,
    columns: Int,
    onToggle: (Device) -> Unit,
    onOpenDetail: (Device) -> Unit,
    modifier: Modifier = Modifier,
    roomName: String? = null,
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
                        name = displayName(device.name, roomName),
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
