package de.heimdash.ui.home

import de.heimdash.ui.components.SquircleShape
import de.heimdash.data.RoomIcons
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.ColorSupport
import de.heimdash.data.CommandThrottle
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeState
import de.heimdash.data.LightColor
import de.heimdash.data.RoomEntryPrefix
import de.heimdash.data.commonColorSupport
import de.heimdash.data.roomLightSummary
import de.heimdash.data.roomLights
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import de.heimdash.data.LightPalette
import de.heimdash.data.NamedColor
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import de.heimdash.ui.theme.Inter

private val Pale = Color(0xFFDCE3EB)
private val Warm = Color(0xFFFFB46B)
private val Cold = Color(0xFFD6E6FF)

/** Höchstens so oft geht beim Ziehen ein Befehl an Home Assistant; dazwischen zählt nur der neueste Wert. */
private const val SendIntervalMs = 200L

/** Sendet gedrosselt über [CommandThrottle]; [finish] beim Loslassen schickt den Endwert sofort. */
private class ThrottledSender<T : Any>(private val scope: CoroutineScope, private val send: (T) -> Unit) {
    private val throttle = CommandThrottle<T>(SendIntervalMs) { SystemClock.uptimeMillis() }
    private var timer: Job? = null

    fun offer(value: T) {
        throttle.offer(value)?.let(send)
        if (timer?.isActive == true) return
        timer = scope.launch {
            while (true) {
                delay(throttle.delayMs() ?: break)
                throttle.poll()?.let(send)
            }
        }
    }

    fun finish(value: T) {
        timer?.cancel()
        throttle.finish(value)?.let(send)
    }
}

/** Was der Regler gerade steuert: ein Gerät oder alle Lichter eines Raums. */
private data class LevelTarget(
    val ids: List<String>,
    val title: String,
    val icon: Int,
    val tint: Color,
    val isOn: Boolean,
    val level: Int,
    val colorSupport: ColorSupport,
    val color: LightColor?,
    val minKelvin: Int,
    val maxKelvin: Int,
    val lights: List<Device> = emptyList(),
)

private fun deviceTarget(d: Device) = LevelTarget(
    ids = listOf(d.id), title = d.name, icon = d.kind.icon, tint = d.kind.color, isOn = d.isOn, level = d.level,
    colorSupport = if (d.kind == DeviceKind.Light) d.colorSupport else ColorSupport.None,
    color = d.color, minKelvin = d.minKelvin, maxKelvin = d.maxKelvin,
)

private fun roomTarget(home: HomeState, roomId: String, allowed: (String) -> Boolean): LevelTarget? {
    val lights = roomLights(home.devices, roomId, allowed).takeIf { it.isNotEmpty() } ?: return null
    val on = lights.filter { it.isOn }
    return LevelTarget(
        ids = lights.map { it.id }, title = home.roomName(roomId), icon = RoomIcons.of(home.rooms.firstOrNull { it.id == roomId }).icon, tint = DeviceKind.Light.color,
        isOn = on.isNotEmpty(), level = if (on.isEmpty()) 0 else on.sumOf { it.level } / on.size,
        colorSupport = commonColorSupport(lights), color = on.firstOrNull()?.color,
        // Gemeinsamer Bereich aller Lichter, damit kein Licht einen Wert außerhalb seines Bereichs bekommt.
        minKelvin = lights.maxOf { it.minKelvin }, maxKelvin = lights.minOf { it.maxKelvin },
        lights = lights,
    )
}

/**
 * Vollbild-Regler für ein Gerät oder einen Raum ([target] ist eine Entity-ID oder „room:<id>“).
 * Die Anzeige folgt dem Finger sofort; an Home Assistant geht höchstens alle [SendIntervalMs] der neueste Wert
 * und beim Loslassen der Endwert, bei Räumen für alle Lichter in einem Aufruf.
 */
@Composable
fun LevelHost(home: HomeState, target: String, onClose: () -> Unit, onOpenDevice: (String) -> Unit) {
    // Saugroboter haben keinen Regler, sondern ihre eigene Steuerung.
    val isVacuum by remember(home, target) { derivedStateOf { home.device(target)?.kind == DeviceKind.Vacuum } }
    if (isVacuum) return VacuumHost(home, target, onClose)
    val allowed = remember(home) { { id: String -> home.remote == null || EntityAccess.isAllowed(id) } }
    val state by remember(home, target) {
        derivedStateOf {
            if (target.startsWith(RoomEntryPrefix)) roomTarget(home, target.removePrefix(RoomEntryPrefix), allowed)
            else home.device(target)?.let(::deviceTarget)
        }
    }
    val t = state ?: return
    val ids by rememberUpdatedState(t.ids)
    val scope = rememberCoroutineScope()
    val levels = remember(home) { ThrottledSender<Int>(scope) { home.sendLevel(ids, it) } }
    val colors = remember(home) { ThrottledSender<LightColor>(scope) { home.sendColor(ids, it) } }
    val isRoom = target.startsWith(RoomEntryPrefix)
    val context = LocalContext.current
    var palette by remember { mutableStateOf(LightPalette.load(context)) }
    // Einzelne Lichter im Popup: eigene Drossel je Licht, damit sich Raum und Licht nicht gegenseitig verschlucken.
    val lightLevels = remember(home) { mutableMapOf<String, ThrottledSender<Int>>() }
    val lightColors = remember(home) { mutableMapOf<String, ThrottledSender<LightColor>>() }
    fun levelSender(id: String) = lightLevels.getOrPut(id) { ThrottledSender(scope) { home.sendLevel(listOf(id), it) } }
    fun colorSender(id: String) = lightColors.getOrPut(id) { ThrottledSender(scope) { home.sendColor(listOf(id), it) } }
    LevelView(
        target = t,
        palette = palette,
        onPalette = { palette = it; LightPalette.save(context, it) },
        light = LightControls(
            onLevel = { id, v -> home.showLevel(listOf(id), v); levelSender(id).offer(v) },
            onLevelDone = { id, v -> levelSender(id).finish(v) },
            onColor = { id, c -> home.showColor(listOf(id), c); colorSender(id).offer(c) },
            onColorDone = { id, c -> colorSender(id).finish(c) },
        ),
        onLevel = { home.showLevel(ids, it); levels.offer(it) },
        onLevelDone = { levels.finish(it) },
        onColor = { home.showColor(ids, it); colors.offer(it) },
        onColorDone = { colors.finish(it) },
        onToggle = {
            if (!isRoom) home.toggle(ids.single())
            else {
                val next = !roomLightSummary(home.devices, target.removePrefix(RoomEntryPrefix), allowed).anyOn
                scope.launch {
                    try {
                        home.setLights(ids, on = next)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
        },
        onToggleLight = { home.toggle(it) },
        onOpenLight = onOpenDevice,
        onClose = onClose,
    )
}

/** Befehle für einzelne Lichter aus dem Popup, jeweils mit Licht-ID. */
private class LightControls(
    val onLevel: (String, Int) -> Unit,
    val onLevelDone: (String, Int) -> Unit,
    val onColor: (String, LightColor) -> Unit,
    val onColorDone: (String, LightColor) -> Unit,
)

/** Was gerade über dem Regler liegt; [anchor] ist die Stelle, an der es aufgeht (in Koordinaten des Reglers). */
private sealed interface Overlay {
    data class Light(val id: String, val anchor: Rect) : Overlay
    data class Remove(val color: LightColor, val anchor: Rect) : Overlay
    data object Picker : Overlay
}

/** Farben aus der Palette, die diese Lichter können. */
private fun usable(palette: List<LightColor>, support: ColorSupport, minK: Int, maxK: Int) = palette.filter {
    when (it) {
        is LightColor.White -> support.temperature && it.kelvin in minK..maxK
        is LightColor.Hs -> support.colors
    }
}

/**
 * Vollbild-Regler (nach HouseView): Die Fläche füllt sich von unten in der Licht- bzw. Gerätefarbe bis zum
 * aktuellen Wert, in der Mitte Icon und Prozentzahl. Überall auf- und abziehen verstellt den Wert relativ zum
 * Finger; ein Streifen ganz oben und ganz unten setzt direkt 100 % bzw. 0 %. Alle 10 % gibt es einen Klick.
 * Lichter mit Farbe bekommen rechts die Farben aus der [palette] (mit „+“ erweiterbar, Halten entfernt eine)
 * und unten einen Regler von warm nach kalt. Antippen eines einzelnen Lichts öffnet ein kleines Popup dafür.
 */
@Composable
private fun LevelView(
    target: LevelTarget,
    palette: List<LightColor>,
    onPalette: (List<LightColor>) -> Unit,
    light: LightControls,
    onLevel: (Int) -> Unit,
    onLevelDone: (Int) -> Unit,
    onColor: (LightColor) -> Unit,
    onColorDone: (LightColor) -> Unit,
    onToggle: () -> Unit,
    onToggleLight: (String) -> Unit,
    onOpenLight: (String) -> Unit,
    onClose: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val level by rememberUpdatedState(if (target.isOn) target.level else 0)
    val change by rememberUpdatedState(onLevel)
    val done by rememberUpdatedState(onLevelDone)
    // Beim Öffnen steigt die Füllung von unten auf den Wert; danach folgt sie dem Finger mit einer straffen Feder.
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) { fill.animateTo(level / 100f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val color by animateColorAsState(target.color?.toColor() ?: target.tint, tween(220), label = "fill")
    val onDark by animateColorAsState(
        if (level >= 50) HdColors.TextOnLight else Color(0xFF3A4452),
        tween(220),
        label = "ink",
    )
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    fun anchorOf(c: LayoutCoordinates?): Rect? = root?.takeIf { it.isAttached }?.let { r -> c?.takeIf { it.isAttached }?.let { r.localBoundingBoxOf(it) } }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { root = it }
            .drawBehind {
                drawRect(Pale)
                val h = size.height * fill.value
                drawRect(color, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
            }
            .pointerInput(Unit) {
                val band = size.height * 0.06f
                fun set(v: Float) {
                    val next = v.coerceIn(0f, 100f)
                    if ((next / 10).toInt() != (dragValue / 10).toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dragValue = next
                    change(next.roundToInt())
                }
                detectVerticalDragGestures(
                    onDragStart = { dragValue = level.toFloat() },
                    onDragEnd = { done(dragValue.roundToInt()) },
                    onDragCancel = { done(dragValue.roundToInt()) },
                    onVerticalDrag = { pointer, dy ->
                        pointer.consume()
                        when {
                            pointer.position.y < band -> set(100f)
                            pointer.position.y > size.height - band -> set(0f)
                            else -> set(dragValue - dy / size.height * 100f * 1.2f)
                        }
                    },
                )
            }
            // Tippen auf die Fläche tut nichts, damit es nicht an die Faces darunter geht.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(target.icon), null, tint = onDark, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                if (level == 0) "Aus" else "$level %",
                style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
                fontFamily = InterDisplay,
                fontWeight = FontWeight.Bold,
                fontSize = 120.sp,
                lineHeight = 124.sp,
                color = onDark,
            )
            Text(target.title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = onDark)
            if (target.lights.isNotEmpty()) {
                val on = target.lights.count { it.isOn }
                Text("$on von ${target.lights.size} ${if (target.lights.size == 1) "Licht" else "Lichtern"} an", fontSize = 19.sp, color = onDark.copy(alpha = 0.75f))
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundKey(R.drawable.ic_close, "Schließen", onClose)
            Spacer(Modifier.weight(1f))
            PowerPill(target.isOn, onToggle)
        }
        if (target.colorSupport.temperature) {
            // Spalten von rechts nach links: Mit vielen eigenen Farben füllt sich die Seite nach und nach.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowColumn(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(start = 28.dp, top = 112.dp, bottom = if (target.lights.size > 1) 196.dp else 128.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    usable(palette, target.colorSupport, target.minKelvin, target.maxKelvin).forEach { c ->
                        var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        PresetDot(
                            c.toColor(),
                            selected = LightPalette.matches(target.color, c),
                            modifier = Modifier.onGloballyPositioned { coords = it },
                            onLongClick = { anchorOf(coords)?.let { overlay = Overlay.Remove(c, it) } },
                        ) { onColor(c); onColorDone(c) }
                    }
                    AddDot { overlay = Overlay.Picker }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (target.lights.size > 1) {
                // Einzelne Lichter des Raums: Antippen öffnet das Popup, Halten den Vollbild-Regler nur für dieses Licht.
                Text(
                    "Ziehen steuert alle ${target.lights.size} Lichter · Tippen auf ein Licht steuert nur dieses",
                    fontSize = 14.sp, color = onDark.copy(alpha = 0.6f),
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(target.lights, key = { it.id }) { d ->
                        var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        LightChip(
                            d,
                            open = (overlay as? Overlay.Light)?.id == d.id,
                            modifier = Modifier
                                .onGloballyPositioned { coords = it }
                                .pressable(pressedScale = 0.93f, onLongClick = { onOpenLight(d.id) }) {
                                    anchorOf(coords)?.let { overlay = Overlay.Light(d.id, it) }
                                },
                        )
                    }
                }
            }
            if (target.colorSupport.temperature) {
                TemperatureSlider(
                    kelvin = (target.color as? LightColor.White)?.kelvin,
                    min = target.minKelvin, max = target.maxKelvin,
                    onChange = { onColor(LightColor.White(it)) }, onDone = { onColorDone(LightColor.White(it)) },
                )
            }
        }

        val shown = overlay
        if (shown != null) {
            // Abdunkeln; Tippen daneben schließt, Ziehen geht nicht an den Regler darunter.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (shown is Overlay.Picker) 0.28f else 0.12f))
                    .pointerInput(Unit) { detectVerticalDragGestures { p, _ -> p.consume() } }
                    .pointerInput(Unit) { detectTapGestures { overlay = null } },
            )
            when (shown) {
                is Overlay.Light -> {
                    val d = target.lights.firstOrNull { it.id == shown.id }
                    if (d == null) overlay = null
                    else AnchoredCard(shown.anchor, Placement.Above) {
                        LightCard(
                            d, palette, light,
                            onToggle = { onToggleLight(d.id) },
                            onMore = { overlay = null; onOpenLight(d.id) },
                        )
                    }
                }
                is Overlay.Remove -> AnchoredCard(shown.anchor, Placement.Left) {
                    RemoveCard(shown.color) {
                        val i = palette.indexOf(shown.color)
                        if (i >= 0) onPalette(palette.toMutableList().apply { removeAt(i) })
                        overlay = null
                    }
                }
                Overlay.Picker -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PickerCard(
                        target,
                        onPreview = onColor,
                        onCancel = { overlay = null },
                        onAdd = { c ->
                            onColorDone(c)
                            onPalette(palette + c)
                            overlay = null
                        },
                    )
                }
            }
        }
    }
}

private val Ink = Color(0xFF1D1D21)
private val CardShape = SquircleShape(30.dp)

/** Ein Licht des Raums: leuchtender Punkt in seiner Farbe, Name, Helligkeit und Farbname; aus ist es blass. */
@Composable
private fun LightChip(d: Device, open: Boolean, modifier: Modifier) {
    val on = d.isOn
    val glow = d.color?.toColor() ?: DeviceKind.Light.color
    val status = if (!on) "Aus" else listOfNotNull("${d.level} %", d.color?.let { NamedColor.closest(it)?.label }).joinToString(" · ")
    Row(
        modifier
            .clip(CircleShape)
            .background(if (on) Color.White.copy(alpha = 0.95f) else Color.Black.copy(alpha = 0.08f))
            .border(2.dp, if (open) Ink else Color.Transparent, CircleShape)
            .padding(start = 10.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .then(if (on) Modifier.shadow(10.dp, CircleShape, ambientColor = glow, spotColor = glow) else Modifier)
                .background(if (on) glow else Color.Transparent, CircleShape)
                .border(1.5.dp, Ink.copy(alpha = if (on) 0.12f else 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(d.kind.icon), null, tint = Ink.copy(alpha = if (on) 0.85f else 0.35f), modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(d.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink.copy(alpha = if (on) 1f else 0.55f))
            Text(status, fontSize = 13.sp, maxLines = 1, color = Ink.copy(alpha = if (on) 0.6f else 0.4f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
        }
    }
}

/** Ein/Aus mit Beschriftung und Schalter-Symbol. */
@Composable
private fun PowerPill(on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(60.dp)
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .background(if (on) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.85f), CircleShape)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_power_switch), contentDescription = null, tint = Ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (on) "Ausschalten" else "Einschalten", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink)
    }
}

@Composable
private fun PresetDot(
    color: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .pressable(pressedScale = 0.85f, onLongClick = onLongClick, onClick = onClick)
            .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)
            .padding(size * 0.115f)
            .clip(CircleShape)
            .background(color),
    )
}

/** „+“ am Ende der Farben: öffnet das Farbrad. */
@Composable
private fun AddDot(onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .pressable(pressedScale = 0.85f, onClick = onClick)
            .padding(6.dp)
            .background(Color.White.copy(alpha = 0.55f), CircleShape)
            .border(1.5.dp, Ink.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = "Farbe hinzufügen", tint = Ink, modifier = Modifier.size(22.dp))
    }
}

private enum class Placement { Above, Left }

/**
 * Legt [content] an [anchor]: darüber (mittig, wie ein Apple-Popover) oder links daneben, immer ganz im Bild.
 * Geht mit einer kleinen Feder vom Anker aus auf.
 */
@Composable
private fun AnchoredCard(anchor: Rect, placement: Placement, content: @Composable () -> Unit) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
    val gap = with(LocalDensity.current) { 14.dp.toPx() }
    val edge = with(LocalDensity.current) { 16.dp.toPx() }
    Layout(
        content = {
            Box(
                Modifier.graphicsLayer {
                    val s = 0.82f + 0.18f * appear.value
                    scaleX = s
                    scaleY = s
                    alpha = appear.value.coerceIn(0f, 1f)
                    transformOrigin = if (placement == Placement.Above) TransformOrigin(0.5f, 1f) else TransformOrigin(1f, 0.5f)
                },
            ) { content() }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val p = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val (x, y) = when (placement) {
                Placement.Above -> anchor.center.x - p.width / 2f to anchor.top - gap - p.height
                Placement.Left -> anchor.left - gap - p.width to anchor.center.y - p.height / 2f
            }
            p.place(
                x.coerceIn(edge, (constraints.maxWidth - p.width - edge).coerceAtLeast(edge)).roundToInt(),
                y.coerceIn(edge, (constraints.maxHeight - p.height - edge).coerceAtLeast(edge)).roundToInt(),
            )
        }
    }
}

/** Karte mit weißem Glas-Look und weichem Schatten. */
private fun Modifier.card(width: Dp) = this
    .width(width)
    .shadow(24.dp, CardShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
    .background(Color.White.copy(alpha = 0.97f), CardShape)
    .clip(CardShape)
    // Tippen in der Karte schließt sie nicht.
    .pointerInput(Unit) { detectTapGestures { } }

/** Popup für ein einzelnes Licht: Schalter, Helligkeit, Farben. */
@Composable
private fun LightCard(d: Device, palette: List<LightColor>, light: LightControls, onToggle: () -> Unit, onMore: () -> Unit) {
    val tint = if (d.isOn) d.color?.toColor() ?: DeviceKind.Light.color else Color(0xFFE6E8EC)
    Column(Modifier.card(360.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(d.kind.icon), null, tint = Ink, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (d.isOn) "${d.level} %" else "Aus", fontSize = 15.sp, color = Ink.copy(alpha = 0.55f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
            }
            Spacer(Modifier.width(12.dp))
            Toggle(d.isOn, onToggle)
        }
        BrightnessBar(
            level = if (d.isOn) d.level else 0,
            color = d.color?.toColor() ?: DeviceKind.Light.color,
            onChange = { light.onLevel(d.id, it) },
            onDone = { light.onLevelDone(d.id, it) },
        )
        val colors = usable(palette, d.colorSupport, d.minKelvin, d.maxKelvin)
        if (colors.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                colors.forEach { c ->
                    PresetDot(c.toColor(), selected = d.isOn && LightPalette.matches(d.color, c), size = 44.dp) {
                        light.onColor(d.id, c); light.onColorDone(d.id, c)
                    }
                }
            }
        }
        Text(
            "Mehr Einstellungen",
            Modifier.pressable(pressedScale = 0.95f, onClick = onMore).padding(vertical = 4.dp),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0A84FF),
        )
    }
}

/** Schalter im iOS-Stil. */
@Composable
private fun Toggle(on: Boolean, onClick: () -> Unit) {
    val pos by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "toggle")
    val track by animateColorAsState(if (on) Color(0xFF34C759) else Color(0xFFE3E4E8), tween(180), label = "track")
    Box(
        Modifier
            .size(width = 60.dp, height = 36.dp)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .background(track, CircleShape)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = 24.dp * pos)
                .size(30.dp)
                .shadow(3.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/** Waagrechter Helligkeitsregler: Tippen oder Ziehen setzt den Wert, die Füllung zeigt ihn. */
@Composable
private fun BrightnessBar(level: Int, color: Color, onChange: (Int) -> Unit, onDone: (Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val haptic = LocalHapticFeedback.current
    var shown by remember { mutableFloatStateOf(level.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(level) { if (!dragging) shown = level.toFloat() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(SquircleShape(16.dp))
            .background(Color(0xFFEDEEF1))
            .pointerInput(Unit) {
                fun at(x: Float) = (x / size.width * 100f).coerceIn(0f, 100f)
                detectTapGestures { o -> shown = at(o.x); shown.roundToInt().let { change(it); done(it) } }
            }
            .pointerInput(Unit) {
                fun at(x: Float) = (x / size.width * 100f).coerceIn(0f, 100f)
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; done(shown.roundToInt()) },
                    onDragCancel = { dragging = false; done(shown.roundToInt()) },
                ) { p, _ ->
                    p.consume()
                    val next = at(p.position.x)
                    if ((next / 10).toInt() != (shown / 10).toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    shown = next
                    change(next.roundToInt())
                }
            }
            .drawBehind { drawRect(color, size = Size(size.width * shown / 100f, size.height)) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            if (shown.roundToInt() == 0) "Aus" else "${shown.roundToInt()} %",
            Modifier.padding(start = 16.dp),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink, style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

/** Kleines Menü neben einer Farbe nach langem Drücken. */
@Composable
private fun RemoveCard(color: LightColor, onRemove: () -> Unit) {
    Row(
        Modifier.card(220.dp).pressable(pressedScale = 0.96f, onClick = onRemove).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).background(color.toColor(), CircleShape))
        Spacer(Modifier.width(12.dp))
        Text("Farbe entfernen", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF3B30))
    }
}

/**
 * Neue Farbe wählen: Farbrad (Farbton rundherum, Sättigung nach außen) oder, wenn die Lichter nur Weiß können,
 * ein Weißton-Regler. Die Lichter zeigen die Farbe schon beim Ziehen; „Hinzufügen“ legt sie in die Palette.
 */
@Composable
private fun PickerCard(target: LevelTarget, onPreview: (LightColor) -> Unit, onCancel: () -> Unit, onAdd: (LightColor) -> Unit) {
    var picked by remember {
        mutableStateOf<LightColor>(
            target.color ?: if (target.colorSupport.colors) LightColor.Hs(200f, 70f) else LightColor.White((target.minKelvin + target.maxKelvin) / 2),
        )
    }
    Column(
        Modifier.card(420.dp).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Neue Farbe", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        // Farblichter können beides; reine Weißlichter nur Weißtöne.
        var white by remember { mutableStateOf(!target.colorSupport.colors || picked is LightColor.White) }
        if (target.colorSupport.colors) {
            Segmented(listOf("Farbe", "Weiß"), if (white) 1 else 0) { i ->
                white = i == 1
                picked = if (white) LightColor.White((target.minKelvin + target.maxKelvin) / 2) else LightColor.Hs(200f, 70f)
                onPreview(picked)
            }
        }
        if (!white) {
            ColorWheel(picked as? LightColor.Hs) { picked = it; onPreview(it) }
        } else {
            TemperatureSlider(
                kelvin = (picked as? LightColor.White)?.kelvin,
                min = target.minKelvin, max = target.maxKelvin,
                onChange = { picked = LightColor.White(it); onPreview(picked) }, onDone = { },
                width = 360.dp,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(picked.toColor(), CircleShape).border(1.dp, Ink.copy(alpha = 0.1f), CircleShape))
            Spacer(Modifier.weight(1f))
            Text(
                "Abbrechen",
                Modifier.pressable(pressedScale = 0.95f, onClick = onCancel).padding(horizontal = 16.dp, vertical = 12.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.6f),
            )
            Text(
                "Hinzufügen",
                Modifier
                    .pressable(pressedScale = 0.95f) { onAdd(picked) }
                    .background(Color(0xFF0A84FF), CircleShape)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
        }
    }
}

/** Umschalter im iOS-Stil mit gleitender Markierung. */
@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val pos by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "segment")
    BoxWithConstraints(
        Modifier
            .width(260.dp)
            .height(40.dp)
            .background(Color(0xFFEDEEF1), CircleShape)
            .padding(3.dp),
    ) {
        val w = maxWidth / labels.size
        Box(
            Modifier
                .offset(x = w * pos)
                .width(w)
                .fillMaxHeight()
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().pressable(pressedScale = 0.96f) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                }
            }
        }
    }
}

/** Farbrad: Winkel = Farbton (0° rechts, im Uhrzeigersinn wie Home Assistant), Abstand zur Mitte = Sättigung. */
@Composable
private fun ColorWheel(color: LightColor.Hs?, onChange: (LightColor.Hs) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val hues = remember { (0..360 step 30).map { Color.hsv(it.toFloat() % 360f, 1f, 1f) } }
    fun pick(o: Offset, size: IntSize): LightColor.Hs {
        val r = minOf(size.width, size.height) / 2f
        val dx = o.x - size.width / 2f
        val dy = o.y - size.height / 2f
        val hue = ((Math.toDegrees(atan2(dy, dx).toDouble()) + 360.0) % 360.0).toFloat()
        val sat = (hypot(dx, dy) / r * 100f).coerceIn(0f, 100f)
        return LightColor.Hs(hue, sat)
    }
    Box(
        Modifier
            .size(300.dp)
            .pointerInput(Unit) { detectTapGestures { change(pick(it, size)) } }
            .pointerInput(Unit) { detectDragGestures { p, _ -> p.consume(); change(pick(p.position, size)) } }
            .drawBehind {
                val r = size.minDimension / 2f
                drawCircle(Brush.sweepGradient(hues, center), r)
                drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r), r)
                if (color != null) {
                    val a = Math.toRadians(color.hue.toDouble())
                    val d = r * (color.saturation / 100f)
                    val p = Offset(center.x + (cos(a) * d).toFloat(), center.y + (sin(a) * d).toFloat())
                    drawCircle(Color.Black.copy(alpha = 0.18f), 22.dp.toPx(), p)
                    drawCircle(Color.White, 20.dp.toPx(), p)
                    drawCircle(Color.hsv(color.hue, color.saturation / 100f, 1f), 15.dp.toPx(), p)
                }
            },
    )
}

/** Weißton von warm (links) bis kalt (rechts); Tippen oder Ziehen setzt ihn. */
@Composable
private fun TemperatureSlider(kelvin: Int?, min: Int, max: Int, onChange: (Int) -> Unit, onDone: (Int) -> Unit, width: Dp = 460.dp) {
    val range = (max - min).coerceAtLeast(1)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var pos by remember { mutableFloatStateOf(-1f) }
    BoxWithConstraints(
        Modifier
            .width(width)
            .height(48.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(Warm, Cold)))
            .pointerInput(min, max) {
                fun at(x: Float) = (min + (x / size.width).coerceIn(0f, 1f) * range).roundToInt()
                detectTapGestures { o -> pos = o.x / size.width; at(o.x).let { change(it); done(it) } }
            }
            .pointerInput(min, max) {
                fun at(x: Float) = (min + (x / size.width).coerceIn(0f, 1f) * range).roundToInt()
                var last = min
                detectHorizontalDragGestures(
                    onDragEnd = { done(last) },
                    onDragCancel = { done(last) },
                ) { pointer, _ ->
                    pointer.consume()
                    pos = (pointer.position.x / size.width).coerceIn(0f, 1f)
                    last = at(pointer.position.x)
                    change(last)
                }
            },
    ) {
        val fraction = kelvin?.let { ((it - min).toFloat() / range).coerceIn(0f, 1f) } ?: pos.takeIf { it >= 0f }
        if (fraction != null) {
            Box(
                Modifier
                    .offset(x = (maxWidth - 40.dp) * fraction + 4.dp, y = 4.dp)
                    .size(40.dp)
                    .border(3.dp, Color.White, CircleShape),
            )
        }
    }
}

/** Anzeigefarbe einer Lichtfarbe. */
private fun LightColor.toColor(): Color = when (this) {
    is LightColor.Hs -> Color.hsv(hue.coerceIn(0f, 360f), (saturation / 100f).coerceIn(0f, 1f), 1f)
    is LightColor.White -> lerp(Warm, Cold, ((kelvin - 2700) / 3800f).coerceIn(0f, 1f))
}

@Composable
private fun RoundKey(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .background(Color.Black.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = Ink, modifier = Modifier.size(28.dp))
    }
}
