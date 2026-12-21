package de.heimdash.ui.launcher

import de.heimdash.AppLanguage

import androidx.annotation.StringRes
import de.heimdash.tr
import kotlin.math.abs
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import de.heimdash.data.GridPacking
import de.heimdash.data.LauncherKeys
import de.heimdash.data.LauncherLayouts
import de.heimdash.ui.components.GlassButton
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import de.heimdash.ui.components.squircleClip
import androidx.compose.ui.unit.IntSize
import de.heimdash.ui.components.displayCornerRadius
import de.heimdash.ui.components.SquircleShape
import android.appwidget.AppWidgetHostView
import android.os.Bundle
import android.util.SizeF
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HostedWidgets
import de.heimdash.data.Calendars
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.data.NativeApp
import de.heimdash.data.formatTemp
import de.heimdash.ui.home.DeviceGlyph
import de.heimdash.data.NativeApps
import de.heimdash.data.Playback
import de.heimdash.data.ProfileStore
import de.heimdash.data.WeatherService
import de.heimdash.ui.components.LocalBackdrop
import de.heimdash.ui.components.LocalGlassFrame
import de.heimdash.ui.components.glassOrigin
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.liquidRim
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.PressFeedback
import de.heimdash.ui.components.pressDim
import de.heimdash.ui.components.rememberPressFeedback
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.weather.WeatherGlyph
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import de.heimdash.ui.theme.Inter

/**
 * Apps im Startbildschirm. [art] ist das gerenderte Icon (Verlauf mit plastischem Symbol);
 * ohne Bild entsteht das Icon aus [icon] auf einem Verlauf von [top] nach [bottom].
 */
enum class AppId(
    @StringRes val labelRes: Int,
    @DrawableRes val icon: Int,
    val top: Color,
    val bottom: Color,
    @DrawableRes val art: Int? = null,
) {
    Home(R.string.app_home, R.drawable.ic_home, Color(0xFFFFB347), Color(0xFFF07B1E), R.drawable.app_home),
    Cameras(R.string.app_cameras, R.drawable.ic_videocam, Color(0xFF6B7587), Color(0xFF2E3440)),
    Calendar(R.string.app_calendar, R.drawable.ic_calendar_month, Color.White, Color(0xFFF2F2F2), R.drawable.app_calendar),
    Music(R.string.app_music, R.drawable.ic_music_note, Color(0xFF39B4FF), Color(0xFF1466F0), R.drawable.app_music),
    Weather(R.string.app_weather, R.drawable.ic_partly_cloudy_day, Color(0xFF5AA2F0), Color(0xFF2161C4), R.drawable.app_weather),
    Timer(R.string.app_timer, R.drawable.ic_timer, Color(0xFFFFC94D), Color(0xFFF29A0C), R.drawable.app_timers),
    Alarms(R.string.app_alarms, R.drawable.ic_schedule, Color(0xFFFF9F45), Color(0xFFF26A1B), R.drawable.app_alarms),
    WorldClock(R.string.app_world_clock, R.drawable.ic_schedule, Color(0xFFA77BFF), Color(0xFF6A3FE0), R.drawable.app_worldclock),
    Lists(R.string.app_lists, R.drawable.ic_checklist, Color(0xFFF7F7F7), Color(0xFFE9E9E9), R.drawable.app_reminders),
    Recipes(R.string.app_recipes, R.drawable.ic_restaurant, Color(0xFFFF7A6B), Color(0xFFE0434F)),
    Intercom(R.string.app_intercom, R.drawable.ic_mic, Color(0xFFFFF6EA), Color(0xFFFCE9D2), R.drawable.app_intercom),
    Video(R.string.app_video, R.drawable.ic_videocam, Color(0xFF5FDB86), Color(0xFF1FA34E), R.drawable.app_facetime),
    Messages(R.string.app_messages, R.drawable.ic_person, Color(0xFF5FDB86), Color(0xFF1FA34E), R.drawable.app_messages),
    Podcasts(R.string.app_podcasts, R.drawable.ic_mic, Color(0xFFC77DFF), Color(0xFF8A3FE0), R.drawable.app_podcasts),
    Audiobooks(R.string.app_audiobooks, R.drawable.ic_eco, Color(0xFFFFB347), Color(0xFFF07B1E), R.drawable.app_audiobooks),
    News(R.string.app_news, R.drawable.ic_checklist, Color(0xFFFF5A7A), Color(0xFFE0284F), R.drawable.app_news),
    Tv(R.string.app_tv, R.drawable.ic_tv, Color(0xFF3A3F4B), Color(0xFF16181D), R.drawable.app_tv),
    Browser(R.string.app_browser, R.drawable.ic_near_me, Color(0xFF39B4FF), Color(0xFF1466F0), R.drawable.app_browser),
    Settings(R.string.app_settings, R.drawable.ic_settings, Color(0xFFA9B0BC), Color(0xFF6B7380), R.drawable.app_settings),
    Parcels(R.string.app_parcels, R.drawable.ic_local_shipping, Color(0xFFE6B57E), Color(0xFFB0753A)),
    Car(R.string.app_car, R.drawable.ic_directions_car, Color(0xFF4A5568), Color(0xFF151A22)),
    Fuel(R.string.fuel_app, R.drawable.ic_local_gas_station, Color(0xFF14B998), Color(0xFF006457)),;

    val label: String get() = tr(labelRes)

}

/** Gemeinsamer Federverlauf für Icon → App und zurück. */
@OptIn(ExperimentalSharedTransitionApi::class)
val appBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect.VisibilityThreshold)
}

private val labelShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 6f)

/** Grundanordnung, solange ein Profil nichts umsortiert hat: Musik oben, Wetter weiter unten, Termine und Zuhause am Ende der eigenen Apps. */
private val defaultOrder: List<String> = run {
    val apps = AppId.entries.map { LauncherKeys.app(it.name) }
    apps.take(2) + LauncherKeys.Music + apps.drop(2).take(6) + LauncherKeys.Weather + apps.drop(8) + LauncherKeys.Events + LauncherKeys.Home
}

/** Maße einer Zelle in Pixeln, für das Ziehen. */
private data class CellGeometry(val stepX: Float, val stepY: Float, val inset: Float, val cellW: Float, val cellH: Float, val columns: Int, val headerH: Float)

/**
 * Startbildschirm als große Glasfläche nahe am Bildschirmrand, dahinter der unscharfe Hintergrund.
 * Oben links begrüßt er das aktive Profil, oben rechts sitzt dessen Avatar; Antippen fächert die anderen
 * Profile auf. Icons (1×1) und Widgets (2×2) teilen sich ein ruhiges Raster: Widgets schließen bündig mit
 * den Icon-Kanten ab. Alles scrollt frei, auch die Begrüßung, und blendet am Glasrand weich aus.
 * [pull] bekommt das Ziehen nach unten auf der ersten Zeile und schließt damit den Startbildschirm.
 *
 * Bearbeiten wie bei HomeView: Langer Druck auf ein Icon oder Widget startet den Bearbeiten-Modus und zieht es gleich
 * mit; die anderen weichen mit Feder aus. Langer Druck auf freie Fläche öffnet zusätzlich das Menü „Widget hinzufügen“ /
 * „Anpassen“. Die Anordnung und der Icon-Stil gelten pro Profil ([LauncherLayouts]).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppGrid(
    home: HomeState,
    onOpen: (AppId) -> Unit,
    pull: NestedScrollConnection,
    nativeApps: NativeApps,
    widgets: HostedWidgets,
    onAddApps: () -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
    onScrolling: (Boolean) -> Unit = {},
    /** Liegt der unscharfe Hintergrund gerade deckungsgleich unter der Scheibe? Dann zeichnet sie ihn nicht noch einmal. */
    backdropBelow: () -> Boolean = { false },
) {
    val now by rememberNow()
    val playback = de.heimdash.ui.music.rememberDevicePlayback()
    val context = LocalContext.current
    val profiles = remember { ProfileStore.of(context) }
    val layouts = remember { LauncherLayouts.of(context) }
    val profileId = profiles.active.id
    val currentProfile by rememberUpdatedState(profileId)
    var choosingProfile by remember { mutableStateOf(false) }
    val edit = remember { GridEditState() }
    LaunchedEffect(profileId) { edit.close() }
    BackHandler(enabled = edit.editing || edit.overlayOpen) {
        when {
            edit.choosingWidget -> edit.choosingWidget = false
            edit.customizing -> edit.customizing = false
            edit.menuAt != null -> edit.menuAt = null
            else -> edit.close()
        }
    }
    // Nur solange bearbeitet wird, läuft eine Uhr fürs Zittern; gelesen wird sie nur im Zeichenschritt.
    LaunchedEffect(edit.editing) {
        if (!edit.editing) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { edit.clock.floatValue = (it - start) / 1_000_000_000f }
    }
    val auto = AppId.entries.map { LauncherKeys.app(it.name) } +
        nativeApps.pinned.map { LauncherKeys.native(it.packageName) } +
        widgets.ids.map { LauncherKeys.hosted(it) } +
        LauncherKeys.Add
    val stored = layouts.stored(profileId)
    val baseOrder = remember(stored, auto) { GridPacking.merge(stored, defaultOrder, auto) }
    val currentBase by rememberUpdatedState(baseOrder)
    val look = layouts.look(profileId)
    val style = look.effective(now.hour)
    val iconFilter = remember(style, profiles.active.color) { iconFilter(style, profiles.active.color) }
    // Die Scheibe sitzt knapp im Display und läuft konzentrisch zu dessen Rundung (Radius des Displays minus Abstand),
    // wie Apples ConcentricRectangle; siehe docs/DESIGN.md, „Ecken“.
    val inset = 6.dp
    val corner = (displayCornerRadius() - inset).coerceAtLeast(PanelMinCorner)
    val panel = SquircleShape(corner)
    val padX = 48.dp
    val padTop = 40.dp
    val padBottom = 28.dp
    val avatarSize = 52.dp
    // Begrüßung und Avatar teilen sich eine Zeile.
    val headerH = padTop + avatarSize + 26.dp
    val panelFill = Color.White.copy(alpha = 0.07f)
    Box(modifier.fillMaxSize().padding(inset)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                // Vorberechnetes Milchglas statt Liquid Glass: Die bildschirmgroße Scheibe neu zu rechnen, kostete bei jedem
                // Hochziehen sichtbare Hänger (siehe docs/DESIGN.md, „Liquid Glass“).
                .glass(panel, panelFill, edge = false, backdropBelow = backdropBelow)
                // Schmale, helle Glaskante wie beim Home-Bildschirm von Apple statt eines flachen Farbrands.
                .liquidRim(corner)
                .nestedScroll(pull),
        ) {
            val gapX = 24.dp
            val gapY = 24.dp
            val labelH = 31.dp
            val gridW = maxWidth - padX * 2
            // Mit offener Tastatur (etwa in den Einstellungen darüber) bleibt kaum Höhe; nichts darf negativ werden.
            val gridH = (maxHeight - headerH - padBottom).coerceAtLeast(0.dp)
            // Das Tablet ist größer als HomeView und quer 16:10: vier Zeilen statt drei ergeben kleinere Zellen und damit
            // mehr Spalten (auf dem Honor-Tablet acht statt sechs), statt die Icons nur aufzublasen.
            val rows = if (gridH > gridW) 5 else 4
            val cellH = ((gridH - gapY * (rows - 1)) / rows).coerceAtLeast(0.dp)
            val columns = ((gridW + gapX) / (cellH * 0.85f + gapX)).toInt().coerceIn(4, 10)
            val cellW = (gridW - gapX * (columns - 1)) / columns
            val order = edit.dragOrder ?: baseOrder
            val placed = remember(order, columns) { GridPacking.pack(order, columns) }
            val iconSize = min(min(cellW * 0.84f, cellH - labelH - 8.dp), 160.dp).coerceAtLeast(0.dp)
            // Icon samt Beschriftung sitzt mittig in der Zelle.
            val inset = ((cellH - iconSize - labelH) / 2).coerceAtLeast(0.dp)
            val usedRows = placed.maxOfOrNull { it.y + it.span } ?: 1
            // Echte Größe eines 2×2-Widgets; die Widget-Auswahl zeigt ihre Vorschauen darin.
            val widgetW = cellW + gapX + iconSize
            val widgetH = cellH + gapY + iconSize
            val scroll = rememberScrollState()
            val scope = rememberCoroutineScope()
            val haptic = LocalHapticFeedback.current
            val density = LocalDensity.current
            val geo by rememberUpdatedState(
                with(density) {
                    CellGeometry(
                        (cellW + gapX).toPx(), (cellH + gapY).toPx(), inset.toPx(), cellW.toPx(), cellH.toPx(), columns, headerH.toPx(),
                    )
                },
            )
            // Meldet Anfang und Ende des Scrollens (samt Schwung und Zurückfedern) nach außen, ohne hier neu zu komponieren.
            // Das Ende erst, wenn der Scrollbalken ausgeblendet ist (siehe ScrollBar): Bis dahin zeichnet sich ohnehin jedes Frame neu.
            // Im Bearbeiten-Modus zeichnet das Zittern jedes Frame neu; dann ebenfalls direkt statt über die Zwischenebene.
            LaunchedEffect(scroll) {
                snapshotFlow { scroll.isScrollInProgress || edit.editing }.collectLatest { scrolling ->
                    if (!scrolling) delay(1_300)
                    onScrolling(scrolling)
                }
            }

            /** Über welcher Zelle liegt das gezogene Element? Neue Zelle → neue Reihenfolge, die anderen weichen aus. */
            fun updateDragTarget() {
                val key = edit.dragKey ?: return
                val current = edit.dragOrder ?: return
                val g = geo
                val span = if (LauncherKeys.isWidget(key)) 2 else 1
                val col = kotlin.math.floor((edit.dragPos.x + g.cellW / 2) / g.stepX).toInt().coerceIn(0, (g.columns - span).coerceAtLeast(0))
                val row = kotlin.math.floor((edit.dragPos.y - g.inset + g.cellH / 2) / g.stepY).toInt().coerceAtLeast(0)
                val cell = IntOffset(col, row)
                if (cell == edit.dragCell) return
                edit.dragCell = cell
                val next = GridPacking.reorder(current, GridPacking.pack(current, g.columns), key, col, row)
                if (next != current) edit.dragOrder = next
            }

            fun startDrag(key: String, origin: IntOffset) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                edit.editing = true
                edit.menuAt = null
                edit.dragOrder = currentBase
                edit.dragPos = Offset(origin.x.toFloat(), origin.y.toFloat())
                edit.dragCell = null
                edit.dragKey = key
                updateDragTarget()
            }

            fun saveOrder(newOrder: List<String>) = layouts.save(currentProfile, newOrder)

            fun removeWidget(key: String) {
                LauncherKeys.hostedId(key)?.let(widgets::remove)
                saveOrder(currentBase - key)
            }

            // Am oberen oder unteren Rand scrollt das Raster unter dem gezogenen Element mit.
            LaunchedEffect(edit.dragKey) {
                val key = edit.dragKey ?: return@LaunchedEffect
                val edge = with(density) { 72.dp.toPx() }
                val maxSpeed = with(density) { 16.dp.toPx() }
                val viewport = constraints.maxHeight.toFloat()
                while (true) {
                    withFrameNanos { }
                    val g = geo
                    val top = g.headerH + edit.dragPos.y - scroll.value
                    val bottom = top + if (LauncherKeys.isWidget(key)) g.stepY * 2 else g.stepY
                    val v = when {
                        top < edge -> -maxSpeed * ((edge - top) / edge).coerceIn(0f, 1f)
                        bottom > viewport - edge -> maxSpeed * ((bottom - viewport + edge) / edge).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    if (v != 0f) {
                        val used = scroll.dispatchRawDelta(v)
                        if (used != 0f) {
                            edit.dragPos += Offset(0f, used)
                            updateDragTarget()
                        }
                    }
                }
            }

            // Während der Profilwahl und der Widget-Auswahl tritt alles dahinter unscharf zurück. Erst im Layer gelesen:
            // Die Animation komponiert das Raster nicht neu, und geschlossen kostet sie keinen Blur.
            val fanBlur = animateDpAsState(if (choosingProfile || edit.choosingWidget) 28.dp else 0.dp, tween(320), label = "fanBlur")
            CompositionLocalProvider(LocalIconFilter provides iconFilter) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val r = fanBlur.value.toPx()
                        renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                        clip = true
                    }
                    // Schmaler Saum dicht am Rand: Inhalt bleibt bis kurz davor scharf und läuft beim Scrollen trotzdem weich aus.
                    .softEdges(fadeStart = 4.dp, fadeEnd = 22.dp, bottom = 16.dp, fill = panelFill)
                    .verticalScroll(scroll, flingBehavior = rememberShortTailFling())
                    // Freie Fläche: lange drücken → Bearbeiten samt Menü, antippen → Bearbeiten beenden.
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = { p ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                edit.editing = true
                                edit.menuAt = Offset(p.x, p.y - scroll.value)
                            },
                            onTap = { if (edit.editing) edit.close() },
                        )
                    },
            ) {
                // Begrüßung und Avatar gehören zur ersten Seite und scrollen mit nach oben weg.
                Greeting(now, profiles.active, Modifier.padding(start = padX, end = padX + avatarSize, top = padTop + (avatarSize - 30.dp) / 2))
                ProfileAvatar(
                    profiles.active, avatarSize,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = padX - 8.dp, top = padTop)
                        // Im Bearbeiten-Modus sitzt dort das Häkchen.
                        .graphicsLayer { alpha = if (edit.editing) 0f else 1f }
                        // Mit nur einer Person gibt es nichts zu wechseln.
                        .then(if (profiles.profiles.any { it.id != profiles.active.id }) Modifier.pressable(pressedScale = 0.9f) { if (!edit.editing) choosingProfile = true } else Modifier),
                )
                Box(
                    Modifier
                        .padding(start = padX, end = padX, top = headerH, bottom = padBottom)
                        .fillMaxWidth()
                        .height(cellH * usedRows + gapY * (usedRows - 1).coerceAtLeast(0)),
                ) {
                    val editing = edit.editing
                    val isEditing = { edit.editing }
                    placed.forEach { slot ->
                        key(slot.key) {
                            // Widgets reichen von der linken bis zur rechten Icon-Kante und bis zur Unterkante
                            // der Icons in ihrer letzten Zeile; die Beschriftung steht auf Höhe der Icon-Beschriftungen.
                            val w = (cellW + gapX) * (slot.span - 1) + iconSize
                            val h = (cellH + gapY) * (slot.span - 1) + iconSize
                            val boxW = cellW * slot.span + gapX * (slot.span - 1)
                            val target = with(density) {
                                IntOffset(((cellW + gapX) * slot.x).roundToPx(), ((cellH + gapY) * slot.y + inset).roundToPx())
                            }
                            val currentTarget by rememberUpdatedState(target)
                            // Eigene Position mit Feder: Beim Umsortieren gleiten die anderen an ihren neuen Platz.
                            val anim = remember { Animatable(target, IntOffset.VectorConverter) }
                            LaunchedEffect(target, editing) {
                                if (editing) anim.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 380f)) else anim.snapTo(target)
                            }
                            val dragged = edit.dragKey == slot.key
                            val widget = LauncherKeys.isWidget(slot.key)
                            val draggable = slot.key != LauncherKeys.Add
                            Box(
                                Modifier
                                    .zIndex(if (dragged) 1f else 0f)
                                    // Erst beim Platzieren gelesen: Ziehen und Ausweichen komponieren nichts neu.
                                    .offset {
                                        when {
                                            dragged -> IntOffset(edit.dragPos.x.roundToInt(), edit.dragPos.y.roundToInt())
                                            anim.isRunning -> anim.value
                                            else -> target
                                        }
                                    }
                                    .size(boxW, h + labelH)
                                    // Nur im Bearbeiten-Modus eine eigene Ebene fürs Zittern; sonst kostet es nichts.
                                    .then(
                                        if (editing) Modifier.graphicsLayer {
                                            if (dragged) {
                                                scaleX = 1.07f
                                                scaleY = 1.07f
                                            } else {
                                                rotationZ = jiggleRotation(edit.clock.floatValue, slot.key, widget)
                                            }
                                        } else Modifier,
                                    )
                                    .then(
                                        if (!draggable) Modifier else Modifier.pointerInput(slot.key) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { startDrag(slot.key, if (anim.isRunning) anim.value else currentTarget) },
                                                onDrag = { change, delta ->
                                                    change.consume()
                                                    edit.dragPos += delta
                                                    updateDragTarget()
                                                },
                                                onDragEnd = {
                                                    val finalOrder = edit.dragOrder
                                                    if (finalOrder != null && finalOrder != currentBase) saveOrder(finalOrder)
                                                    val from = IntOffset(edit.dragPos.x.roundToInt(), edit.dragPos.y.roundToInt())
                                                    scope.launch {
                                                        anim.snapTo(from)
                                                        edit.dragKey = null
                                                        edit.dragOrder = null
                                                        anim.animateTo(currentTarget, spring(dampingRatio = 0.78f, stiffness = 380f))
                                                    }
                                                },
                                                onDragCancel = {
                                                    val from = IntOffset(edit.dragPos.x.roundToInt(), edit.dragPos.y.roundToInt())
                                                    scope.launch {
                                                        anim.snapTo(from)
                                                        edit.dragKey = null
                                                        edit.dragOrder = null
                                                        anim.animateTo(currentTarget, spring(dampingRatio = 0.78f, stiffness = 380f))
                                                    }
                                                },
                                            )
                                        },
                                    ),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                GridEntry(
                                    slot.key, home, iconSize, w, h, nativeApps, widgets, onOpen, onAddApps, isEditing,
                                    sharedScope, animatedScope,
                                )
                                // Im Bearbeiten-Modus nimmt eine Fläche über fremden Widgets die Finger ab, damit sie sich ziehen lassen.
                                if (editing && LauncherKeys.hostedId(slot.key) != null) {
                                    Box(Modifier.width(w).height(h).pointerInput(Unit) { detectTapGestures { } })
                                }
                                if (editing && widget && !dragged) {
                                    RemoveBadge(
                                        onClick = { removeWidget(slot.key) },
                                        Modifier.align(Alignment.TopStart).offset(x = (boxW - w) / 2 - 12.dp, y = (-12).dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            ScrollBar(scroll, track = maxHeight - padTop - padBottom, top = padTop, Modifier.align(Alignment.TopEnd))

            // Häkchen oben rechts beendet das Bearbeiten.
            if (edit.editing && !edit.overlayOpen) {
                GlassButton(
                    onClick = { edit.close() },
                    Modifier.align(Alignment.TopEnd).padding(end = padX - 8.dp, top = padTop),
                    size = avatarSize,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.cmn_done), tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }

            ProfileFan(
                profiles, choosingProfile, onClose = { choosingProfile = false },
                anchorEnd = padX - 8.dp + avatarSize / 2, anchorTop = { padTop + avatarSize / 2 - with(density) { scroll.value.toDp() } }, avatarSize = avatarSize,
            )

            edit.menuAt?.let { at ->
                GridContextMenu(
                    at, areaWidth = constraints.maxWidth.toFloat(),
                    onAddWidget = {
                        edit.menuAt = null
                        edit.choosingWidget = true
                    },
                    onCustomize = {
                        edit.menuAt = null
                        edit.customizing = true
                    },
                    onDismiss = { edit.menuAt = null },
                )
            }
            if (edit.customizing) {
                CustomizePanel(
                    look, profiles.active.color,
                    onChange = { layouts.setLook(profileId, it) },
                    onClose = { edit.customizing = false },
                )
            }
            if (edit.choosingWidget) {
                WidgetChooser(
                    home, widgets, widgetW, widgetH,
                    onPick = { key ->
                        // Neue Widgets kommen nach oben, wie bei Apple; ein schon vorhandenes rückt dorthin.
                        saveOrder(listOf(key) + (currentBase - key))
                        edit.choosingWidget = false
                        scope.launch { scroll.animateScrollTo(0) }
                    },
                    onHostedAdded = { edit.choosingWidget = false },
                    onClose = { edit.choosingWidget = false },
                )
            }
        }
    }
}

/** Ein Eintrag des Rasters nach seinem Schlüssel; unbekannte (etwa gerade entfernte Apps) zeichnen nichts. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GridEntry(
    key: String,
    home: HomeState,
    iconSize: Dp,
    w: Dp,
    h: Dp,
    nativeApps: NativeApps,
    widgets: HostedWidgets,
    onOpen: (AppId) -> Unit,
    onAddApps: () -> Unit,
    isEditing: () -> Boolean,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
) {
    // Gegensprechen ist keine App, sondern die Durchsage als Overlay über allem.
    val guardedOpen: (AppId) -> Unit = {
        if (!isEditing()) {
            if (it == AppId.Intercom) de.heimdash.intercom.Intercom.open(de.heimdash.intercom.Intercom.Preset.Everywhere) else onOpen(it)
        }
    }
    when {
        key == LauncherKeys.Add -> AddIcon(iconSize) { if (!isEditing()) onAddApps() }
        key.startsWith("app:") -> {
            val app = AppId.entries.firstOrNull { "app:${it.name}" == key } ?: return
            AppIcon(app, iconSize, guardedOpen, sharedScope, animatedScope)
        }
        key.startsWith("native:") -> {
            val app = nativeApps.pinned.firstOrNull { LauncherKeys.native(it.packageName) == key } ?: return
            NativeAppIcon(app, iconSize, onClick = { if (!isEditing()) nativeApps.launch(app) })
        }
        key.startsWith("hosted:") -> {
            val id = LauncherKeys.hostedId(key) ?: return
            HostedWidgetFrame(widgets, id, w, h)
        }
        key == LauncherKeys.Stack -> SmartStack(home, w, h, onOpen, isEditing)
        else -> {
            val info = builtInWidget(key) ?: return
            WidgetFrame(info.app, w, h, onClick = { info.opens?.let(guardedOpen) }) { BuiltInWidgetContent(key, home, it, onOpen, isEditing) }
        }
    }
}

/** Inhalt eines eigenen Widgets in der Fläche [modifier] (Größe und Form gibt der Aufrufer vor). */
@Composable
internal fun BuiltInWidgetContent(key: String, home: HomeState, modifier: Modifier, onOpen: (AppId) -> Unit, isEditing: () -> Boolean) {
    when (key) {
        LauncherKeys.Music -> NowPlayingWidget(modifier)
        LauncherKeys.Weather -> WeatherWidget(modifier)
        LauncherKeys.Events -> EventsWidget(modifier)
        LauncherKeys.Home -> HomeSummaryWidget(home, modifier)
        LauncherKeys.Photos -> PhotosWidget(modifier)
        else -> Box(modifier)
    }
}

/**
 * Blendet scrollenden Inhalt am Glasrand weich aus statt ihn hart abzuschneiden: oben zwischen [fadeStart]
 * und [fadeEnd], unten über [bottom]. In Ruhe ganz oben bleibt alles voll sichtbar.
 * In den beiden schmalen Randstreifen liegt dasselbe Glas wie bei `glass()` über dem Inhalt, zum Rand hin immer
 * deckender. Jeder Streifen wird einmal fertig maskiert als kleines Bild gerendert und danach nur noch gezeichnet,
 * bis sich Größe, Lage oder Hintergrund ändern: kein Zwischenpuffer pro Frame, der beim Scrollen jedes Mal den
 * ganzen Bildschirm-Durchgang unterbrach. [fill] muss die Tönung des Glases darunter sein.
 */
@Composable
private fun Modifier.softEdges(fadeStart: Dp, fadeEnd: Dp, bottom: Dp, fill: Color): Modifier {
    val backdrop = LocalBackdrop.current
    val frame = LocalGlassFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin.value = it.glassOrigin(frame) } else Modifier)
        .drawWithCache {
            val w = size.width
            val h = size.height
            val o = origin.value
            // Lesen, damit ein neuer Hintergrund die Streifen neu rendert.
            backdrop?.blurred
            // Derselbe Glanz wie in glass(), über die ganze Höhe gespannt statt nur über den Streifen.
            val sheen = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent), startY = 0f, endY = h)
            fun strip(top: Float, bottom: Float, cover: Brush): Pair<Float, ImageBitmap>? {
                val y0 = top.toInt()
                val stripH = (kotlin.math.ceil(bottom).toInt() - y0).coerceAtMost(h.toInt() - y0)
                if (stripH <= 0 || w < 1f) return null
                val image = ImageBitmap(w.toInt(), stripH)
                CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(image), Size(w, stripH.toFloat())) {
                    // In Koordinaten der ganzen Fläche zeichnen; das Bild zeigt davon nur den Streifen.
                    val at = Offset(0f, y0.toFloat())
                    val area = Size(w, stripH.toFloat())
                    translate(top = -y0.toFloat()) {
                        if (backdrop != null) with(backdrop) { drawBlurredAt(o.x, o.y) }
                        drawRect(fill, at, area)
                        drawRect(sheen, at, area)
                        // Das Bild ist selbst die Ebene: DstIn maskiert hier ohne Zwischenpuffer.
                        drawRect(cover, at, area, blendMode = BlendMode.DstIn)
                    }
                }
                image.asAndroidBitmap().prepareToDraw()
                return y0.toFloat() to image
            }
            val top0 = fadeStart.toPx().coerceIn(0f, h)
            val top1 = fadeEnd.toPx().coerceIn(top0, h)
            val bottom0 = (h - bottom.toPx()).coerceIn(top1, h)
            // Deckkraft des Glases = 1 − Sichtbarkeit des Inhalts im alten Verlauf.
            val upper = if (top1 > 0f) strip(
                0f, top1,
                Brush.verticalGradient(
                    0f to Color.Black,
                    top0 / top1 to Color.Black,
                    (top0 / top1 + 1f) / 2 to Color.Black.copy(alpha = 0.75f),
                    1f to Color.Transparent,
                    startY = 0f, endY = top1,
                ),
            ) else null
            val lower = strip(bottom0, h, Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = bottom0, endY = h))
            onDrawWithContent {
                drawContent()
                upper?.let { (y, img) -> drawImage(img, Offset(0f, y)) }
                lower?.let { (y, img) -> drawImage(img, Offset(0f, y)) }
            }
        }
}

/**
 * Wie bei Apple: ein schmaler Balken erscheint nur beim Scrollen und blendet danach wieder aus.
 * Eigene Funktion, damit Start, Ende und Ausblenden nur ihn neu komponieren und nicht das ganze Raster.
 */
@Composable
private fun ScrollBar(scroll: ScrollState, track: Dp, top: Dp, modifier: Modifier) {
    val shown = animateFloatAsState(
        if (scroll.isScrollInProgress) 1f else 0f,
        if (scroll.isScrollInProgress) tween(120) else tween(500, delayMillis = 700),
        label = "scrollbar",
    )
    if (scroll.maxValue <= 0) return
    val content = track + with(LocalDensity.current) { scroll.maxValue.toDp() }
    val thumb = track * (track / content)
    Box(
        modifier
            // Position und Deckkraft erst beim Platzieren bzw. Zeichnen lesen: Scrollen komponiert nichts neu.
            .offset {
                val y = top + (track - thumb) * (scroll.value.toFloat() / scroll.maxValue.coerceAtLeast(1))
                IntOffset((-20).dp.roundToPx(), y.roundToPx())
            }
            .size(width = 4.dp, height = thumb)
            .graphicsLayer { alpha = shown.value }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.55f)),
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AppIcon(
    app: AppId,
    size: Dp,
    onOpen: (AppId) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
) {
    val shape = SquircleShape(size * 0.25f)
    val press = rememberPressFeedback()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, feedback = press, onClick = { onOpen(app) })) {
        with(sharedScope) {
            Box(
                Modifier
                    .size(size)
                    .sharedBounds(
                        rememberSharedContentState(key = "app-${app.name}"),
                        animatedVisibilityScope = animatedScope,
                        boundsTransform = appBoundsTransform,
                    )
                    .softShadow(corner = size * 0.25f, blur = 10.dp, alpha = 0.42f)
                    .squircleClip(shape)
                    // Wie auf dem iPhone: Das Icon dunkelt ab, solange der Finger darauf liegt.
                    .pressDim(press),
                contentAlignment = Alignment.Center,
            ) {
                AppArtwork(app, size)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            app.label,
            style = TextStyle(fontFamily = Inter, shadow = labelShadow),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Das gerenderte Icon füllt die Fläche; ohne Bild entsteht es aus Verlauf und plastischem Symbol. */
@Composable
fun AppArtwork(app: AppId, size: Dp) {
    val shape = SquircleShape(size * 0.25f)
    // Icon-Stil (Dunkel, Klar, Getönt): beim Zeichnen gefiltert bzw. vorher umgerechnete Farben, kein Zwischenpuffer.
    val filter = LocalIconFilter.current
    if (app.art != null) {
        // Die Bilder haben schon abgerundete Ecken; leicht vergrößert, damit kein heller Saum bleibt.
        Image(
            painterResource(app.art), contentDescription = null, contentScale = ContentScale.Crop,
            colorFilter = filter?.colorFilter,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.04f
                scaleY = 1.04f
            },
        )
        if (app == AppId.Calendar) CalendarDay(size, filter?.apply(Color(0xFF26282E)) ?: Color(0xFF26282E))
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .plasticSurface(filter?.apply(app.top) ?: app.top, filter?.apply(app.bottom) ?: app.bottom)
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.08f))), shape),
            contentAlignment = Alignment.Center,
        ) {
            PlasticGlyph(app.icon, size * 0.54f, filter)
        }
    }
}

/** Heutiger Tag auf dem Kalender-Icon, zwischen rotem Band und Punktereihe. */
@Composable
private fun CalendarDay(size: Dp, ink: Color) {
    val now by rememberNow()
    Box(Modifier.fillMaxSize().padding(top = size * 0.2f, bottom = size * 0.4f), contentAlignment = Alignment.Center) {
        Text(
            "${now.dayOfMonth}",
            color = ink,
            fontFamily = InterDisplay,
            fontSize = (size.value * 0.34f).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (size.value * 0.36f).sp,
        )
    }
}

/**
 * Plastische Icon-Fläche: Verlauf mit hellerer Oberkante und dunklerem Boden,
 * Lichtfleck oben links und eine weiche Glanzkuppe.
 */
private fun Modifier.plasticSurface(top: Color, bottom: Color): Modifier = drawBehind {
    val light = lerp(top, Color.White, 0.18f)
    val deep = lerp(bottom, Color.Black, 0.12f)
    drawRect(Brush.verticalGradient(0f to light, 0.45f to top, 1f to deep))
    drawRect(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.38f), Color.Transparent),
            center = Offset(size.width * 0.28f, size.height * 0.05f),
            radius = size.width * 0.85f,
        ),
    )
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.10f)))
}

/** Weißes Symbol mit leichtem Verlauf und weichem Schatten darunter – wirkt erhaben. */
@Composable
private fun PlasticGlyph(@DrawableRes icon: Int, size: Dp, filter: IconFilter? = null) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.28f),
            modifier = Modifier
                .size(size)
                .offset(y = size * 0.04f)
                .blur(size * 0.05f, BlurredEdgeTreatment.Unbounded),
        )
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(size)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E6EE)).map { filter?.apply(it) ?: it }),
                        blendMode = BlendMode.SrcIn,
                    )
                },
        )
    }
}

/** Icon einer Android-App, in derselben Form und Größe wie die eigenen. */
@Composable
private fun NativeAppIcon(app: NativeApp, size: Dp, onClick: () -> Unit) {
    val shape = SquircleShape(size * 0.25f)
    val press = rememberPressFeedback()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, feedback = press, onClick = onClick)) {
        NativeAppImage(app, size, shape, press)
        Spacer(Modifier.height(7.dp))
        Text(
            app.label,
            style = TextStyle(fontFamily = Inter, shadow = labelShadow),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Rund-eckiges App-Bild; ältere Icons ohne eigenen Hintergrund liegen auf einer weißen Fläche. */
@Composable
fun NativeAppImage(app: NativeApp, size: Dp, shape: Shape = SquircleShape(size * 0.25f), press: PressFeedback? = null) {
    val filter = LocalIconFilter.current
    Box(
        Modifier
            .size(size)
            .softShadow(corner = size * 0.25f, blur = 10.dp, alpha = 0.42f)
            .squircleClip(shape)
            .then(if (press != null) Modifier.pressDim(press) else Modifier)
            .background(filter?.apply(Color.White) ?: Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            app.icon,
            contentDescription = null,
            colorFilter = filter?.colorFilter,
            modifier = if (app.fullBleed) Modifier.fillMaxSize() else Modifier.size(size * 0.78f),
        )
    }
}

/** Plus am Ende des Rasters: Android-Apps hinzufügen. */
@Composable
private fun AddIcon(size: Dp, onClick: () -> Unit) {
    val shape = SquircleShape(size * 0.25f)
    val press = rememberPressFeedback()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, feedback = press, onClick = onClick)) {
        Box(
            Modifier
                .size(size)
                .squircleClip(shape)
                .pressDim(press)
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.42f))
        }
        Spacer(Modifier.height(7.dp))
        Text(tr(R.string.launcher_add), style = TextStyle(fontFamily = Inter, shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f))
    }
}

/**
 * Widget einer anderen App. Es bringt eigene Fläche und Ecken mit; ein zusätzlicher Rahmen von HeimDash
 * ergäbe ungleich breite Ränder, weil jede App ihr Widget anders in den Platz setzt.
 */
@Composable
private fun HostedWidgetFrame(widgets: HostedWidgets, id: Int, width: Dp, height: Dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HostedWidget(widgets, id, width, height, Modifier.width(width).height(height))
        Spacer(Modifier.height(7.dp))
        Text(widgets.appLabel(id), style = TextStyle(fontFamily = Inter, shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HostedWidget(widgets: HostedWidgets, id: Int, width: Dp, height: Dp, modifier: Modifier) {
    val info = remember(id) { widgets.info(id) } ?: return
    var view by remember(id) { mutableStateOf<AppWidgetHostView?>(null) }
    // Nur bei echter Größenänderung melden – jede Meldung lässt die App das Widget neu zeichnen.
    LaunchedEffect(view, width, height) {
        view?.updateAppWidgetSize(Bundle(), listOf(SizeF(width.value, height.value)))
    }
    AndroidView(
        // Ohne den Standardabstand älterer Widgets, sonst sitzt das Widget nicht bündig in seiner Zelle.
        factory = { ctx -> widgets.host.createView(ctx, id, info).apply { setPadding(0, 0, 0, 0) }.also { view = it } },
        modifier = modifier,
    )
}

@Composable
private fun WidgetFrame(label: String, width: Dp, height: Dp, onClick: (() -> Unit)? = null, content: @Composable (Modifier) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier,
    ) {
        content(Modifier.width(width).height(height).softShadow(corner = 34.dp, blur = 14.dp, alpha = 0.3f).squircleClip(SquircleShape(34.dp)))
        Spacer(Modifier.height(7.dp))
        Text(label, style = TextStyle(fontFamily = Inter, shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WeatherWidget(modifier: Modifier) {
    val now by rememberNow()
    val weather = WeatherService.current(now)
    Column(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xFF1F57AE), Color(0xFF3D82D6))))
            .padding(22.dp),
    ) {
        Text(weather.location, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text("${weather.temp}°", fontFamily = InterDisplay, fontWeight = FontWeight.Light, fontSize = 76.sp, lineHeight = 80.sp)
        Spacer(Modifier.weight(1f))
        WeatherGlyph(weather.condition, weather.night, Modifier.size(32.dp))
        Spacer(Modifier.height(4.dp))
        Text(weather.condition.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text("H: ${weather.high}°  T: ${weather.low}°", fontSize = 16.sp, color = Color.White.copy(alpha = 0.85f))
    }
}

private val eventTime = DateTimeFormatter.ofPattern("HH:mm")

/** Die nächsten Termine auf weißem Grund, wie das Kalender-Widget bei Apple. */
@Composable
private fun EventsWidget(modifier: Modifier) {
    val now by rememberNow()
    val events = Calendars.upcoming(now, 3)
    Column(modifier.background(Color.White).padding(20.dp)) {
        Text(now.dayOfWeek.getDisplayName(DateTextStyle.FULL, AppLanguage.locale).uppercase(AppLanguage.locale), color = HdColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("${now.dayOfMonth}", color = Color(0xFF1D1D21), fontFamily = InterDisplay, fontSize = 44.sp, fontWeight = FontWeight.SemiBold, lineHeight = 46.sp)
        Spacer(Modifier.height(6.dp))
        events.forEach { e ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(34.dp).clip(SquircleShape(2.dp)).background(e.calendar.color))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(e.title, color = Color(0xFF1D1D21), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val day = if (e.date == now.toLocalDate()) "" else e.date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, AppLanguage.locale) + " "
                    Text(day + (e.start?.format(eventTime) ?: tr(R.string.launcher_all_day)), color = Color(0xFF8A8A92), fontSize = 13.sp)
                }
            }
        }
    }
}

/** Kurzer Blick aufs Zuhause: Heizung, wie viele Lichter brennen, ob die Tür zu ist. */
@Composable
private fun HomeSummaryWidget(home: HomeState, modifier: Modifier) {
    val thermostat = home.devices.firstOrNull { it.kind == DeviceKind.Climate && it.favorite }
    val lights = home.devices.filter { it.kind == DeviceKind.Light && it.isOn }
    val door = home.devices.firstOrNull { it.kind == DeviceKind.Lock }
    Column(modifier.background(Brush.verticalGradient(listOf(Color(0xFFFFB347), Color(0xFFF07B1E)))).padding(20.dp)) {
        Text(tr(R.string.launcher_home), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        thermostat?.let { Text(formatTemp(it.target), fontFamily = InterDisplay, fontSize = 56.sp, fontWeight = FontWeight.SemiBold, lineHeight = 58.sp) }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceGlyph(DeviceKind.Light, lights.isNotEmpty(), Color.White, 26.dp)
            Spacer(Modifier.width(8.dp))
            Text(if (lights.size == 1) tr(R.string.launcher_one_light) else tr(R.string.launcher_n_lights, lights.size), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        door?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceGlyph(DeviceKind.Lock, it.isOn, Color.White, 26.dp)
                Spacer(Modifier.width(8.dp))
                Text(if (it.isOn) tr(R.string.launcher_door_locked) else tr(R.string.launcher_door_open), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Shares the app-owned player; no notification-listener permission or HA required. */
@Composable
private fun NowPlayingWidget(modifier: Modifier) {
    de.heimdash.ui.music.MusicWidget(modifier)
}

@Composable
private fun TransportButton(@DrawableRes icon: Int, label: String, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(start = 6.dp)
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.25f))
            .pressable(pressedScale = 0.85f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

@Composable
fun ComingSoon(app: AppId, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp).clip(SquircleShape(24.dp))) { AppArtwork(app, 96.dp) }
        Spacer(Modifier.height(16.dp))
        Text(app.label, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(tr(R.string.launcher_coming_soon), fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** Mindestrundung der Scheibe, falls das Display kaum gerundet ist. */
private val PanelMinCorner = 12.dp

/**
 * Schwung wie gewohnt, aber ohne den langen, kaum sichtbaren Auslauf am Ende. Solange der noch lief, stoppte der
 * nächste Tipp nur das Scrollen und öffnete keine App; man musste kurz warten.
 */
@Composable
private fun rememberShortTailFling(): FlingBehavior {
    val decay = rememberSplineBasedDecay<Float>()
    val stopBelow = with(LocalDensity.current) { 160.dp.toPx() }
    return remember(decay, stopBelow) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (abs(initialVelocity) <= stopBelow) return 0f
                var left = initialVelocity
                var last = 0f
                AnimationState(0f, initialVelocity).animateDecay(decay) {
                    val delta = value - last
                    val consumed = scrollBy(delta)
                    last = value
                    left = velocity
                    // Am Rand: Restschwung zurückgeben, damit das Zurückfedern ihn bekommt.
                    if (abs(delta - consumed) > 0.5f) cancelAnimation()
                    else if (abs(velocity) < stopBelow) {
                        left = 0f
                        cancelAnimation()
                    }
                }
                return left
            }
        }
    }
}
