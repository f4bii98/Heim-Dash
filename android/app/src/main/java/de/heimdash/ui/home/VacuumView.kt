package de.heimdash.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import de.heimdash.R
import de.heimdash.assistant.ActionDispatcher
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.data.RoomIcon
import de.heimdash.data.VacuumActivity
import de.heimdash.data.VacuumCommand
import de.heimdash.data.VacuumFeature
import de.heimdash.data.VacuumInfo
import de.heimdash.data.VacuumRoom
import de.heimdash.data.VacuumRoomMode
import de.heimdash.data.fanSpeedLabel
import de.heimdash.data.vacuumDisplayName
import de.heimdash.ui.components.AppScaffold
import de.heimdash.ui.components.EdgeBackground
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private val VacuumBgTop = Color(0xFF0F1A24)
private val VacuumBgBottom = Color(0xFF04070B)
private val Tile = Color.White.copy(alpha = 0.07f)
private val TileLine = Color.White.copy(alpha = 0.08f)
private val Soft = Color.White.copy(alpha = 0.62f)
private val Accent = HdColors.Vacuum
private val MopBlue = Color(0xFF0A84FF)
private val Danger = Color(0xFFFF453A)
/** Fläche hinter der Karte; passt zu Weiß nach [DarkMap]. */
private val MapCard = Color(0xFF0C0E12)

/** Zuletzt geladene Karte je Sauger, damit die Ansicht nicht leer anfängt. */
private val mapCache = ConcurrentHashMap<String, ImageBitmap>()

/**
 * Vollansicht des Saugroboters im Stil der HeimDash-Apps: links die Karte aus Home Assistant (bei Dreame
 * `camera.*_map`, beim Reinigen alle paar Sekunden neu), ohne Karte eine große Raumauswahl; rechts Zustand, Akku,
 * Fortschritt, Pause/Fortsetzen/Zur Station, Räume und Saugstufe. Räume antippen wählt sie aus (die Reihenfolge
 * zählt), dann „Saugen“ oder „Wischen“; Wischen fragt vorher nach, weil der Mopp lange trocknen muss.
 */
@Composable
fun VacuumHost(home: HomeState, id: String, onClose: () -> Unit) {
    val device by remember(home, id) { derivedStateOf { home.device(id)?.takeIf { it.kind == DeviceKind.Vacuum } } }
    val d = device ?: return
    val info = d.vacuum ?: return
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember(id) { mutableStateOf<List<String>>(emptyList()) }
    var askMop by remember { mutableStateOf(false) }
    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "Der Sauger hat den Befehl nicht angenommen."
            } finally {
                busy = false
            }
        }
    }
    fun clean(mop: Boolean) {
        val rooms = selected
        run {
            if (rooms.isEmpty()) home.vacuumCommand(id, VacuumCommand.Start, mop) else home.vacuumCleanRooms(id, rooms, mop)
            selected = emptyList()
        }
    }
    VacuumView(
        name = vacuumDisplayName(d.name), info = info, error = error, busy = busy, selected = selected,
        onCommand = { c -> run { home.vacuumCommand(id, c) } },
        onFanSpeed = { s -> run { home.vacuumFanSpeed(id, s) } },
        onToggleRoom = { r -> selected = if (r in selected) selected - r else selected + r },
        onClearRooms = { selected = emptyList() },
        onSweep = { clean(mop = false) },
        onMop = { askMop = true },
        onClose = onClose,
    )
    MopConfirm(
        visible = askMop,
        onConfirm = { askMop = false; clean(mop = true) },
        onCancel = { askMop = false },
    )
}

@Composable
private fun VacuumView(
    name: String,
    info: VacuumInfo,
    error: String?,
    busy: Boolean,
    selected: List<String>,
    onCommand: (VacuumCommand) -> Unit,
    onFanSpeed: (String) -> Unit,
    onToggleRoom: (String) -> Unit,
    onClearRooms: () -> Unit,
    onSweep: () -> Unit,
    onMop: () -> Unit,
    onClose: () -> Unit,
) {
    val rooms = info.rooms.takeIf { info.roomMode != VacuumRoomMode.None }.orEmpty()
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(VacuumBgTop, VacuumBgBottom)))
            // Tippen auf die Fläche tut nichts, damit es nicht an die Faces darunter geht.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        AppScaffold(
            title = name,
            background = EdgeBackground.Solid(VacuumBgBottom),
            actions = { info.battery?.let { BatteryChip(it, info.charging || info.activity == VacuumActivity.Docked) } },
        ) { padding ->
            Row(
                Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(start = 28.dp, end = 28.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Links: Karte oder große Raumauswahl.
                Box(Modifier.weight(1.1f).fillMaxHeight()) {
                    val map = info.mapCamera
                    if (map != null) {
                        VacuumMap(map, live = info.busy || info.activity == VacuumActivity.Paused, Modifier.fillMaxSize())
                    } else if (rooms.isNotEmpty()) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            RoomsHeader(selected.isNotEmpty(), onClearRooms)
                            Spacer(Modifier.height(12.dp))
                            RoomGrid(rooms, selected, info, columns = 2, enabled = !busy, onToggle = onToggleRoom)
                        }
                    } else {
                        StatusHero(info, Modifier.align(Alignment.Center), large = true)
                    }
                }
                // Rechts: Zustand, Befehle, Räume, Saugstufe; unten die Aktion zur Auswahl.
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if (info.mapCamera != null || rooms.isNotEmpty()) StatusHero(info, Modifier.fillMaxWidth(), large = false)
                        Controls(info, busy, onCommand)
                        AnimatedVisibility(error != null, enter = fadeIn(), exit = fadeOut()) {
                            Text(
                                error.orEmpty(),
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Danger.copy(alpha = 0.16f)).padding(horizontal = 18.dp, vertical = 12.dp),
                                fontSize = 17.sp, color = Color(0xFFFFB4AE), maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (info.mapCamera != null && rooms.isNotEmpty()) {
                            Column {
                                RoomsHeader(selected.isNotEmpty(), onClearRooms)
                                Spacer(Modifier.height(10.dp))
                                RoomGrid(rooms, selected, info, columns = 3, enabled = !busy, onToggle = onToggleRoom)
                            }
                        }
                        if (info.supports(VacuumFeature.FanSpeed) && info.fanSpeeds.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionTitle("Saugstufe")
                                Segmented(info.fanSpeeds.map { it to fanSpeedLabel(it) }, info.fanSpeed, enabled = !busy, onSelect = onFanSpeed)
                            }
                        }
                    }
                    CleanBar(info, rooms, selected, busy, onSweep, onMop, Modifier.padding(top = 12.dp))
                }
            }
        }
        GlassCloseButton(onClose, Modifier.padding(20.dp), useBackdrop = false)
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Karte
// ----------------------------------------------------------------------------------------------------------------

/**
 * Karte aus der Kamera-Entität des Saugers, eingepasst auf heller Fläche. Beim Reinigen alle 4 Sekunden neu, sonst
 * alle 30 Sekunden; nur solange die App läuft.
 */
@Composable
private fun VacuumMap(entityId: String, live: Boolean, modifier: Modifier) {
    var image by remember(entityId) { mutableStateOf(mapCache[entityId]) }
    var failed by remember(entityId) { mutableStateOf(false) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(entityId, live, running) {
        if (!running) return@LaunchedEffect
        while (true) {
            val next = HomeAssistant.vacuumMap(entityId)
            if (next != null) {
                image = next
                mapCache[entityId] = next
                failed = false
            } else if (image == null) failed = true
            delay(if (live) 4_000 else 30_000)
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(28.dp)).background(MapCard).border(1.dp, TileLine, RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(image, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(400)) }, label = "vacuumMap") { bitmap ->
            if (bitmap != null) {
                // Ganz sichtbar (Fit) mit Rand, damit die abgerundeten Ecken nichts abschneiden; dunkel eingefärbt.
                Image(
                    bitmap, contentDescription = "Karte des Saugroboters", contentScale = ContentScale.Fit,
                    colorFilter = DarkMap,
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ic_robot_vacuum), null, tint = Soft, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(if (failed) "Karte nicht verfügbar" else "Karte lädt …", fontSize = 16.sp, color = Soft)
                }
            }
        }
    }
}

/**
 * Macht die helle Karte dunkel, ohne die Farben zu verlieren: Helligkeit umkehren und den Farbton um 180° drehen (wie
 * CSS `invert(1) hue-rotate(180deg)`). Weiß wird fast Schwarz wie [MapCard], helle Raumfarben werden satte dunkle Töne
 * gleicher Farbe, dunkle Wände hell. Durchsichtiges bleibt durchsichtig.
 */
private val DarkMap: ColorFilter = run {
    // Farbtonmatrix für 180° (cos = -1, sin = 0); Invertieren ergibt −H·v + 255, da jede Zeile von H die Summe 1 hat.
    val h = floatArrayOf(-0.574f, 1.43f, 0.144f, 0.426f, 0.43f, 0.144f, 0.426f, 1.43f, -0.856f)
    val k = 0.86f
    val floor = 12f
    ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                -h[0] * k, -h[1] * k, -h[2] * k, 0f, 255f * k + floor,
                -h[3] * k, -h[4] * k, -h[5] * k, 0f, 255f * k + floor + 2f,
                -h[6] * k, -h[7] * k, -h[8] * k, 0f, 255f * k + floor + 6f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

// ----------------------------------------------------------------------------------------------------------------
// Zustand und Befehle
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun StatusHero(info: VacuumInfo, modifier: Modifier, large: Boolean) {
    val tint by animateColorAsState(
        when {
            info.activity == VacuumActivity.Error -> Danger
            info.mopping && info.activity == VacuumActivity.Cleaning -> MopBlue
            info.busy || info.activity == VacuumActivity.Paused -> Accent
            else -> Color.White.copy(alpha = 0.16f)
        },
        tween(300), label = "vacuumTint",
    )
    Column(modifier, horizontalAlignment = if (large) Alignment.CenterHorizontally else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (large) 88.dp else 56.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_robot_vacuum), null, tint = Color.White, modifier = Modifier.size(if (large) 50.dp else 32.dp))
            }
            if (!large) Spacer(Modifier.width(16.dp))
            if (!large) Column(Modifier.weight(1f)) { StatusTexts(info, 32.sp) }
        }
        if (large) {
            Spacer(Modifier.height(18.dp))
            StatusTexts(info, 56.sp, center = true)
        }
        val progress = info.progress?.takeIf { it in 0..100 }
        val active = info.activeRooms.mapNotNull(info::roomName)
        if (progress != null) {
            Spacer(Modifier.height(12.dp))
            ProgressBar(progress / 100f, if (info.mopping) MopBlue else Accent)
        } else if (active.size >= 2) {
            Spacer(Modifier.height(12.dp))
            RoomSteps(active, info.currentRoom, if (info.mopping) MopBlue else Accent)
        }
    }
}

@Composable
private fun StatusTexts(info: VacuumInfo, size: androidx.compose.ui.unit.TextUnit, center: Boolean = false) {
    val label = when {
        info.activity == VacuumActivity.Cleaning && info.mopping -> "Wischt"
        info.activity == VacuumActivity.Cleaning -> "Saugt"
        else -> info.activity.label
    }
    AnimatedContent(label, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "vacuumLabel") { text ->
        Text(
            text, style = TextStyle(fontFamily = InterDisplay), fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.05f,
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else TextAlign.Start,
        )
    }
    val active = info.activeRooms.mapNotNull(info::roomName)
    val parts = buildList {
        when {
            info.activity == VacuumActivity.Error && info.error != null -> add(info.error)
            info.currentRoom != null -> add(info.currentRoom)
            active.isNotEmpty() -> add(de.heimdash.data.roomList(active))
        }
        if (info.busy || info.activity == VacuumActivity.Paused) {
            info.cleaningMinutes?.takeIf { it > 0 }?.let { add("$it Min") }
            info.cleanedArea?.takeIf { it > 0 }?.let { add("$it m²") }
        }
    }
    if (parts.isNotEmpty()) {
        Text(
            parts.joinToString(" · "), fontSize = 17.sp, color = if (info.activity == VacuumActivity.Error) Color(0xFFFFB4AE) else Soft,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ProgressBar(fraction: Float, color: Color) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "vacuumProgress")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(Tile)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(12.dp))
        Text("${(fraction * 100).toInt()} %", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White, style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

/** Räume des Auftrags; erledigte und der aktuelle sind gefärbt. Bricht um statt über den Rand zu laufen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomSteps(rooms: List<String>, current: String?, color: Color) {
    val at = current?.let(rooms::indexOf) ?: -1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rooms.forEachIndexed { i, room ->
            val done = i <= at
            Text(
                room,
                Modifier.clip(CircleShape).background(if (done) color.copy(alpha = if (i == at) 1f else 0.4f) else Tile).padding(horizontal = 10.dp, vertical = 5.dp),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
            )
        }
    }
}

@Composable
private fun Controls(info: VacuumInfo, busy: Boolean, onCommand: (VacuumCommand) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            info.activity == VacuumActivity.Paused ->
                Pill(R.drawable.ic_play_arrow, "Fortsetzen", info.canStart && !busy, fill = Accent) { onCommand(VacuumCommand.Start) }
            info.busy ->
                Pill(R.drawable.ic_pause, "Pause", info.canPause && !busy, fill = Color.White, ink = Color.Black) { onCommand(VacuumCommand.Pause) }
        }
        Pill(R.drawable.ic_home, "Zur Station", info.canReturn && !busy) { onCommand(VacuumCommand.Return) }
        if (info.canLocate) Pill(R.drawable.ic_search, "Suchen", !busy) { onCommand(VacuumCommand.Locate) }
    }
}

/**
 * Aktion zur Auswahl: „Saugen“ (Standard, hervorgehoben) und „Wischen“ (mit Rückfrage). Ohne Auswahl gilt sie für die
 * ganze Wohnung; während er reinigt, gibt es keine.
 */
@Composable
private fun CleanBar(info: VacuumInfo, rooms: List<VacuumRoom>, selected: List<String>, busy: Boolean, onSweep: () -> Unit, onMop: () -> Unit, modifier: Modifier) {
    val idle = info.activity != VacuumActivity.Cleaning && info.activity != VacuumActivity.Unavailable
    if (!idle || !info.canStart && selected.isEmpty()) return
    val target = when {
        selected.isEmpty() -> "ganze Wohnung"
        selected.size == 1 -> rooms.firstOrNull { it.id == selected.single() }?.name ?: "1 Raum"
        else -> "${selected.size} Räume"
    }
    Column(modifier) {
        Text(
            if (selected.isEmpty()) "Ganze Wohnung" else "Auswahl: $target",
            fontSize = 15.sp, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill(R.drawable.ic_robot_vacuum, "Saugen", !busy, fill = Accent, large = true, modifier = Modifier.weight(1.4f), onClick = onSweep)
            if (info.canChooseMode) {
                Pill(R.drawable.ic_water_drop, "Wischen", !busy, large = true, modifier = Modifier.weight(1f), onClick = onMop)
            }
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Räume
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun RoomsHeader(hasSelection: Boolean, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionTitle("Räume", Modifier.weight(1f))
        AnimatedVisibility(hasSelection, enter = fadeIn(), exit = fadeOut()) {
            Text(
                "Auswahl aufheben", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Accent,
                modifier = Modifier.pressable(pressedScale = 0.94f, onClick = onClear).padding(vertical = 6.dp, horizontal = 4.dp),
            )
        }
    }
}

/**
 * Räume als festes Raster mit [columns] Spalten, das immer in die verfügbare Breite passt: Symbol, Name einzeilig mit
 * Ellipse, rechts die Reihenfolge der Auswahl bzw. ein Punkt für den Raum, der gerade gereinigt wird.
 */
@Composable
private fun RoomGrid(rooms: List<VacuumRoom>, selected: List<String>, info: VacuumInfo, columns: Int, enabled: Boolean, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rooms.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { room ->
                    val order = selected.indexOf(room.id)
                    val cleaning = room.name == info.currentRoom || room.id in info.activeRooms
                    RoomChip(room, order, cleaning, large = columns <= 2, enabled = enabled, modifier = Modifier.weight(1f)) { onToggle(room.id) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RoomChip(room: VacuumRoom, order: Int, cleaning: Boolean, large: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val chosen = order >= 0
    val fill by animateColorAsState(if (chosen) Accent else Tile, tween(180), label = "roomFill")
    val ink = if (chosen) Color(0xFF04201C) else Color.White
    val shape = RoundedCornerShape(if (large) 20.dp else 16.dp)
    Row(
        modifier
            .height(if (large) 64.dp else 48.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .pressable(pressedScale = 0.95f, onClick = { if (enabled) onClick() })
            .clip(shape)
            .background(fill)
            .border(1.dp, if (chosen) Color.Transparent else TileLine, shape)
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(RoomIcon.guess(room.name).icon), null, tint = ink, modifier = Modifier.size(if (large) 26.dp else 20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            room.name, Modifier.weight(1f), fontSize = if (large) 18.sp else 15.sp, fontWeight = FontWeight.SemiBold, color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        when {
            chosen -> Box(
                Modifier.padding(start = 6.dp).size(22.dp).clip(CircleShape).background(Color(0xFF04201C)),
                contentAlignment = Alignment.Center,
            ) { Text("${order + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Accent) }
            cleaning -> Box(Modifier.padding(start = 6.dp).size(9.dp).clip(CircleShape).background(Accent))
        }
    }
}

// ----------------------------------------------------------------------------------------------------------------
// Bausteine
// ----------------------------------------------------------------------------------------------------------------

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
}

/** Akku oben rechts im Kopf: gezeichnete Batterie mit Pluspol, Füllstand innen; unter 20 % rot, beim Laden grün mit Blitz. */
@Composable
private fun BatteryChip(level: Int, charging: Boolean) {
    val color = when {
        level < 20 -> Danger
        charging -> Color(0xFF30D158)
        else -> Color.White
    }
    Row(
        Modifier.semantics { contentDescription = "Akku $level Prozent" + if (charging) ", lädt" else "" }
            .clip(CircleShape).background(Tile).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BatteryIcon(level / 100f, color, charging, Modifier.width(38.dp).height(18.dp))
        Spacer(Modifier.width(9.dp))
        Text("$level %", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"))
    }
}

/** Batterie wie in der Statusleiste von iOS: Rahmen, Pluspol rechts, Füllstand innen, beim Laden ein Blitz darüber. */
@Composable
private fun BatteryIcon(fraction: Float, fill: Color, charging: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 1.6.dp.toPx()
        val nub = 2.5.dp.toPx()
        val bodyW = size.width - nub - 1.dp.toPx()
        val r = 4.dp.toPx()
        drawRoundRect(
            Soft, topLeft = Offset(stroke / 2, stroke / 2), size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = CornerRadius(r), style = Stroke(stroke),
        )
        // Pluspol
        val nubH = size.height * 0.38f
        drawRoundRect(
            Soft, topLeft = Offset(size.width - nub, (size.height - nubH) / 2), size = Size(nub, nubH),
            cornerRadius = CornerRadius(nub / 2),
        )
        val inset = stroke + 1.5.dp.toPx()
        val innerW = (bodyW - 2 * inset) * fraction.coerceIn(0f, 1f)
        if (innerW > 0f) {
            drawRoundRect(
                fill, topLeft = Offset(inset, inset), size = Size(innerW.coerceAtLeast(1.5.dp.toPx()), size.height - 2 * inset),
                cornerRadius = CornerRadius(r * 0.55f),
            )
        }
        if (charging) {
            // Blitz mittig im Körper, mit dunklem Rand, damit er auf der grünen Füllung lesbar bleibt.
            val cx = bodyW / 2
            val h = size.height * 0.78f
            val w = h * 0.55f
            val top = (size.height - h) / 2
            val bolt = Path().apply {
                moveTo(cx + w * 0.15f, top)
                lineTo(cx - w * 0.5f, top + h * 0.56f)
                lineTo(cx - w * 0.02f, top + h * 0.56f)
                lineTo(cx - w * 0.15f, top + h)
                lineTo(cx + w * 0.5f, top + h * 0.42f)
                lineTo(cx + w * 0.02f, top + h * 0.42f)
                close()
            }
            drawPath(bolt, Color.Black.copy(alpha = 0.55f), style = Stroke(1.6.dp.toPx()))
            drawPath(bolt, Color.White)
        }
    }
}

@Composable
private fun Pill(
    icon: Int,
    label: String,
    enabled: Boolean,
    fill: Color = Tile,
    ink: Color = if (fill == Tile) Color.White else Color(0xFF04201C),
    large: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(if (large) 60.dp else 50.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(pressedScale = 0.94f, onClick = { if (enabled) onClick() })
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(if (large) 26.dp else 22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = if (large) 19.sp else 17.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
}

/** Segmentauswahl wie unter iOS, etwa für die Saugstufe. */
@Composable
private fun Segmented(options: List<Pair<String, String>>, selected: String?, enabled: Boolean, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Tile).padding(4.dp)) {
        options.forEach { (key, label) -> SegmentItem(label, key == selected, enabled) { if (key != selected) onSelect(key) } }
    }
}

@Composable
private fun RowScope.SegmentItem(label: String, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (chosen) Color.White.copy(alpha = 0.9f) else Color.Transparent, tween(180), label = "segment")
    Text(
        label,
        Modifier
            .weight(1f)
            .alpha(if (enabled) 1f else 0.5f)
            .pressable(pressedScale = 0.95f, onClick = { if (enabled) onClick() })
            .clip(CircleShape)
            .background(fill)
            .padding(vertical = 10.dp),
        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (chosen) Color.Black else Color.White,
        textAlign = TextAlign.Center, maxLines = 1,
    )
}

/** Rückfrage vor dem Wischen, mit demselben Satz wie der Sprachassistent. */
@Composable
private fun MopConfirm(visible: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(visible, enter = scaleIn(initialScale = 0.92f) + fadeIn(), exit = scaleOut(targetScale = 0.95f) + fadeOut()) {
                Column(
                    Modifier
                        .widthIn(max = 560.dp)
                        .clip(RoundedCornerShape(36.dp))
                        .background(Color(0xFF1C2530))
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(72.dp).clip(CircleShape).background(MopBlue), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_water_drop), null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Wirklich wischen?", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        ActionDispatcher.MopQuestion.substringBefore(" Wirklich"), fontSize = 19.sp, color = Soft, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(26.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pill(R.drawable.ic_close, "Abbrechen", true, large = true, modifier = Modifier.weight(1f), onClick = onCancel)
                        Pill(R.drawable.ic_water_drop, "Wischen", true, fill = MopBlue, ink = Color.White, large = true, modifier = Modifier.weight(1f), onClick = onConfirm)
                    }
                }
            }
        }
    }
}
