package de.homedash.ui.launcher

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.homedash.R
import de.homedash.data.HomeAssistant
import de.homedash.data.HostedWidgets
import de.homedash.data.Calendars
import de.homedash.data.DeviceKind
import de.homedash.data.HomeState
import de.homedash.data.NativeApp
import de.homedash.data.formatTemp
import de.homedash.ui.home.DeviceGlyph
import de.homedash.data.NativeApps
import de.homedash.data.Playback
import de.homedash.data.ProfileStore
import de.homedash.data.demoWeather
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.faces.rememberNow
import de.homedash.ui.theme.HdColors
import de.homedash.ui.theme.InterDisplay
import de.homedash.ui.weather.WeatherGlyph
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
) {
    val now by rememberNow()
    val playback = rememberPlayback()
    val context = LocalContext.current
    val profiles = remember { ProfileStore.of(context) }
    var choosingProfile by remember { mutableStateOf(false) }
    val panel = RoundedCornerShape(44.dp)
    val padX = 48.dp
    val padTop = 40.dp
    val padBottom = 28.dp
    val avatarSize = 60.dp
    val headerH = padTop + 60.dp + 30.dp
    Box(modifier.fillMaxSize().padding(12.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .glass(panel, Color.White.copy(alpha = 0.07f))
                // Breiter, kaum sichtbarer Rand innen wie die Kante einer dicken Glasscheibe.
                .border(10.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))), panel)
                .nestedScroll(pull),
        ) {
            val gapX = 24.dp
            val gapY = 24.dp
            val labelH = 31.dp
            val gridW = maxWidth - padX * 2
            val gridH = maxHeight - headerH - padBottom
            val rows = if (gridH > gridW) 5 else 3
            val cellH = (gridH - gapY * (rows - 1)) / rows
            val columns = ((gridW + gapX) / (cellH * 0.85f + gapX)).toInt().coerceIn(4, 8)
            val cellW = (gridW - gapX * (columns - 1)) / columns
            val pages = layoutPages(columns, rows, nativeApps.pinned, widgets.ids)
            val iconSize = min(min(cellW * 0.84f, cellH - labelH - 8.dp), 160.dp)
            // Icon samt Beschriftung sitzt mittig in der Zelle.
            val inset = (cellH - iconSize - labelH) / 2
            val usedRows = (pages.size - 1) * rows + (pages.last().maxOfOrNull { it.y + it.span } ?: 0)
            val scroll = rememberScrollState()
            // Während der Profilwahl tritt alles dahinter unscharf zurück.
            val fanBlur by animateDpAsState(if (choosingProfile) 28.dp else 0.dp, tween(320), label = "fanBlur")
            Box(
                Modifier
                    .fillMaxSize()
                    .blur(fanBlur)
                    .softEdges(fadeStart = 10.dp, fadeEnd = padTop - 4.dp, bottom = padBottom)
                    .verticalScroll(scroll),
            ) {
                // Begrüßung und Avatar gehören zur ersten Seite und scrollen mit nach oben weg.
                Greeting(now, profiles.active, Modifier.padding(start = padX, top = padTop))
                ProfileAvatar(
                    profiles.active, avatarSize,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = padX - 8.dp, top = padTop)
                        .pressable(pressedScale = 0.9f) { choosingProfile = true },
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
                                        onClick = { if (playback.hasAccess) playback.openPlayer() else playback.requestAccess() },
                                    ) { NowPlayingWidget(playback, it) }
                                    GridItem.Events -> WidgetFrame("Kalender", w, h, onClick = { onOpen(AppId.Calendar) }) { EventsWidget(it) }
                                    GridItem.HomeSummary -> WidgetFrame("Home", w, h, onClick = { onOpen(AppId.Home) }) { HomeSummaryWidget(home, it) }
                                }
                            }
                        }
                    }
                }
            }
            // Wie bei Apple: ein schmaler Balken erscheint nur beim Scrollen und blendet danach wieder aus.
            val shown by animateFloatAsState(
                if (scroll.isScrollInProgress) 1f else 0f,
                if (scroll.isScrollInProgress) tween(120) else tween(500, delayMillis = 700),
                label = "scrollbar",
            )
            if (scroll.maxValue > 0 && shown > 0f) {
                val track = maxHeight - padTop - padBottom
                val content = track + with(LocalDensity.current) { scroll.maxValue.toDp() }
                val thumb = track * (track / content)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-20).dp, y = padTop + (track - thumb) * (scroll.value.toFloat() / scroll.maxValue))
                        .size(width = 4.dp, height = thumb)
                        .graphicsLayer { alpha = shown }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.55f)),
                )
            }

            val scrolled = with(LocalDensity.current) { scroll.value.toDp() }
            ProfileFan(
                profiles, choosingProfile, onClose = { choosingProfile = false },
                anchorEnd = padX - 8.dp + avatarSize / 2, anchorTop = padTop + avatarSize / 2 - scrolled, avatarSize = avatarSize,
            )
        }
    }
}

/**
 * Blendet scrollenden Inhalt am Glasrand weich aus statt ihn hart abzuschneiden: oben zwischen [fadeStart]
 * und [fadeEnd], unten über [bottom]. In Ruhe ganz oben bleibt alles voll sichtbar.
 */
private fun Modifier.softEdges(fadeStart: Dp, fadeEnd: Dp, bottom: Dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val h = size.height
        val top0 = (fadeStart.toPx() / h).coerceIn(0f, 1f)
        val top1 = (fadeEnd.toPx() / h).coerceIn(0f, 1f)
        val bottom0 = (1f - bottom.toPx() / h).coerceIn(top1, 1f)
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                top0 to Color.Transparent,
                (top0 + top1) / 2 to Color.Black.copy(alpha = 0.25f),
                top1 to Color.Black,
                bottom0 to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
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
    val shape = RoundedCornerShape(size * 0.25f)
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
                    .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
                    .clip(shape),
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
    val shape = RoundedCornerShape(size * 0.25f)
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
    val shape = RoundedCornerShape(size * 0.25f)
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
fun NativeAppImage(app: NativeApp, size: Dp, shape: Shape = RoundedCornerShape(size * 0.25f)) {
    Box(
        Modifier
            .size(size)
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
            .clip(shape)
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
    val shape = RoundedCornerShape(size * 0.25f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onClick)) {
        Box(
            Modifier
                .size(size)
                .clip(shape)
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
 * Widget einer anderen App. Es bringt eigene Fläche und Ecken mit; ein zusätzlicher Rahmen von Home-Dash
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
        content(Modifier.width(width).height(height).shadow(14.dp, RoundedCornerShape(34.dp)).clip(RoundedCornerShape(34.dp)))
        Spacer(Modifier.height(7.dp))
        Text(label, style = TextStyle(shadow = labelShadow), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WeatherWidget(modifier: Modifier) {
    val now by rememberNow()
    val weather = demoWeather(now)
    Column(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xFF1F57AE), Color(0xFF3D82D6))))
            .padding(22.dp),
    ) {
        Text("Zuhause", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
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
                Box(Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(e.calendar.color))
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

@Composable
private fun rememberPlayback(): Playback {
    val context = LocalContext.current.applicationContext
    val playback = remember { Playback(context) }
    // Bei jeder Rückkehr neu verbinden, z. B. nachdem der Zugriff in den Einstellungen erlaubt wurde
    LifecycleResumeEffect(playback) {
        playback.start()
        onPauseOrDispose { playback.stop() }
    }
    return playback
}

/** Zeigt und steuert, was YouTube Music, Spotify oder Apple Music gerade auf dem Tablet spielen. */
@Composable
private fun NowPlayingWidget(playback: Playback, modifier: Modifier) {
    val info = playback.current
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFFFF9A6B), Color(0xFFD9467A), Color(0xFF6A3FC2))))) {
        if (info?.art != null) {
            Image(info.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                painterResource(R.drawable.ic_music_note), null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.align(Alignment.Center).size(120.dp),
            )
        }
        var choosing by remember { mutableStateOf(false) }
        if (!choosing) Text(
            playback.connecting?.let { "Verbinde …" } ?: playback.output,
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(14.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.3f))
                .pressable(pressedScale = 0.9f, onClick = { choosing = true })
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))))
                .padding(start = 20.dp, end = 14.dp, top = 28.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (title, subtitle) = when {
                !playback.hasAccess -> "Musik verbinden" to "Zugriff erlauben"
                info == null -> "Nichts läuft" to "Tippen zum Öffnen"
                else -> info.title to listOf(info.artist, info.app).filter { it.isNotBlank() }.joinToString(" · ")
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 15.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (info != null) {
                TransportButton(R.drawable.ic_skip_previous, "Zurück", 40.dp, playback::previous)
                TransportButton(if (info.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (info.playing) "Pause" else "Abspielen", 48.dp, playback::toggle)
                TransportButton(R.drawable.ic_skip_next, "Weiter", 40.dp, playback::next)
            }
        }
        if (choosing) OutputChooser(playback, onClose = { choosing = false }, Modifier.fillMaxSize())
    }
}

/**
 * Wohin der Ton geht: Tablet oder ein Echo per Bluetooth. Beim ersten Mal koppelt man den Echo einmal,
 * danach verbindet ein Tippen. YouTube Music & Co. merken davon nichts, sie spielen einfach weiter.
 */
@Composable
private fun OutputChooser(playback: Playback, onClose: () -> Unit, modifier: Modifier) {
    val echos = HomeAssistant.echos
    var pairing by remember { mutableStateOf(false) }
    val current = playback.lastEcho?.takeIf { playback.onBluetooth || playback.connecting != null }
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (pairing) "Welchen Echo koppeln?" else "Wiedergabe auf",
                fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).pressable(pressedScale = 0.85f, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_close), "Schließen", tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        when {
            pairing -> {
                Text(
                    "Der Echo wartet dann aufs Tablet. Tippe ihn in der Bluetooth-Liste an.",
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(6.dp))
                echos.forEach { echo ->
                    OutputRow(R.drawable.ic_speaker, echo.name, echo.room, selected = false) {
                        playback.pair(echo)
                        onClose()
                    }
                }
            }
            else -> {
                OutputRow(R.drawable.ic_music_note, "Tablet", null, selected = current == null && !playback.onBluetooth) {
                    playback.playOnTablet()
                    onClose()
                }
                echos.forEach { echo ->
                    val waiting = playback.connecting == echo
                    OutputRow(R.drawable.ic_speaker, echo.name, if (waiting) "Verbinde …" else echo.room, selected = current == echo) {
                        playback.playOn(echo)
                        onClose()
                    }
                }
                if (echos.isEmpty()) {
                    Text(
                        "Mit Home Assistant verbunden erscheinen hier deine Echos.",
                        fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 6.dp),
                    )
                    OutputRow(R.drawable.ic_add, "Bluetooth-Einstellungen", null, selected = false, onClick = playback::openBluetooth)
                } else {
                    OutputRow(R.drawable.ic_add, "Echo koppeln", "Einmalig pro Echo", selected = false) { pairing = true }
                }
            }
        }
    }
}

@Composable
private fun OutputRow(@DrawableRes icon: Int, title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (selected) 0.2f else 0f))
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1) }
        }
        if (selected) Icon(painterResource(R.drawable.ic_check), "Ausgewählt", tint = Color.White, modifier = Modifier.size(20.dp))
    }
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
        Box(Modifier.size(96.dp).clip(RoundedCornerShape(24.dp))) { AppArtwork(app, 96.dp) }
        Spacer(Modifier.height(16.dp))
        Text(app.label, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Kommt in einem der nächsten Schritte.", fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
    }
}
