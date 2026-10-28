package de.heimdash.ui.faces

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import de.heimdash.data.HomeState
import de.heimdash.data.MaxFaceCameras
import de.heimdash.data.RoomLightSummary
import de.heimdash.data.WeatherService
import de.heimdash.data.faceLayout
import de.heimdash.data.roomLightSummary
import de.heimdash.data.roomLights
import de.heimdash.ui.cameras.Camera
import de.heimdash.ui.cameras.CameraFeed
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.components.BackdropHost
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.rememberBackdrop
import de.heimdash.ui.home.DeviceGlyph
import de.heimdash.ui.home.DeviceTile
import de.heimdash.ui.home.ThermostatTile
import de.heimdash.ui.home.TileGrid
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.HeimDashTheme
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.theme.LocalDimens
import de.heimdash.ui.weather.WeatherGlyph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val longDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)

// ---------------------------------------------------------------- Home-Mosaik

private data class Cell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1)

/** In der Demo gibt es keine Freigabe; mit Home Assistant entscheidet [EntityAccess]. */
private fun HomeState.allows(entityId: String) = remote == null || EntityAccess.isAllowed(entityId)

/**
 * Face mit fester Kachelgröße: Thermostat (2×2), Uhr, Kameras, Wetter, Datum und darauf Räume oder Geräte.
 * Die Spaltenzahl ergibt sich aus dem Seitenverhältnis, die Zeilen sind immer drei.
 * [custom] und [selection] legen die Kacheln fest (siehe [faceLayout]); was nicht mehr passt, bleibt weg.
 * [cameraIds] kommt aus der Face-Konfiguration: null heißt die erste Kamera, leer heißt keine.
 * [hiddenTiles] blendet feste Kacheln aus; ihre Plätze bekommen Räume und Geräte.
 *
 * Das Layout hängt nur an IDs: Schaltet ein Licht, setzt sich nur seine Kachel neu zusammen.
 */
@Composable
fun ModularFace(
    home: HomeState,
    modifier: Modifier = Modifier,
    custom: Boolean = false,
    selection: List<String> = emptyList(),
    cameraIds: List<String>? = null,
    hiddenTiles: Set<FaceTile> = emptySet(),
    onOpenLevel: (String) -> Unit = {},
    onOpenCamera: (String) -> Unit = {},
    onOpenApp: (AppId) -> Unit = {},
) {
    val dimens = LocalDimens.current
    val allowed = remember(home) { { id: String -> home.allows(id) } }
    val showThermostat = FaceTile.Thermostat !in hiddenTiles
    val layout by remember(home, custom, selection, showThermostat) {
        derivedStateOf { faceLayout(home.devices, home.rooms, home.scenes, custom, selection, showThermostat, allowed) }
    }
    var openRoom by remember { mutableStateOf<String?>(null) }

    Box(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(dimens.gutter), contentAlignment = Alignment.Center) {
            val gap = dimens.gap
            val rows = 3
            val showHeader = FaceTile.Header !in hiddenTiles
            val header = if (showHeader) 52.dp else 0.dp
            val cell = (maxHeight - gap * (rows - 1) - 24.dp - header) / rows
            val columns = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(3, 6)
            val cellW = min(cell, (maxWidth - gap * (columns - 1)) / columns)

            val occupied = Array(rows) { BooleanArray(columns) }
            fun take(c: Cell): Cell? {
                if (c.x + c.w > columns || c.y + c.h > rows) return null
                for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) if (occupied[yy][xx]) return null
                for (yy in c.y until c.y + c.h) for (xx in c.x until c.x + c.w) occupied[yy][xx] = true
                return c
            }
            fun free(order: List<Int>) = buildList {
                for (yy in order) for (xx in 0 until columns) if (!occupied[yy][xx]) add(Cell(xx, yy))
            }
            val (thermostat, items) = layout
            val thermoCell = thermostat?.let { take(Cell(0, 0, 2, 2)) }
            val clockCell = if (FaceTile.Clock !in hiddenTiles) take(Cell(2, 0)) else null
            val cameras = faceCameras(cameraIds)
            val firstCameraCell = cameras.firstOrNull()?.let { take(Cell(2, 1)) }
            val weatherCell = when {
                FaceTile.Weather in hiddenTiles -> null
                columns >= 5 -> take(Cell(3, 0, 2, 1))
                else -> take(Cell(columns - 1, 0))
            }
            val dateCell = if (columns >= 6 && FaceTile.Date !in hiddenTiles) take(Cell(5, 0)) else null
            // Weitere Kameras rücken neben die erste, vor Räume und Geräte: erst mittlere Reihe, dann unten, dann oben.
            val cameraCells = listOfNotNull(firstCameraCell) +
                free(listOf(1, 2, 0)).take((cameras.size - 1).coerceAtLeast(0)).mapNotNull { take(it) }
            val itemCells = free((0 until rows).toList()).zip(items)

            val gridWidth = cellW * columns + gap * (columns - 1)
            Column {
                // Datum und Uhrzeit über dem Mosaik, damit das Face auch als Uhr taugt
                if (showHeader) FaceHeader(gridWidth, header, onOpenApp)
                Box(Modifier.width(gridWidth).height(cell * rows + gap * (rows - 1))) {
                    @Composable
                    fun Place(c: Cell, content: @Composable (Modifier) -> Unit) {
                        content(
                            Modifier
                                .offset(x = (cellW + gap) * c.x, y = (cell + gap) * c.y)
                                .size(width = cellW * c.w + gap * (c.w - 1), height = cell * c.h + gap * (c.h - 1)),
                        )
                    }
                    if (thermostat != null && thermoCell != null) Place(thermoCell) { FaceThermostat(home, thermostat, it) }
                    clockCell?.let { c -> Place(c) { ClockTile(it) { onOpenApp(AppId.WorldClock) } } }
                    cameraCells.zip(cameras).forEach { (c, cam) ->
                        key(cam.id) { Place(c) { CameraTile(cam, home, it, onClick = { onOpenCamera(cam.id) }) } }
                    }
                    weatherCell?.let { c -> Place(c) { WeatherTile(wide = c.w > 1, modifier = it) { onOpenApp(AppId.Weather) } } }
                    dateCell?.let { c -> Place(c) { DateTile(it) { onOpenApp(AppId.Calendar) } } }
                    itemCells.forEach { (c, item) ->
                        key(item.key) {
                            Place(c) { FaceItemTile(item, home, allowed, it, onOpenLevel, onOpenRoom = { id -> openRoom = id }) }
                        }
                    }
                }
            }
        }
        openRoom?.let { roomId ->
            RoomLightsSheet(home, roomId, allowed, onOpenLevel, onDismiss = { openRoom = null })
        }
    }
}

/** Datum und Uhrzeit als Kopfzeile. Eigene Funktion, damit der Minutentakt nur sie neu zeichnet. */
@Composable
private fun FaceHeader(width: Dp, height: Dp, onOpenApp: (AppId) -> Unit) {
    val now by rememberNow()
    Row(Modifier.width(width).height(height).padding(horizontal = 6.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) {
            Text(
                now.format(longDate).uppercase(Locale.GERMAN),
                Modifier.pressable(pressedScale = 0.97f) { onOpenApp(AppId.Calendar) }.padding(top = 6.dp),
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
        Text(
            now.format(timeFormat),
            Modifier.pressable(pressedScale = 0.95f) { onOpenApp(AppId.WorldClock) },
            fontFamily = InterDisplay, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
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
    onOpenLevel: (String) -> Unit,
    onOpenRoom: (String) -> Unit,
) {
    when (item) {
        is FaceItem.Single -> {
            val device by remember(home, item.id) { derivedStateOf { home.device(item.id) } }
            val d = device ?: return
            DeviceTile(
                device = d,
                onToggle = { home.toggle(d.id) },
                onOpenDetail = { if (d.kind.hasLevel) onOpenLevel(d.id) },
                subtitle = home.roomName(d.roomId),
                modifier = modifier,
            )
        }
        is FaceItem.RoomLights -> {
            val summary by remember(home, item.roomId) { derivedStateOf { roomLightSummary(home.devices, item.roomId, allowed) } }
            val scope = rememberCoroutineScope()
            RoomLightsTile(
                name = home.roomName(item.roomId),
                summary = summary,
                onToggle = {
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
                },
                onOpen = { onOpenRoom(item.roomId) },
                modifier = modifier,
            )
        }
        is FaceItem.SceneItem -> {
            val scene by remember(home, item.id) { derivedStateOf { home.scenes.firstOrNull { it.id == item.id } } }
            val s = scene ?: return
            SceneTile(s.name, s.icon, modifier) { home.activate(s) }
        }
    }
}

/**
 * Licht-Hauptschalter eines Raums im Stil der Gerätekacheln: Raumname und „2 von 5 an“.
 * Antippen schaltet alle Lichter aus, sobald eines an ist, sonst alle an; langes Drücken zeigt die einzelnen Lichter.
 */
@Composable
private fun RoomLightsTile(name: String, summary: RoomLightSummary, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier) {
    val on = summary.anyOn
    val fill by animateColorAsState(if (on) HdColors.TileOn else HdColors.GlassFill, tween(220), label = "fill")
    val title by animateColorAsState(if (on) HdColors.TextOnLight else HdColors.TextPrimary, tween(220), label = "title")
    val sub by animateColorAsState(if (on) HdColors.TextOnLightSecondary else HdColors.TextSecondary, tween(220), label = "sub")
    val iconTint by animateColorAsState(if (on) DeviceKind.Light.color else Color.White, tween(220), label = "icon")
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(onLongClick = onOpen, onClick = onToggle)
            .glass(RoundedCornerShape(LocalDimens.current.tileRadius), fill),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            DeviceGlyph(DeviceKind.Light, on, iconTint, (48 * unit).dp)
            Spacer(Modifier.height((10 * unit).dp))
            Text(name, color = title, fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(summary.label, color = sub, fontSize = (15 * unit).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SceneTile(name: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .glass(RoundedCornerShape(LocalDimens.current.tileRadius)),
        contentAlignment = Alignment.Center,
    ) {
        val unit = maxWidth.value / 160f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size((44 * unit).dp))
            Spacer(Modifier.height((12 * unit).dp))
            Text(name, fontSize = (18 * unit).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text("Szene", fontSize = (15 * unit).sp, color = HdColors.TextSecondary, maxLines = 1)
        }
    }
}

/** Die einzelnen Lichter eines Raums über dem Face, geöffnet per langem Druck auf den Hauptschalter. */
@Composable
private fun RoomLightsSheet(home: HomeState, roomId: String, allowed: (String) -> Boolean, onOpenLevel: (String) -> Unit, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val lights by remember(home, roomId) { derivedStateOf { roomLights(home.devices, roomId, allowed) } }
    val summary by remember(home, roomId) { derivedStateOf { roomLightSummary(home.devices, roomId, allowed) } }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(HdColors.Scrim)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(minOf(maxWidth * 0.8f, 900.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .glass(RoundedCornerShape(40.dp), Color(0xE61C1F26), useBackdrop = false)
                .padding(28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(home.roomName(roomId), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(summary.label, fontSize = 17.sp, color = HdColors.TextSecondary)
                }
                Text(
                    if (summary.anyOn) "Alle aus" else "Alle an",
                    Modifier
                        .pressable(pressedScale = 0.93f) {
                            val s = summary
                            scope.launch {
                                try {
                                    home.setLights(s.ids, on = s.nextOn)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                }
                            }
                        }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(20.dp))
            TileGrid(
                devices = lights,
                columns = 4,
                onToggle = { home.toggle(it.id) },
                onOpenDetail = { onDismiss(); onOpenLevel(it.id) },
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun ClockTile(modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    BoxWithConstraints(
        modifier.pressable(pressedScale = 0.95f, onClick = onClick).glass(RoundedCornerShape(LocalDimens.current.tileRadius)),
        contentAlignment = Alignment.Center,
    ) {
        // Wochentag und Tag im unteren Teil des Zifferblatts, wie eine Komplikation
        Text(
            now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix(".").uppercase(Locale.GERMAN) + " ${now.dayOfMonth}",
            Modifier.align(Alignment.BottomCenter).padding(bottom = maxHeight * 0.24f),
            fontSize = (maxWidth.value * 0.085f).sp, fontWeight = FontWeight.Bold, color = HdColors.Accent,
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
    Box(modifier.pressable(pressedScale = 0.96f, onClick = onClick).clip(RoundedCornerShape(LocalDimens.current.tileRadius))) {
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

@Composable
private fun WeatherTile(wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
    Box(modifier.pressable(pressedScale = 0.96f, onClick = onClick).glass(RoundedCornerShape(LocalDimens.current.tileRadius)).padding(20.dp)) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text("Zuhause", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.Light, fontSize = if (wide) 64.sp else 48.sp, letterSpacing = (-0.02).em)
        }
        if (wide) {
            WeatherGlyph(weather.condition, weather.night, Modifier.align(Alignment.TopEnd).size(44.dp))
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(weather.condition.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = 15.sp, color = HdColors.TextSecondary)
        }
    }
}

@Composable
private fun DateTile(modifier: Modifier, onClick: () -> Unit) {
    val now by rememberNow()
    Column(
        modifier.pressable(pressedScale = 0.95f, onClick = onClick).glass(RoundedCornerShape(LocalDimens.current.tileRadius)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            Text(now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(now.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN).removeSuffix("."), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = HdColors.TextSecondary)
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
