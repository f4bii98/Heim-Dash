package de.heimdash.ui.home

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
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
import de.heimdash.data.LightPalette
import de.heimdash.data.NamedColor
import de.heimdash.data.RoomEntryPrefix
import de.heimdash.data.RoomIcons
import de.heimdash.data.commonColorSupport
import de.heimdash.data.roomLightSummary
import de.heimdash.data.roomLights
import de.heimdash.ui.components.SquircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val isLight: Boolean,
    val lights: List<Device> = emptyList(),
)

private fun deviceTarget(d: Device) = LevelTarget(
    ids = listOf(d.id), title = d.name, icon = d.kind.icon, tint = d.kind.color, isOn = d.isOn, level = d.level,
    colorSupport = if (d.kind == DeviceKind.Light) d.colorSupport else ColorSupport.None,
    color = d.color, minKelvin = d.minKelvin, maxKelvin = d.maxKelvin, isLight = d.kind == DeviceKind.Light,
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
        isLight = true, lights = lights,
    )
}

/**
 * Vollbild für ein Gerät oder einen Raum ([target] ist eine Entity-ID oder „room:<id>“): Regler für Licht und
 * Rollladen, eigene Steuerung für Saugroboter und Alarmanlage. Die Anzeige folgt dem Finger sofort; an Home
 * Assistant geht höchstens alle [SendIntervalMs] der neueste Wert und beim Loslassen der Endwert, bei Räumen für
 * alle Lichter in einem Aufruf.
 */
@Composable
fun LevelHost(home: HomeState, target: String, onClose: () -> Unit, onOpenDevice: (String) -> Unit) {
    val kind by remember(home, target) { derivedStateOf { home.device(target)?.kind } }
    if (kind == DeviceKind.Vacuum) return VacuumHost(home, target, onClose)
    if (kind == DeviceKind.Alarm) return AlarmHost(home, target, onClose)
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
        onUsed = { c -> LightPalette.used(palette, c).takeIf { it != palette }?.let { palette = it; LightPalette.save(context, it) } },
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

/** Welche Farbebene über dem Regler liegt: die Vorgaben („Blume“) oder das Farbfeld. */
private enum class ColorStage { Flower, Field }

private val Ink = Color(0xFF1D1D21)
private val CardShape = SquircleShape(30.dp)
internal val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Farbtöne rundherum für Farbrad, Farbfeld und den Regenbogenring; 0° rechts, im Uhrzeigersinn wie Home Assistant. */
private val Hues = (0..360 step 30).map { Color.hsv(it.toFloat() % 360f, 1f, 1f) }

/**
 * Vollbild-Regler nach HomeView: Oben X, Name und Uhrzeit. Die Fläche füllt sich von unten in der Licht- bzw.
 * Gerätefarbe bis zum Wert, in der Mitte das Symbol und riesig die Prozentzahl mit kleinem grauem „%“. Überall
 * auf- und abziehen verstellt den Wert relativ zum Finger; ein Streifen ganz oben und ganz unten setzt direkt 100 %
 * bzw. 0 %, alle 10 % gibt es einen Klick. Unten links schaltet ein runder Knopf ein und aus, unten rechts öffnet
 * der Farbknopf (aktuelle Farbe im Regenbogenring) die Farbvorgaben – nur bei Lichtern, die Farbe oder Weißtöne
 * können. Bei Räumen liegen unten die einzelnen Lichter; Antippen öffnet ein kleines Popup für eines.
 */
@Composable
private fun LevelView(
    target: LevelTarget,
    palette: List<LightColor>,
    onUsed: (LightColor) -> Unit,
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
    val lightColor = target.color?.toColor() ?: target.tint
    val color by animateColorAsState(lightColor, tween(220), label = "fill")
    val ink = Ink
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var popup by remember { mutableStateOf<Pair<String, Rect>?>(null) }
    var stage by remember { mutableStateOf<ColorStage?>(null) }
    fun anchorOf(c: LayoutCoordinates?): Rect? = root?.takeIf { it.isAttached }?.let { r -> c?.takeIf { it.isAttached }?.let { r.localBoundingBoxOf(it) } }
    val canColor = target.isLight && target.colorSupport.temperature
    // 16:10 quer: Zahl links, Farbvorgaben rechts daneben statt hinter dem Farbknopf.
    var wide by remember { mutableStateOf(false) }
    val side = wide && canColor

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { root = it; wide = it.size.width > it.size.height * 1.25f }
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
        Box(
            Modifier.align(if (side) Alignment.CenterStart else Alignment.Center).fillMaxHeight().fillMaxWidth(if (side) 0.56f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(target.icon), null, tint = ink, modifier = Modifier.size(88.dp))
                BigValue(level, ink)
                if (target.lights.isNotEmpty()) {
                    val on = target.lights.count { it.isOn }
                    Text(pluralStringResource(R.plurals.home_n_of_lights_on, target.lights.size, on, target.lights.size), fontSize = 19.sp, color = ink.copy(alpha = 0.6f))
                }
            }
        }
        if (side) {
            val presets = remember(palette, target.colorSupport, target.minKelvin, target.maxKelvin) {
                LightPalette.flower(palette, target.color, target.colorSupport, target.minKelvin, target.maxKelvin)
            }
            FlowerRing(
                presets,
                selected = { target.isOn && LightPalette.matches(target.color, it) },
                onPick = { onColor(it); onColorDone(it) },
                onWheel = { stage = ColorStage.Field },
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.44f).padding(top = 110.dp, bottom = 130.dp, end = 32.dp),
            )
        }
        TopBar(target.title, ink) { RoundKey(R.drawable.ic_close, stringResource(R.string.home_close), ink, onClose) }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(28.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            PowerKey(target.isOn, if (target.isLight) R.drawable.ic_wb_sunny else R.drawable.ic_power_switch, ink, onToggle)
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                if (target.lights.size > 1) {
                    // Einzelne Lichter des Raums: Antippen öffnet das Popup, Halten den Vollbild-Regler nur für dieses Licht.
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(target.lights, key = { it.id }) { d ->
                            var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            LightChip(
                                d,
                                open = popup?.first == d.id,
                                modifier = Modifier
                                    .onGloballyPositioned { coords = it }
                                    .pressable(pressedScale = 0.93f, onLongClick = { onOpenLight(d.id) }) {
                                        anchorOf(coords)?.let { popup = d.id to it }
                                    },
                            )
                        }
                    }
                }
            }
            if (canColor && !side) ColorKey(if (target.isOn) lightColor else Color(0xFFB9C0C8)) { stage = ColorStage.Flower }
        }

        popup?.let { (id, anchor) ->
            // Abdunkeln; Tippen daneben schließt, Ziehen geht nicht an den Regler darunter.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.12f))
                    .pointerInput(Unit) { detectVerticalDragGestures { p, _ -> p.consume() } }
                    .pointerInput(Unit) { detectTapGestures { popup = null } },
            )
            val d = target.lights.firstOrNull { it.id == id }
            if (d == null) popup = null
            else AnchoredCard(anchor) {
                LightCard(d, palette, light, onToggle = { onToggleLight(d.id) }, onMore = { popup = null; onOpenLight(d.id) })
            }
        }

        AnimatedVisibility(stage == ColorStage.Flower, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            FlowerView(
                target, palette,
                onPick = { onColor(it); onColorDone(it) },
                onWheel = { stage = ColorStage.Field },
                onBack = { stage = null },
            )
        }
        AnimatedVisibility(
            stage == ColorStage.Field,
            enter = fadeIn(tween(200)) + scaleIn(tween(260), initialScale = 0.92f),
            exit = fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 0.96f),
        ) {
            ColorField(
                target,
                onChange = onColor,
                onRelease = onColorDone,
                onCancel = { original ->
                    original?.let { onColor(it); onColorDone(it) }
                    stage = if (side) null else ColorStage.Flower
                },
                onConfirm = { c -> onColorDone(c); onUsed(c); stage = null },
                // Einmal beim Öffnen, damit die Vorgaben beim Ziehen nicht umsortiert werden.
                presets = remember { if (side) LightPalette.flower(palette, target.color, target.colorSupport, target.minKelvin, target.maxKelvin) else null },
            )
        }
        if (stage != null) BackHandler { stage = if (stage == ColorStage.Field && !side) ColorStage.Flower else null }
    }
}

/** Kopfzeile aller Geräte-Vollbilder: links ein Knopf, mittig der Name, rechts die Uhrzeit. */
@Composable
internal fun TopBar(title: String?, ink: Color, leading: @Composable () -> Unit) {
    val now by rememberNow()
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Box(Modifier.align(Alignment.CenterStart)) { leading() }
        if (title != null) {
            Text(
                displayName(title),
                Modifier.align(Alignment.Center).padding(horizontal = 96.dp),
                fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            now.format(ClockFormat),
            Modifier.align(Alignment.CenterEnd),
            fontSize = 22.sp, fontWeight = FontWeight.Medium, color = ink,
            style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

/** Riesige Zahl mit kleinem grauem „%“ daneben, auf der Grundlinie; aus ist es „Aus“. */
@Composable
private fun BigValue(level: Int, ink: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            if (level == 0) stringResource(R.string.home_off) else "$level",
            Modifier.alignByBaseline(),
            style = TextStyle(fontFamily = InterDisplay, fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            fontSize = 168.sp,
            lineHeight = 172.sp,
            color = ink,
        )
        if (level > 0) {
            Text(
                "%",
                Modifier.alignByBaseline().padding(start = 6.dp),
                style = TextStyle(fontFamily = InterDisplay),
                fontWeight = FontWeight.Normal,
                fontSize = 64.sp,
                color = ink.copy(alpha = 0.42f),
            )
        }
    }
}

/** Runder Knopf unten links: schaltet ein und aus; an ist er hell, aus kaum sichtbar. */
@Composable
private fun PowerKey(on: Boolean, icon: Int, ink: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Color.White.copy(alpha = 0.32f) else Color.Black.copy(alpha = 0.07f), tween(200), label = "power")
    Box(
        Modifier
            .size(76.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .background(bg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = if (on) stringResource(R.string.home_turn_off) else stringResource(R.string.home_turn_on), tint = ink.copy(alpha = if (on) 0.85f else 0.6f), modifier = Modifier.size(32.dp))
    }
}

/** Runder Farbknopf unten rechts: aktuelle Farbe, darum ein weißer und ein Regenbogenring. */
@Composable
private fun ColorKey(color: Color, onClick: () -> Unit) {
    val shown by animateColorAsState(color, tween(220), label = "colorKey")
    Box(
        Modifier
            .size(76.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = AppText.get(R.string.home_pick_color) }
            .drawBehind {
                val ring = 4.dp.toPx()
                drawCircle(Brush.sweepGradient(Hues, center), size.minDimension / 2f - ring / 2f, style = Stroke(ring))
                drawCircle(Color.White, size.minDimension / 2f - ring - 1.5.dp.toPx(), style = Stroke(2.dp.toPx()))
                drawCircle(shown, size.minDimension / 2f - ring - 4.dp.toPx())
            },
    )
}

/**
 * Farbvorgaben als „Blume“ auf schwarzem Grund: sechs große Kreise im Sechseck, oben beginnend die Vorgaben aus
 * [LightPalette.flower], unten das Farbrad, das zum Farbfeld führt. Die gewählte Vorgabe trägt einen Doppelring.
 * Beim Öffnen gleiten die Kreise aus der Mitte auf ihre Plätze.
 */
@Composable
private fun FlowerView(target: LevelTarget, palette: List<LightColor>, onPick: (LightColor) -> Unit, onWheel: () -> Unit, onBack: () -> Unit) {
    val presets = remember(palette, target.colorSupport, target.minKelvin, target.maxKelvin) {
        // Die aktuelle Farbe nur beim Öffnen einbeziehen, damit die Kreise beim Antippen nicht springen.
        LightPalette.flower(palette, target.color, target.colorSupport, target.minKelvin, target.maxKelvin)
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0D))
            // Nichts geht an den Regler darunter.
            .pointerInput(Unit) { detectVerticalDragGestures { p, _ -> p.consume() } }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Layout(
            content = {
                // Plätze im Uhrzeigersinn ab oben; der untere (Index 3) ist das Farbrad.
                val slots = presets.take(5).let { it.take(3) + listOf(null) + it.drop(3) }
                slots.forEach { c ->
                    if (c == null) WheelDot(onWheel)
                    else FlowerDot(c.toColor(), selected = target.isOn && LightPalette.matches(target.color, c)) { onPick(c) }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val d = (minOf(constraints.maxWidth, constraints.maxHeight) * 0.25f).roundToInt()
            val ring = d * 1.08f
            val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(d, d)) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                val cx = constraints.maxWidth / 2f
                val cy = constraints.maxHeight / 2f + d * 0.08f
                placeables.forEachIndexed { i, p ->
                    val a = Math.toRadians(-90.0 + 60.0 * i)
                    val k = appear.value
                    p.placeWithLayer(
                        (cx + cos(a).toFloat() * ring * k - d / 2f).roundToInt(),
                        (cy + sin(a).toFloat() * ring * k - d / 2f).roundToInt(),
                    ) {
                        val s = 0.6f + 0.4f * k
                        scaleX = s
                        scaleY = s
                        alpha = k.coerceIn(0f, 1f)
                    }
                }
            }
        }
        TopBar(null, Color.White) { RoundKey(R.drawable.ic_chevron_left, stringResource(R.string.home_back), Color.White, onBack, Color.White.copy(alpha = 0.14f)) }
    }
}

/** Kleine Farbblume auf der Reglerfläche (breites Format): Vorgaben im Sechseck, unten das Farbrad. */
@Composable
private fun FlowerRing(
    presets: List<LightColor>,
    selected: (LightColor) -> Boolean,
    onPick: (LightColor) -> Unit,
    onWheel: () -> Unit,
    modifier: Modifier,
) {
    Layout(
        content = {
            val slots = presets.take(5).let { it.take(3) + listOf(null) + it.drop(3) }
            slots.forEach { c ->
                if (c == null) WheelDot(onWheel)
                else FlowerDot(c.toColor(), selected = selected(c)) { onPick(c) }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val d = (minOf(constraints.maxWidth, constraints.maxHeight) * 0.3f).roundToInt()
        val ring = d * 1.06f
        val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(d, d)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, p ->
                val a = Math.toRadians(-90.0 + 60.0 * i)
                p.place(
                    (constraints.maxWidth / 2f + cos(a).toFloat() * ring - d / 2f).roundToInt(),
                    (constraints.maxHeight / 2f + sin(a).toFloat() * ring - d / 2f).roundToInt(),
                )
            }
        }
    }
}

@Composable
private fun FlowerDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    val ring by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "ring")
    Box(
        Modifier
            .fillMaxSize()
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = AppText.get(R.string.home_color_preset); this.selected = selected }
            .drawBehind {
                val r = size.minDimension / 2f
                if (ring > 0f) drawCircle(color, r - 2.dp.toPx(), style = Stroke(3.dp.toPx()), alpha = ring)
                // Gewählt: die Fläche rückt nach innen, dazwischen entsteht der schwarze Spalt des Doppelrings.
                drawCircle(color, r - 11.dp.toPx() * ring)
            },
    )
}

/** Der Farbrad-Kreis der Blume: führt ins Farbfeld. */
@Composable
private fun WheelDot(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = AppText.get(R.string.home_color_wheel) }
            .drawBehind { drawWheel(size.minDimension / 2f) },
    )
}

/** Farbkreis: Farbton rundherum, zur Mitte hin weiß. */
private fun DrawScope.drawWheel(r: Float) {
    drawCircle(Brush.sweepGradient(Hues, center), r)
    drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r), r)
}

/**
 * Farbfeld; im Querformat ([presets] gesetzt) links die Farbblume, rechts das Feld mit runden Ecken. Winkel um die Mitte = Farbton, Abstand = Sättigung (in den Ecken voll). Mit dem
 * Thermometer unten rechts wechselt es zum Weißtonfeld (oben kalt, unten warm); reine Weißlichter sehen nur das.
 * Ein Ring folgt dem Finger, das Licht zeigt die Farbe live (gedrosselt). X stellt die alte Farbe wieder her,
 * ✓ übernimmt sie und merkt sie sich als zuletzt genutzt.
 */
@Composable
private fun ColorField(
    target: LevelTarget,
    onChange: (LightColor) -> Unit,
    onRelease: (LightColor) -> Unit,
    onCancel: (LightColor?) -> Unit,
    onConfirm: (LightColor) -> Unit,
    presets: List<LightColor>? = null,
) {
    val wide = presets != null
    val original = remember { target.color }
    val minK = minOf(target.minKelvin, target.maxKelvin)
    val maxK = maxOf(target.minKelvin, target.maxKelvin, minK + 1)
    var picked by remember {
        mutableStateOf(
            target.color?.takeIf { target.colorSupport.colors || it is LightColor.White }
                ?: if (target.colorSupport.colors) LightColor.Hs(30f, 60f) else LightColor.White((minK + maxK) / 2),
        )
    }
    var white by remember { mutableStateOf(picked is LightColor.White) }
    // Waagrechte Lage des Rings im Weißtonfeld: zählt nicht für den Wert, folgt nur dem Finger.
    var whiteX by remember { mutableFloatStateOf(0.5f) }
    val change by rememberUpdatedState(onChange)
    val release by rememberUpdatedState(onRelease)

    fun hsAt(o: Offset, size: IntSize): LightColor.Hs {
        val r = minOf(size.width, size.height) / 2f
        val dx = o.x - size.width / 2f
        val dy = o.y - size.height / 2f
        val hue = ((Math.toDegrees(atan2(dy, dx).toDouble()) + 360.0) % 360.0).toFloat()
        return LightColor.Hs(hue, (hypot(dx, dy) / r * 100f).coerceIn(0f, 100f))
    }
    fun whiteAt(o: Offset, size: IntSize): LightColor.White {
        whiteX = (o.x / size.width).coerceIn(0f, 1f)
        val f = 1f - (o.y / size.height).coerceIn(0f, 1f)
        return LightColor.White((minK + f * (maxK - minK)).roundToInt())
    }

    Box(Modifier.fillMaxSize().then(if (wide) Modifier.background(Color(0xFF0B0B0D)) else Modifier)) {
    if (presets != null) {
        // Querformat: links die Vorgaben, rechts das Feld als große Fläche mit runden Ecken.
        FlowerRing(
            presets,
            selected = { LightPalette.matches(picked, it) },
            onPick = { c ->
                white = c is LightColor.White
                picked = c
                change(c)
                release(c)
            },
            onWheel = {
                if (white && target.colorSupport.colors) {
                    white = false
                    picked = LightColor.Hs(30f, 60f)
                    change(picked)
                    release(picked)
                }
            },
            modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.38f).padding(top = 100.dp, bottom = 40.dp, start = 24.dp),
        )
    }
    val keyBg = picked.toColor().let { lerp(it, Color.Black, 0.25f) }.copy(alpha = 0.55f)
    val keyInk = if (keyBg.luminance() > 0.5f) Ink else Color.White
    Box(
        Modifier
            .then(
                if (wide) Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.62f)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 100.dp, bottom = 28.dp, end = 28.dp)
                    .clip(SquircleShape(44.dp))
                else Modifier.fillMaxSize(),
            )
            .pointerInput(white) {
                fun at(o: Offset): LightColor = if (white) whiteAt(o, size) else hsAt(o, size)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    picked = at(down.position).also(change)
                    drag(down.id) { c ->
                        c.consume()
                        picked = at(c.position).also(change)
                    }
                    release(picked)
                }
            }
            .drawBehind {
                val cursor: Offset
                if (white) {
                    drawRect(Brush.verticalGradient(listOf(Cold, Color(0xFFFFF4E6), Warm)))
                    val k = (picked as? LightColor.White)?.kelvin ?: ((minK + maxK) / 2)
                    val f = ((k - minK).toFloat() / (maxK - minK)).coerceIn(0f, 1f)
                    cursor = Offset(size.width * whiteX, size.height * (1f - f))
                } else {
                    drawRect(Brush.sweepGradient(Hues, center))
                    val r = size.minDimension / 2f
                    drawRect(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r))
                    val hs = picked as? LightColor.Hs ?: LightColor.Hs(0f, 0f)
                    val a = Math.toRadians(hs.hue.toDouble())
                    val d = r * hs.saturation / 100f
                    cursor = Offset(center.x + (cos(a) * d).toFloat(), center.y + (sin(a) * d).toFloat())
                }
                val rr = 34.dp.toPx()
                drawCircle(Color.Black.copy(alpha = 0.12f), rr + 1.5.dp.toPx(), cursor, style = Stroke(2.dp.toPx()))
                drawCircle(Color.White, rr, cursor, style = Stroke(3.dp.toPx()))
            },
    ) {
        if (target.colorSupport.colors) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .then(if (wide) Modifier.padding(20.dp) else Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(28.dp))
                    .size(76.dp)
                    .pressable(pressedScale = 0.88f) {
                        white = !white
                        picked = if (white) LightColor.White((minK + maxK) / 2) else LightColor.Hs(30f, 60f)
                        change(picked)
                        release(picked)
                    }
                    .background(keyBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (white) Box(Modifier.size(34.dp).drawBehind { drawWheel(size.minDimension / 2f) })
                else Icon(painterResource(R.drawable.ic_device_thermostat), contentDescription = stringResource(R.string.home_whites), tint = keyInk, modifier = Modifier.size(34.dp))
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val bg = if (wide) Color.White.copy(alpha = 0.14f) else keyBg
        val fg = if (wide) Color.White else keyInk
        RoundKey(R.drawable.ic_close, stringResource(R.string.home_cancel), fg, { onCancel(original) }, bg)
        Spacer(Modifier.weight(1f))
        RoundKey(R.drawable.ic_check, stringResource(R.string.home_apply), fg, { onConfirm(picked) }, bg)
    }
    }
}

/** Ein Licht des Raums: leuchtender Punkt in seiner Farbe, Name, Helligkeit und Farbname; aus ist es blass. */
@Composable
private fun LightChip(d: Device, open: Boolean, modifier: Modifier) {
    val on = d.isOn
    val glow = d.color?.toColor() ?: DeviceKind.Light.color
    val status = if (!on) stringResource(R.string.home_off) else listOfNotNull("${d.level} %", d.color?.let { NamedColor.closest(it)?.label }).joinToString(" · ")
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
            Text(displayName(d.name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink.copy(alpha = if (on) 1f else 0.55f))
            Text(status, fontSize = 13.sp, maxLines = 1, color = Ink.copy(alpha = if (on) 0.6f else 0.4f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun PresetDot(color: Color, selected: Boolean, modifier: Modifier = Modifier, size: Dp = 52.dp, onClick: () -> Unit) {
    Box(
        modifier
            .size(size)
            .pressable(pressedScale = 0.85f, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = AppText.get(R.string.home_color_preset); this.selected = selected }
            .border(3.dp, if (selected) Ink.copy(alpha = 0.5f) else Color.Transparent, CircleShape)
            .padding(size * 0.115f)
            .clip(CircleShape)
            .background(color),
    )
}

/** Legt [content] mittig über [anchor] (wie ein Apple-Popover), immer ganz im Bild; geht mit einer kleinen Feder auf. */
@Composable
private fun AnchoredCard(anchor: Rect, content: @Composable () -> Unit) {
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
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
            ) { content() }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val p = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = anchor.center.x - p.width / 2f
            val y = anchor.top - gap - p.height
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
                Text(displayName(d.name), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (d.isOn) "${d.level} %" else stringResource(R.string.home_off), fontSize = 15.sp, color = Ink.copy(alpha = 0.55f), style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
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
        val colors = LightPalette.flower(palette, d.color, d.colorSupport, d.minKelvin, d.maxKelvin)
        if (colors.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                colors.forEach { c ->
                    PresetDot(c.toColor(), selected = d.isOn && LightPalette.matches(d.color, c), size = 48.dp) {
                        light.onColor(d.id, c); light.onColorDone(d.id, c)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.home_more_settings),
            Modifier.heightIn(min = 48.dp).pressable(pressedScale = 0.95f, onClick = onMore).wrapContentHeight(),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = HdColors.SystemBlue, maxLines = 1,
        )
    }
}

/** Schalter im iOS-Stil. */
@Composable
private fun Toggle(on: Boolean, onClick: () -> Unit) {
    val pos by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "toggle")
    val track by animateColorAsState(if (on) Color(0xFF34C759) else Color(0xFFE3E4E8), tween(180), label = "track")
    // Sichtbar 36 dp hoch, die Tippfläche ist 48 dp.
    Box(
        Modifier
            .size(width = 60.dp, height = 48.dp)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .semantics { role = Role.Switch; stateDescription = if (on) AppText.get(R.string.home_on) else AppText.get(R.string.home_off) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 60.dp, height = 36.dp)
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
            if (shown.roundToInt() == 0) stringResource(R.string.home_off) else "${shown.roundToInt()} %",
            Modifier.padding(start = 16.dp),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink, style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

/** Anzeigefarbe einer Lichtfarbe. */
private fun LightColor.toColor(): Color = when (this) {
    is LightColor.Hs -> Color.hsv(hue.coerceIn(0f, 360f), (saturation / 100f).coerceIn(0f, 1f), 1f)
    is LightColor.White -> lerp(Warm, Cold, ((kelvin - 2700) / 3800f).coerceIn(0f, 1f))
}

/** Runder Knopf der Vollbilder (Schließen, Zurück, Übernehmen). */
@Composable
internal fun RoundKey(icon: Int, label: String, ink: Color, onClick: () -> Unit, background: Color = Color.Black.copy(alpha = 0.08f)) {
    Box(
        Modifier
            .size(60.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = ink, modifier = Modifier.size(28.dp))
    }
}
