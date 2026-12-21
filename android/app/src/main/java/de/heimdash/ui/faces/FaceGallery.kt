package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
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
import de.heimdash.data.absentTiles
import de.heimdash.data.shows
import de.heimdash.data.withTile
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
import de.heimdash.data.FaceCategory
import de.heimdash.data.ModularBackground
import de.heimdash.data.ModularGlass
import de.heimdash.data.ModularLayout
import de.heimdash.data.ModularSlots
import de.heimdash.data.ModularTints
import de.heimdash.data.category
import de.heimdash.data.resolveModularTint
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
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
import de.heimdash.data.FaceColor
import de.heimdash.ui.seasonal.faceSnowInset
import de.heimdash.ui.cameras.CamerasFace
import de.heimdash.ui.cameras.LocalCamerasLive
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.CircleIconButton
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
    /** Inhalte über die Schneewehe heben; nur auf dem echten Face, die Vorschauen haben keinen Schnee. */
    snowInset: Boolean = true,
    /** Speichert Änderungen, die direkt auf dem Face gemacht werden (langes Drücken auf eine Kachel). */
    onConfigChange: ((FaceConfig) -> Unit)? = null,
) {
    val now by rememberNow()
    val color = resolveFaceColor(config.color, now)
    val snow = if (snowInset) faceSnowInset() else 0.dp
    CompositionLocalProvider(LocalFaceSnowInset provides snow) { FaceKindContent(config, home, color, onOpenLevel, onOpenCamera, onOpenApp, widgetSlot, onWidgetSlot, arrange, onConfigChange) }
}

@Composable
private fun FaceKindContent(
    config: FaceConfig,
    home: HomeState,
    color: FaceColor?,
    onOpenLevel: (String) -> Unit,
    onOpenCamera: (String) -> Unit,
    onOpenApp: (AppId) -> Unit,
    widgetSlot: Int?,
    onWidgetSlot: ((Int) -> Unit)?,
    arrange: FaceArrange?,
    onConfigChange: ((FaceConfig) -> Unit)? = null,
) {
    when (config.kind) {
        FaceKind.Home -> ModularFace(
            home, custom = config.customDevices, selection = config.devices, cameraIds = config.cameras, hiddenTiles = config.absentTiles,
            calendarPrivacy = config.calendarPrivacy, arrangement = config.arrangement, arrange = arrange, rows = config.gridRows, roomCameras = config.roomCameras,
            onCalendarPrivacy = onConfigChange?.let { save -> { p -> save(config.copy(calendarPrivacy = p)) } }, onOpenLevel = onOpenLevel, onOpenCamera = onOpenCamera, onOpenApp = onOpenApp,
        )
        FaceKind.HomeModular -> HomeModularFace(
            home, config, onSlot = onWidgetSlot, selectedSlot = widgetSlot,
            onOpenLevel = onOpenLevel, onOpenCamera = onOpenCamera, onOpenApp = onOpenApp,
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
        FaceKind.Car -> CarFace(onOpen = { onOpenApp(AppId.Car) })
        FaceKind.Server -> ServerFace(config.serverAddress)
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
                FaceContent(config, home, widgetSlot = widgetSlot, onWidgetSlot = onWidgetSlot, arrange = arrange, snowInset = false)
            }
        }
    }
}

// ---------------------------------------------------------------- Galerie

/**
 * Bedienelemente der Face-Galerie (langer Druck auf ein Face) wie bei HomeView: oben der Name in Großbuchstaben,
 * die Nachbarn schauen seitlich angeschnitten hervor (Pager in HeimDashApp), unten die Pille „Anpassen“, unten rechts
 * das runde Plus. Dazu rechts oben „Fertig“ und links oben am Face ein Minus zum Entfernen (mit Rückfrage).
 * Gewischt wird weiter im Pager darunter.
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
            Text(name.uppercase(Locale.getDefault()), fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.1.em)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 24.dp)) { GalleryPill(stringResource(R.string.face_done), onDone) }
        if (config != null && canRemove) {
            // Minus an der linken oberen Ecke des verkleinerten Faces.
            Box(
                Modifier
                    .offset(x = maxWidth * 0.17f - 22.dp, y = maxHeight * 0.17f - 22.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(HdColors.SystemRed)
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
                    GalleryPill(stringResource(R.string.face_cancel), { confirmRemove = false })
                    GalleryPill(stringResource(R.string.face_remove), { confirmRemove = false; onRemove() }, danger = true)
                }
                config.kind.customizable -> GalleryPill(stringResource(R.string.face_customize), onCustomize)
            }
        }
        // Rundes Plus unten rechts wie bei HomeView: öffnet „Neues Face hinzufügen“, eingefügt hinter dem aktuellen Face.
        if (config != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 34.dp, bottom = 34.dp)
                    .size(60.dp)
                    .pressable(pressedScale = 0.9f, onClick = onAdd)
                    .glass(CircleShape, HdColors.GlassFillStrong, useBackdrop = false),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.face_add_new), tint = Color.White, modifier = Modifier.size(32.dp))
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
            .glass(SquircleShape(30.dp), if (danger) HdColors.SystemRed.copy(alpha = 0.33f) else HdColors.GlassFillStrong, useBackdrop = false)
            .padding(horizontal = 34.dp, vertical = 16.dp),
        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (danger) Color(0xFFFFD6D3) else Color.White,
    )
}

/**
 * „Neues Face hinzufügen“ wie bei HomeView: bildschirmfüllend, oben X und Titel, darunter je Rubrik
 * ([FaceCategory]) eine Überschrift mit kurzer Beschreibung und ein Raster der Face-Vorschauen mit Namen. Antippen
 * fügt das Face hinter dem aktuellen ein. Das Raster ist lazy: Nur sichtbare Vorschauen werden gezeichnet.
 */
@Composable
fun AddFaceSheet(home: HomeState, screen: DpSize, onPick: (FaceKind) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val groups = remember { FaceCategory.entries.map { c -> c to FaceKind.entries.filter { it.category == c } }.filter { it.second.isNotEmpty() } }
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth > 1000.dp) 4 else 3
            val card = (maxWidth - 80.dp - 28.dp * (columns - 1)) / columns
            val thumb = DpSize(card, card * screen.height.value / screen.width.value)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 100.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                groups.forEach { (category, kinds) ->
                    item(key = "category:${category.name}", span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(top = 18.dp, bottom = 4.dp)) {
                            Text(category.title, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(category.description, fontSize = 18.sp, color = HdColors.TextSecondary)
                        }
                    }
                    gridItems(kinds, key = { it.name }) { kind ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.95f) { onPick(kind) }) {
                            // Die Schicht darüber nimmt den Tipp an, denn manche Faces (Auto) reagieren selbst auf Antippen.
                            Box(contentAlignment = Alignment.Center) {
                                FaceThumbnail(FaceConfig(-1, kind), home, screen, thumb, Modifier.border(1.5.dp, Color.White.copy(alpha = 0.25f), SquircleShape(22.dp)))
                                Box(Modifier.size(thumb).pointerInput(kind) { detectTapGestures { onPick(kind) } })
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(kind.label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            // Kopf über dem Raster, mit schwarzem Verlauf, damit die Vorschauen darunter weich verschwinden.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(Brush.verticalGradient(0.6f to Color.Black, 1f to Color.Transparent))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
            ) {
                CircleIconButton(R.drawable.ic_close, stringResource(R.string.face_close), onDismiss, Modifier.align(Alignment.TopStart), size = 60.dp)
                Text(stringResource(R.string.face_add_new), Modifier.align(Alignment.TopCenter).padding(top = 12.dp), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------------------------------------------------------------- Editor

private enum class EditTab(@androidx.annotation.StringRes val labelRes: Int) {
    Style(R.string.face_tab_style), Widgets(R.string.face_tab_widgets), Color(R.string.face_tab_color), Font(R.string.face_tab_font), Background(R.string.face_tab_background),
    Devices(R.string.face_tab_devices), Cameras(R.string.face_tab_cameras), Arrange(R.string.face_tab_arrange), Server(R.string.face_tab_server),
    ;

    val label: String get() = de.heimdash.ui.AppText.get(labelRes)
}

/**
 * Anpassen-Editor wie bei HomeView: schwarzer Grund, oben die Reiter (seitlich scrollbar, der aktive weiß), in der
 * Mitte die verkleinerte Vorschau mit weißem Rahmen, rechts eine senkrechte Leiste mit der Auswahl (Layouts,
 * Farbpunkte, Schriften, Widgets), unten „Automatisch“ für die tageszeitabhängige Farbe, links unten X zum Abbrechen
 * und rechts unten der blaue Haken zum Übernehmen. Für die Geräte des Home-Faces rückt die Vorschau nach links und
 * macht Platz für die Liste. Bei „Home Modular“ öffnet im Reiter Widgets das Antippen eines Platzes die Auswahl
 * „Szene oder Gerät wählen“.
 */
@Composable
fun FaceEditor(initial: FaceConfig, home: HomeState, onDone: (FaceConfig) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf(initial) }
    val kind = initial.kind
    val modular = kind == FaceKind.HomeModular
    val tabs = buildList {
        if (kind.styles.isNotEmpty()) add(EditTab.Style)
        if (kind.widgets) add(EditTab.Widgets)
        if (kind.colors) add(EditTab.Color)
        if (kind.fonts) add(EditTab.Font)
        if (kind.background) add(EditTab.Background)
        if (kind.devices) add(EditTab.Devices)
        if (kind.cameras) add(EditTab.Cameras)
        if (kind.devices) add(EditTab.Arrange)
        if (kind.server) add(EditTab.Server)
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
                    tile != null -> draft.withTile(tile, show = false)
                    key.startsWith(SlotKeys.CameraPrefix) ->
                        draft.copy(cameras = (draft.cameras ?: listOfNotNull(firstCamera)) - key.removePrefix(SlotKeys.CameraPrefix))
                    else -> draft.toCustom(home).let { it.copy(devices = it.devices - key) }
                }.let { d -> d.copy(arrangement = d.arrangement?.filter { it.key != key }) }
            },
        )
    }
    // Im Widgets-Reiter zuerst der erste freie Platz, dort will man meist etwas hinzufügen.
    var slot by remember { mutableIntStateOf(initial.widgets.indexOfFirst { it == null }.coerceAtLeast(0)) }
    // Home Modular: Platz, für den gerade „Szene oder Gerät wählen“ offen ist.
    var picking by remember { mutableStateOf<Int?>(null) }
    val modularTiles = if (modular) draft.modularTiles(home) else emptyList()

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(EditorBackground)
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val screen = DpSize(maxWidth, maxHeight)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 28.dp, end = 28.dp, top = 18.dp)) {
            EditorTabs(tabs, tab, { tab = it }, Modifier.align(Alignment.TopCenter).width(minOf(640.dp, screen.width * 0.56f)))
            val devicesTab = tab == EditTab.Devices
            val arrangeTab = tab == EditTab.Arrange
            val widgetsTab = tab == EditTab.Widgets
            val previewScale = when {
                devicesTab -> 0.48f
                arrangeTab -> 0.72f
                else -> 0.6f
            }
            val preview = DpSize(screen.width * previewScale, screen.height * previewScale)
            Box(
                Modifier
                    .align(if (devicesTab) Alignment.CenterStart else Alignment.Center)
                    .padding(top = 20.dp, bottom = if (arrangeTab) 60.dp else 20.dp)
                    .border(3.dp, Color.White, SquircleShape(30.dp))
                    .padding(6.dp),
            ) {
                FaceThumbnail(
                    draft, home, screen, preview,
                    widgetSlot = if (widgetsTab && !modular) slot else null,
                    onWidgetSlot = when {
                        !widgetsTab -> null
                        modular -> { s -> picking = s }
                        else -> { s -> slot = s }
                    },
                    arrange = if (arrangeTab) arrange else null,
                )
            }
            if (arrangeTab) {
                ArrangeHints(draft, onShow = { t -> draft = draft.withTile(t, show = true) }, Modifier.align(Alignment.BottomCenter).padding(start = 100.dp, end = 100.dp, bottom = 18.dp))
            } else if (devicesTab) {
                val list = rememberLazyListState()
                FadingEdges(
                    top = { list.canScrollBackward }, bottom = { list.canScrollForward },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = EditorTop, bottom = EditorBottom).fillMaxHeight().width(minOf(520.dp, screen.width * 0.42f)),
                ) {
                    FaceDevicePicker(home, draft, onChange = { draft = it }, Modifier.fillMaxSize(), state = list)
                }
            } else if (!(widgetsTab && modular)) {
                val scroll = rememberScrollState()
                FadingEdges(
                    top = { scroll.canScrollBackward }, bottom = { scroll.canScrollForward },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = EditorTop, bottom = EditorBottom).fillMaxHeight(),
                ) {
                    BoxWithConstraints {
                        val viewport = maxHeight
                        Column(
                            Modifier
                                .verticalScroll(scroll)
                                .heightIn(min = viewport)
                                .padding(top = 12.dp, bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            // Kurze Listen mittig wie bei HomeView, lange laufen bis an den unteren Rand.
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            when (tab) {
                                EditTab.Color -> if (modular) {
                                    TintDot(ModularGlass, draft.color == ColorOriginal) { draft = draft.copy(color = ColorOriginal) }
                                    ModularTints.forEachIndexed { i, t -> TintDot(t, draft.color == i) { draft = draft.copy(color = i) } }
                                } else {
                                    ColorDot(kind.originalSwatch(), draft.color == ColorOriginal, split = true) { draft = draft.copy(color = ColorOriginal) }
                                    FaceColors.forEachIndexed { i, c -> ColorDot(c.base, draft.color == i) { draft = draft.copy(color = i) } }
                                }
                                EditTab.Style -> if (modular) {
                                    ModularLayout.entries.forEachIndexed { i, l -> LayoutGlyph(l, draft.style == i) { draft = draft.copy(style = i) } }
                                } else {
                                    kind.styles.forEachIndexed { i, name -> OptionPill(name, draft.style == i) { draft = draft.copy(style = i) } }
                                }
                                EditTab.Font -> FaceFont.entries.forEach { f ->
                                    OptionPill(f.label, draft.font == f, sample = f) { draft = draft.copy(font = f) }
                                }
                                EditTab.Background -> ModularBackground.entries.forEach { b ->
                                    OptionPill(b.label, draft.background == b) { draft = draft.copy(background = b) }
                                }
                                EditTab.Widgets -> {
                                    Text(stringResource(R.string.face_slot_n, slot + 1), fontSize = 15.sp, color = HdColors.TextSecondary)
                                    (listOf(null) + WidgetKind.entries).forEach { w ->
                                        OptionPill(w?.label ?: stringResource(R.string.face_empty), draft.widgets.getOrNull(slot) == w) {
                                            draft = draft.copy(widgets = List(WidgetSlots) { if (it == slot) w else draft.widgets.getOrNull(it) })
                                            // Die Widgets „Abholung“ und „Pakete“ wollen eingestellt werden: auf dem Platz bleiben.
                                            if (w != WidgetKind.Pickup && w != WidgetKind.Parcels) slot = (slot + 1) % WidgetSlots
                                        }
                                    }
                                    if (draft.widgets.getOrNull(slot) == WidgetKind.Pickup) PickupSettings()
                                    if (draft.widgets.getOrNull(slot) == WidgetKind.Parcels) ParcelSettings()
                                }
                                EditTab.Devices, EditTab.Arrange -> Unit
                                EditTab.Server -> ServerAddressField(draft.serverAddress) { draft = draft.copy(serverAddress = it) }
                                EditTab.Cameras -> FaceCameraPicker(draft.cameras) { draft = draft.copy(cameras = it) }
                            }
                        }
                    }
                }
            }
            val bottomPill = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
            if (tab == EditTab.Color) {
                val auto = draft.color == ColorAuto
                EditorPill(stringResource(R.string.face_automatic), auto, bottomPill, icon = {
                    Canvas(Modifier.size(22.dp)) {
                        drawCircle(Color.White, size.width / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * 0.12f))
                        drawArc(Color.White, 90f, 180f, true)
                    }
                }) { draft = draft.copy(color = if (auto) ColorOriginal else ColorAuto) }
            } else if (widgetsTab && modular) {
                if (draft.tiles == null) {
                    Text(stringResource(R.string.face_tap_slot), bottomPill.padding(bottom = 18.dp), fontSize = 17.sp, color = HdColors.TextSecondary)
                } else {
                    EditorPill(stringResource(R.string.face_fill_auto), false, bottomPill) { draft = draft.copy(tiles = null) }
                }
            }
            CircleIconButton(R.drawable.ic_close, stringResource(R.string.face_cancel), onCancel, Modifier.align(Alignment.BottomStart).padding(bottom = 18.dp), size = 60.dp)
            EditorButton(R.drawable.ic_check, stringResource(R.string.face_apply), HdColors.SystemBlue, Modifier.align(Alignment.BottomEnd).padding(bottom = 18.dp)) { onDone(draft) }
        }
        picking?.let { p ->
            FaceTilePicker(
                home, current = modularTiles.getOrNull(p),
                onPick = { key ->
                    draft = draft.copy(tiles = List(ModularSlots) { if (it == p) key else modularTiles.getOrNull(it) })
                    picking = null
                },
                onDismiss = { picking = null },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
    }
}

/**
 * Reiter oben wie bei HomeView: in einer seitlich scrollbaren Zeile mit weichen Rändern, der aktive weiß, die übrigen
 * grau. Ein gewählter Reiter wandert in die Mitte, soweit die Zeile das zulässt.
 */
@Composable
private fun EditorTabs(tabs: List<EditTab>, selected: EditTab, onSelect: (EditTab) -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    val bounds = remember { mutableStateMapOf<EditTab, Pair<Int, Int>>() }
    var viewport by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected, viewport, bounds[selected]) {
        val b = bounds[selected] ?: return@LaunchedEffect
        scroll.animateScrollTo((b.first + b.second / 2 - viewport / 2).coerceAtLeast(0))
    }
    Box(
        modifier
            .onSizeChanged { viewport = it.width }
            .drawWithContent {
                drawContent()
                val fade = 48.dp.toPx()
                if (scroll.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(EditorBackground, Color.Transparent), endX = fade), size = Size(fade, size.height))
                if (scroll.canScrollForward) drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, EditorBackground), startX = size.width - fade, endX = size.width),
                    topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            tabs.forEach { t ->
                val color by animateColorAsState(if (t == selected) Color.White else Color.White.copy(alpha = 0.38f), tween(180), label = "tab")
                Text(
                    t.label,
                    Modifier
                        .onGloballyPositioned { c -> bounds[t] = c.positionInParent().x.toInt() to c.size.width }
                        .pressable(pressedScale = 0.92f) { onSelect(t) }
                        .padding(8.dp),
                    fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, color = color, maxLines = 1,
                )
            }
        }
    }
}

/** Umrandete Pille unter der Vorschau („Automatisch“), gefüllt, solange sie aktiv ist. */
@Composable
private fun EditorPill(label: String, active: Boolean, modifier: Modifier, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val ring by animateColorAsState(if (active) Color.White else Color.White.copy(alpha = 0.55f), tween(180), label = "pill")
    Row(
        modifier
            .height(60.dp)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .border(2.dp, ring, SquircleShape(30.dp))
            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent, SquircleShape(30.dp))
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(12.dp))
        }
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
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
            if (config.customDevices) stringResource(R.string.face_arrange_custom_hint)
            else stringResource(R.string.face_arrange_auto_hint),
            fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
        )
        val hidden = listOf(FaceTile.Clock, FaceTile.Weather, FaceTile.Date, FaceTile.Calendar, FaceTile.Parcels, FaceTile.Car, FaceTile.Fuel).filter { !config.shows(it) }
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
            if (split) drawArc(HdColors.SystemGray, -45f, 180f, true, topLeft = Offset(r * 0.38f, r * 0.38f), size = androidx.compose.ui.geometry.Size(r * 1.24f, r * 1.24f))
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

/** Abstand der rechten Listen unter den Reitern. */
private val EditorTop = 72.dp

/** Abstand der rechten Listen über dem Haken unten rechts. */
private val EditorBottom = 96.dp

private val EditorBackground = Color.Black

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
