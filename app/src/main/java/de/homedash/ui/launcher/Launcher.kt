package de.homedash.ui.launcher

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import de.homedash.R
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

enum class AppId(val label: String, @DrawableRes val icon: Int, val top: Color, val bottom: Color) {
    Home("Home", R.drawable.ic_home, Color(0xFFFFB347), Color(0xFFF07B1E)),
    Weather("Wetter", R.drawable.ic_partly_cloudy_day, Color(0xFF5AA2F0), Color(0xFF2161C4)),
    Cameras("Kameras", R.drawable.ic_videocam, Color(0xFF6B7587), Color(0xFF2E3440)),
    Recipes("Rezepte", R.drawable.ic_restaurant, Color(0xFFFF7A6B), Color(0xFFE0434F)),
    Calendar("Kalender", R.drawable.ic_calendar_month, Color.White, Color(0xFFF2F2F2)),
    Lists("Listen", R.drawable.ic_checklist, Color(0xFF5FDB86), Color(0xFF1FA34E)),
    Timer("Timer", R.drawable.ic_timer, Color(0xFFFFC94D), Color(0xFFF29A0C)),
    Music("Musik", R.drawable.ic_music_note, Color(0xFFFF6B8A), Color(0xFFF2294F)),
    Settings("Einstellungen", R.drawable.ic_settings, Color(0xFFA9B0BC), Color(0xFF6B7380)),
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
    data object Weather : GridItem
    data object NowPlaying : GridItem
}

private data class Slot(val item: GridItem, val x: Int, val y: Int, val span: Int)

/**
 * Startbildschirm als große Glasfläche über dem unscharfen Face.
 * Icons (1×1) und Widgets (2×2) teilen sich ein Raster, das den Platz füllt.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppGrid(
    onOpen: (AppId) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow()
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
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val gapX = 20.dp
                val gapY = 10.dp
                val rows = if (maxHeight > maxWidth) 5 else 3
                val cellH = (maxHeight - gapY * (rows - 1)) / rows
                val columns = ((maxWidth + gapX) / (cellH * 0.8f + gapX)).toInt().coerceIn(4, 8)
                val cellW = (maxWidth - gapX * (columns - 1)) / columns
                val slots = layoutSlots(columns, rows)
                slots.forEach { slot ->
                    val w = cellW * slot.span + gapX * (slot.span - 1)
                    val h = cellH * slot.span + gapY * (slot.span - 1)
                    Box(
                        Modifier
                            .offset(x = (cellW + gapX) * slot.x, y = (cellH + gapY) * slot.y)
                            .size(w, h),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        when (val item = slot.item) {
                            is GridItem.App -> AppIcon(item.app, min(min(cellW * 0.78f, cellH - 34.dp), 128.dp), onOpen, sharedScope, animatedScope)
                            GridItem.Weather -> WidgetFrame("Wetter", w, h, onClick = { onOpen(AppId.Weather) }) { WeatherWidget(it) }
                            GridItem.NowPlaying -> WidgetFrame("Musik", w, h) { NowPlayingWidget(it) }
                        }
                    }
                }
            }
        }
    }
}

/** Widgets zuerst an feste Stellen, Apps füllen die freien Zellen zeilenweise. */
private fun layoutSlots(columns: Int, rows: Int): List<Slot> {
    val taken = Array(rows) { BooleanArray(columns) }
    val slots = mutableListOf<Slot>()
    fun place(item: GridItem, x: Int, y: Int, span: Int): Boolean {
        if (x < 0 || y < 0 || x + span > columns || y + span > rows) return false
        for (yy in y until y + span) for (xx in x until x + span) if (taken[yy][xx]) return false
        for (yy in y until y + span) for (xx in x until x + span) taken[yy][xx] = true
        slots += Slot(item, x, y, span)
        return true
    }
    place(GridItem.NowPlaying, 2, 0, 2)
    place(GridItem.Weather, 0, rows - 2, 2)
    val apps = AppId.entries.iterator()
    for (y in 0 until rows) for (x in 0 until columns) {
        if (!taken[y][x] && apps.hasNext()) place(GridItem.App(apps.next()), x, y, 1)
    }
    return slots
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
                    .clip(shape)
                    .plasticSurface(app)
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.08f))), shape),
                contentAlignment = Alignment.Center,
            ) {
                if (app == AppId.Calendar) CalendarGlyph(size) else PlasticGlyph(app.icon, size * 0.54f)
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

/** Kalender-Icon zeigt wie bei Apple Wochentag und Tag. */
@Composable
private fun CalendarGlyph(size: Dp) {
    val now by rememberNow()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.GERMAN).removeSuffix("."),
            color = HdColors.Accent,
            fontSize = (size.value * 0.17f).sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = (size.value * 0.2f).sp,
        )
        Text(
            "${now.dayOfMonth}",
            color = Color(0xFF1D1D21),
            fontFamily = InterDisplay,
            fontSize = (size.value * 0.5f).sp,
            fontWeight = FontWeight.Normal,
            lineHeight = (size.value * 0.52f).sp,
        )
    }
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

@Composable
private fun NowPlayingWidget(modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFFFF9A6B), Color(0xFFD9467A), Color(0xFF6A3FC2))))) {
        Icon(
            painterResource(R.drawable.ic_music_note), null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.align(Alignment.Center).size(120.dp),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Nichts läuft", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text("Küche · Lautsprecher", fontSize = 15.sp, color = Color.White.copy(alpha = 0.8f))
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_play_arrow), null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
fun ComingSoon(app: AppId, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(app.icon), contentDescription = null, tint = if (app == AppId.Calendar) HdColors.Accent else app.top, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(app.label, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Kommt in einem der nächsten Schritte.", fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
    }
}
