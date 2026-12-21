package de.heimdash.ui.launcher

import de.heimdash.tr
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.AmbientPhotos
import de.heimdash.data.FacePhotos
import de.heimdash.data.HomeState
import de.heimdash.data.HostedWidgets
import de.heimdash.data.IconLook
import de.heimdash.data.IconStyle
import de.heimdash.data.LauncherKeys
import de.heimdash.data.WidgetProvider
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.components.squircleClip
import de.heimdash.ui.faces.cover
import de.heimdash.ui.faces.rememberSlideshow
import de.heimdash.ui.settings.rememberWidgetAdder
import de.heimdash.ui.theme.HdColors
import kotlin.math.roundToInt

/**
 * Zustand des Bearbeitens im App-Raster: Bearbeiten-Modus (Icons zittern), Kontextmenü, Widget-Auswahl, Anpassen
 * und das gerade gezogene Element. Die Ziehposition wird nur im Layout- bzw. Zeichenschritt gelesen; Ziehen
 * komponiert erst neu, wenn das Element über eine andere Zelle kommt und die Reihenfolge wechselt.
 */
@Stable
internal class GridEditState {
    var editing by mutableStateOf(false)
    /** Kontextmenü nach langem Druck auf freie Fläche; Lage im sichtbaren Ausschnitt. */
    var menuAt by mutableStateOf<Offset?>(null)
    var choosingWidget by mutableStateOf(false)
    var customizing by mutableStateOf(false)
    var dragKey by mutableStateOf<String?>(null)
    /** Linke obere Ecke des gezogenen Elements im Raster, in Pixeln. */
    var dragPos by mutableStateOf(Offset.Zero)
    /** Reihenfolge während des Ziehens; erst beim Loslassen gespeichert. */
    var dragOrder by mutableStateOf<List<String>?>(null)
    var dragCell: IntOffset? = null
    /** Sekunden seit Beginn des Bearbeitens, für das Zittern. */
    val clock = mutableFloatStateOf(0f)

    val overlayOpen get() = menuAt != null || choosingWidget || customizing

    fun close() {
        editing = false
        menuAt = null
        choosingWidget = false
        customizing = false
        dragKey = null
        dragOrder = null
    }
}

/** Leichtes Zittern im Bearbeiten-Modus, je Element etwas versetzt; Widgets zittern schwächer. */
internal fun jiggleRotation(clock: Float, key: String, widget: Boolean): Float {
    val phase = (key.hashCode() and 0xFF) / 255f * 6.283f
    val speed = 15f + (key.hashCode() ushr 8 and 0x7) * 0.6f
    return kotlin.math.sin(clock * speed + phase) * if (widget) 0.7f else 1.6f
}

// ---------------------------------------------------------------------------------------------------------------
// Icon-Stile

/**
 * Farbfilter eines Icon-Stils. Bilder bekommen ihn direkt beim Zeichnen ([colorFilter], kein Zwischenpuffer);
 * gemalte Icons rechnen ihre Farben mit [apply] vorher um. Beides kostet beim Scrollen nichts extra.
 */
@Stable
class IconFilter(private val matrix: FloatArray) {
    val colorFilter = ColorFilter.colorMatrix(ColorMatrix(matrix))

    fun apply(c: Color): Color {
        val r = c.red * 255f
        val g = c.green * 255f
        val b = c.blue * 255f
        val a = c.alpha * 255f
        fun row(i: Int) = (matrix[i * 5] * r + matrix[i * 5 + 1] * g + matrix[i * 5 + 2] * b + matrix[i * 5 + 3] * a + matrix[i * 5 + 4]).coerceIn(0f, 255f) / 255f
        return Color(row(0), row(1), row(2), row(3))
    }
}

/** Aktiver Icon-Stil im Raster; außerhalb (etwa in Apps) `null`. */
val LocalIconFilter = compositionLocalOf<IconFilter?> { null }

private fun saturation(s: Float): FloatArray {
    val r = 0.2126f * (1 - s)
    val g = 0.7152f * (1 - s)
    val b = 0.0722f * (1 - s)
    return floatArrayOf(
        r + s, g, b, 0f, 0f,
        r, g + s, b, 0f, 0f,
        r, g, b + s, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/**
 * - Dunkel: kräftiger und deutlich abgedunkelt, helle Flächen werden grau, Farben satt
 * - Klar: farblos, etwas aufgehellt und durchscheinend wie Milchglas
 * - Getönt: Helligkeit des Icons in der Farbe des Profils ([tint])
 */
fun iconFilter(style: IconStyle, tint: Color): IconFilter? = when (style) {
    IconStyle.Standard -> null
    IconStyle.Dark -> IconFilter(saturation(1.25f).also { m ->
        for (i in 0..2) {
            for (j in 0..2) m[i * 5 + j] *= 0.5f
            m[i * 5 + 4] = -8f
        }
    })
    IconStyle.Clear -> IconFilter(saturation(0f).also { m ->
        for (i in 0..2) {
            for (j in 0..2) m[i * 5 + j] *= 0.8f
            m[i * 5 + 4] = 46f
        }
        m[18] = 0.72f
    })
    IconStyle.Tinted -> {
        val t = floatArrayOf(tint.red, tint.green, tint.blue)
        val k = 1.3f
        IconFilter(
            floatArrayOf(
                t[0] * 0.2126f * k, t[0] * 0.7152f * k, t[0] * 0.0722f * k, 0f, 10f,
                t[1] * 0.2126f * k, t[1] * 0.7152f * k, t[1] * 0.0722f * k, 0f, 10f,
                t[2] * 0.2126f * k, t[2] * 0.7152f * k, t[2] * 0.0722f * k, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Kontextmenü

/** Glas-Menü an der Stelle des langen Drucks: „Widget hinzufügen“ und „Anpassen“. Tippen daneben schließt. */
@Composable
internal fun BoxScope.GridContextMenu(at: Offset, areaWidth: Float, onAddWidget: () -> Unit, onCustomize: () -> Unit, onDismiss: () -> Unit) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 520f)) }
    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
    val menuW = 320.dp
    val menuH = 64.dp * 2
    // Direkt über der Fingerspitze, aber ganz im Bild; ganz oben ist dafür kein Platz, dann knapp darunter.
    val placement = with(androidx.compose.ui.platform.LocalDensity.current) {
        val w = menuW.roundToPx()
        val h = menuH.roundToPx()
        val margin = 16.dp.roundToPx()
        val x = (at.x - 28.dp.toPx()).roundToInt().coerceIn(margin, (areaWidth.roundToInt() - w - margin).coerceAtLeast(margin))
        val above = (at.y - h - 8.dp.toPx()).roundToInt()
        IntOffset(x, if (above >= margin) above else (at.y + 28.dp.toPx()).roundToInt())
    }
    Column(
        Modifier
            .offset { placement }
            .width(menuW)
            .graphicsLayer {
                val p = appear.value
                alpha = p.coerceIn(0f, 1f)
                scaleX = 0.8f + 0.2f * p
                scaleY = 0.8f + 0.2f * p
                transformOrigin = TransformOrigin(
                    ((at.x - placement.x) / size.width).coerceIn(0f, 1f),
                    if (placement.y < at.y) 1f else 0f,
                )
            }
            .glass(RoundedCornerShape(30.dp), Color.White.copy(alpha = 0.22f)),
    ) {
        MenuRow(R.drawable.ic_widgets, tr(R.string.launcher_add_widget), onAddWidget)
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(Color.White.copy(alpha = 0.14f)))
        MenuRow(R.drawable.ic_apps, tr(R.string.launcher_customize), onCustomize)
    }
}

@Composable
private fun MenuRow(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).pressable(pressedScale = 0.97f, onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Bearbeiten-Modus

/** „−“ oben links an Widgets im Bearbeiten-Modus. */
@Composable
internal fun RemoveBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFFE6E6EB).copy(alpha = 0.92f))
            .pressable(pressedScale = 0.85f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_remove), contentDescription = tr(R.string.launcher_remove_widget), tint = Color(0xFF1C1C1E), modifier = Modifier.size(22.dp))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Eigene Widgets

/** Ein eigenes Widget von HeimDash mit App-Name und Widget-Art, wie in Apples Widget-Auswahl. */
internal class BuiltInWidget(val key: String, val app: String, val kind: String, val opens: AppId?)

internal val builtInWidgets = listOf(
    BuiltInWidget(LauncherKeys.Stack, tr(R.string.launcher_smart_stack), tr(R.string.launcher_stack_sub), null),
    BuiltInWidget(LauncherKeys.Music, tr(R.string.app_music), tr(R.string.launcher_now_playing), AppId.Music),
    BuiltInWidget(LauncherKeys.Weather, tr(R.string.app_weather), tr(R.string.launcher_current), AppId.Weather),
    BuiltInWidget(LauncherKeys.Events, tr(R.string.app_calendar), tr(R.string.launcher_next_events), AppId.Calendar),
    BuiltInWidget(LauncherKeys.Home, tr(R.string.app_home), tr(R.string.launcher_home), AppId.Home),
    BuiltInWidget(LauncherKeys.Photos, tr(R.string.launcher_photos), tr(R.string.launcher_album), null),
)

internal fun builtInWidget(key: String) = builtInWidgets.firstOrNull { it.key == key }

/** Seiten des Smart Stacks in ihrer Reihenfolge. */
internal val stackPages = listOf(LauncherKeys.Music, LauncherKeys.Weather, LauncherKeys.Events, LauncherKeys.Home)

/**
 * Widget-Stapel: mehrere Widgets an einem Platz, seitlich zum Blättern. Die Seitenpunkte stehen darunter statt
 * einer Beschriftung. Nur die sichtbare Seite ist komponiert.
 */
@Composable
internal fun SmartStack(home: HomeState, width: Dp, height: Dp, onOpen: (AppId) -> Unit, isEditing: () -> Boolean, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { stackPages.size }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        HorizontalPager(
            pager,
            userScrollEnabled = true,
            modifier = Modifier
                .width(width)
                .height(height)
                .softShadow(corner = 34.dp, blur = 14.dp, alpha = 0.3f)
                .squircleClip(SquircleShape(34.dp)),
        ) { page ->
            val key = stackPages[page]
            Box(Modifier.fillMaxSize().pressable(pressedScale = 0.97f) { if (!isEditing()) builtInWidget(key)?.opens?.let(onOpen) }) {
                BuiltInWidgetContent(key, home, Modifier.fillMaxSize(), onOpen, isEditing)
            }
        }
        Spacer(Modifier.height(14.dp))
        StackDots(stackPages.size, pager.currentPage)
    }
}

@Composable
internal fun StackDots(count: Int, current: Int, dark: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val base = if (dark) Color.Black else Color.White
            Box(Modifier.size(if (i == current) 8.dp else 6.dp).clip(CircleShape).background(base.copy(alpha = if (i == current) 0.9f else 0.4f)))
        }
    }
}

/**
 * Fotos-Widget: ein Foto aus „Fotos senden“ (Foto-Face, sonst Ruhefotos), alle zehn Minuten das nächste.
 * Ohne Fotos ein ruhiger Verlauf mit Hinweis. Keine Daueranimation, damit das Raster in Ruhe nicht neu zeichnet.
 */
@Composable
internal fun PhotosWidget(modifier: Modifier) {
    val album = if (FacePhotos.isNotEmpty()) FacePhotos else AmbientPhotos
    val photo by rememberSlideshow(album.files, album, 10 * 60_000L)
    Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF3A4A6B), Color(0xFF1B2236))))) {
        val current = photo
        if (current != null) {
            Canvas(Modifier.fillMaxSize()) {
                val (at, size) = cover(current)
                drawImage(current.photo, dstOffset = at, dstSize = size)
            }
        } else {
            Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_photo_library), contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text(tr(R.string.launcher_photos_hint), fontSize = 15.sp, textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.75f))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Widget-Auswahl

/**
 * Sheet „Widget wählen“: oben die eigenen Widgets als Live-Vorschau, darunter App-Name und Widget-Art; dann die
 * Widgets installierter Android-Apps. Antippen fügt hinzu. [previewW] × [previewH] ist die echte Widget-Größe im
 * Raster; die Vorschau zeigt das Widget in dieser Größe, verkleinert.
 */
@Composable
internal fun WidgetChooser(
    home: HomeState,
    widgets: HostedWidgets,
    previewW: Dp,
    previewH: Dp,
    onPick: (String) -> Unit,
    onHostedAdded: () -> Unit,
    onClose: () -> Unit,
) {
    val addHosted = rememberWidgetAdder(widgets, onAdded = onHostedAdded)
    LaunchedEffect(Unit) { widgets.refreshProviders() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.3f))
            .pointerInput(Unit) { detectTapGestures { onClose() } }
            .padding(horizontal = 28.dp, vertical = 22.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 1100.dp)
                .fillMaxSize()
                .glass(RoundedCornerShape(44.dp), HdColors.GlassFillStrong)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Box(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 8.dp)) {
                GlassCloseButton(onClose, Modifier.align(Alignment.CenterStart))
                Text(tr(R.string.launcher_choose_widget), Modifier.align(Alignment.Center), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            BoxWithCardWidth { cardW ->
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(cardW),
                    contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 18.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(builtInWidgets, key = { it.key }) { w ->
                        ChooserCard(w.app, w.kind, onClick = { onPick(w.key) }) { cw ->
                            ScaledPreview(previewW, previewH, cw) {
                                // Der Stapel zeigt in der Vorschau seine erste Seite.
                                val shown = if (w.key == LauncherKeys.Stack) stackPages.first() else w.key
                                BuiltInWidgetContent(shown, home, Modifier.width(previewW).height(previewH).squircleClip(SquircleShape(34.dp)), {}, { true })
                            }
                            if (w.key == LauncherKeys.Stack) {
                                Spacer(Modifier.height(8.dp))
                                StackDots(stackPages.size, 0)
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(top = 8.dp)) {
                            Text(tr(R.string.launcher_other_widgets), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(tr(R.string.launcher_other_widgets_note), fontSize = 16.sp, color = HdColors.TextSecondary)
                            if (widgets.providers.isEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(tr(R.string.set_loading_widgets), fontSize = 16.sp, color = HdColors.TextSecondary)
                            }
                        }
                    }
                    items(widgets.providers, key = { it.info.provider.flattenToString() }) { provider ->
                        ChooserCard(provider.app, provider.label, onClick = { addHosted(provider) }) { cw ->
                            HostedPreview(provider, cw)
                        }
                    }
                }
            }
        }
    }
}

/** Kartenbreite der Auswahl: drei bis vier Spalten je nach Platz. */
@Composable
private fun BoxWithCardWidth(content: @Composable (Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val inner = maxWidth - 64.dp
        // Mehr Vorschauen pro Reihe als bei HomeView: auf dem Tablet quer fünf, hochkant drei.
        val columns = ((inner + 26.dp) / (200.dp + 26.dp)).toInt().coerceIn(3, 6)
        content(((inner - 26.dp * (columns - 1)) / columns).coerceAtLeast(160.dp) - 1.dp)
    }
}

@Composable
private fun ChooserCard(app: String, kind: String, onClick: () -> Unit, preview: @Composable (Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cw = maxWidth
        Column(
            Modifier.fillMaxWidth().pressable(pressedScale = 0.95f, onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            preview(cw)
            Spacer(Modifier.height(10.dp))
            Text(app, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(kind, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Zeigt [content] in seiner echten Größe [w] × [h], verkleinert auf die Breite [target]. */
@Composable
private fun ScaledPreview(w: Dp, h: Dp, target: Dp, content: @Composable () -> Unit) {
    val scale = (target / w).coerceAtMost(1f)
    Box(Modifier.width(w * scale).height(h * scale), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .requiredSize(w, h)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun HostedPreview(provider: WidgetProvider, width: Dp) {
    Box(
        Modifier.width(width).height(width).clip(SquircleShape(30.dp)).background(Color.White.copy(alpha = 0.10f)).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        provider.preview?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Anpassen

/**
 * „Anpassen“: vier Icon-Stile als Vorschau am Wetter-Icon, darunter Immer / Automatisch (nur nachts).
 * Jede Wahl gilt sofort für das ganze Raster des Profils.
 */
@Composable
internal fun BoxScope.CustomizePanel(look: IconLook, tint: Color, onChange: (IconLook) -> Unit, onClose: () -> Unit) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f)) }
    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 28.dp, end = 28.dp, bottom = 28.dp)
            .widthIn(max = 900.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val p = appear.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 80.dp.toPx()
            }
            .glass(RoundedCornerShape(44.dp), Color.White.copy(alpha = 0.16f))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 28.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconStyle.entries.forEach { style ->
                val selected = style == look.style
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.pressable(pressedScale = 0.92f) { onChange(look.copy(style = style)) },
                ) {
                    val filter = remember(style, tint) { iconFilter(style, tint) }
                    androidx.compose.runtime.CompositionLocalProvider(LocalIconFilter provides filter) {
                        Box(Modifier.size(104.dp).softShadow(corner = 26.dp, blur = 10.dp, alpha = 0.4f).squircleClip(SquircleShape(26.dp))) {
                            AppArtwork(AppId.Weather, 104.dp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    ChoicePill(style.label, selected)
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        val autoEnabled = look.style != IconStyle.Standard
        val dim by animateFloatAsState(if (autoEnabled) 1f else 0.4f, tween(200), label = "autoDim")
        Row(Modifier.graphicsLayer { alpha = dim }, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.pressable(pressedScale = 0.94f) { if (autoEnabled) onChange(look.copy(auto = false)) }) { ChoicePill(tr(R.string.launcher_always), !look.auto, wide = true) }
            Box(Modifier.pressable(pressedScale = 0.94f) { if (autoEnabled) onChange(look.copy(auto = true)) }) { ChoicePill(tr(R.string.set_language_auto), look.auto, wide = true) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (look.auto) tr(R.string.launcher_style_auto) else tr(R.string.launcher_style_always),
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
    }
}

@Composable
private fun ChoicePill(label: String, selected: Boolean, wide: Boolean = false) {
    val bg by animateFloatAsState(if (selected) 1f else 0f, tween(180), label = "pill")
    Text(
        label,
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.22f * bg))
            .padding(horizontal = if (wide) 26.dp else 18.dp, vertical = 8.dp),
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.7f + 0.3f * bg),
    )
}
