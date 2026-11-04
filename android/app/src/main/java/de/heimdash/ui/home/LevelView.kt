package de.heimdash.ui.home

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

private val Pale = Color(0xFFDCE3EB)
private val Warm = Color(0xFFFFB46B)
private val Cold = Color(0xFFD6E6FF)

/** Höchstens so oft geht beim Ziehen ein Befehl an Home Assistant; dazwischen zählt nur der neueste Wert. */
private const val SendIntervalMs = 200L

/** Voreinstellungen wie in Apples Home-App: drei Weißtöne und sieben Farben. */
private val WhitePresets = listOf(2700, 4000, 6000)
private val ColorPresets = listOf(0f, 30f, 50f, 120f, 200f, 260f, 310f).map { LightColor.Hs(it, if (it == 50f) 70f else 85f) }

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
    LevelView(
        target = t,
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

/**
 * Vollbild-Regler (nach HouseView): Die Fläche füllt sich von unten in der Licht- bzw. Gerätefarbe bis zum
 * aktuellen Wert, in der Mitte Icon und Prozentzahl. Überall auf- und abziehen verstellt den Wert relativ zum
 * Finger; ein Streifen ganz oben und ganz unten setzt direkt 100 % bzw. 0 %. Alle 10 % gibt es einen Klick.
 * Lichter mit Farbe bekommen rechts Voreinstellungen und unten einen Regler von warm nach kalt.
 */
@Composable
private fun LevelView(
    target: LevelTarget,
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

    Box(
        Modifier
            .fillMaxSize()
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
                style = TextStyle(fontFeatureSettings = "tnum"),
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
            Column(
                Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WhitePresets.filter { it in target.minKelvin..target.maxKelvin }.forEach { k ->
                    val c = LightColor.White(k)
                    PresetDot(c.toColor(), selected = (target.color as? LightColor.White)?.kelvin?.let { kotlin.math.abs(it - k) < 150 } == true) { onColor(c); onColorDone(c) }
                }
                if (target.colorSupport.colors) ColorPresets.forEach { c ->
                    PresetDot(c.toColor(), selected = (target.color as? LightColor.Hs)?.let { kotlin.math.abs(it.hue - c.hue) < 8 && it.saturation > 40 } == true) { onColor(c); onColorDone(c) }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (target.lights.size > 1) {
                // Einzelne Lichter des Raums: Antippen schaltet, Halten öffnet den Regler nur für dieses Licht.
                LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(target.lights, key = { it.id }) { d ->
                        Text(
                            d.name,
                            Modifier
                                .pressable(pressedScale = 0.93f, onLongClick = { onOpenLight(d.id) }) { onToggleLight(d.id) }
                                .clip(CircleShape)
                                .background(if (d.isOn) Color.White else Color.Black.copy(alpha = 0.12f))
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = Color(0xFF1D1D21),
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
    }
}

/** Ein/Aus mit Beschriftung statt eines einzelnen Symbols. */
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
        Icon(painterResource(R.drawable.ic_power), contentDescription = null, tint = Color(0xFF1D1D21), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (on) "Ausschalten" else "Einschalten", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1D1D21))
    }
}

@Composable
private fun PresetDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .pressable(pressedScale = 0.85f, onClick = onClick)
            .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/** Weißton von warm (links) bis kalt (rechts); Tippen oder Ziehen setzt ihn. */
@Composable
private fun TemperatureSlider(kelvin: Int?, min: Int, max: Int, onChange: (Int) -> Unit, onDone: (Int) -> Unit) {
    val range = (max - min).coerceAtLeast(1)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var pos by remember { mutableFloatStateOf(-1f) }
    BoxWithConstraints(
        Modifier
            .width(460.dp)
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
        Icon(painterResource(icon), contentDescription = label, tint = Color(0xFF1D1D21), modifier = Modifier.size(28.dp))
    }
}
