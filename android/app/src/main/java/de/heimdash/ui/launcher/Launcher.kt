package de.heimdash.ui.launcher

import de.heimdash.ui.components.squircleClip
import androidx.compose.ui.unit.IntSize
import io.github.itshedimisawi.vitro.hiddenGlassBackdrop
import io.github.itshedimisawi.vitro.rememberGlassBackdrop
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
import de.heimdash.ui.components.LocalLiquidBackdrop
import de.heimdash.ui.components.PanelGlass
import io.github.itshedimisawi.vitro.glassEffect
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.InterDisplay
import de.heimdash.ui.weather.WeatherGlyph
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/**
 * Apps im Startbildschirm. [art] ist das gerenderte Icon (Verlauf mit plastischem Symbol);
 * ohne Bild entsteht das Icon aus [icon] auf einem Verlauf von [top] nach [bottom].
 */
enum class AppId(
    val label: String,
    @DrawableRes val icon: Int,
    val top: Color,
    val bottom: Color,
    @DrawableRes val art: Int? = null,
) {
    Home("Home", R.drawable.ic_home, Color(0xFFFFB347), Color(0xFFF07B1E), R.drawable.app_home),
    Cameras("Kameras", R.drawable.ic_videocam, Color(0xFF6B7587), Color(0xFF2E3440)),
    Calendar("Kalender", R.drawable.ic_calendar_month, Color.White, Color(0xFFF2F2F2), R.drawable.app_calendar),
    Music("Musik", R.drawable.ic_music_note, Color(0xFF39B4FF), Color(0xFF1466F0), R.drawable.app_music),
    Weather("Wetter", R.drawable.ic_partly_cloudy_day, Color(0xFF5AA2F0), Color(0xFF2161C4), R.drawable.app_weather),
    Timer("Timer", R.drawable.ic_timer, Color(0xFFFFC94D), Color(0xFFF29A0C), R.drawable.app_timers),
    Alarms("Wecker", R.drawable.ic_schedule, Color(0xFFFF9F45), Color(0xFFF26A1B), R.drawable.app_alarms),
    WorldClock("Weltuhr", R.drawable.ic_schedule, Color(0xFFA77BFF), Color(0xFF6A3FE0), R.drawable.app_worldclock),
    Lists("Listen", R.drawable.ic_checklist, Color(0xFFF7F7F7), Color(0xFFE9E9E9), R.drawable.app_reminders),
    Recipes("Rezepte", R.drawable.ic_restaurant, Color(0xFFFF7A6B), Color(0xFFE0434F)),
    Intercom("Gegensprechen", R.drawable.ic_mic, Color(0xFFFFF6EA), Color(0xFFFCE9D2), R.drawable.app_intercom),
    Video("Videoanruf", R.drawable.ic_videocam, Color(0xFF5FDB86), Color(0xFF1FA34E), R.drawable.app_facetime),
    Messages("Nachrichten", R.drawable.ic_person, Color(0xFF5FDB86), Color(0xFF1FA34E), R.drawable.app_messages),
    Podcasts("Podcasts", R.drawable.ic_mic, Color(0xFFC77DFF), Color(0xFF8A3FE0), R.drawable.app_podcasts),
    Audiobooks("Hörbücher", R.drawable.ic_eco, Color(0xFFFFB347), Color(0xFFF07B1E), R.drawable.app_audiobooks),
    News("News", R.drawable.ic_checklist, Color(0xFFFF5A7A), Color(0xFFE0284F), R.drawable.app_news),
    Tv("TV", R.drawable.ic_tv, Color(0xFF3A3F4B), Color(0xFF16181D), R.drawable.app_tv),
    Browser("Browser", R.drawable.ic_near_me, Color(0xFF39B4FF), Color(0xFF1466F0), R.drawable.app_browser),
    Settings("Einstellungen", R.drawable.ic_settings, Color(0xFFA9B0BC), Color(0xFF6B7380), R.drawable.app_settings),
}

/** Gemeinsamer Federverlauf für Icon → App und zurück. */
@OptIn(ExperimentalSharedTransitionApi::class)
val appBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect.VisibilityThreshold)
}

private val labelShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 6f)

private sealed interface GridItem {
    data class App(val app: AppId) : GridItem
    data class Native(val app: NativeApp) : GridItem
    data class Hosted(val id: Int) : GridItem
    data object Add : GridItem
    data object Weather : GridItem
    data object NowPlaying : GridItem
    data object Events : GridItem
    data object HomeSummary : GridItem
}

private data class Slot(val item: GridItem, val x: Int, val y: Int, val span: Int)

/**
 * Startbildschirm als große Glasfläche nahe am Bildschirmrand, dahinter der unscharfe Hintergrund.
 * Oben links begrüßt er das aktive Profil, oben rechts sitzt dessen Avatar; Antippen fächert die anderen
 * Profile auf. Icons (1×1) und Widgets (2×2) teilen sich ein ruhiges Raster: Widgets schließen bündig mit
 * den Icon-Kanten ab. Alles scrollt frei, auch die Begrüßung, und blendet am Glasrand weich aus.
 * [pull] bekommt das Ziehen nach unten auf der ersten Zeile und schließt damit den Startbildschirm.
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
) {
    val now by rememberNow()
    val playback = de.heimdash.ui.music.rememberDevicePlayback()
    val context = LocalContext.current
    val profiles = remember { ProfileStore.of(context) }
    var choosingProfile by remember { mutableStateOf(false) }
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
    // Liquid Glass (Vitro) über dem Hintergrund der Faces, sonst das vorberechnete Milchglas mit eigenem Lichtrand.
    // Eigener, unsichtbarer Hintergrund fürs Glas der Scheibe, der mit dem Startbildschirm mitfährt: Beim Hochziehen
    // bleibt das Glas so unverändert, die fertige Ebene wird nur verschoben statt in jedem Frame neu gerechnet.
    val liquid = LocalLiquidBackdrop.current?.let { rememberGlassBackdrop() }
    val wall = LocalBackdrop.current
    if (liquid != null) {
        Box(
            Modifier
                .fillMaxSize()
                .hiddenGlassBackdrop(liquid)
                // Schon weichgezeichnet: Bei der großen, stark unscharfen Scheibe sieht das gleich aus wie live
                // weichgezeichnet, spart aber den bildschirmgroßen Blur beim Öffnen.
                .drawBehind { wall?.blurred?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) } },
        )
    }
    Box(modifier.fillMaxSize().padding(inset)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .then(
                    if (liquid != null) {
                        Modifier.glassEffect(liquid, PanelGlass, panel).clip(panel)
                    } else {
                        Modifier
                            .glass(panel, panelFill, edge = false)
                            // Schmale, helle Glaskante wie beim Home-Bildschirm von Apple statt eines flachen Farbrands.
                            .liquidRim(corner)
                    },
                )
                .nestedScroll(pull),
        ) {
            val gapX = 24.dp
            val gapY = 24.dp
            val labelH = 31.dp
            val gridW = maxWidth - padX * 2
            // Mit offener Tastatur (etwa in den Einstellungen darüber) bleibt kaum Höhe; nichts darf negativ werden.
            val gridH = (maxHeight - headerH - padBottom).coerceAtLeast(0.dp)
            val rows = if (gridH > gridW) 5 else 3
            val cellH = ((gridH - gapY * (rows - 1)) / rows).coerceAtLeast(0.dp)
            val columns = ((gridW + gapX) / (cellH * 0.85f + gapX)).toInt().coerceIn(4, 8)
            val cellW = (gridW - gapX * (columns - 1)) / columns
            val pages = layoutPages(columns, rows, nativeApps.pinned, widgets.ids)
            val iconSize = min(min(cellW * 0.84f, cellH - labelH - 8.dp), 160.dp).coerceAtLeast(0.dp)
            // Icon samt Beschriftung sitzt mittig in der Zelle.
            val inset = ((cellH - iconSize - labelH) / 2).coerceAtLeast(0.dp)
            val usedRows = (pages.size - 1) * rows + (pages.last().maxOfOrNull { it.y + it.span } ?: 0)
            val scroll = rememberScrollState()
            // Meldet Anfang und Ende des Scrollens (samt Schwung und Zurückfedern) nach außen, ohne hier neu zu komponieren.
            // Das Ende erst, wenn der Scrollbalken ausgeblendet ist (siehe ScrollBar): Bis dahin zeichnet sich ohnehin jedes Frame neu.
            LaunchedEffect(scroll) {
                snapshotFlow { scroll.isScrollInProgress }.collectLatest { scrolling ->
                    if (!scrolling) delay(1_300)
                    onScrolling(scrolling)
                }
            }
            // Während der Profilwahl tritt alles dahinter unscharf zurück. Erst im Layer gelesen: Die Animation
            // komponiert das Raster nicht neu, und geschlossen kostet sie keinen Blur.
            val fanBlur = animateDpAsState(if (choosingProfile) 28.dp else 0.dp, tween(320), label = "fanBlur")
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val r = fanBlur.value.toPx()
                        renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                        clip = true
                        // Auf Liquid Glass blendet der Inhalt selbst aus (siehe fadeEdges); das braucht eine eigene Ebene.
                        if (liquid != null) compositingStrategy = CompositingStrategy.Offscreen
                    }
                    // Schmaler Saum dicht am Rand: Inhalt bleibt bis kurz davor scharf und läuft beim Scrollen trotzdem weich aus.
                    .then(
                        if (liquid != null) {
                            Modifier.fadeEdges(scroll, fadeStart = 4.dp, fadeEnd = 22.dp, bottom = 16.dp)
                        } else {
                            Modifier.softEdges(fadeStart = 4.dp, fadeEnd = 22.dp, bottom = 16.dp, fill = panelFill)
                        },
                    )
                    .verticalScroll(scroll),
            ) {
                // Begrüßung und Avatar gehören zur ersten Seite und scrollen mit nach oben weg.
                Greeting(now, profiles.active, Modifier.padding(start = padX, end = padX + avatarSize, top = padTop + (avatarSize - 30.dp) / 2))
                ProfileAvatar(
                    profiles.active, avatarSize,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = padX - 8.dp, top = padTop)
                        // Mit nur einer Person gibt es nichts zu wechseln.
                        .then(if (profiles.profiles.any { it.id != profiles.active.id }) Modifier.pressable(pressedScale = 0.9f) { choosingProfile = true } else Modifier),
                )
                Box(
                    Modifier
                        .padding(start = padX, end = padX, top = headerH, bottom = padBottom)
                        .fillMaxWidth()
                        .height(cellH * usedRows + gapY * (usedRows - 1).coerceAtLeast(0)),
                ) {
                    pages.forEachIndexed { page, slots ->
                        slots.forEach { slot ->
                            // Widgets reichen von der linken bis zur rechten Icon-Kante und bis zur Unterkante
                            // der Icons in ihrer letzten Zeile; die Beschriftung steht auf Höhe der Icon-Beschriftungen.
                            val w = (cellW + gapX) * (slot.span - 1) + iconSize
                            val h = (cellH + gapY) * (slot.span - 1) + iconSize
                            Box(
                                Modifier
                                    .offset(x = (cellW + gapX) * slot.x, y = (cellH + gapY) * (page * rows + slot.y) + inset)
                                    .size(cellW * slot.span + gapX * (slot.span - 1), h + labelH),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                when (val item = slot.item) {
                                    is GridItem.App -> AppIcon(item.app, iconSize, onOpen, sharedScope, animatedScope)
                                    is GridItem.Native -> NativeAppIcon(item.app, iconSize, onClick = { nativeApps.launch(item.app) })
                                    GridItem.Add -> AddIcon(iconSize, onAddApps)
                                    is GridItem.Hosted -> HostedWidgetFrame(widgets, item.id, w, h)
                                    GridItem.Weather -> WidgetFrame("Wetter", w, h, onClick = { onOpen(AppId.Weather) }) { WeatherWidget(it) }
                                    GridItem.NowPlaying -> WidgetFrame(
                                        "Musik", w, h,
                                        onClick = { onOpen(AppId.Music) },
                                    ) { NowPlayingWidget(it) }
                                    GridItem.Events -> WidgetFrame("Kalender", w, h, onClick = { onOpen(AppId.Calendar) }) { EventsWidget(it) }
                                    GridItem.HomeSummary -> WidgetFrame("Home", w, h, onClick = { onOpen(AppId.Home) }) { HomeSummaryWidget(home, it) }
                                }
                            }
                        }
                    }
                }
            }
            ScrollBar(scroll, track = maxHeight - padTop - padBottom, top = padTop, Modifier.align(Alignment.TopEnd))

            val density = LocalDensity.current
            ProfileFan(
                profiles, choosingProfile, onClose = { choosingProfile = false },
                anchorEnd = padX - 8.dp + avatarSize / 2, anchorTop = { padTop + avatarSize / 2 - with(density) { scroll.value.toDp() } }, avatarSize = avatarSize,
            )
        }
    }
}

/**
 * Wie [softEdges], aber für Liquid Glass: Statt Glas über den Inhalt zu malen (das den Lichtrand verdeckte und nicht zum
 * Shader-Glas passte), wird der Inhalt selbst zum Rand hin durchsichtig. Oben erst, sobald gescrollt ist. Braucht eine
 * Offscreen-Ebene darüber.
 */
private fun Modifier.fadeEdges(scroll: ScrollState, fadeStart: Dp, fadeEnd: Dp, bottom: Dp): Modifier = drawWithContent {
    drawContent()
    val h = size.height
    if (scroll.value > 0) {
        val s = fadeStart.toPx()
        val e = fadeEnd.toPx()
        drawRect(Brush.verticalGradient(0f to Color.Black, s / h to Color.Black, e / h to Color.Transparent, endY = h), blendMode = BlendMode.DstOut)
    }
    if (scroll.value < scroll.maxValue) {
        val b = bottom.toPx()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = h - b, endY = h), topLeft = Offset(0f, h - b), blendMode = BlendMode.DstOut)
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

/**
 * Seite 1 und 2 haben eigene Widgets an festen Stellen (Musik und Wetter, Termine und Zuhause),
 * der Rest füllt die freien Zellen zeilenweise: eigene Apps, angeheftete Android-Apps, Widgets anderer
 * Apps (2×2), zuletzt das Plus. Passt etwas nicht mehr auf die Seite, beginnt eine neue.
 */
private fun layoutPages(columns: Int, rows: Int, native: List<NativeApp>, widgetIds: List<Int>): List<List<Slot>> {
    val pages = mutableListOf<MutableList<Slot>>()
    var taken = Array(rows) { BooleanArray(columns) }
    fun fits(x: Int, y: Int, span: Int) =
        x + span <= columns && y + span <= rows && (y until y + span).all { yy -> (x until x + span).none { taken[yy][it] } }
    fun put(item: GridItem, x: Int, y: Int, span: Int) {
        if (x < 0 || y < 0 || !fits(x, y, span)) return
        for (yy in y until y + span) for (xx in x until x + span) taken[yy][xx] = true
        pages.last() += Slot(item, x, y, span)
    }
    fun newPage() {
        pages += mutableListOf<Slot>()
        taken = Array(rows) { BooleanArray(columns) }
        if (pages.size == 2) {
            put(GridItem.Events, 0, 0, 2)
            put(GridItem.HomeSummary, columns - 2, rows - 2, 2)
        }
    }
    fun add(item: GridItem, span: Int) {
        repeat(2) {
            for (y in 0 until rows) for (x in 0 until columns) if (fits(x, y, span)) return put(item, x, y, span)
            newPage()
        }
    }
    newPage()
    put(GridItem.NowPlaying, 2, 0, 2)
    put(GridItem.Weather, 0, rows - 2, 2)
    AppId.entries.forEach { add(GridItem.App(it), 1) }
    native.forEach { add(GridItem.Native(it), 1) }
    widgetIds.forEach { add(GridItem.Hosted(it), 2) }
    add(GridItem.Add, 1)
    if (pages.size < 2) newPage()
    return pages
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
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = { onOpen(app) })) {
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
                    .squircleClip(shape),
                contentAlignment = Alignment.Center,
            ) {
                AppArtwork(app, size)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            app.label,
            style = TextStyle(shadow = labelShadow),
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
    if (app.art != null) {
        // Die Bilder haben schon abgerundete Ecken; leicht vergrößert, damit kein heller Saum bleibt.
        Image(
            painterResource(app.art), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.04f
                scaleY = 1.04f
            },
        )
        if (app == AppId.Calendar) CalendarDay(size)
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .plasticSurface(app)
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.08f))), shape),
            contentAlignment = Alignment.Center,
        ) {
            PlasticGlyph(app.icon, size * 0.54f)
        }
    }
}

/** Heutiger Tag auf dem Kalender-Icon, zwischen rotem Band und Punktereihe. */
@Composable
private fun CalendarDay(size: Dp) {
    val now by rememberNow()
    Box(Modifier.fillMaxSize().padding(top = size * 0.2f, bottom = size * 0.4f), contentAlignment = Alignment.Center) {
        Text(
            "${now.dayOfMonth}",
            color = Color(0xFF26282E),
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
private fun Modifier.plasticSurface(app: AppId): Modifier = drawBehind {
    val light = lerp(app.top, Color.White, 0.18f)
    val deep = lerp(app.bottom, Color.Black, 0.12f)
    drawRect(Brush.verticalGradient(0f to light, 0.45f to app.top, 1f to deep))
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
private fun PlasticGlyph(@DrawableRes icon: Int, size: Dp) {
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
                        Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E6EE))),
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
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onClick)) {
        NativeAppImage(app, size, shape)
        Spacer(Modifier.height(7.dp))
        Text(
            app.label,
            style = TextStyle(shadow = labelShadow),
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
fun NativeAppImage(app: NativeApp, size: Dp, shape: Shape = SquircleShape(size * 0.25f)) {
    Box(
        Modifier
            .size(size)
            .softShadow(corner = size * 0.25f, blur = 10.dp, alpha = 0.42f)
            .squircleClip(shape)
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            app.icon,
            contentDescription = null,
            modifier = if (app.fullBleed) Modifier.fillMaxSize() else Modifier.size(size * 0.78f),
        )
    }
}

/** Plus am Ende des Rasters: Android-Apps hinzufügen. */
@Composable
private fun AddIcon(size: Dp, onClick: () -> Unit) {
    val shape = SquircleShape(size * 0.25f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onClick)) {
        Box(
            Modifier
                .size(size)
                .squircleClip(shape)
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.42f))
        }
        Spacer(Modifier.height(7.dp))
        Text("Hinzufügen", style = TextStyle(shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f))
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
        Text(widgets.appLabel(id), style = TextStyle(shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium)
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
        Text(label, style = TextStyle(shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium)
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
        Text(now.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.GERMAN).uppercase(Locale.GERMAN), color = HdColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("${now.dayOfMonth}", color = Color(0xFF1D1D21), fontFamily = InterDisplay, fontSize = 44.sp, fontWeight = FontWeight.SemiBold, lineHeight = 46.sp)
        Spacer(Modifier.height(6.dp))
        events.forEach { e ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(34.dp).clip(SquircleShape(2.dp)).background(e.calendar.color))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(e.title, color = Color(0xFF1D1D21), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val day = if (e.date == now.toLocalDate()) "" else e.date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.GERMAN) + " "
                    Text(day + (e.start?.format(eventTime) ?: "ganztägig"), color = Color(0xFF8A8A92), fontSize = 13.sp)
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
        Text("Zuhause", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        thermostat?.let { Text(formatTemp(it.target), fontFamily = InterDisplay, fontSize = 56.sp, fontWeight = FontWeight.SemiBold, lineHeight = 58.sp) }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceGlyph(DeviceKind.Light, lights.isNotEmpty(), Color.White, 26.dp)
            Spacer(Modifier.width(8.dp))
            Text(if (lights.size == 1) "1 Licht an" else "${lights.size} Lichter an", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        door?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceGlyph(DeviceKind.Lock, it.isOn, Color.White, 26.dp)
                Spacer(Modifier.width(8.dp))
                Text(if (it.isOn) "Tür verriegelt" else "Tür offen", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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
        Text("Kommt in einem der nächsten Schritte.", fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** Mindestrundung der Scheibe, falls das Display kaum gerundet ist. */
private val PanelMinCorner = 12.dp
