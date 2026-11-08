package de.heimdash.ui.faces

import de.heimdash.ui.components.SquircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import de.heimdash.data.EntityAccess
import de.heimdash.data.FaceTile
import de.heimdash.data.SlotKeys
import de.heimdash.data.automaticSelection
import de.heimdash.ui.cameras.cameraList
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import de.heimdash.R
import de.heimdash.data.ColorAuto
import de.heimdash.data.ColorOriginal
import de.heimdash.data.FaceColors
import de.heimdash.data.FaceConfig
import de.heimdash.data.FaceFont
import de.heimdash.data.FaceKind
import de.heimdash.data.HomeState
import de.heimdash.data.WidgetKind
import de.heimdash.data.WidgetSlots
import de.heimdash.data.resolveFaceColor
import de.heimdash.ui.cameras.CamerasFace
import de.heimdash.ui.cameras.LocalCamerasLive
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.theme.HdColors
import java.time.LocalDateTime
import java.util.Locale

/**
 * Zeichnet ein Face nach seiner Konfiguration. Im Editor macht [onWidgetSlot] die Widget-Plätze antippbar,
 * sonst öffnen die Widgets über [onOpenApp] ihre App.
 */
@Composable
fun FaceContent(
    config: FaceConfig,
    home: HomeState,
    onOpenLevel: (String) -> Unit = {},
    onOpenCamera: (String) -> Unit = {},
    onOpenApp: (AppId) -> Unit = {},
    widgetSlot: Int? = null,
    onWidgetSlot: ((Int) -> Unit)? = null,
    arrange: FaceArrange? = null,
) {
    val now by rememberNow()
    val color = resolveFaceColor(config.color, now)
    when (config.kind) {
        FaceKind.Home -> ModularFace(
            home, custom = config.customDevices, selection = config.devices, cameraIds = config.cameras, hiddenTiles = config.hiddenTiles,
            arrangement = config.arrangement, arrange = arrange, onOpenLevel = onOpenLevel, onOpenCamera = onOpenCamera, onOpenApp = onOpenApp,
        )
        FaceKind.Widgets -> WidgetsFace(home, config.widgets, color, selected = widgetSlot, onSlot = onWidgetSlot, onOpenApp = onOpenApp)
        FaceKind.Digital -> DigitalFace(color = color, font = config.font)
        FaceKind.Stacked -> StackedFace(color = color, font = config.font)
        FaceKind.Analog -> AnalogFace(color = color, style = config.style)
        FaceKind.Sculpted -> SculptedFace(color = color)
        FaceKind.Weather -> WeatherFace()
        FaceKind.WorldClock -> WorldClockFace()
        FaceKind.Music -> MusicFace()
        FaceKind.Photos -> PhotoFace(style = config.style, color = color, font = config.font)
        FaceKind.Calendar -> CalendarFace()
        FaceKind.Cameras -> CamerasFace(home, onOpen = { onOpenCamera(it.id) })
    }
}

/** Ob auf dem Face dunkle Bedienelemente (Seitenpunkte) besser lesbar sind. */
fun FaceConfig.isLight(now: LocalDateTime): Boolean = when (kind) {
    FaceKind.Analog, FaceKind.Sculpted -> resolveFaceColor(color, now)?.isLight ?: kind.lightBackground
    else -> kind.lightBackground
}

/** Farbe des Punkts „Original“ in der Farbauswahl. */
private fun FaceKind.originalSwatch(): Color = when (this) {
    FaceKind.Widgets -> Color(0xFFFFD60A)
    FaceKind.Stacked -> Color(0xFFB9EDC7)
    FaceKind.Analog -> Color(0xFF3E9B66)
    FaceKind.Sculpted -> Color(0xFFE0BCB9)
    else -> Color.White
}

/** Ein Face in klein, gerendert in voller Bildschirmgröße [screen] und verkleinert auf [size]. */
@Composable
fun FaceThumbnail(
    config: FaceConfig,
    home: HomeState,
    screen: DpSize,
    size: DpSize,
    modifier: Modifier = Modifier,
    widgetSlot: Int? = null,
    onWidgetSlot: ((Int) -> Unit)? = null,
    arrange: FaceArrange? = null,
) {
    val scale = minOf(size.width / screen.width, size.height / screen.height)
    Box(modifier.size(size).clip(SquircleShape(22.dp)), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .requiredSize(screen)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .background(Color.Black),
        ) {
            // Vorschauen zeigen ein Kamerabild, laden aber nicht laufend nach.
            CompositionLocalProvider(LocalCamerasLive provides false) {
                FaceContent(config, home, widgetSlot = widgetSlot, onWidgetSlot = onWidgetSlot, arrange = arrange)
            }
        }
    }
}

// ---------------------------------------------------------------- Galerie

/**
 * Bedienelemente der Face-Galerie (langer Druck auf ein Face): oben der Name, unten „Anpassen“
 * und „Entfernen“, rechts unten das Plus zum Hinzufügen. Gewischt wird weiter im Pager darunter.
 */
/**
 * Bearbeiten wie bei der Apple Watch: oben der Name des Faces, rechts „Fertig“, links oben am Face ein Minus zum
 * Entfernen (mit Rückfrage) und darunter „Anpassen“. Neue Faces kommen über das Plus links oben (hinter dem aktuellen) oder die Karte „Neu“ am Ende.
 */
@Composable
fun FaceGalleryControls(
    config: FaceConfig?,
    canRemove: Boolean,
    onCustomize: () -> Unit,
    onRemove: () -> Unit,
    onAdd: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmRemove by remember(config?.id) { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        AnimatedContent(config?.kind?.label ?: "Neu", Modifier.align(Alignment.TopCenter).padding(top = 22.dp), transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "faceName") { name ->
            Text(name.uppercase(Locale.GERMAN), fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.1.em)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 24.dp)) { GalleryPill("Fertig", onDone) }
        // Plus links oben fügt ein neues Face direkt hinter dem aktuellen ein, ohne bis zur Karte „Neu“ zu wischen.
        if (config != null) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 12.dp, start = 24.dp)
                    .size(60.dp)
                    .pressable(pressedScale = 0.9f, onClick = onAdd)
                    .glass(CircleShape, HdColors.GlassFillStrong, useBackdrop = false),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 24.dp, height = 3.dp).clip(CircleShape).background(Color.White))
                Box(Modifier.size(width = 3.dp, height = 24.dp).clip(CircleShape).background(Color.White))
            }
        }
        if (config != null && canRemove) {
            // Minus an der linken oberen Ecke des verkleinerten Faces.
            Box(
                Modifier
                    .offset(x = maxWidth * 0.17f - 22.dp, y = maxHeight * 0.17f - 22.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF453A))
                    .pressable(pressedScale = 0.85f, onClick = { confirmRemove = true }),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 18.dp, height = 3.dp).clip(CircleShape).background(Color.White))
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                config == null -> Unit
                confirmRemove -> {
                    GalleryPill("Abbrechen", { confirmRemove = false })
                    GalleryPill("Face entfernen", { confirmRemove = false; onRemove() }, danger = true)
                }
                config.kind.customizable -> GalleryPill("Anpassen", onCustomize)
            }
        }
    }
}

@Composable
private fun GalleryPill(label: String, onClick: () -> Unit, danger: Boolean = false) {
    Text(
        label,
        Modifier
            .height(60.dp)
            .pressable(pressedScale = 0.93f, onClick = onClick)
            .glass(SquircleShape(30.dp), if (danger) Color(0x55FF453A) else HdColors.GlassFillStrong, useBackdrop = false)
            .padding(horizontal = 34.dp, vertical = 16.dp),
        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (danger) Color(0xFFFFD6D3) else Color.White,
    )
}

/** Auswahl zum Hinzufügen: alle Face-Arten als kleine Live-Vorschau zum Durchwischen. */
@Composable
fun AddFaceSheet(home: HomeState, screen: DpSize, onPick: (FaceKind) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(20.dp)
                .glass(SquircleShape(40.dp), Color(0xE61C1F26), useBackdrop = false)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = 26.dp),
        ) {
            Text("Face hinzufügen", Modifier.padding(horizontal = 32.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Antippen fügt es hinter dem aktuellen Face ein.", Modifier.padding(horizontal = 32.dp), fontSize = 16.sp, color = HdColors.TextSecondary)
            Spacer(Modifier.height(20.dp))
            val card = DpSize(300.dp, 300.dp * screen.height.value / screen.width.value)
            LazyRow(contentPadding = PaddingValues(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                items(FaceKind.entries) { kind ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.95f) { onPick(kind) }) {
                        FaceThumbnail(FaceConfig(-1, kind), home, screen, card, Modifier.border(1.5.dp, Color.White.copy(alpha = 0.3f), SquircleShape(22.dp)))
                        Spacer(Modifier.height(10.dp))
                        Text(kind.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Editor

private enum class EditTab(val label: String) { Style("STIL"), Color("FARBE"), Font("SCHRIFT"), Widgets("WIDGETS"), Devices("GERÄTE"), Cameras("KAMERAS"), Arrange("ANORDNEN") }

/**
 * Anpassen-Editor wie bei HomeView: oben die Reiter, in der Mitte die Vorschau mit weißem Rahmen,
 * rechts die Auswahl (Farbpunkte, Stile, Schriften oder Widgets), unten „Automatisch“ für die
 * tageszeitabhängige Farbe, links unten Abbrechen und rechts unten Übernehmen. Für die Geräte des
 * Home-Faces rückt die Vorschau nach links und macht Platz für die Liste.
 */
@Composable
fun FaceEditor(initial: FaceConfig, home: HomeState, onDone: (FaceConfig) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf(initial) }
    val kind = initial.kind
    val tabs = buildList {
        if (kind.styles.isNotEmpty()) add(EditTab.Style)
        if (kind.colors) add(EditTab.Color)
        if (kind.fonts) add(EditTab.Font)
        if (kind.widgets) add(EditTab.Widgets)
        if (kind.devices) add(EditTab.Devices)
        if (kind.cameras) add(EditTab.Cameras)
        if (kind.devices) add(EditTab.Arrange)
    }
    var tab by remember { mutableStateOf(tabs.first()) }
    // Anordnen: Wer in der Automatik etwas ändert, wechselt zur eigenen Auswahl und behält die aktuelle Anordnung.
    val firstCamera = cameraList().firstOrNull()?.id
    val arrange = remember(home, firstCamera) {
        FaceArrange(
            onChange = { slots -> draft = draft.toCustom(home).copy(arrangement = slots) },
            onRemove = { key ->
                val tile = SlotKeys.tile(key)
                draft = when {
                    tile != null -> draft.copy(hiddenTiles = draft.hiddenTiles + tile)
                    key.startsWith(SlotKeys.CameraPrefix) ->
                        draft.copy(cameras = (draft.cameras ?: listOfNotNull(firstCamera)) - key.removePrefix(SlotKeys.CameraPrefix))
                    else -> draft.toCustom(home).let { it.copy(devices = it.devices - key) }
                }.let { d -> d.copy(arrangement = d.arrangement?.filter { it.key != key }) }
            },
        )
    }
    // Im Widgets-Reiter zuerst der erste freie Platz, dort will man meist etwas hinzufügen.
    var slot by remember { mutableIntStateOf(initial.widgets.indexOfFirst { it == null }.coerceAtLeast(0)) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0C0E12))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val screen = DpSize(maxWidth, maxHeight)
        // Unten kein Abstand: Die Listen rechts laufen bis an den Rand, Abbrechen und Übernehmen stehen oben.
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 28.dp, end = 28.dp, top = 18.dp)) {
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                EditorButton(R.drawable.ic_close, "Abbrechen", Color.White.copy(alpha = 0.16f), Modifier, onCancel)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    tabs.forEach { t ->
                        val alpha by animateFloatAsState(if (t == tab) 1f else 0.45f, tween(180), label = "tab")
                        Text(
                            t.label,
                            Modifier.graphicsLayer { this.alpha = alpha }.pressable(pressedScale = 0.92f) { tab = t }.padding(8.dp),
                            fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                EditorButton(R.drawable.ic_check, "Übernehmen", Color(0xFF0A84FF), Modifier) { onDone(draft) }
            }
            val devicesTab = tab == EditTab.Devices
            val arrangeTab = tab == EditTab.Arrange
            val previewScale = when {
                devicesTab -> 0.48f
                arrangeTab -> 0.72f
                else -> 0.6f
            }
            val preview = DpSize(screen.width * previewScale, screen.height * previewScale)
            Box(
                Modifier
                    .align(if (devicesTab) Alignment.CenterStart else Alignment.Center)
                    .padding(end = if (devicesTab || arrangeTab) 0.dp else 90.dp, bottom = if (arrangeTab) 40.dp else 0.dp)
                    .border(3.dp, Color.White, SquircleShape(30.dp))
                    .padding(6.dp),
            ) {
                FaceThumbnail(
                    draft, home, screen, preview,
                    widgetSlot = if (tab == EditTab.Widgets) slot else null,
                    onWidgetSlot = if (tab == EditTab.Widgets) { s -> slot = s } else null,
                    arrange = if (arrangeTab) arrange else null,
                )
            }
            if (arrangeTab) {
                ArrangeHints(draft, onShow = { t -> draft = draft.copy(hiddenTiles = draft.hiddenTiles - t) }, Modifier.align(Alignment.BottomCenter).padding(start = 100.dp, end = 100.dp, bottom = 18.dp))
            } else if (devicesTab) {
                val list = rememberLazyListState()
                FadingEdges(
                    top = { list.canScrollBackward }, bottom = { list.canScrollForward },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = EditorTop).fillMaxHeight().width(minOf(520.dp, screen.width * 0.42f)),
                ) {
                    FaceDevicePicker(home, draft, onChange = { draft = it }, Modifier.fillMaxSize(), state = list)
                }
            } else {
                val scroll = rememberScrollState()
                FadingEdges(
                    top = { scroll.canScrollBackward }, bottom = { scroll.canScrollForward },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = EditorTop).fillMaxHeight(),
                ) {
                    BoxWithConstraints {
                        val viewport = maxHeight
                        Column(
                            Modifier
                                .verticalScroll(scroll)
                                .heightIn(min = viewport)
                                .padding(top = 12.dp, bottom = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            // Kurze Listen mittig wie bisher, lange laufen bis an den unteren Rand.
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            when (tab) {
                                EditTab.Color -> {
                                    ColorDot(kind.originalSwatch(), draft.color == ColorOriginal, split = true) { draft = draft.copy(color = ColorOriginal) }
                                    FaceColors.forEachIndexed { i, c -> ColorDot(c.base, draft.color == i) { draft = draft.copy(color = i) } }
                                }
                                EditTab.Style -> kind.styles.forEachIndexed { i, name -> OptionPill(name, draft.style == i) { draft = draft.copy(style = i) } }
                                EditTab.Font -> FaceFont.entries.forEach { f ->
                                    OptionPill(f.label, draft.font == f, sample = f) { draft = draft.copy(font = f) }
                                }
                                EditTab.Widgets -> {
                                    Text("Platz ${slot + 1}", fontSize = 15.sp, color = HdColors.TextSecondary)
                                    (listOf(null) + WidgetKind.entries).forEach { w ->
                                        OptionPill(w?.label ?: "Leer", draft.widgets.getOrNull(slot) == w) {
                                            draft = draft.copy(widgets = List(WidgetSlots) { if (it == slot) w else draft.widgets.getOrNull(it) })
                                            // Das Widget „Abholung“ will eingestellt werden: auf dem Platz bleiben.
                                            if (w != WidgetKind.Pickup) slot = (slot + 1) % WidgetSlots
                                        }
                                    }
                                    if (draft.widgets.getOrNull(slot) == WidgetKind.Pickup) PickupSettings()
                                }
                                EditTab.Devices, EditTab.Arrange -> Unit
                                EditTab.Cameras -> FaceCameraPicker(draft.cameras) { draft = draft.copy(cameras = it) }
                            }
                        }
                    }
                }
            }
            if (tab == EditTab.Color) {
                val auto = draft.color == ColorAuto
                val ring by animateColorAsState(if (auto) Color.White else Color.White.copy(alpha = 0.4f), tween(180), label = "auto")
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                        .height(60.dp)
                        .pressable(pressedScale = 0.94f) { draft = draft.copy(color = if (auto) ColorOriginal else ColorAuto) }
                        .border(2.dp, ring, SquircleShape(30.dp))
                        .background(if (auto) Color.White.copy(alpha = 0.14f) else Color.Transparent, SquircleShape(30.dp))
                        .padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(22.dp)) {
                        drawCircle(Color.White, size.width / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * 0.12f))
                        drawArc(Color.White, 90f, 180f, true)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Automatisch", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Aus der Automatik in die eigene Auswahl mit genau dem, was die Automatik gerade zeigt. */
private fun FaceConfig.toCustom(home: HomeState): FaceConfig =
    if (customDevices) this
    else copy(customDevices = true, devices = automaticSelection(home.devices, home.rooms, { home.remote == null || EntityAccess.isAllowed(it) }, home.climateSensors))

/** Hinweise unter der Vorschau im Reiter „Anordnen“ und „+“ für ausgeblendete feste Kacheln. */
@Composable
private fun ArrangeHints(config: FaceConfig, onShow: (FaceTile) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (config.customDevices) "Lange drücken und ziehen zum Verschieben · Minus entfernt · Größe unten rechts. Geräte und Kameras kommen über GERÄTE und KAMERAS dazu."
            else "Automatisch angeordnet. Sobald du etwas verschiebst, entfernst oder vergrößerst, wechselt das Face zu „Eigene Auswahl“ und behält diese Anordnung.",
            fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
        )
        val hidden = listOf(FaceTile.Clock, FaceTile.Weather, FaceTile.Date).filter { it in config.hiddenTiles }
        if (hidden.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            hidden.forEach { t ->
                Text(
                    "+ ${t.label}",
                    Modifier.pressable(pressedScale = 0.93f) { onShow(t) }.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, split: Boolean = false, onClick: () -> Unit) {
    val ring by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.6f), label = "ring")
    Box(Modifier.size(56.dp).pressable(pressedScale = 0.85f, onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            if (ring > 0f) drawCircle(Color.White.copy(alpha = ring), r * (0.86f + 0.14f * ring), style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.1f))
            drawCircle(color, r * 0.62f)
            // „Original“ als halb geteilter Punkt, wie die gemischten Farben bei Apple
            if (split) drawArc(Color(0xFF8E8E93), -45f, 180f, true, topLeft = Offset(r * 0.38f, r * 0.38f), size = androidx.compose.ui.geometry.Size(r * 1.24f, r * 1.24f))
        }
    }
}

@Composable
internal fun OptionPill(label: String, selected: Boolean, sample: FaceFont? = null, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0.12f), tween(180), label = "option")
    Row(
        Modifier
            .width(190.dp)
            .height(56.dp)
            .clip(SquircleShape(28.dp))
            .background(fill)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (selected) Color(0xFF111114) else Color.White
        if (sample != null) {
            Text("12", fontFamily = sample.family(), fontWeight = sample.weight(FontWeight.SemiBold), fontSize = 26.sp, color = ink)
            Spacer(Modifier.width(14.dp))
        }
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Abstand der rechten Listen unter der Kopfzeile mit Reitern, Abbrechen und Übernehmen. */
private val EditorTop = 72.dp

private val EditorBackground = Color(0xFF0C0E12)

/**
 * Weiche Ränder für eine Liste: oben und unten je ein kurzer Verlauf in Hintergrundfarbe über dem Inhalt, nur
 * solange dort noch etwas kommt. Günstig, weil nur zwei Flächen gezeichnet werden (keine Offscreen-Maske), und
 * [top]/[bottom] werden erst beim Zeichnen gelesen. Overscroll verschiebt nur den Inhalt darunter.
 */
@Composable
private fun FadingEdges(top: () -> Boolean, bottom: () -> Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val fade = 28.dp
    Box(
        modifier.drawWithContent {
            drawContent()
            val h = fade.toPx()
            if (top()) drawRect(Brush.verticalGradient(listOf(EditorBackground, Color.Transparent), endY = h), size = Size(size.width, h))
            if (bottom()) drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, EditorBackground), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h), size = Size(size.width, h),
            )
        },
    ) { content() }
}

@Composable
private fun EditorButton(icon: Int, label: String, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(60.dp).pressable(pressedScale = 0.88f, onClick = onClick).clip(CircleShape).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}
