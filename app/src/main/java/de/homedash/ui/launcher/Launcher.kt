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
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import de.homedash.data.HostedWidgets
import de.homedash.data.Calendars
import de.homedash.data.DeviceKind
import de.homedash.data.HomeState
import de.homedash.data.NativeApp
import de.homedash.data.formatTemp
import de.homedash.ui.home.DeviceGlyph
import de.homedash.data.NativeApps
import de.homedash.data.Playback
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

private val headerDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)
private val headerTime = DateTimeFormatter.ofPattern("HH:mm")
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
 * Startbildschirm als große Glasfläche über dem unscharfen Face.
 * Icons (1×1) und Widgets (2×2) teilen sich ein Raster, das den Platz füllt. Weitere Seiten folgen
 * nach unten wie bei HomeView; [pull] bekommt das Ziehen nach unten auf der ersten Seite und schließt
 * damit den Startbildschirm.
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
    Box(modifier.fillMaxSize().padding(14.dp)) {
        Column(
            Modifier
                .fillMaxSize()
                .glass(RoundedCornerShape(48.dp), Color.White.copy(alpha = 0.10f), useBackdrop = false)
                .padding(start = 40.dp, end = 40.dp, top = 26.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        now.format(headerDate).uppercase(Locale.GERMAN),
                        style = TextStyle(shadow = labelShadow),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.04.em,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Text(
                        now.format(headerTime),
                        style = TextStyle(shadow = labelShadow),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f),
                    )
                }
                Box(
                    Modifier.size(52.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFFB199), Color(0xFFE0567A)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_person), contentDescription = "Profil", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().nestedScroll(pull)) {
                val gapX = 20.dp
                val gapY = 10.dp
                val rows = if (maxHeight > maxWidth) 5 else 3
                val cellH = (maxHeight - gapY * (rows - 1)) / rows
                val columns = ((maxWidth + gapX) / (cellH * 0.8f + gapX)).toInt().coerceIn(4, 8)
                val cellW = (maxWidth - gapX * (columns - 1)) / columns
                val pages = layoutPages(columns, rows, nativeApps.pinned, widgets.ids)
                val pager = rememberPagerState { pages.size }
                val iconSize = min(min(cellW * 0.78f, cellH - 34.dp), 128.dp)
                // Seiten liegen untereinander. Waagerecht bleibt frei: nach rechts wischen führt zurück zu den Faces.
                VerticalPager(pager, Modifier.fillMaxSize(), pageSpacing = 40.dp, beyondViewportPageCount = 1) { page ->
                    Box(Modifier.fillMaxSize()) {
                        pages[page].forEach { slot ->
                            val w = cellW * slot.span + gapX * (slot.span - 1)
                            val h = cellH * slot.span + gapY * (slot.span - 1)
                            Box(
                                Modifier
                                    .offset(x = (cellW + gapX) * slot.x, y = (cellH + gapY) * slot.y)
                                    .size(w, h),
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
                if (pages.size > 1) {
                    Column(
                        // Im rechten Rand der Glasfläche, damit das Raster nicht schrumpft.
                        Modifier.align(Alignment.CenterEnd).offset(x = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        repeat(pages.size) { i ->
                            Box(
                                Modifier.size(7.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f)),
                            )
                        }
                    }
                }
            }
        }
    }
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
        HostedWidget(widgets, id, width, height - 30.dp, Modifier.width(width).height(height - 30.dp))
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
        content(Modifier.width(width).height(height - 30.dp).shadow(14.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)))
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
        Text(
            playback.output,
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(14.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.3f))
                .pressable(pressedScale = 0.9f, onClick = playback::openBluetooth)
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
