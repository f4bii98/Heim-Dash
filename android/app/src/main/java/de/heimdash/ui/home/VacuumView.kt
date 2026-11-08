package de.heimdash.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.data.VacuumActivity
import de.heimdash.data.VacuumCommand
import de.heimdash.data.VacuumInfo
import de.heimdash.data.VacuumRoomMode
import de.heimdash.data.fanSpeedLabel
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.HdColors
import de.heimdash.ui.theme.Inter
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val VacuumPale = Color(0xFFDCE3EB)
private val VacuumInk = Color(0xFF1D1D21)
private val VacuumInkSoft = Color(0xFF5B6470)

/**
 * Steuerung eines Saugroboters im selben Vollbild wie der Licht-Regler: links groß Zustand, Akku und Raum,
 * darunter Starten/Fortsetzen, Pausieren und Zur Ladestation; rechts Saugstufe und die Räume, die er einzeln
 * reinigen kann. Befehle warten auf die Antwort von Home Assistant; eine Ablehnung steht als Hinweis oben.
 */
@Composable
fun VacuumHost(home: HomeState, id: String, onClose: () -> Unit) {
    val device by remember(home, id) { derivedStateOf { home.device(id)?.takeIf { it.kind == DeviceKind.Vacuum } } }
    val d = device ?: return
    val info = d.vacuum ?: return
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember(id) { mutableStateOf<List<String>>(emptyList()) }
    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "Der Sauger hat den Befehl nicht angenommen."
            } finally {
                busy = false
            }
        }
    }
    VacuumView(
        device = d, info = info, error = error, busy = busy, selected = selected,
        onCommand = { c -> run { home.vacuumCommand(id, c) } },
        onFanSpeed = { s -> run { home.vacuumFanSpeed(id, s) } },
        onToggleRoom = { r -> selected = if (r in selected) selected - r else selected + r },
        onCleanRooms = {
            val rooms = selected
            run {
                home.vacuumCleanRooms(id, rooms)
                selected = emptyList()
            }
        },
        onClose = onClose,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VacuumView(
    device: Device,
    info: VacuumInfo,
    error: String?,
    busy: Boolean,
    selected: List<String>,
    onCommand: (VacuumCommand) -> Unit,
    onFanSpeed: (String) -> Unit,
    onToggleRoom: (String) -> Unit,
    onCleanRooms: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(VacuumPale)
            // Tippen auf die Fläche tut nichts, damit es nicht an die Faces darunter geht.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 48.dp, vertical = 28.dp)) {
            // Links: Zustand und Hauptbefehle.
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Spacer(Modifier.height(72.dp))
                Icon(
                    painterResource(R.drawable.ic_robot_vacuum), contentDescription = null,
                    tint = if (info.busy) HdColors.Vacuum else VacuumInk, modifier = Modifier.size(72.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(device.name, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = VacuumInkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    info.activity.label, fontFamily = InterDisplay, fontWeight = FontWeight.Bold,
                    fontSize = 56.sp, lineHeight = 60.sp, color = VacuumInk, maxLines = 2,
                )
                val detail = when {
                    info.activity == VacuumActivity.Error && info.error != null -> info.error
                    info.activity == VacuumActivity.Cleaning && info.currentRoom != null -> "Gerade: ${info.currentRoom}"
                    else -> null
                }
                if (detail != null) {
                    Text(
                        detail, fontSize = 20.sp, color = if (info.activity == VacuumActivity.Error) Color(0xFFD70015) else VacuumInkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                info.battery?.let { BatteryRow(it, info.charging || info.activity == VacuumActivity.Docked, Modifier.padding(top = 18.dp)) }
                Spacer(Modifier.height(32.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val resume = info.activity == VacuumActivity.Paused
                    CommandPill(R.drawable.ic_play_arrow, if (resume) "Fortsetzen" else "Starten", info.canStart && !busy, primary = true) { onCommand(VacuumCommand.Start) }
                    CommandPill(R.drawable.ic_pause, "Pause", info.canPause && !busy) { onCommand(VacuumCommand.Pause) }
                    CommandPill(R.drawable.ic_home, "Zur Ladestation", info.canReturn && !busy) { onCommand(VacuumCommand.Return) }
                }
                if (info.canLocate) {
                    Text(
                        "Sauger suchen", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = VacuumInkSoft,
                        modifier = Modifier.padding(top = 18.dp).pressable(pressedScale = 0.94f) { if (!busy) onCommand(VacuumCommand.Locate) }.padding(vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.width(40.dp))
            // Rechts: Saugstufe und Räume.
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 88.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (info.supports(de.heimdash.data.VacuumFeature.FanSpeed) && info.fanSpeeds.isNotEmpty()) {
                    SectionTitle("Saugstufe")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        info.fanSpeeds.forEach { s ->
                            Chip(fanSpeedLabel(s), selected = s == info.fanSpeed, enabled = !busy) { onFanSpeed(s) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (info.roomMode != VacuumRoomMode.None && info.rooms.isNotEmpty()) {
                    SectionTitle("Räume reinigen")
                    Text(
                        if (info.roomMode == VacuumRoomMode.Segments) "Räume aus der Karte des Saugers. Antippen wählt aus, die Reihenfolge zählt."
                        else "Bereiche aus Home Assistant. Sie müssen dort beim Sauger zugeordnet sein.",
                        fontSize = 15.sp, color = VacuumInkSoft,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        info.rooms.forEach { r ->
                            val index = selected.indexOf(r.id)
                            Chip(if (index >= 0) "${index + 1}  ${r.name}" else r.name, selected = index >= 0, enabled = !busy) { onToggleRoom(r.id) }
                        }
                    }
                    AnimatedVisibility(selected.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                        CommandPill(
                            R.drawable.ic_play_arrow,
                            if (selected.size == 1) "1 Raum reinigen" else "${selected.size} Räume reinigen",
                            enabled = !busy && info.activity != VacuumActivity.Unavailable, primary = true,
                            modifier = Modifier.padding(top = 6.dp),
                        ) { onCleanRooms() }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(60.dp).pressable(pressedScale = 0.88f, onClick = onClose).background(Color.Black.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Schließen", tint = VacuumInk, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(18.dp))
            AnimatedVisibility(error != null, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    error.orEmpty(),
                    Modifier.widthIn(max = 720.dp).clip(CircleShape).background(Color(0xFFFFE1E1)).padding(horizontal = 20.dp, vertical = 12.dp),
                    fontSize = 17.sp, color = Color(0xFF8A1020), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = VacuumInk)
}

/** Akkustand als kleiner Balken mit Prozentzahl; unter 20 % rot, beim Laden grün. */
@Composable
private fun BatteryRow(level: Int, charging: Boolean, modifier: Modifier) {
    val color = when {
        level < 20 -> Color(0xFFD70015)
        charging -> Color(0xFF248A3D)
        else -> VacuumInk
    }
    Row(modifier.semantics { contentDescription = "Akku $level Prozent" }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(54.dp).height(22.dp).border(2.dp, VacuumInkSoft, RoundedBar).padding(3.dp)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(level / 100f).clip(RoundedBar).background(color))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            "$level %" + if (charging && level < 100) " · lädt" else "", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = VacuumInk,
            style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum"),
        )
    }
}

private val RoundedBar = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)

@Composable
private fun CommandPill(icon: Int, label: String, enabled: Boolean, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fill by animateColorAsState(
        when {
            primary && enabled -> VacuumInk
            else -> Color.White.copy(alpha = 0.85f)
        },
        tween(180), label = "pill",
    )
    val ink = if (primary && enabled) Color.White else VacuumInk
    Row(
        modifier
            .height(60.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(pressedScale = 0.93f, onClick = { if (enabled) onClick() })
            .background(fill, CircleShape)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) VacuumInk else Color.White.copy(alpha = 0.85f), tween(160), label = "chip")
    Text(
        label,
        Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .pressable(pressedScale = 0.93f, onClick = { if (enabled) onClick() })
            .background(fill, CircleShape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else VacuumInk,
        textAlign = TextAlign.Center, maxLines = 1,
    )
}
