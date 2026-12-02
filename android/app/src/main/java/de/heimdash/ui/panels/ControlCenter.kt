package de.heimdash.ui.panels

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
private val headerDate = DateTimeFormatter.ofPattern("EEEE d. MMM", Locale.GERMAN)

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
                        now.format(headerDate).uppercase(Locale.GERMAN).replace(".", ""),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.04.em, color = HdColors.TextSecondary,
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
                        ButtonRow(actions, Modifier.fillMaxWidth())
                    }
                    field(Modifier.weight(1f), GridCells.Adaptive(PillMinWidth), fieldMax)
                }
            } else {
                AnimatedVisibility(!showAll, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column {
                        MusicAndLevels(Modifier.fillMaxWidth().height(ModuleHeight), gap)
                        Spacer(Modifier.height(gap))
                        ButtonRow(actions, Modifier.fillMaxWidth())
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
        LevelSlider(rememberBrightness(), R.drawable.ic_wb_sunny, SunYellow, "Bildschirmhelligkeit", Modifier.width(96.dp).fillMaxHeight())
        LevelSlider(rememberVolume(), R.drawable.ic_volume_up, SpeakerTeal, "Lautstärke", Modifier.width(96.dp).fillMaxHeight())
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
            .semantics { contentDescription = "Person wechseln, angemeldet: $name" },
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
private fun ButtonRow(actions: ControlCenterActions, modifier: Modifier) {
    val context = LocalContext.current
    val wifi = rememberWifiConnected()
    var quiet by remember { mutableStateOf(DoNotDisturb.isOn(context)) }
    var more by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val count = 6
        val size = ((maxWidth - 14.dp * (count - 1)) / count).coerceAtMost(88.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundButton(R.drawable.ic_wifi, if (wifi) "WLAN verbunden, Einstellungen öffnen" else "Kein WLAN, Einstellungen öffnen", active = wifi,
                activeTint = Color(0xFF2F7CF5), crossed = !wifi, onClick = actions.onOpenSettings, modifier = Modifier.size(size))
            RoundButton(R.drawable.ic_notifications_active, if (quiet) "Nicht stören ist an" else "Nicht stören", active = quiet,
                activeTint = Color(0xFF6E56CF), crossed = quiet, onClick = { quiet = DoNotDisturb.toggle(context) }, modifier = Modifier.size(size))
            RoundButton(R.drawable.ic_graphic_eq, "Gegensprechen", onClick = actions.onIntercom, modifier = Modifier.size(size))
            RoundButton(R.drawable.ic_bedtime, "Bildschirm abdunkeln", onClick = actions.onSleep, modifier = Modifier.size(size))
            RoundButton(R.drawable.ic_faces, "Faces anpassen", onClick = actions.onEditFaces, modifier = Modifier.size(size))
            RoundButton(R.drawable.ic_settings, "Einstellungen, lang drücken für mehr", onClick = actions.onOpenSettings,
                onLongClick = { more = true }, modifier = Modifier.size(size))
        }
    }
    if (more) MoreDialog(actions, onDismiss = { more = false })
}

/** Selten Gebrauchtes hinter langem Druck auf Einstellungen: Klingel testen und HeimDash verlassen. */
@Composable
private fun MoreDialog(actions: ControlCenterActions, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (leaving) "HeimDash verlassen?" else "Mehr") },
        text = {
            Text(
                if (leaving) "Der normale Android-Startbildschirm öffnet sich. Mit dem Home-Knopf geht es zurück zu HeimDash."
                else "Die Türklingel probeweise auslösen oder zum Android-Startbildschirm wechseln.",
            )
        },
        confirmButton = {
            if (leaving) {
                TextButton(onClick = {
                    onDismiss()
                    activity?.let(Kiosk::suspend)
                    NativeApps(context).exitToAndroid()
                }) { Text("Verlassen") }
            } else {
                TextButton(onClick = { leaving = true }) { Text("Zum Android-Startbildschirm") }
            }
        },
        dismissButton = {
            if (leaving) TextButton(onClick = onDismiss) { Text("Abbrechen") }
            else TextButton(onClick = { onDismiss(); actions.onRingDoorbell() }) { Text("Klingel testen") }
        },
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
                Modifier.fillMaxWidth().heightIn(max = maxHeight),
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
                            "Noch keine Lieblingsgeräte. In Home Assistant das Label „Favorit“ vergeben oder über „Alle Geräte“ alle zeigen.",
                            fontSize = 15.sp, color = HdColors.TextSecondary, modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                // Umschalter zwischen Lieblingsgeräten und allen Szenen und Geräten als letzte Pille.
                item(key = "toggle-all") {
                    Pill(
                        R.drawable.ic_apps,
                        iconFill = if (all) GridYellow else Color.White.copy(alpha = 0.16f),
                        title = if (all) "Favoriten" else "Alle Geräte",
                        subtitle = if (all) "Nur Lieblingsgeräte" else "Szenen und Räume",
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

/** Lieblingsgeräte für das Feld; ohne markierte Favoriten alle Geräte, damit das Feld nicht leer bleibt. */
internal fun favoriteDevices(devices: List<Device>): List<Device> = devices.filter { it.favorite }.ifEmpty { devices }

/** Alle Szenen, dann je Raum seine Geräte, Räume ohne Geräte fallen weg. */
internal fun allSections(devices: List<Device>, rooms: List<Room>, scenes: List<Scene>): List<PillSection> = buildList {
    if (scenes.isNotEmpty()) add(PillSection("Szenen", scenes.map(PillItem::Action)))
    rooms.forEach { room ->
        val inRoom = devices.filter { it.roomId == room.id }
        if (inRoom.isNotEmpty()) add(PillSection(room.name, inRoom.map(PillItem::Thing)))
    }
    val known = rooms.map { it.id }.toSet()
    val rest = devices.filter { it.roomId !in known }
    if (rest.isNotEmpty()) add(PillSection("Weitere", rest.map(PillItem::Thing)))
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
    Pill(scene.icon, Color(0xFFFF9F0A), scene.name, "Szene", Color.White.copy(alpha = 0.12f), light = false, onClick = onClick, onLongClick = null)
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
) {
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
