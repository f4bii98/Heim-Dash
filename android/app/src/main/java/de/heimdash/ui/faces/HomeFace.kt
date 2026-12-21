package de.heimdash.ui.faces

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import de.heimdash.ui.components.liquidPressScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.IntSize
import io.github.itshedimisawi.vitro.hiddenGlassBackdrop
import io.github.itshedimisawi.vitro.rememberGlassBackdrop
import de.heimdash.ui.components.LocalBackdrop
import de.heimdash.ui.components.LocalLiquidBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import de.heimdash.data.HomeAssistant
import de.heimdash.data.Parcels
import de.heimdash.ui.components.concentricContainer
import de.heimdash.ui.components.LocalConcentricContainer
import de.heimdash.ui.components.ConcentricContainer
import de.heimdash.ui.components.SquircleShape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.widthIn
import de.heimdash.ui.components.HdMotion
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import de.heimdash.data.FaceRows
import de.heimdash.data.GridPlacement
import de.heimdash.data.GridSlot
import de.heimdash.data.LightColor
import de.heimdash.data.RoomEntryPrefix
import de.heimdash.data.RoomIcons
import de.heimdash.data.SlotKeys
import de.heimdash.data.SlotType
import de.heimdash.data.automaticSlots
import de.heimdash.data.arrangedSlots
import de.heimdash.data.faceSlotSpecs
import de.heimdash.data.moveSlot
import de.heimdash.data.placeGrid
import de.heimdash.data.resizeSlot
import de.heimdash.data.roomLights
import de.heimdash.data.shrinkAll
import de.heimdash.data.statusText
import de.heimdash.ui.home.DeviceGlyph
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.heimdash.data.DeviceKind
import de.heimdash.data.EntityAccess
import de.heimdash.data.FaceItem
import de.heimdash.data.FaceTile
import de.heimdash.data.CalendarPrivacy
import de.heimdash.data.GridSize
import de.heimdash.data.HomeState
import de.heimdash.R
import de.heimdash.data.MaxFaceCameras
import de.heimdash.data.RoomLightSummary
import de.heimdash.data.formatHumidity
import de.heimdash.data.formatRoomTemp
import de.heimdash.data.faceLayout
import de.heimdash.data.roomLightSummary
import de.heimdash.data.roomTemperature
import de.heimdash.data.roomEntry
import de.heimdash.ui.cameras.Camera
import de.heimdash.ui.cameras.CameraFeed
import de.heimdash.ui.cameras.CameraSnapshot
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.components.BackdropHost
import de.heimdash.ui.components.liquidGlass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.home.DeviceTile
import de.heimdash.ui.home.ThermostatTile
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import de.heimdash.ui.theme.Inter

/** Ob Raum-Kacheln das Bild einer Kamera im selben Bereich zeigen, siehe [FaceConfig.roomCameras]. */
private val LocalRoomCameras = compositionLocalOf { true }

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val longDate get() = de.heimdash.ui.AppFormat.date("EEEEdMMMM")

// ---------------------------------------------------------------- Home-Mosaik

/** In der Demo gibt es keine Freigabe; mit Home Assistant entscheidet [EntityAccess]. */
private fun HomeState.allows(entityId: String) = remote == null || EntityAccess.isAllowed(entityId)

/**
 * Bearbeiten im Reiter „Anordnen“: Die Kacheln wackeln, lassen sich nach langem Druck ziehen, per Minus entfernen und
 * über das Größen-Symbol umschalten. [onChange] bekommt die ganze neue Anordnung (alle Kacheln mit Position),
 * [onRemove] den Schlüssel der entfernten Kachel (siehe [SlotKeys]).
 */
class FaceArrange(val onChange: (List<GridSlot>) -> Unit, val onRemove: (String) -> Unit)

/**
 * Face im Raster: drei Zeilen, die Spaltenzahl ergibt sich aus dem Seitenverhältnis. Darauf Thermostat, Uhr, Wetter,
 * Datum, Kameras, Räume, Geräte und Szenen ([faceSlotSpecs]). Ohne gespeicherte [arrangement] (und immer in der
 * Automatik) gilt die bisherige automatische Anordnung ([automaticSlots]), sonst Position und Größe je Kachel.
 * Was nicht aufs Face passt, zeigt ein „+N“ statt still zu verschwinden.
 *
 * Das Layout hängt nur an IDs: Schaltet ein Licht, setzt sich nur seine Kachel neu zusammen. Beim Ziehen im
 * Anordnen-Modus ([arrange]) ändert sich die Position nur in der Layoutphase.
 */
@Composable
fun ModularFace(
    home: HomeState,
    modifier: Modifier = Modifier,
    custom: Boolean = false,
    selection: List<String> = emptyList(),
    cameraIds: List<String>? = null,
    hiddenTiles: Set<FaceTile> = emptySet(),
    calendarPrivacy: CalendarPrivacy = CalendarPrivacy.Locked,
    arrangement: List<GridSlot>? = null,
    arrange: FaceArrange? = null,
    rows: Int = FaceRows,
    roomCameras: Boolean = true,
    /** Kalender-Einstellung direkt auf dem Face ändern (langes Drücken auf die Kachel); null ohne Speicherort. */
    onCalendarPrivacy: ((CalendarPrivacy) -> Unit)? = null,
    onOpenLevel: (String) -> Unit = {},
    onOpenCamera: (String) -> Unit = {},
    onOpenApp: (AppId) -> Unit = {},
) {
    val dimens = LocalDimens.current
    val allowed = remember(home) { { id: String -> home.allows(id) } }
    val showThermostat = FaceTile.Thermostat !in hiddenTiles
    val layout by remember(home, custom, selection, showThermostat) {
        derivedStateOf { faceLayout(home.devices, home.rooms, home.scenes, custom, selection, showThermostat, allowed, home.climateSensors) }
    }
    val climates by remember(home) { derivedStateOf { home.devices.filter { it.kind == DeviceKind.Climate }.mapTo(HashSet()) { it.id } } }
    val cameras = faceCameras(cameraIds)
    // Langes Drücken auf Pakete oder Kalender öffnet deren Einstellungen auf dem Face; im Editor nicht.
    var tileSettings by remember { mutableStateOf<TileSettingsTarget?>(null) }
    val openSettings: ((TileSettingsTarget) -> Unit)? = if (arrange == null) { t -> tileSettings = t } else null
    val camerasByKey = cameras.associateBy { SlotKeys.camera(it.id) }

    // Die Kacheln runden ihre Ecken konzentrisch zum Mosaik: Die äußeren Ecken der Eckkacheln, zum Tabletrand hin,
    // sind deutlich runder als die inneren (siehe docs/DESIGN.md, „Ecken“).
    val corners = remember { ConcentricContainer(0.dp) }
    corners.radius = dimens.tileRadius * MosaicCornerFactor
    // Eigener, unsichtbarer Hintergrund fürs Glas der Kacheln, der mit dem Face mitwandert: Beim Wischen zwischen
    // den Faces bleibt das Glas so unverändert und muss nicht in jedem Frame neu gerechnet werden. Der Unterschied
    // zum stehenden Hintergrund fällt hinter dem weichen Glas kaum auf; im Stillstand stimmt er genau.
    val liquid = LocalLiquidBackdrop.current
    val wall = LocalBackdrop.current
    val pageGlass = rememberGlassBackdrop()
    Box(modifier.fillMaxSize()) {
        if (liquid != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .hiddenGlassBackdrop(pageGlass)
                    .drawBehind { wall?.sharp?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) } },
            )
        }
        CompositionLocalProvider(LocalConcentricContainer provides corners, LocalLiquidBackdrop provides liquid?.let { pageGlass }, LocalRoomCameras provides roomCameras) {
        // Kacheln reichen bis nah an den Displayrand: schmaler Rand statt des breiten Seitenrands der anderen Seiten.
        // Oben beginnt das Mosaik auf Höhe der Unterkante der Live-Lasche (kompakt 84 dp), unabhängig davon, ob gerade eine hängt.
        val edge = min(dimens.gutter, 14.dp)
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = edge, end = edge, bottom = edge).padding(bottom = LocalFaceSnowInset.current), contentAlignment = Alignment.TopCenter) {
            val gap = dimens.gap
            val showHeader = FaceTile.Header !in hiddenTiles
            val header = if (showHeader) 52.dp else 0.dp
            val topSpace = (LiveTabBottom - header).coerceAtLeast(edge)
            val cell = (maxHeight - topSpace - gap * (rows - 1) - 12.dp - header) / rows
            // Bei vier Reihen werden die Kacheln kleiner, dann passen auch mehr Spalten nebeneinander.
            val columns = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(3, 8)
            // Kacheln bleiben quadratisch (viele zeichnen sich über aspectRatio(1f)); breiter gezogen würden sie in die Reihe darunter wachsen.
            val cellW = min(cell, (maxWidth - gap * (columns - 1)) / columns)

            val specs = remember(layout, camerasByKey.keys, hiddenTiles, climates) {
                faceSlotSpecs(layout, cameras.map { it.id }, hiddenTiles, climates)
            }
            val types = remember(specs) { specs.associate { it.key to it.type } }
            val slots = remember(specs, custom, arrangement, columns, rows) {
                if (custom && arrangement != null) arrangedSlots(specs, arrangement) else automaticSlots(specs, columns, rows)
            }
            val placement = remember(slots, columns, rows) { placeGrid(slots, columns, rows) }

            val gridWidth = cellW * columns + gap * (columns - 1)
            val gridHeight = cell * rows + gap * (rows - 1)
            Column(Modifier.padding(top = topSpace)) {
                // Datum und Uhrzeit über dem Mosaik, damit das Face auch als Uhr taugt
                if (showHeader) FaceHeader(gridWidth, header, onOpenApp)
                Box(Modifier.width(gridWidth).height(gridHeight).concentricContainer(corners)) {
                    @Composable
                    fun Content(s: GridSlot, m: Modifier) = SlotContent(
                        s, types[s.key], camerasByKey, home, allowed, calendarPrivacy, m, onOpenLevel, onOpenCamera, onOpenApp,
                        onParcelSettings = openSettings?.let { open -> { open(TileSettingsTarget.Parcels) } },
                        onCalendarSettings = if (openSettings != null && onCalendarPrivacy != null) {
                            { openSettings(TileSettingsTarget.Calendar(calendarPrivacy, onCalendarPrivacy)) }
                        } else null,
                    )
                    if (arrange == null) {
                        placement.placed.forEach { s ->
                            key(s.key) {
                                Content(
                                    s,
                                    Modifier
                                        .offset(x = (cellW + gap) * s.x, y = (cell + gap) * s.y)
                                        .size(width = cellW * s.w + gap * (s.w - 1), height = cell * s.h + gap * (s.h - 1)),
                                )
                            }
                        }
                        // Unter dem Mosaik rechts, nicht auf der Kachelecke; Antippen nennt die fehlenden Kacheln und den Weg zum Anordnen.
                        if (placement.overflow.isNotEmpty()) OverflowBadge(
                            placement.overflow.map { slotName(it.key, home, camerasByKey) },
                            Modifier.align(Alignment.BottomEnd).offset(y = 38.dp),
                        )
                    } else {
                        ArrangeGrid(placement, types, columns, rows, cellW, cell, gap, arrange) { s, m -> Content(s, m) }
                    }
                }
            }
            if (arrange != null && placement.overflow.isNotEmpty()) {
                OverflowBanner(
                    names = placement.overflow.map { slotName(it.key, home, camerasByKey) },
                    onShrink = { arrange.onChange(shrinkAll(placement.placed + placement.overflow, types, columns, rows)) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
        // Über allem: die Einstellungen der lange gedrückten Kachel. Der Kalender liest seinen Stand frisch.
        tileSettings?.let { t ->
            val shown = if (t is TileSettingsTarget.Calendar) t.copy(privacy = calendarPrivacy) else t
            TileSettingsSheet(shown) { tileSettings = null }
        }
    }
}

/** Was eine Kachel zeigt, nach ihrem Schlüssel und ihrer Größe. */
@Composable
private fun SlotContent(
    s: GridSlot,
    type: SlotType?,
    cameras: Map<String, Camera>,
    home: HomeState,
    allowed: (String) -> Boolean,
    calendarPrivacy: CalendarPrivacy,
    modifier: Modifier,
    onOpenLevel: (String) -> Unit,
    onOpenCamera: (String) -> Unit,
    onOpenApp: (AppId) -> Unit,
    onParcelSettings: (() -> Unit)? = null,
    onCalendarSettings: (() -> Unit)? = null,
) {
    val wide = s.w > s.h
    when {
        s.key == SlotKeys.Clock -> ClockTile(modifier) { onOpenApp(AppId.WorldClock) }
        s.key == SlotKeys.Weather -> FaceWeatherTile(s.w, s.h, modifier) { onOpenApp(AppId.Weather) }
        s.key == SlotKeys.Calendar -> FaceCalendarTile(wide = s.w > 1, privacy = calendarPrivacy, modifier = modifier, onLongClick = onCalendarSettings) { onOpenApp(AppId.Calendar) }
        s.key == SlotKeys.Date -> DateTile(modifier) { onOpenApp(AppId.Calendar) }
        s.key == SlotKeys.Parcels -> FaceParcelTile(modifier, onParcelSettings) { onOpenApp(AppId.Parcels) }
        s.key == SlotKeys.Car -> FaceCarTile(wide, modifier) { onOpenApp(AppId.Car) }
        s.key == SlotKeys.Fuel -> FaceFuelTile(modifier) { onOpenApp(AppId.Fuel) }
        s.key.startsWith(SlotKeys.CameraPrefix) -> cameras[s.key]?.let { cam -> CameraTile(cam, home, modifier, onClick = { onOpenCamera(cam.id) }) }
        type == SlotType.Thermostat && s.w >= 2 && s.h >= 2 -> FaceThermostat(home, s.key, modifier)
        type == SlotType.Room -> FaceItemTile(FaceItem.RoomLights(s.key.removePrefix(RoomEntryPrefix)), home, allowed, modifier, wide, onOpenLevel)
        type == SlotType.Climate -> RoomClimateTile(s.key, home, wide, modifier)
        type == SlotType.Scene -> FaceItemTile(FaceItem.SceneItem(s.key), home, allowed, modifier, wide, onOpenLevel)
        else -> FaceItemTile(FaceItem.Single(s.key), home, allowed, modifier, wide, onOpenLevel)
    }
}

/** Anzeigename einer Kachel für Hinweise wie „passt nicht aufs Face“. */
private fun slotName(key: String, home: HomeState, cameras: Map<String, Camera>): String = when {
    SlotKeys.tile(key) != null -> SlotKeys.tile(key)!!.label
    key.startsWith(SlotKeys.CameraPrefix) -> cameras[key]?.name ?: "Kamera"
    key.startsWith(RoomEntryPrefix) -> "Raum: " + home.roomName(key.removePrefix(RoomEntryPrefix))
    else -> home.device(key)?.name ?: home.climate(key)?.let { AppText.get(R.string.face_climate_colon) + home.roomName(it.roomId) } ?: home.scenes.firstOrNull { it.id == key }?.name ?: key
}

/**
 * Zeigt auf dem Face, dass Kacheln nicht mehr passen, statt sie still wegzulassen: eine kleine Pille „2 weitere Kacheln“.
 * Antippen klappt sie zu einem Hinweis mit den Namen und dem Weg zum Anordnen auf, erneutes Antippen wieder zu.
 */
@Composable
private fun OverflowBadge(names: List<String>, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val count = names.size
    val text = if (open) stringResource(R.string.face_overflow_open, names.joinToString(", "))
    else pluralStringResource(R.plurals.face_more_tiles, count, count)
    Text(
        text,
        modifier
            .widthIn(max = 640.dp)
            .animateContentSize(HdMotion.standard())
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .pressable(pressedScale = 0.95f) { open = !open }
            .semantics { role = Role.Button; stateDescription = if (open) "aufgeklappt" else "zugeklappt" }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun OverflowBanner(names: List<String>, onShrink: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .clip(SquircleShape(22.dp))
            .background(Color(0xF0302A12))
            .padding(start = 22.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            pluralStringResource(R.plurals.face_tiles_dont_fit, names.size, names.size, names.joinToString(", ")),
            Modifier.weight(1f, fill = false), fontSize = 18.sp, color = Color(0xFFFFE08A), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            stringResource(R.string.face_shrink_all),
            Modifier.pressable(pressedScale = 0.93f, onClick = onShrink).clip(CircleShape).background(Color.White).padding(horizontal = 18.dp, vertical = 10.dp),
            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1D1D21),
        )
    }
}

/** Gegriffene Kachel: wo sie beim Greifen lag (px) und welche Zelle sie gerade überdeckt. */
private data class Grab(val key: String, val origin: IntOffset)

/**
 * Raster im Anordnen-Modus wie der Bearbeitungsmodus des iPhone-Homescreens: Die Kacheln wackeln leicht,
 * nach langem Druck folgt eine dem Finger und die anderen weichen animiert aus.
 * Die Fingerposition steht nur in [dragOffset] und wird in `offset { }` gelesen: kein Neuaufbau pro Frame,
 * neu zusammengesetzt wird nur, wenn die Kachel über eine andere Zelle wandert.
 */
@Composable
private fun ArrangeGrid(
    placement: GridPlacement,
    types: Map<String, SlotType>,
    columns: Int,
    rows: Int,
    cellW: Dp,
    cell: Dp,
    gap: Dp,
    arrange: FaceArrange,
    content: @Composable (GridSlot, Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val stepX = with(density) { (cellW + gap).toPx() }
    val stepY = with(density) { (cell + gap).toPx() }
    val current = placement.placed + placement.overflow
    var grab by remember { mutableStateOf<Grab?>(null) }
    var hover by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Kachel, deren Größenauswahl gerade offen ist.
    var sizeMenu by remember { mutableStateOf<String?>(null) }
    val dragOffset = remember { mutableStateOf(Offset.Zero) }
    // Vorschau während des Ziehens: so sähe das Face aus, wenn man jetzt loslässt.
    val preview = remember(current, grab, hover, columns, rows) {
        val g = grab
        val h = hover
        if (g == null || h == null) current else moveSlot(current, g.key, h.first, h.second, columns, rows)
    }
    val shown = remember(preview, columns, rows) { placeGrid(preview, columns, rows) }
    val wobble = rememberInfiniteTransition(label = "wobble").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(150), RepeatMode.Reverse), label = "wobble",
    )
    val latest by rememberUpdatedState(current)

    shown.placed.forEachIndexed { index, s ->
        key(s.key) {
            val target = IntOffset((stepX * s.x).roundToInt(), (stepY * s.y).roundToInt())
            val animated by animateIntOffsetAsState(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "slot")
            val grabbed = grab?.key == s.key
            val menuOpen = sizeMenu == s.key
            val type = types[s.key]
            Box(
                Modifier
                    .offset {
                        val g = grab
                        if (g != null && g.key == s.key) g.origin + dragOffset.value.round() else animated
                    }
                    .size(width = cellW * s.w + gap * (s.w - 1), height = cell * s.h + gap * (s.h - 1))
                    .zIndex(if (grabbed || menuOpen) 1f else 0f)
                    .graphicsLayer {
                        if (grabbed) {
                            scaleX = 1.06f
                            scaleY = 1.06f
                        } else if (!menuOpen) {
                            rotationZ = wobble.value * 0.7f * if (index % 2 == 0) 1f else -1f
                        }
                    },
            ) {
                content(s, Modifier.fillMaxSize())
                // Deckt die Kachel ab: Antippen schaltet hier nichts, langes Drücken greift sie.
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(s.key, stepX, stepY) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    val from = latest.firstOrNull { it.key == s.key } ?: return@detectDragGesturesAfterLongPress
                                    dragOffset.value = Offset.Zero
                                    sizeMenu = null
                                    grab = Grab(s.key, IntOffset((stepX * from.x).roundToInt(), (stepY * from.y).roundToInt()))
                                    hover = from.x to from.y
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val g = grab ?: return@detectDragGesturesAfterLongPress
                                    dragOffset.value += amount
                                    val x = ((g.origin.x + dragOffset.value.x) / stepX).roundToInt().coerceIn(0, (columns - s.w).coerceAtLeast(0))
                                    val y = ((g.origin.y + dragOffset.value.y) / stepY).roundToInt().coerceIn(0, (rows - s.h).coerceAtLeast(0))
                                    if (hover != x to y) hover = x to y
                                },
                                onDragEnd = {
                                    val g = grab
                                    val h = hover
                                    if (g != null && h != null) arrange.onChange(moveSlot(latest, g.key, h.first, h.second, columns, rows))
                                    grab = null
                                    hover = null
                                },
                                onDragCancel = {
                                    grab = null
                                    hover = null
                                },
                            )
                        },
                )
                if (!grabbed) {
                    RoundBadge(
                        Modifier.align(Alignment.TopStart).offset(x = (-12).dp, y = (-12).dp),
                        Color(0xFFFF453A), stringResource(R.string.face_remove_tile), onClick = { arrange.onRemove(s.key) },
                    ) { Box(Modifier.size(width = 20.dp, height = 4.dp).clip(CircleShape).background(Color.White)) }
                    if (type != null && type.sizes.size > 1) {
                        if (menuOpen) {
                            SizeMenu(
                                type.sizes, s.size,
                                Modifier.align(Alignment.BottomCenter).offset(y = (-12).dp).wrapContentSize(unbounded = true),
                            ) { size ->
                                sizeMenu = null
                                if (size != s.size) arrange.onChange(resizeSlot(latest, s.key, size, columns, rows))
                            }
                        } else {
                            RoundBadge(
                                Modifier.align(Alignment.BottomEnd).offset(x = 12.dp, y = 12.dp),
                                Color(0xFF3A3A3F), stringResource(R.string.face_resize_now, s.size.label),
                                onClick = { sizeMenu = s.key },
                            ) { SizeGlyph(s.size, type.sizes, selected = true, Modifier.size(width = 30.dp, height = 24.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Größenauswahl wie bei den Widgets auf dem iPhone: alle Größen der Kachel als kleine Rasterbilder mit „2×1“ darunter,
 * die aktuelle hervorgehoben. Antippen übernimmt die Größe und schließt die Auswahl.
 */
@Composable
private fun SizeMenu(sizes: List<GridSize>, current: GridSize, modifier: Modifier, onPick: (GridSize) -> Unit) {
    Row(
        modifier
            .clip(SquircleShape(26.dp))
            .background(Color(0xF22C2C30))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), SquircleShape(26.dp))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        sizes.forEach { size ->
            val selected = size == current
            Column(
                Modifier
                    .pressable(pressedScale = 0.88f) { onPick(size) }
                    .semantics { contentDescription = AppText.get(R.string.face_size_label, size.label) }
                    .clip(SquircleShape(18.dp))
                    .background(if (selected) Color.White.copy(alpha = 0.2f) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SizeGlyph(size, sizes, selected, Modifier.size(width = 44.dp, height = 32.dp))
                Spacer(Modifier.height(4.dp))
                Text(size.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

/** Raster so groß wie die größte mögliche Größe; die Zellen von [size] gefüllt, die übrigen nur angedeutet. */
@Composable
private fun SizeGlyph(size: GridSize, sizes: List<GridSize>, selected: Boolean, modifier: Modifier) {
    val cols = sizes.maxOf { it.w }
    val rows = sizes.maxOf { it.h }
    Canvas(modifier) {
        val gap = this.size.minDimension * 0.08f
        val cell = minOf((this.size.width - gap * (cols - 1)) / cols, (this.size.height - gap * (rows - 1)) / rows)
        val left = (this.size.width - (cell * cols + gap * (cols - 1))) / 2
        val top = (this.size.height - (cell * rows + gap * (rows - 1))) / 2
        val corner = androidx.compose.ui.geometry.CornerRadius(cell * 0.28f)
        for (y in 0 until rows) for (x in 0 until cols) {
            if (x < size.w && y < size.h) continue
            drawRoundRect(
                Color.White.copy(alpha = 0.18f), topLeft = Offset(left + (cell + gap) * x, top + (cell + gap) * y),
                size = androidx.compose.ui.geometry.Size(cell, cell), cornerRadius = corner,
            )
        }
        drawRoundRect(
            if (selected) Color.White else Color.White.copy(alpha = 0.7f), topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(cell * size.w + gap * (size.w - 1), cell * size.h + gap * (size.h - 1)), cornerRadius = corner,
        )
    }
}

@Composable
private fun RoundBadge(modifier: Modifier, fill: Color, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier
            .size(56.dp)
            .pressable(pressedScale = 0.85f, onClick = onClick)
            .semantics { contentDescription = label }
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Datum und Uhrzeit als Kopfzeile. Eigene Funktion, damit der Minutentakt nur sie neu zeichnet. */
@Composable
private fun FaceHeader(width: Dp, height: Dp, onOpenApp: (AppId) -> Unit) {
    val now by rememberNow()
    Row(Modifier.width(width).height(height).padding(horizontal = 6.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) {
            Text(
                now.format(longDate).uppercase(Locale.getDefault()),
                Modifier.pressable(pressedScale = 0.97f) { onOpenApp(AppId.Calendar) }.padding(top = 6.dp),
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
        Text(
            now.format(timeFormat),
            Modifier.pressable(pressedScale = 0.95f) { onOpenApp(AppId.WorldClock) },
            fontFamily = InterDisplay, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp,
            style = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun FaceThermostat(home: HomeState, id: String, modifier: Modifier) {
    val device by remember(home, id) { derivedStateOf { home.device(id) } }
    val d = device ?: return
    ThermostatTile(
        device = d,
        roomName = home.roomName(d.roomId),
        onAdjust = { delta -> home.adjustTarget(id, delta) },
        onToggle = { home.toggle(id) },
        modifier = modifier,
    )
}

/** Eine Kachel aus der Auswahl; liest nur den Zustand ihres eigenen Geräts, Raums oder ihrer Szene. */
@Composable
private fun FaceItemTile(
    item: FaceItem,
    home: HomeState,
    allowed: (String) -> Boolean,
    modifier: Modifier,
    wide: Boolean,
    onOpenLevel: (String) -> Unit,
) {
    when (item) {
        is FaceItem.Single -> {
            val device by remember(home, item.id) { derivedStateOf { home.device(item.id) } }
            val d = device ?: return
            if (wide) WideTile(
                title = d.name, subtitle = "${home.roomName(d.roomId)} · ${d.statusText()}", on = d.isOn,
                level = if (d.kind.hasLevel && d.isOn) d.level else null, accent = d.color?.let(::lightTint) ?: d.kind.color,
                onClick = { if (d.kind.tapOpensDetail) onOpenLevel(d.id) else home.toggle(d.id) }, onLongClick = { if (d.kind.hasDetail) onOpenLevel(d.id) }, modifier = modifier,
            ) { tint, size -> DeviceGlyph(d.kind, d.isOn, tint, size, d.level) }
            else DeviceTile(
                device = d,
                onToggle = { if (d.kind.tapOpensDetail) onOpenLevel(d.id) else home.toggle(d.id) },
                onOpenDetail = { if (d.kind.hasDetail) onOpenLevel(d.id) },
                subtitle = home.roomName(d.roomId),
                modifier = modifier,
            )
        }
        is FaceItem.RoomLights -> {
            val summary by remember(home, item.roomId) { derivedStateOf { roomLightSummary(home.devices, item.roomId, allowed) } }
            val scope = rememberCoroutineScope()
            val toggle: () -> Unit = {
                    val s = summary
                    // Ein Aufruf für alle Lichter des Raums; bei Fehlern zeigt Home Assistant den echten Zustand wieder an.
                    scope.launch {
                        try {
                            home.setLights(s.ids, on = s.nextOn)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
            }
            val open = { onOpenLevel(roomEntry(item.roomId)) }
            // Bad, Küche, Flur …: eigenes Symbol je Raum, gewählt im Face-Editor, sonst aus Home Assistant oder dem Namen.
            val roomIcon by remember(home, item.roomId) { derivedStateOf { RoomIcons.of(home.rooms.firstOrNull { it.id == item.roomId }).icon } }
            val lights by remember(home, item.roomId) { derivedStateOf { roomLights(home.devices, item.roomId, allowed).filter { it.isOn } } }
            // Klein die Raumtemperatur, wenn es im Raum einen Temperatursensor oder ein Thermostat gibt.
            val temperature by remember(home, item.roomId) { derivedStateOf { roomTemperature(item.roomId, home.climateSensors, home.devices, allowed) } }
            if (wide) WideTile(
                title = home.roomName(item.roomId), subtitle = summary.label, on = summary.anyOn,
                level = lights.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.level } / l.size }, accent = DeviceKind.Light.color,
                onClick = toggle, onLongClick = open, modifier = modifier, trailing = temperature?.let(::formatRoomTemp),
            ) { tint, size -> RoomGlyph(roomIcon, tint, size) }
            else {
                // Kamera im selben Bereich: ihr Bild als Hintergrund der Raum-Kachel.
                // Karten von Saugrobotern (camera.*_map) sind keine Raumbilder.
                val camera = if (LocalRoomCameras.current) HomeAssistant.cameras.firstOrNull { it.roomId == item.roomId && it.available && "_map" !in it.id && allowed(it.id) } else null
                RoomLightsTile(home.roomName(item.roomId), roomIcon, summary, temperature, toggle, open, modifier, camera?.id)
            }
        }
        is FaceItem.Climate -> RoomClimateTile(item.id, home, wide, modifier)
        is FaceItem.SceneItem -> {
            val scene by remember(home, item.id) { derivedStateOf { home.scenes.firstOrNull { it.id == item.id } } }
            val s = scene ?: return
            if (wide) WideTile(s.name, AppText.get(R.string.face_scene), on = false, level = null, accent = Color.White, onClick = { home.activate(s) }, onLongClick = {}, modifier = modifier) { tint, size ->
                Icon(painterResource(s.icon), contentDescription = null, tint = tint, modifier = Modifier.size(size))
            }
            else SceneTile(s.name, s.icon, modifier) { home.activate(s) }
        }
    }
}

/**
 * Licht-Hauptschalter eines Raums: Raumsymbol und Raumname, oben rechts ein Etikett „5 an“ wie „Offline“ bei den
 * Kameras, oben links die Raumtemperatur. Antippen schaltet alle Lichter aus, sobald eines an ist,
 * sonst alle an; langes Drücken öffnet den Regler für den ganzen Raum mit Helligkeit, Farbe und den einzelnen Lichtern.
 */
@Composable
private fun RoomLightsTile(name: String, icon: Int, summary: RoomLightSummary, temperature: Float?, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier, cameraId: String? = null) {
    if (cameraId != null) return RoomCameraTile(name, icon, summary, temperature, onToggle, onOpen, modifier, cameraId)
    val on = summary.anyOn
    val fill by animateColorAsState(if (on) HdColors.TileOn else HdColors.GlassFill, tween(220), label = "fill")
    val title by animateColorAsState(if (on) HdColors.TextOnLight else HdColors.TextPrimary, tween(220), label = "title")
    val sub by animateColorAsState(if (on) HdColors.TextOnLightSecondary else HdColors.TextSecondary, tween(220), label = "sub")
    val iconTint by animateColorAsState(if (on) DeviceKind.Light.color else Color.White, tween(220), label = "icon")
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(pressedScale = liquidPressScale(0.95f), onLongClick = onOpen, onClick = onToggle)
            .liquidGlass(LocalDimens.current.tileRadius, fill),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            RoomGlyph(icon, iconTint, (48 * unit).dp)
            Spacer(Modifier.height((10 * unit).dp))
            Text(name, color = title, fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        if (temperature != null) {
            RoomTempLabel(formatRoomTemp(temperature), sub, unit, Modifier.align(Alignment.TopStart).padding(top = (14 * unit).dp, start = (16 * unit).dp))
        }
        summary.badge?.let { LightBadge(it, unit, Modifier.align(Alignment.TopEnd).padding(top = (10 * unit).dp, end = (10 * unit).dp)) }
    }
}

/**
 * Raum-Kachel mit Kamerabild: sieht aus wie die normale Raum-Kachel (hell, wenn Licht an ist, sonst dunkles Glas),
 * nur scheint das Bild der Kamera im Raum durch. Schalten und Regler wie bei der normalen Raum-Kachel.
 */
@Composable
private fun RoomCameraTile(name: String, icon: Int, summary: RoomLightSummary, temperature: Float?, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier, cameraId: String) {
    val on = summary.anyOn
    val veil by animateColorAsState(if (on) HdColors.TileOn.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.42f), tween(220), label = "veil")
    val title by animateColorAsState(if (on) HdColors.TextOnLight else HdColors.TextPrimary, tween(220), label = "title")
    val sub by animateColorAsState(if (on) HdColors.TextOnLightSecondary else HdColors.TextSecondary, tween(220), label = "sub")
    val iconTint by animateColorAsState(if (on) DeviceKind.Light.color else Color.White, tween(220), label = "icon")
    val shape = SquircleShape(LocalDimens.current.tileRadius)
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(pressedScale = liquidPressScale(0.95f), onLongClick = onOpen, onClick = onToggle)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        // Kleines Bild reicht für die Kachel; alle 30 s neu, wie es Home Assistant liefert.
        CameraSnapshot(cameraId, Modifier.matchParentSize(), refreshMs = 30_000, maxSize = 360)
        // Schleier in der Farbe der normalen Kachel: hell bei Licht an, sonst dunkel wie Glas.
        Box(Modifier.matchParentSize().background(veil))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            RoomGlyph(icon, iconTint, (48 * unit).dp)
            Spacer(Modifier.height((10 * unit).dp))
            Text(name, color = title, fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        if (temperature != null) {
            RoomTempLabel(formatRoomTemp(temperature), sub, unit, Modifier.align(Alignment.TopStart).padding(top = (14 * unit).dp, start = (16 * unit).dp))
        }
        summary.badge?.let { LightBadge(it, unit, Modifier.align(Alignment.TopEnd).padding(top = (10 * unit).dp, end = (10 * unit).dp)) }
    }
}

/** Raumtemperatur klein in der Ecke der Raum-Kachel, mit Thermometer; Ziffern gleich breit, damit nichts springt. */
@Composable
private fun RoomTempLabel(text: String, color: Color, unit: Float, modifier: Modifier) {
    Row(modifier.semantics { contentDescription = AppText.get(R.string.face_room_temp, text) }, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_device_thermostat), contentDescription = null, tint = color, modifier = Modifier.size((15 * unit).dp))
        Text(
            text, color = color, fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, fontWeight = FontWeight.Medium, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

/** Raumsymbol (Bad, Küche, Flur …) mit kleiner Glühbirne unten rechts: der Schalter gilt den Lichtern dieses Raums. */
@Composable
private fun RoomGlyph(icon: Int, tint: Color, size: Dp) {
    Icon(painterResource(icon), contentDescription = AppText.get(R.string.face_room), tint = tint, modifier = Modifier.size(size))
}

/** Etikett in der Ecke der Raum-Kachel, gebaut wie „Offline“ bei den Kameras: Lampe in Lichtfarbe und die Zahl der Lichter, die an sind. */
@Composable
private fun LightBadge(text: String, unit: Float, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape((12 * unit).dp)).background(Color.Black.copy(alpha = 0.08f))
            .padding(start = (6 * unit).dp, end = (9 * unit).dp, top = (3 * unit).dp, bottom = (3 * unit).dp)
            .semantics { contentDescription = AppText.get(R.string.face_lights_on_desc, text) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_lightbulb), contentDescription = null, tint = DeviceKind.Light.color, modifier = Modifier.size((15 * unit).dp))
        Spacer(Modifier.width((3 * unit).dp))
        Text(text, fontSize = (13 * unit).sp, lineHeight = (16 * unit).sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextOnLight, maxLines = 1)
    }
}

/**
 * Breite Kachel (2×1) für Geräte, Räume und Szenen: Symbol links, Name und Zustand daneben, bei dimmbaren Lichtern
 * unten ein Helligkeitsbalken. Antippen schaltet, langes Drücken öffnet den Regler.
 */
@Composable
private fun WideTile(
    title: String,
    subtitle: String,
    on: Boolean,
    level: Int?,
    accent: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
    trailing: String? = null,
    glyph: @Composable (Color, Dp) -> Unit,
) {
    val fill by animateColorAsState(if (on) HdColors.TileOn else HdColors.GlassFill, tween(220), label = "fill")
    val titleColor by animateColorAsState(if (on) HdColors.TextOnLight else HdColors.TextPrimary, tween(220), label = "title")
    val sub by animateColorAsState(if (on) HdColors.TextOnLightSecondary else HdColors.TextSecondary, tween(220), label = "sub")
    val tint by animateColorAsState(if (on) accent else Color.White, tween(220), label = "icon")
    BoxWithConstraints(
        modifier
            .pressable(pressedScale = liquidPressScale(0.96f), onLongClick = onLongClick, onClick = onClick)
            .liquidGlass(LocalDimens.current.tileRadius, fill),
    ) {
        val unit = maxHeight.value / 160f
        Row(Modifier.fillMaxSize().padding(horizontal = (22 * unit).dp), verticalAlignment = Alignment.CenterVertically) {
            glyph(tint, (56 * unit).dp)
            Spacer(Modifier.width((18 * unit).dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = titleColor, fontSize = (22 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = sub, fontSize = (17 * unit).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailing != null) {
                Spacer(Modifier.width((12 * unit).dp))
                RoomTempLabel(trailing, sub, unit * 1.1f, Modifier)
            }
        }
        if (level != null) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(horizontal = (22 * unit).dp, vertical = (18 * unit).dp)
                    .fillMaxWidth().height((8 * unit).dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.1f)),
            ) {
                Box(Modifier.fillMaxWidth(level / 100f).fillMaxHeight().clip(CircleShape).background(accent))
            }
        }
    }
}

/** Anzeigefarbe einer Lichtfarbe auf Kacheln. */
private fun lightTint(c: LightColor): Color = when (c) {
    is LightColor.Hs -> Color.hsv(c.hue.coerceIn(0f, 360f), (c.saturation / 100f).coerceIn(0f, 1f), 1f)
    is LightColor.White -> DeviceKind.Light.color
}

/**
 * Raumklima wie die Sensor-Kacheln in Apples Home: oben der Raum, darunter groß die Temperatur, klein die
 * Luftfeuchtigkeit, wenn der Sensor eine hat. Nur Anzeige, kein Schalter. Breit (2×1) steht die Luftfeuchtigkeit
 * rechts neben der Temperatur. Liest nur den eigenen Sensor; die Schrift richtet sich nach der Kachelhöhe.
 */
@Composable
private fun RoomClimateTile(id: String, home: HomeState, wide: Boolean, modifier: Modifier) {
    val sensor by remember(home, id) { derivedStateOf { home.climate(id) } }
    val s = sensor ?: return
    val room = home.roomName(s.roomId).ifEmpty { s.name }
    BoxWithConstraints(modifier.liquidGlass(LocalDimens.current.tileRadius).padding(horizontal = 18.dp, vertical = 16.dp)) {
        val unit = maxHeight.value / 128f
        // „22,9°“ ist in Inter Display Light etwa 2,4 em breit; so passt auch „-12,5°“ ohne abgeschnittenes Gradzeichen.
        val temp = minOf(52f * unit, maxWidth.value / if (wide) 5.4f else 2.9f).sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(room, fontSize = (17 * unit).sp, lineHeight = (22 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        formatRoomTemp(s.temperature), fontFamily = InterDisplay, fontWeight = FontWeight.Light,
                        fontSize = temp, lineHeight = temp, letterSpacing = (-0.02).em, maxLines = 1,
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = Inter,
                            fontFeatureSettings = "tnum",
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                        ),
                    )
                    if (!wide) HumidityLabel(s.humidity, unit, Modifier.padding(top = (6 * unit).dp))
                }
                if (wide) {
                    Spacer(Modifier.weight(1f))
                    HumidityLabel(s.humidity, unit, Modifier.padding(bottom = (4 * unit).dp))
                }
            }
        }
    }
}

/** Kleine Luftfeuchtigkeit mit Tropfen; ohne Messwert nichts. */
@Composable
private fun HumidityLabel(humidity: Float?, unit: Float, modifier: Modifier) {
    val h = humidity ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_water_drop), contentDescription = AppText.get(R.string.face_air_humidity), tint = HdColors.TextSecondary, modifier = Modifier.size((15 * unit).dp))
        Spacer(Modifier.width((3 * unit).dp))
        Text(formatHumidity(h), fontSize = (15 * unit).sp, lineHeight = (18 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
    }
}

@Composable
private fun SceneTile(name: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(pressedScale = liquidPressScale(0.92f), onClick = onClick)
            .liquidGlass(LocalDimens.current.tileRadius),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size((44 * unit).dp))
            Spacer(Modifier.height((12 * unit).dp))
            Text(name, fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(AppText.get(R.string.face_scene), fontSize = (15 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun ClockTile(modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    BoxWithConstraints(
        modifier.pressable(pressedScale = liquidPressScale(0.95f), onClick = onClick).liquidGlass(LocalDimens.current.tileRadius),
        contentAlignment = Alignment.Center,
    ) {
        if (maxWidth > maxHeight * 1.5f) {
            val h = maxHeight.value
            // Breit: Zifferblatt links, Uhrzeit und Datum daneben.
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ClockDial(Modifier.fillMaxHeight().aspectRatio(1f).padding(14.dp), showSeconds = true)
                Column(Modifier.weight(1f).padding(end = 18.dp)) {
                    Text(
                        now.format(timeFormat), fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        fontSize = (h * 0.3f).sp, lineHeight = (h * 0.32f).sp,
                        style = androidx.compose.ui.text.TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
                    )
                    Text(
                        now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", ${de.heimdash.ui.AppFormat.dayOfMonth(now.dayOfMonth)}",
                        fontSize = (h * 0.1f).sp, color = HdColors.SystemRed, fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                }
            }
            return@BoxWithConstraints
        }
        // Wochentag und Tag als Komplikation im oberen Teil des Zifferblatts: Dort kreuzen die Zeiger seltener als unten
        // in der Mitte, und das hellere Systemrot hebt sich besser vom dunklen Glas ab.
        Text(
            now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix(".").uppercase(Locale.getDefault()) + " ${now.dayOfMonth}",
            Modifier.align(Alignment.TopCenter).padding(top = maxHeight * 0.27f),
            fontSize = (maxWidth.value * 0.08f).sp, fontWeight = FontWeight.Bold, color = HdColors.SystemRed, maxLines = 1,
        )
        ClockDial(Modifier.fillMaxSize().padding(14.dp), showSeconds = true)
    }
}

/** Kameras des Home-Faces nach [ids]; unbekannte (etwa in Home Assistant gelöschte) fallen still heraus. */
@Composable
private fun faceCameras(ids: List<String>?): List<Camera> {
    val all = cameraList()
    return if (ids == null) all.take(1) else ids.mapNotNull { id -> all.firstOrNull { it.id == id } }.take(MaxFaceCameras)
}

/** Bild einer Kamera; Antippen öffnet die Vollansicht mit Kurzbefehlen. */
@Composable
private fun CameraTile(camera: Camera, home: HomeState, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.pressable(pressedScale = 0.96f, onClick = onClick).clip(SquircleShape(LocalDimens.current.tileRadius))) {
        CameraFeed(camera, home, Modifier.fillMaxSize(), showStamp = false)
        Text(
            camera.name,
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))))
                .padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 12.dp),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Echte Kameras zeigen Laden und Offline selbst; der rote Punkt gehört zum gemalten Demo-Bild.
        if (!camera.isHomeAssistant) Box(
            Modifier.align(Alignment.TopStart).padding(10.dp).size(10.dp).clip(CircleShape).background(Color(0xFFFF3B30)),
        )
    }
}

/**
 * Kachel „Pakete“: dasselbe wie das Widget im Widgets-Face, auf Glas; Höhe bestimmt die Schriftgrößen. Langes Drücken
 * öffnet ihre Einstellungen ([onLongClick]); sind die Sensoren gesperrt, gibt schon Antippen sie dort frei.
 */
@Composable
private fun FaceParcelTile(modifier: Modifier, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
    val locked = Parcels.hiddenSources.isNotEmpty() && !Parcels.hasSource
    BoxWithConstraints(
        modifier.pressable(pressedScale = liquidPressScale(0.95f), onLongClick = onLongClick, onClick = if (locked && onLongClick != null) onLongClick else onClick)
            .liquidGlass(LocalDimens.current.tileRadius),
    ) {
        ParcelListTile(maxHeight.value, maxWidth.value, lockedHint = AppText.get(R.string.face_parcel_locked_tap))
    }
}

@Composable
private fun DateTile(modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    Column(
        modifier.pressable(pressedScale = liquidPressScale(0.95f), onClick = onClick).liquidGlass(LocalDimens.current.tileRadius),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            Text(now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(now.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = HdColors.TextSecondary)
        }
        Text("${now.dayOfMonth}", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 64.sp)
    }
}

@Preview(name = "Home-Mosaik", device = "spec:width=1280dp,height=800dp,dpi=320")
@Composable
private fun ModularFacePreview() {
    HeimDashTheme {
        BackdropHost(rememberBackdrop(), Modifier.fillMaxSize()) {
            ModularFace(HomeState())
        }
    }
}

/** Radius der äußeren Mosaik-Ecken im Verhältnis zum Kachelradius. */
private const val MosaicCornerFactor = 1.2f

/** Unterkante der kompakten Live-Lasche am oberen Rand ([de.heimdash.ui.island.DynamicIsland]). */
private val LiveTabBottom = 84.dp
