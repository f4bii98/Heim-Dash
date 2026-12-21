package de.heimdash.ui.panels

import de.heimdash.tr
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import de.heimdash.data.DeviceKind
import de.heimdash.ui.components.GlassDialog
import de.heimdash.ui.components.GlassPill
import de.heimdash.ui.components.HdMotion
import de.heimdash.ui.theme.HdType
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.heimdash.AppLanguage
import de.heimdash.R
import de.heimdash.data.AmbientLight
import de.heimdash.data.Device
import de.heimdash.data.DisplayRest
import de.heimdash.data.HomeState
import de.heimdash.data.HouseholdProfile
import de.heimdash.data.Kiosk
import de.heimdash.data.NativeApps
import de.heimdash.data.ProfileStore
import de.heimdash.data.Room
import de.heimdash.data.Scene
import de.heimdash.data.statusText
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.faces.rememberNow
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.ui.music.CompactNowPlaying
import de.heimdash.ui.theme.HdColors
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val headerTime = DateTimeFormatter.ofPattern("HH:mm")
private val headerDate get() = AppLanguage.formatter("EEEE, d. MMMM", "EEEE, MMMM d")

/** Glas der Flächen im Kontrollzentrum: hell durchscheinend über dem live unscharfen Face, ohne eigenes Hintergrundbild. */
private val PanelFill = Color.White.copy(alpha = 0.14f)
private val SunYellow = Color(0xFFFFC52E)
private val SpeakerTeal = Color(0xFF2FB4C8)
private val GridYellow = Color(0xFFFFD66B)

/** Was das Kontrollzentrum außerhalb seiner selbst auslöst; jedes schließt das Panel vorher. */
class ControlCenterActions(
    val onOpenSettings: () -> Unit,
    val onEditFaces: () -> Unit,
    val onRingDoorbell: () -> Unit,
    val onIntercom: () -> Unit,
    val onSleep: () -> Unit,
    /** Langes Drücken auf ein Gerät mit Regler (Licht, Rollladen, Saugroboter). */
    val onOpenDevice: (String) -> Unit,
)

/**
 * Kontrollzentrum wie bei HomeView, von der rechten oberen Ecke heruntergezogen: Glasflächen über dem unscharfen Face.
 * Oben Datum, Uhrzeit und Profil-Pille, darunter Musik und die Regler für Helligkeit und Lautstärke, eine Reihe runder
 * Knöpfe und die Lieblingsgeräte als Pillen (breit: rechts daneben in mehreren Spalten). Der Raster-Knopf zeigt
 * stattdessen alle Szenen und Geräte.
 */
@Composable
fun ControlCenter(home: HomeState, actions: ControlCenterActions, modifier: Modifier = Modifier) {
    val now by rememberNow()
    val context = LocalContext.current
    val people = remember { ProfileStore.of(context) }
    var showAll by remember { mutableStateOf(false) }
    var choosingProfile by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        // Wie Apples Kontrollzentrum: Die Module behalten ihre natürliche Größe und sammeln sich oben, nichts wird auf
        // die Bildschirmhöhe gestreckt. Auf breiten Tablets (16:10 quer) stehen Musik, Regler und Knöpfe links und die
        // Geräte rechts in so vielen Spalten, wie Platz ist; das Gerätefeld wächst nur mit seinem Inhalt (höchstens bis
        // zum unteren Rand, dann scrollt es). Schmal bleibt es eine Spalte wie bei HomeView.
        val wide = maxWidth >= WideFrom
        val width = maxWidth.coerceAtMost(if (wide) 1240.dp else 640.dp)
        val gap = 16.dp
        val fieldMax = (maxHeight - HeaderHeight - gap).coerceAtLeast(200.dp)
        Column(
            Modifier
                .width(width)
                .align(Alignment.TopCenter)
                // Tippen ins Kontrollzentrum schließt es nicht; daneben (auch darunter) schon.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        now.format(headerDate),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(now.format(headerTime), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                }
                ProfilePill(people.active.name, onClick = { choosingProfile = !choosingProfile }) { ProfileAvatar(people.active, 40.dp) }
            }
            Spacer(Modifier.height(gap))
            val field = @Composable { m: Modifier, columns: GridCells, max: androidx.compose.ui.unit.Dp ->
                DeviceField(home, showAll, columns, max, onToggleAll = { showAll = !showAll }, onOpenDevice = actions.onOpenDevice, m)
            }
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
                    Column(Modifier.width((width * 0.4f).coerceIn(420.dp, 500.dp))) {
                        MusicAndLevels(Modifier.fillMaxWidth().height(ModuleHeight), gap)
                        Spacer(Modifier.height(gap))
                        ButtonRow(actions, Modifier.fillMaxWidth(), onMore = { more = true })
                    }
                    field(Modifier.weight(1f), GridCells.Adaptive(PillMinWidth), fieldMax)
                }
            } else {
                AnimatedVisibility(!showAll, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column {
                        MusicAndLevels(Modifier.fillMaxWidth().height(ModuleHeight), gap)
                        Spacer(Modifier.height(gap))
                        ButtonRow(actions, Modifier.fillMaxWidth(), onMore = { more = true })
                        Spacer(Modifier.height(gap))
                    }
                }
                field(Modifier.fillMaxWidth(), GridCells.Fixed(2), if (showAll) fieldMax else (fieldMax - ModuleHeight - 120.dp).coerceAtLeast(200.dp))
            }
        }
        if (choosingProfile) {
            ProfileChooser(
                people,
                onClose = { choosingProfile = false },
                Modifier.align(Alignment.TopEnd).padding(top = 62.dp, end = ((maxWidth - width) / 2)),
            )
        }
        MoreDialog(more, actions, onDismiss = { more = false })
    }
}

/** Höhe der Kopfzeile mit Datum, Uhrzeit und Profil. */
private val HeaderHeight = 56.dp

/** Höhe von Musik und Reglern: so hoch wie ein 2×2-Modul bei Apple, nicht über den ganzen Bildschirm. */
private val ModuleHeight = 236.dp

/** Ab dieser Breite stehen Musik, Regler und Knöpfe links und die Geräte rechts. */
private val WideFrom = 900.dp

/** Mindestbreite einer Geräte-Pille im breiten Layout; daraus ergibt sich die Zahl der Spalten. */
private val PillMinWidth = 200.dp

@Composable
private fun MusicAndLevels(modifier: Modifier, gap: androidx.compose.ui.unit.Dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        CompactNowPlaying(Modifier.weight(1f).fillMaxHeight().glass(SquircleShape(30.dp), PanelFill, useBackdrop = false))
        LevelSlider(rememberBrightness(), R.drawable.ic_wb_sunny, SunYellow, tr(R.string.cc_screen_brightness), Modifier.width(96.dp).fillMaxHeight())
        LevelSlider(rememberVolume(), R.drawable.ic_volume_up, SpeakerTeal, tr(R.string.cc_volume), Modifier.width(96.dp).fillMaxHeight())
    }
}

/** Kreis mit Initialen in der Profilfarbe und Name; Antippen wechselt die Person. */
@Composable
private fun ProfilePill(name: String, onClick: () -> Unit, avatar: @Composable () -> Unit) {
    Row(
        Modifier
            .pressable(onClick = onClick)
            .glass(CircleShape, PanelFill, useBackdrop = false)
            .padding(start = 5.dp, end = 18.dp, top = 5.dp, bottom = 5.dp)
            .semantics { contentDescription = tr(R.string.cc_switch_person, name) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.width(10.dp))
        Text(name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
    }
}

/** Auswahl der Personen unter der Profil-Pille, dazu die Haushaltsansicht. */
@Composable
private fun ProfileChooser(people: ProfileStore, onClose: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .widthIn(min = 220.dp)
            .pointerInput(Unit) { detectTapGestures { } }
            .glass(SquircleShape(26.dp), Color(0xE6303036), useBackdrop = false)
            .padding(8.dp),
    ) {
        (people.profiles + HouseholdProfile).forEach { profile ->
            val active = profile.id == people.active.id
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .pressable(pressedScale = 0.97f) {
                        if (profile.id == HouseholdProfile.id) people.showHousehold() else people.signIn(profile)
                        onClose()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(profile, 36.dp)
                Spacer(Modifier.width(12.dp))
                Text(profile.displayName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Runde Knöpfe wie bei HomeView; aktive (WLAN verbunden, Nicht stören an) sind weiß. */
@Composable
private fun ButtonRow(actions: ControlCenterActions, modifier: Modifier, onMore: () -> Unit) {
    val context = LocalContext.current
    val wifi = rememberWifiConnected()
    var quiet by remember { mutableStateOf(DoNotDisturb.isOn(context)) }
    BoxWithConstraints(modifier) {
        val count = 6
        val size = ((maxWidth - 14.dp * (count - 1)) / count).coerceAtMost(88.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundButton(R.drawable.ic_wifi, if (wifi) tr(R.string.cc_wifi_on_desc) else tr(R.string.cc_wifi_off_desc), active = wifi,
                activeTint = HdColors.Plug, crossed = !wifi, onClick = actions.onOpenSettings, modifier = Modifier.size(size), caption = "WLAN")
            RoundButton(R.drawable.ic_notifications_active, if (quiet) tr(R.string.cc_dnd_on_desc) else tr(R.string.cc_dnd_off_desc), active = quiet,
                activeTint = Color(0xFF6E56CF), crossed = quiet, onClick = { quiet = DoNotDisturb.toggle(context) }, modifier = Modifier.size(size), caption = tr(R.string.cc_dnd))
            RoundButton(R.drawable.ic_graphic_eq, tr(R.string.cc_intercom_desc), onClick = actions.onIntercom, modifier = Modifier.size(size), caption = tr(R.string.cc_announce))
            RoundButton(R.drawable.ic_bedtime, tr(R.string.cc_dim_screen_desc), onClick = actions.onSleep, modifier = Modifier.size(size), caption = tr(R.string.cc_dim))
            RoundButton(R.drawable.ic_faces, tr(R.string.cc_edit_faces_desc), onClick = actions.onEditFaces, modifier = Modifier.size(size), caption = tr(R.string.cc_faces))
            RoundButton(R.drawable.ic_settings, tr(R.string.cc_settings_long_desc), onClick = actions.onOpenSettings,
                onLongClick = onMore, modifier = Modifier.size(size), caption = tr(R.string.app_settings))
        }
    }
}

/**
 * Selten Gebrauchtes hinter langem Druck auf Einstellungen: Klingel testen und HeimDash verlassen. Glaskarte im Stil von
 * [GlassDialog] über dem Kontrollzentrum; das Verlassen fragt danach noch einmal nach.
 */
@Composable
private fun MoreDialog(visible: Boolean, actions: ControlCenterActions, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) leaving = false }
    BackHandler(enabled = visible && !leaving, onBack = onDismiss)
    AnimatedVisibility(visible && !leaving, enter = fadeIn(HdMotion.quick()), exit = fadeOut(HdMotion.quick())) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(24.dp)
                    .widthIn(max = 480.dp)
                    .glass(RoundedCornerShape(36.dp), HdColors.SurfaceRaised.copy(alpha = 0.86f), useBackdrop = false)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .semantics { paneTitle = tr(R.string.cc_more) }
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(tr(R.string.cc_more), style = HdType.Title, color = HdColors.TextPrimary)
                Text(tr(R.string.cc_more_note), style = HdType.Hint, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                GlassPill(tr(R.string.cc_test_bell), { onDismiss(); actions.onRingDoorbell() }, Modifier.fillMaxWidth(), icon = R.drawable.ic_notifications_active, large = true)
                GlassPill(tr(R.string.cc_to_android), { leaving = true }, Modifier.fillMaxWidth(), large = true)
                GlassPill(tr(R.string.cmn_cancel), onDismiss, Modifier.fillMaxWidth(), fill = HdColors.SystemBlue, large = true)
            }
        }
    }
    GlassDialog(
        visible = visible && leaving,
        title = tr(R.string.cc_leave_q),
        text = tr(R.string.cc_leave_text),
        confirmLabel = tr(R.string.cc_leave),
        destructive = true,
        onConfirm = {
            onDismiss()
            activity?.let(Kiosk::suspend)
            NativeApps(context).exitToAndroid()
        },
        onDismiss = onDismiss,
    )
}

/**
 * Feld mit Geräte-Pillen in zwei Spalten: die Lieblingsgeräte, über den Raster-Knopf alle Szenen und Geräte nach Räumen.
 * Antippen schaltet, langes Drücken öffnet bei Licht, Rollladen und Saugroboter die Vollansicht.
 */
@Composable
private fun DeviceField(
    home: HomeState,
    showAll: Boolean,
    columns: GridCells,
    maxHeight: androidx.compose.ui.unit.Dp,
    onToggleAll: () -> Unit,
    onOpenDevice: (String) -> Unit,
    modifier: Modifier,
) {
    Box(modifier.animateContentSize(tween(220)).glass(SquircleShape(30.dp), PanelFill, useBackdrop = false)) {
        AnimatedContent(showAll, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "devices") { all ->
            val sections = if (all) allSections(home.devices, home.rooms, home.scenes) else listOf(PillSection(null, favoriteDevices(home.devices).map(PillItem::Thing)))
            LazyVerticalGrid(
                columns,
                Modifier.fillMaxWidth().heightIn(max = maxHeight).fadingEdges(12.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                sections.forEach { section ->
                    section.title?.let { title ->
                        item(key = "h:$title", span = { GridItemSpan(maxLineSpan) }) {
                            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 8.dp, top = 6.dp))
                        }
                    }
                    items(section.items, key = { "${section.title}:${it.key}" }) { item ->
                        when (item) {
                            is PillItem.Thing -> {
                                // Immer den aktuellen Zustand zeigen, nicht den beim Aufbau der Liste.
                                val device = home.device(item.device.id) ?: item.device
                                DevicePill(
                                    device,
                                    onClick = { if (device.kind.tapOpensDetail) onOpenDevice(device.id) else home.toggle(device.id) },
                                    onLongClick = if (device.kind.hasDetail) ({ onOpenDevice(device.id) }) else null,
                                )
                            }
                            is PillItem.Action -> ScenePill(item.scene, onClick = { home.activate(item.scene) })
                        }
                    }
                }
                if (sections.all { it.items.isEmpty() }) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            tr(R.string.cc_no_devices),
                            fontSize = 15.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                // Umschalter zwischen Lieblingsgeräten und allen Szenen und Geräten als letzte Pille.
                item(key = "toggle-all") {
                    Pill(
                        R.drawable.ic_apps,
                        iconFill = if (all) GridYellow else Color.White.copy(alpha = 0.16f),
                        title = if (all) tr(R.string.cc_favorites) else tr(R.string.cc_all_devices),
                        subtitle = if (all) tr(R.string.cc_only_favorites) else tr(R.string.cc_scenes_rooms),
                        fill = Color.White.copy(alpha = 0.12f),
                        light = false,
                        onClick = onToggleAll,
                        onLongClick = null,
                    )
                }
            }
        }
    }
}

/**
 * Weiche Kanten für die scrollende Geräteliste auf dem durchscheinenden Glas: Oben und unten blendet der Inhalt über
 * [fade] aus (so hoch wie der Innenabstand, in Ruhe bleibt also nichts verdeckt). Eine Maske statt [softEdges],
 * weil hier kein Hintergrundbild durchscheinen soll, sondern das getönte Glas des Felds.
 */
private fun Modifier.fadingEdges(fade: androidx.compose.ui.unit.Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge = (fade.toPx() / size.height).coerceIn(0f, 0.5f)
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

internal sealed interface PillItem {
    val key: String

    data class Thing(val device: Device) : PillItem {
        override val key get() = device.id
    }

    data class Action(val scene: Scene) : PillItem {
        override val key get() = "scene:" + scene.id
    }
}

internal data class PillSection(val title: String?, val items: List<PillItem>)

/** Lieblingsgeräte für das Feld; ohne markierte Favoriten eine sinnvolle Auswahl ([suggestedDevices]). */
internal fun favoriteDevices(devices: List<Device>): List<Device> = devices.filter { it.favorite }.ifEmpty { suggestedDevices(devices) }

/** Reihenfolge der Vorschläge: zuerst, was man täglich schaltet. Fernseher und Lautsprecher stehen in der Musik. */
private val SuggestedKinds = listOf(
    DeviceKind.Light, DeviceKind.Climate, DeviceKind.Blinds, DeviceKind.Fan, DeviceKind.Lock, DeviceKind.Plug, DeviceKind.Alarm, DeviceKind.Vacuum,
)

/** Typische Namen von Konfigurations-, Diagnose- und Hilfsschaltern, die Integrationen als Schalter anlegen. */
private val HelperWords = listOf(
    "nicht stören", "do not disturb", "shuffle", "zufall", "wiederhol", "repeat", "modus", " mode", "sperre", "kindersicherung",
    "child lock", "signalton", "lautlos", "update", "neustart", "restart", "diagnose", "teppich", "carpet", "wischen", "mop",
)

/**
 * Ohne gewählte Favoriten: Lichter, Klima, Rollläden und Schalter zuerst, höchstens [limit]. Schalter, die nur eine
 * Einstellung eines anderen Geräts sind (Name beginnt mit dem Namen eines Saugers oder Lautsprechers, z. B.
 * „Echo Bad Bitte nicht stören“) oder typisch nach Konfiguration klingen, fallen weg.
 */
internal fun suggestedDevices(devices: List<Device>, limit: Int = 12): List<Device> {
    val owners = devices.filter { it.kind == DeviceKind.Vacuum || it.kind == DeviceKind.Speaker || it.kind == DeviceKind.Tv || it.kind == DeviceKind.Alarm }
        .map { it.name.lowercase(Locale.GERMAN).trim() }.filter { it.length >= 3 }
    fun helper(d: Device): Boolean {
        if (d.kind != DeviceKind.Plug && d.kind != DeviceKind.Fan) return false
        val name = d.name.lowercase(Locale.GERMAN).trim()
        return HelperWords.any { it in name } || owners.any { name != it && name.startsWith(it) }
    }
    return devices.filter { it.kind in SuggestedKinds && !helper(it) }
        .sortedBy { SuggestedKinds.indexOf(it.kind) }
        .take(limit)
        .ifEmpty { devices.take(limit) }
}

/** Alle Szenen, dann je Raum seine Geräte, Räume ohne Geräte fallen weg. */
internal fun allSections(devices: List<Device>, rooms: List<Room>, scenes: List<Scene>): List<PillSection> = buildList {
    if (scenes.isNotEmpty()) add(PillSection(tr(R.string.cc_scenes), scenes.map(PillItem::Action)))
    rooms.forEach { room ->
        val inRoom = devices.filter { it.roomId == room.id }
        if (inRoom.isNotEmpty()) add(PillSection(room.name, inRoom.map(PillItem::Thing)))
    }
    val known = rooms.map { it.id }.toSet()
    val rest = devices.filter { it.roomId !in known }
    if (rest.isNotEmpty()) add(PillSection(tr(R.string.cc_more_things), rest.map(PillItem::Thing)))
}

/** Pille: rundes Symbol in Gerätefarbe, Name und Zustand. An = hell, aus = Glas. */
@Composable
private fun DevicePill(device: Device, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val on = device.isOn
    val fill by animateColorAsState(if (on) HdColors.TileOn else Color.White.copy(alpha = 0.12f), tween(200), label = "fill")
    Pill(
        icon = device.kind.icon,
        iconFill = if (on) device.kind.color else Color.White.copy(alpha = 0.16f),
        title = device.name,
        subtitle = device.statusText(),
        fill = fill,
        light = on,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun ScenePill(scene: Scene, onClick: () -> Unit) {
    Pill(scene.icon, Color(0xFFFF9F0A), scene.name, tr(R.string.cc_scene), Color.White.copy(alpha = 0.12f), light = false, onClick = onClick, onLongClick = null)
}

@Composable
private fun Pill(
    @DrawableRes icon: Int,
    iconFill: Color,
    title: String,
    subtitle: String,
    fill: Color,
    light: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .pressable(pressedScale = 0.96f, onLongClick = onLongClick, onClick = onClick)
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(iconFill), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (light) HdColors.TextOnLight else HdColors.TextPrimary)
            Text(subtitle, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (light) HdColors.TextOnLightSecondary else HdColors.TextSecondary)
        }
    }
}

/** Ein Wert zwischen 0 und 1, der bei jeder Änderung sofort ans System geht. */
private class Level(initial: Float, private val apply: (Float) -> Unit) {
    var value by mutableFloatStateOf(initial)
        private set

    fun set(v: Float) {
        value = v.coerceIn(0f, 1f)
        apply(value)
    }
}

/**
 * Helligkeit nur für das eigene Fenster, dafür braucht es keine Berechtigung. Gesetzt wird sie von [ScreenBrightness];
 * mit Automatik verschiebt der Regler sie nur heller oder dunkler (wie bei iOS), ohne schaltet er sie fest.
 */
@Composable
private fun rememberBrightness(): Level {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val auto = DisplayRest.settings.autoBrightness
    return remember(activity, auto) {
        val window = activity?.window
        val current = window?.attributes?.screenBrightness?.takeIf { it >= 0f }
            ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        Level(current) { v -> AmbientLight.userSet(v, auto) }
    }
}

@Composable
private fun rememberVolume(): Level {
    val context = LocalContext.current
    return remember {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        Level(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) { v ->
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
        }
    }
}

/** Ob das Tablet gerade über WLAN im Netz ist; aktualisiert sich, solange das Kontrollzentrum offen ist. */
@Composable
private fun rememberWifiConnected(): Boolean {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(ConnectivityManager::class.java) }
    var connected by remember {
        mutableStateOf(manager?.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
    }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                connected = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }

            override fun onLost(network: Network) {
                connected = false
            }
        }
        val registered = runCatching { manager?.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose { if (registered) runCatching { manager?.unregisterNetworkCallback(callback) } }
    }
    return connected
}

/**
 * „Nicht stören“ des Systems. Dafür braucht HeimDash den Zugriff auf „Nicht stören“; fehlt er, öffnet das Antippen die
 * Systemseite, auf der man ihn erteilt.
 */
private object DoNotDisturb {
    fun isOn(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter.let {
            it != null && it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }

    /** Schaltet um und gibt den neuen Zustand zurück. */
    fun toggle(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.isNotificationPolicyAccessGranted) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return isOn(context)
        }
        val on = !isOn(context)
        manager.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return on
    }
}

/**
 * Hohe Kapsel wie bei HomeView: weiß von unten gefüllt, unten das Symbol in seiner Farbe. Ziehen folgt dem Finger,
 * Tippen setzt den Wert an die Stelle.
 */
@Composable
private fun LevelSlider(level: Level, @DrawableRes icon: Int, iconColor: Color, label: String, modifier: Modifier) {
    // Nur beim Überschreiten der Schwelle neu komponieren, nicht bei jedem Pixel des Ziehens.
    val covered by remember(level) { derivedStateOf { level.value > 0.2f } }
    Box(
        modifier
            .glass(CircleShape, PanelFill, useBackdrop = false)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(level.value, 0f..1f)
            }
            .pointerInput(level) { detectTapGestures { level.set(1f - it.y / size.height) } }
            .pointerInput(level) {
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    level.set(level.value - dy / size.height)
                }
            }
            // Füllung nur im Zeichnen gelesen: Ziehen zeichnet neu, komponiert aber nichts.
            .drawWithContent {
                val h = size.height * level.value
                drawRect(Color(0xFFE9E9EC), topLeft = Offset(0f, size.height - h), size = size.copy(height = h))
                drawContent()
            },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (covered) iconColor else Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).size(34.dp),
        )
    }
}

/** Runder Knopf ohne Beschriftung; [active] füllt ihn weiß (oder in [activeFill]) mit farbigem Symbol. */
@Composable
private fun RoundButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    active: Boolean = false,
    activeFill: Color = Color(0xFFF2F2F4),
    activeTint: Color = HdColors.TextOnLight,
    crossed: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    fill: Color = PanelFill,
    caption: String? = null,
) {
    if (caption != null) {
        // Kurze Beschriftung unter dem Kreis; der Screenreader liest nur die ausführliche Beschreibung des Knopfs.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RoundButton(icon, label, onClick, modifier, active, activeFill, activeTint, crossed, onLongClick, fill)
            Spacer(Modifier.height(6.dp))
            Text(caption, style = HdType.Mini, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        }
        return
    }
    val background by animateColorAsState(if (active) activeFill else fill, tween(200), label = "button")
    val tint = if (active) activeTint else Color.White
    Box(
        modifier
            .pressable(pressedScale = 0.9f, onLongClick = onLongClick, onClick = onClick)
            .glass(CircleShape, background, useBackdrop = false, edge = !active)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon), contentDescription = null, tint = tint,
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (crossed) {
                        Modifier.drawWithContent {
                            drawContent()
                            drawLine(tint, Offset(size.width * 0.12f, size.height * 0.12f), Offset(size.width * 0.88f, size.height * 0.88f), 2.4.dp.toPx(), StrokeCap.Round)
                        }
                    } else {
                        Modifier
                    },
                ),
        )
    }
}
