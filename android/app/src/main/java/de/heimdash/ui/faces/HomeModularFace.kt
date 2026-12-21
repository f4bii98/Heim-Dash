package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.heimdash.ui.seasonal.snowSurface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.toggleOpensSecured
import de.heimdash.data.EntityAccess
import de.heimdash.data.FaceConfig
import de.heimdash.data.HomeState
import de.heimdash.data.LightColor
import de.heimdash.data.ModularBackground
import de.heimdash.data.ModularKeys
import de.heimdash.data.ModularLayout
import de.heimdash.data.ModularTint
import de.heimdash.data.defaultModularTiles
import de.heimdash.data.resolveModularTint
import de.heimdash.data.statusText
import de.heimdash.ui.cameras.CameraFeed
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.home.DeviceGlyph
import de.heimdash.ui.launcher.AppId
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.util.Locale

/** Belegung des Faces: gespeichert oder, solange nichts gewählt ist, automatisch. */
@Composable
fun FaceConfig.modularTiles(home: HomeState): List<String?> {
    val cameras = cameraList().map { it.id }
    return tiles ?: remember(home.devices.toList(), home.scenes.toList(), cameras, style) {
        defaultModularTiles(home.devices, home.scenes, cameras, { home.remote == null || EntityAccess.isAllowed(it) }, ModularLayout.of(style))
    }
}

/**
 * Face „Home Modular“ wie bei HomeView: ein quadratisches Raster großer Kacheln, mittig auf dem Bildschirm. Kacheln
 * für Geräte, Szenen, zwei Uhren, das Home-Symbol und Kamerabilder; das Thermostat zeigt groß die Solltemperatur und
 * in der großen Kachel des gemischten Layouts dazu ↓ ↑ und die Ist-Temperatur. Eingeschaltete Lichter tönen ihre
 * Kachel in der Lichtfarbe, darunter die Helligkeit. Antippen schaltet und zeigt oben kurz eine Pille mit dem neuen
 * Zustand; langes Drücken öffnet den Regler.
 *
 * Im Editor ([onSlot] gesetzt) bekommen alle Plätze einen Rahmen, leere ein „+“, und Antippen wählt den Platz.
 * Die Kacheln sind deckende Flächen oder vorberechnetes Milchglas, kein Liquid Glass (siehe docs/DESIGN.md, Leistung).
 */
@Composable
fun HomeModularFace(
    home: HomeState,
    config: FaceConfig,
    modifier: Modifier = Modifier,
    onSlot: ((Int) -> Unit)? = null,
    selectedSlot: Int? = null,
    onOpenLevel: (String) -> Unit = {},
    onOpenCamera: (String) -> Unit = {},
    onOpenApp: (AppId) -> Unit = {},
) {
    val now by rememberNow()
    val tint = resolveModularTint(config.color, now)
    val layout = ModularLayout.of(config.style)
    val tiles = config.modularTiles(home)
    val toast = remember { mutableStateOf<FaceToast?>(null) }
    val backdrop = when (config.background) {
        ModularBackground.Wallpaper -> Color.Transparent
        ModularBackground.Dimmed -> Color.Black.copy(alpha = 0.45f)
        ModularBackground.Black -> Color.Black
    }
    BoxWithConstraints(modifier.fillMaxSize().background(backdrop).padding(bottom = LocalFaceSnowInset.current), contentAlignment = Alignment.Center) {
        // Querformat: quadratische Einheiten, so groß wie Breite und Höhe es zulassen, Raster mittig.
        val gap = 20.dp
        val unit = min(
            (maxWidth - 48.dp - gap * (layout.columns - 1)) / layout.columns,
            (maxHeight - 48.dp - gap * (layout.rows - 1)) / layout.rows,
        )
        Box(Modifier.size(unit * layout.columns + gap * (layout.columns - 1), unit * layout.rows + gap * (layout.rows - 1))) {
            layout.info?.let { c ->
                InfoColumn(tint, Modifier.offset(x = (unit + gap) * c.x, y = (unit + gap) * c.y).size(unit * c.w + gap * (c.w - 1), unit * c.h + gap * (c.h - 1)), unit)
            }
            layout.cells.forEachIndexed { index, cell ->
                key(index) {
                    val w = unit * cell.w + gap * (cell.w - 1)
                    val h = unit * cell.h + gap * (cell.h - 1)
                    ModularSlot(
                        tileKey = tiles.getOrNull(index),
                        big = cell.big,
                        wide = cell.wide,
                        tint = tint,
                        home = home,
                        toast = toast,
                        editing = onSlot != null,
                        selected = selectedSlot == index,
                        onEdit = { onSlot?.invoke(index) },
                        onOpenLevel = onOpenLevel,
                        onOpenCamera = onOpenCamera,
                        onOpenApp = onOpenApp,
                        modifier = Modifier.offset(x = (unit + gap) * cell.x, y = (unit + gap) * cell.y).size(w, h),
                        side = unit,
                    )
                }
            }
            FaceToastHost(toast, Modifier.align(Alignment.TopCenter).offset(y = unit * 0.08f))
        }
    }
}

/** Ein Platz des Rasters; liest nur den Zustand seines eigenen Geräts. [side] ist die Kantenlänge einer Einheit. */
@Composable
private fun ModularSlot(
    tileKey: String?,
    big: Boolean,
    wide: Boolean,
    tint: ModularTint,
    home: HomeState,
    toast: MutableState<FaceToast?>,
    editing: Boolean,
    selected: Boolean,
    onEdit: () -> Unit,
    onOpenLevel: (String) -> Unit,
    onOpenCamera: (String) -> Unit,
    onOpenApp: (AppId) -> Unit,
    modifier: Modifier,
    side: Dp,
) {
    val shape = SquircleShape(side * 0.2f)
    val frame = when {
        selected -> Modifier.border(3.dp, Color.White, shape)
        editing -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.55f), shape)
        else -> Modifier
    }
    val s = side.value / 200f
    // Auf Kacheln kann in der Weihnachtszeit Schnee liegen bleiben (siehe ChristmasLayer).
    val m = modifier.then(frame).then(if (editing) Modifier else Modifier.snowSurface())
    when {
        tileKey == null -> EmptySlot(editing, shape, m, s, onEdit)
        tileKey == ModularKeys.Home -> IconTile(R.drawable.ic_home, null, null, tint, shape, m, s, editing, onEdit) { onOpenApp(AppId.Home) }
        tileKey == ModularKeys.Plex -> PlexSlot(tint, shape, m, s, editing, onEdit, wide)
        tileKey == ModularKeys.ClockNumbers || tileKey == ModularKeys.ClockTicks ->
            ClockSlot(tileKey == ModularKeys.ClockNumbers, wide, tint, shape, m, s, editing, onEdit) { onOpenApp(AppId.WorldClock) }
        tileKey.startsWith(ModularKeys.CameraPrefix) -> {
            val id = tileKey.removePrefix(ModularKeys.CameraPrefix)
            val camera = cameraList().firstOrNull { it.id == id }
            if (camera == null) EmptySlot(editing, shape, m, s, onEdit)
            else Box(m.pressable(pressedScale = 0.96f) { if (editing) onEdit() else onOpenCamera(id) }.clip(shape)) {
                CameraFeed(camera, home, Modifier.fillMaxSize(), showStamp = false)
            }
        }
        else -> {
            val device by remember(home, tileKey) { derivedStateOf { home.device(tileKey) } }
            val d = device
            if (d != null) {
                DeviceSlot(d, big, wide, home, tint, shape, m, s, editing, onEdit, onOpenLevel) { toast.value = it }
                return
            }
            val scene by remember(home, tileKey) { derivedStateOf { home.scenes.firstOrNull { it.id == tileKey } } }
            val sc = scene
            if (sc == null) EmptySlot(editing, shape, m, s, onEdit)
            else IconTile(sc.icon, sc.name, AppText.get(R.string.face_scene), tint, shape, m, s, editing, onEdit, wide) {
                home.activate(sc)
                toast.value = FaceToast(sc.name, AppText.get(R.string.face_activated), sc.icon, Color(0xFFFFD60A), on = true)
            }
        }
    }
}

/** Plex-Kachel: Zahl der laufenden Streams aus Home Assistant, Antippen ohne Wirkung. */
@Composable
private fun PlexSlot(tint: ModularTint, shape: Shape, modifier: Modifier, s: Float, editing: Boolean, onEdit: () -> Unit, wide: Boolean) {
    val n = rememberPlexStreams().size
    IconTile(
        R.drawable.ic_play_arrow, AppText.get(R.string.fdata_plex),
        if (n == 0) AppText.get(R.string.plex_tile_idle) else AppText.get(R.string.plex_tile_n, n),
        tint, shape, modifier, s, editing, onEdit, wide, onClick = {},
    )
}

/** Grundfläche einer Kachel: Milchglas oder deckende Farbe. */
@Composable
private fun Modifier.tileSurface(tint: ModularTint, fill: Color, shape: Shape): Modifier =
    if (tint.glass && fill == tint.fill) glass(shape, fill) else clip(shape).background(fill)

@Composable
private fun EmptySlot(editing: Boolean, shape: Shape, modifier: Modifier, s: Float, onEdit: () -> Unit) {
    if (!editing) return
    Box(modifier.pressable(pressedScale = 0.95f, onClick = onEdit).clip(shape).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_add), stringResource(R.string.face_fill_slot), tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size((44 * s).dp))
    }
}

/** Kachel mit Symbol und optional Name und Untertitel (Home-Symbol, Szenen). */
@Composable
private fun IconTile(
    @DrawableRes icon: Int,
    title: String?,
    subtitle: String?,
    tint: ModularTint,
    shape: Shape,
    modifier: Modifier,
    s: Float,
    editing: Boolean,
    onEdit: () -> Unit,
    wide: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier.pressable(pressedScale = 0.95f) { if (editing) onEdit() else onClick() }.tileSurface(tint, tint.fill, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (wide && title != null) {
            WideContent(s, { Icon(painterResource(icon), title, tint = tint.ink, modifier = Modifier.size((64 * s).dp)) }) {
                TileTitle(title, subtitle, tint.ink, tint.secondary, s * 1.1f, TextAlign.Start)
            }
            return@Box
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = (12 * s).dp)) {
            Icon(painterResource(icon), title, tint = tint.ink, modifier = Modifier.size(((if (title == null) 72 else 56) * s).dp))
            if (title != null) {
                Spacer(Modifier.height((14 * s).dp))
                TileTitle(title, subtitle, tint.ink, tint.secondary, s)
            }
        }
    }
}

@Composable
private fun TileTitle(title: String, subtitle: String?, ink: Color, secondary: Color, s: Float, align: TextAlign = TextAlign.Center) {
    Text(title, color = ink, fontSize = (22 * s).sp, lineHeight = (26 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
    if (subtitle != null) {
        Text(subtitle, color = secondary, fontSize = (19 * s).sp, lineHeight = (23 * s).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
    }
}

/** Inhalt einer breiten Kachel (2×1): Symbol links, Name und Zustand daneben, links ausgerichtet. */
@Composable
private fun WideContent(s: Float, glyph: @Composable () -> Unit, text: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize().padding(horizontal = (28 * s).dp), verticalAlignment = Alignment.CenterVertically) {
        glyph()
        Spacer(Modifier.width((22 * s).dp))
        Column(Modifier.weight(1f)) { text() }
    }
}

/** Uhr I mit Minutenteilung, Uhr II nur mit Stundenstrichen. */
@Composable
private fun ClockSlot(minutes: Boolean, wide: Boolean, tint: ModularTint, shape: Shape, modifier: Modifier, s: Float, editing: Boolean, onEdit: () -> Unit, onClick: () -> Unit) {
    Box(modifier.pressable(pressedScale = 0.95f) { if (editing) onEdit() else onClick() }.tileSurface(tint, tint.fill, shape), contentAlignment = Alignment.Center) {
        if (wide) {
            // Breit: Zifferblatt links, Uhrzeit und Wochentag daneben.
            val now by rememberNow()
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ClockDial(
                    Modifier.fillMaxHeight().aspectRatio(1f).padding(10.dp),
                    style = if (minutes) DialStyle.Minutes else DialStyle.Ticks, tickColor = tint.ink, handColor = tint.ink,
                )
                Column(Modifier.weight(1f).padding(end = (20 * s).dp)) {
                    Text(
                        now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), color = tint.ink, fontFamily = InterDisplay,
                        fontWeight = FontWeight.SemiBold, fontSize = (60 * s).sp, lineHeight = (64 * s).sp, maxLines = 1,
                        style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
                    )
                    Text(
                        now.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()) + ", ${de.heimdash.ui.AppFormat.dayOfMonth(now.dayOfMonth)}",
                        color = tint.secondary, fontSize = (20 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            return@Box
        }
        ClockDial(
            Modifier.fillMaxSize().padding(10.dp),
            style = if (minutes) DialStyle.Minutes else DialStyle.Ticks,
            tickColor = tint.ink, handColor = tint.ink,
        )
    }
}

/** Lichtfarbe für Tönung und Toast; Weißtöne als warmes Gelb. */
internal fun Device.lightColor(): Color = when (val c = color) {
    is LightColor.Hs -> Color.hsv(c.hue.coerceIn(0f, 360f), (c.saturation / 100f).coerceIn(0.25f, 1f), 1f)
    else -> Color(0xFFFFCC4D)
}

/** Neuer Zustand als kurzer Text für die Pille: „An“/„Aus“ bei Schaltern, sonst wie im Gerätestatus. */
internal fun Device.toastState(turningOn: Boolean): String = when (kind) {
    DeviceKind.Light, DeviceKind.Plug, DeviceKind.Fan, DeviceKind.Tv, DeviceKind.Speaker, DeviceKind.Climate -> if (turningOn) AppText.get(R.string.face_on) else AppText.get(R.string.face_off)
    else -> copy(isOn = turningOn).statusText()
}

@Composable
private fun DeviceSlot(
    d: Device,
    big: Boolean,
    wide: Boolean,
    home: HomeState,
    tint: ModularTint,
    shape: Shape,
    modifier: Modifier,
    s: Float,
    editing: Boolean,
    onEdit: () -> Unit,
    onOpenLevel: (String) -> Unit,
    onToast: (FaceToast) -> Unit,
) {
    val accent = if (d.kind == DeviceKind.Light) d.lightColor() else d.kind.color
    // Eingeschaltete Lichter tönen die Kachel in ihrer Lichtfarbe, andere Geräte werden hell wie bei Apple.
    val base = if (tint.glass) Color(0xFF3A3A3F) else tint.fill
    val onFill = when {
        d.kind == DeviceKind.Climate -> tint.fill
        d.kind == DeviceKind.Light -> lerp(base, accent, if (tint.isLight) 0.32f else 0.5f)
        else -> if (tint.glass) Color(0xF2F2F2F7) else lerp(tint.fill, Color.White, 0.75f)
    }
    val on = d.isOn && d.kind != DeviceKind.Climate
    val fill by animateColorAsState(if (on) onFill else tint.fill, tween(220), label = "fill")
    val lightBg = if (on) onFill.luminance() > 0.45f else tint.isLight
    val ink = if (on) (if (lightBg) Color(0xFF1C1C1E) else Color.White) else tint.ink
    val secondary = if (on) ink.copy(alpha = 0.65f) else tint.secondary
    val iconTint by animateColorAsState(
        when {
            !on -> tint.ink
            d.kind == DeviceKind.Light -> if (lightBg) lerp(accent, Color.Black, 0.45f) else accent
            else -> accent
        },
        tween(220), label = "icon",
    )
    val toggle = {
        val turningOn = !d.isOn
        // Aufschließen und Tore öffnen warten erst auf PIN bzw. Rückfrage; dann keine Erfolgsmeldung vorab.
        val secured = d.toggleOpensSecured()
        home.toggle(d.id)
        if (!secured) onToast(FaceToast(d.name, d.toastState(turningOn), d.kind.icon, if (turningOn) accent else Color(0xFF636366), turningOn))
    }
    Box(
        modifier
            .pressable(
                pressedScale = 0.95f,
                onLongClick = if (editing || !d.kind.hasDetail) null else ({ onOpenLevel(d.id) }),
                onClick = { if (editing) onEdit() else if (d.kind.tapOpensDetail) onOpenLevel(d.id) else toggle() },
            )
            .tileSurface(tint, fill, shape),
        contentAlignment = Alignment.Center,
    ) {
        val room = home.roomName(d.roomId).ifEmpty { null }
        if (d.kind == DeviceKind.Climate) {
            if (big) BigThermostat(d, room, home, ink, secondary, s, editing)
            else if (wide) WideContent(s, { TemperatureText(d.target, (64 * s).sp, ink) }) {
                TileTitle(d.name, listOfNotNull(room, d.current?.let { formatTemp(it) + "°" }).joinToString(" · ").ifEmpty { null }, ink, secondary, s * 1.1f, TextAlign.Start)
            }
            else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = (12 * s).dp)) {
                TemperatureText(d.target, (64 * s).sp, ink)
                Spacer(Modifier.height((10 * s).dp))
                TileTitle(d.name, room, ink, secondary, s)
            }
            return@Box
        }
        val subtitle = if (d.kind == DeviceKind.Light && d.isOn) "${d.level} %" else room ?: d.statusText()
        if (wide) {
            WideContent(s, { DeviceGlyph(d.kind, d.isOn, iconTint, (64 * s).dp, d.level) }) {
                TileTitle(d.name, subtitle, ink, secondary, s * 1.1f, TextAlign.Start)
            }
            return@Box
        }
        val scale = if (big) 1.6f else 1f
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = (12 * s).dp)) {
            DeviceGlyph(d.kind, d.isOn, iconTint, (60 * s * scale).dp, d.level)
            Spacer(Modifier.height((14 * s * scale).dp))
            TileTitle(d.name, subtitle, ink, secondary, s * scale)
        }
    }
}

private fun formatTemp(value: Float) = String.format(Locale.getDefault(), "%.1f", value)

@Composable
private fun TemperatureText(value: Float, size: androidx.compose.ui.unit.TextUnit, color: Color) {
    Text(
        formatTemp(value), color = color, fontFamily = InterDisplay, fontWeight = FontWeight.Medium,
        fontSize = size, lineHeight = size, letterSpacing = (-0.02).em, maxLines = 1,
        style = TextStyle(
            fontFamily = Inter, fontFeatureSettings = "tnum",
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        ),
    )
}

/** Große Thermostat-Kachel (2×2): Solltemperatur groß, unten ↓, Name mit Raum und Ist-Temperatur, ↑. */
@Composable
private fun BigThermostat(d: Device, room: String?, home: HomeState, ink: Color, secondary: Color, s: Float, editing: Boolean) {
    Column(Modifier.fillMaxSize().padding((22 * s).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { TemperatureText(d.target, (150 * s).sp, ink) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StepButton(R.drawable.ic_expand_more, stringResource(R.string.face_colder), ink, s, enabled = !editing) { home.adjustTarget(d.id, -0.5f) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val detail = listOfNotNull(room, d.current?.let { formatTemp(it) + "°" }).joinToString(" · ").ifEmpty { null }
                TileTitle(d.name, detail, ink, secondary, s * 1.1f)
            }
            StepButton(R.drawable.ic_expand_less, stringResource(R.string.face_warmer), ink, s, enabled = !editing) { home.adjustTarget(d.id, 0.5f) }
        }
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, label: String, ink: Color, s: Float, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size((64 * s).dp).then(if (enabled) Modifier.pressable(pressedScale = 0.85f, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = ink, modifier = Modifier.size((44 * s).dp))
    }
}

/** Feste Infospalte des Layouts „Mit Infospalte“: Uhr, Datum, Wetter. */
@Composable
private fun InfoColumn(tint: ModularTint, modifier: Modifier, side: Dp) {
    val now by rememberNow()
    val weather = de.heimdash.data.WeatherService.current(now)
    val s = side.value / 200f
    val shape = SquircleShape(side * 0.2f)
    Column(modifier.tileSurface(tint, tint.fill, shape).padding((16 * s).dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        ClockDial(Modifier.fillMaxWidth().aspectRatio(1f), tickColor = tint.ink, handColor = tint.ink)
        Text(
            now.format(de.heimdash.ui.AppFormat.stackedDate("EEEEdMMMM")),
            color = tint.ink, fontSize = (22 * s).sp, lineHeight = (28 * s).sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        Text("${weather.temp}°", color = tint.ink, fontFamily = InterDisplay, fontSize = (64 * s).sp, fontWeight = FontWeight.Light)
        Text(weather.condition.label, color = tint.secondary, fontSize = (19 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Toast

/** Rückmeldung nach dem Schalten: Name, neuer Zustand, Symbol im Kreis in Gerätefarbe (grau, wenn aus). */
class FaceToast(val name: String, val state: String, @DrawableRes val icon: Int, val color: Color, val on: Boolean)

/**
 * Pille oben über den Kacheln, die nach etwa zwei Sekunden wieder wegfedert. Ein neues Schalten ersetzt die Pille
 * und startet die Zeit neu (jede [FaceToast] ist ein eigenes Objekt).
 */
@Composable
fun FaceToastHost(state: MutableState<FaceToast?>, modifier: Modifier = Modifier) {
    val current = state.value
    var shown by remember { mutableStateOf<FaceToast?>(null) }
    if (current != null) shown = current
    LaunchedEffect(current) {
        if (current != null) {
            delay(2000)
            if (state.value === current) state.value = null
        }
    }
    AnimatedVisibility(
        visible = current != null,
        modifier = modifier,
        enter = slideInVertically(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) { -it } +
            scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.85f) + fadeIn(tween(120)),
        exit = slideOutVertically(spring(stiffness = Spring.StiffnessMediumLow)) { -it } + scaleOut(targetScale = 0.9f) + fadeOut(tween(180)),
    ) {
        shown?.let { ToastPill(it) }
    }
}

@Composable
private fun ToastPill(t: FaceToast) {
    Row(
        Modifier
            .widthIn(min = 260.dp, max = 520.dp)
            .clip(CircleShape)
            .background(Color(0xF22C2C30))
            .padding(start = 10.dp, end = 30.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(t.color), contentAlignment = Alignment.Center) {
            Icon(painterResource(t.icon), null, tint = if (t.on) Color(0xE6000000) else Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(t.name, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.state, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.65f), maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- Layout-Symbole für den Reiter Stil

/** Kleines Rasterbild eines Layouts für die Leiste rechts im Editor. */
@Composable
internal fun LayoutGlyph(layout: ModularLayout, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 120.dp, height = 84.dp)
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .then(if (selected) Modifier.border(3.dp, Color.White, SquircleShape(22.dp)) else Modifier)
            .padding(12.dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = size.height * 0.06f
            val u = minOf((size.width - gap * (layout.columns - 1)) / layout.columns, (size.height - gap * (layout.rows - 1)) / layout.rows)
            (layout.cells + listOfNotNull(layout.info)).forEach { c ->
                drawRoundRect(
                    color = Color.White.copy(alpha = if (selected) 0.9f else 0.35f),
                    topLeft = androidx.compose.ui.geometry.Offset((u + gap) * c.x, (u + gap) * c.y),
                    size = androidx.compose.ui.geometry.Size(u * c.w + gap * (c.w - 1), u * c.h + gap * (c.h - 1)),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(u * 0.22f),
                )
            }
        }
    }
}

/** Farbpunkt einer Kachelfarbe; Milchglas als Ring. */
@Composable
internal fun TintDot(tint: ModularTint, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(64.dp).pressable(pressedScale = 0.85f, onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            if (selected) drawCircle(Color.White, r * 0.94f, style = Stroke(r * 0.09f))
            if (tint.glass) {
                drawCircle(Color.White.copy(alpha = 0.18f), r * 0.62f)
                drawCircle(Color.White.copy(alpha = 0.6f), r * 0.62f, style = Stroke(r * 0.06f))
            } else {
                drawCircle(tint.fill, r * 0.62f)
            }
        }
    }
}
