package de.heimdash.ui.settings

import de.heimdash.ui.components.softEdges
import androidx.compose.ui.platform.LocalDensity
import android.app.Activity
import android.content.Context
import de.heimdash.assistant.ai.AiPrefs
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import de.heimdash.data.AppUpdate
import de.heimdash.data.DevLog
import de.heimdash.data.Calendars
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.WeatherService
import de.heimdash.data.UpdateState
import de.heimdash.data.MusicService
import de.heimdash.data.MusicServices
import de.heimdash.data.spotify.Spotify
import de.heimdash.data.spotify.SpotifyAuth
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.ui.music.MUSIC_ASSISTANT_SETUP
import de.heimdash.ui.music.SpotifyConnect
import de.heimdash.ui.music.YouTubeLogin
import de.heimdash.R
import de.heimdash.data.HostedWidgets
import de.heimdash.data.Kiosk
import de.heimdash.data.LaunchMode
import de.heimdash.data.NativeApp
import de.heimdash.data.NativeApps
import de.heimdash.data.WidgetProvider
import androidx.compose.foundation.ScrollState
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.SegmentedControl
import de.heimdash.ui.components.pressable
import de.heimdash.ui.launcher.NativeAppImage
import de.heimdash.ui.theme.HdColors

private enum class SettingsPage(val title: String, @DrawableRes val icon: Int, val colors: List<Color>, val tint: Color = Color.White) {
    HomeAssistant("Home Assistant", R.drawable.ic_logo_homeassistant, haColors, HaBlue),
    Music("Musikdienste", R.drawable.ic_music_note, listOf(Color(0xFFFF7A8E), Color(0xFFE5294B))),
    Assistant("KI-Anbieter", R.drawable.ic_sparkle, listOf(Color(0xFFFFB86B), Color(0xFFE5733B))),
    Calendar("Kalender", R.drawable.ic_calendar_month, listOf(Color(0xFFFF6B6B), Color(0xFFE0313B))),
    Weather("Wetter", R.drawable.ic_partly_cloudy_day, listOf(Color(0xFF6FC3FF), Color(0xFF2F7BEA))),
    People("Personen", R.drawable.ic_person, listOf(Color(0xFF5BC8F5), Color(0xFF1E88C7))),
    Voice("Sprache", R.drawable.ic_mic, listOf(Color(0xFFB98CFF), Color(0xFF6A3DE8))),
    Apps("Apps", R.drawable.ic_add, listOf(Color(0xFF7BE07F), Color(0xFF2DAA4F))),
    Widgets("Widgets", R.drawable.ic_faces, listOf(Color(0xFFC39BFF), Color(0xFF7A4DF0))),
    Screen("Bildschirm", R.drawable.ic_wb_sunny, listOf(Color(0xFF6E8BFF), Color(0xFF3A4FD8))),
    Permissions("Berechtigungen", R.drawable.ic_lock, listOf(Color(0xFFFFA25C), Color(0xFFF0532B))),
    System("System", R.drawable.ic_settings, listOf(Color(0xFFA7ADB8), Color(0xFF636A76))),
}

/**
 * Gliederung der Seitenleiste: erst die Konten und Dienste, mit denen HeimDash spricht, dann wer im
 * Haushalt lebt und wie man mit dem Tablet spricht, dann der Startbildschirm, zuletzt das Gerät selbst.
 */
private val SettingsGroups = listOf(
    "Konten & Dienste" to listOf(SettingsPage.HomeAssistant, SettingsPage.Music, SettingsPage.Assistant, SettingsPage.Calendar, SettingsPage.Weather),
    "Haushalt & Sprache" to listOf(SettingsPage.People, SettingsPage.Voice),
    "Startbildschirm" to listOf(SettingsPage.Apps, SettingsPage.Widgets),
    "Gerät" to listOf(SettingsPage.Screen, SettingsPage.Permissions, SettingsPage.System),
)

/**
 * Einstellungen wie auf dem iPad: links die Bereiche als gruppierte Liste, rechts der gewählte Bereich.
 * Auf schmalen Bildschirmen öffnet ein Bereich als eigene Seite mit „Zurück“.
 */
@Composable
fun SettingsApp(
    nativeApps: NativeApps,
    widgets: HostedWidgets,
    home: HomeState,
    assistant: AssistantCoordinator,
    wake: WakeWordEngine,
    onAddApps: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableStateOf(SettingsPage.HomeAssistant) }
    var detailOpen by rememberSaveable { mutableStateOf(false) }
    // Unterseite „Freigegebene Geräte“ unter Home Assistant; die Liste scrollt selbst und braucht die volle Höhe.
    var accessOpen by rememberSaveable { mutableStateOf(false) }
    val showAccess = accessOpen && selected == SettingsPage.HomeAssistant && HomeAssistant.configured
    // Testlabor des Sprachassistenten als ganze Seite, ohne Seitenleiste.
    var benchOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(AppUpdate.openRequests) {
        if (AppUpdate.openRequests > 0) { selected = SettingsPage.System; detailOpen = true }
    }
    if (benchOpen) {
        AssistantBenchPage(home, assistant, wake, onClose = { benchOpen = false })
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        if (!wide) BackHandler(enabled = detailOpen && !showAccess) { detailOpen = false }
        BackHandler(enabled = showAccess) { accessOpen = false }
        Row(Modifier.fillMaxSize()) {
            if (wide || !detailOpen) {
                SettingsSidebar(
                    selected = selected.takeIf { wide },
                    onSelect = { selected = it; detailOpen = true; accessOpen = false },
                    modifier = if (wide) Modifier.width(340.dp).fillMaxHeight() else Modifier.fillMaxSize(),
                )
            }
            if (wide || detailOpen) {
                // Inhalt bündig unter dem Titel, auf breiten Bildschirmen höchstens 720 dp breit und mittig.
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val startPad = if (wide) 12.dp else 32.dp
                    val endPad = 40.dp
                    val side = ((maxWidth - startPad - endPad - 720.dp) / 2).coerceAtLeast(0.dp)
                    val contentStart = startPad + side
                    val contentEnd = endPad + side
                    if (showAccess) {
                        val list = rememberLazyListState()
                        EntityAccessEditor(
                            Modifier.fillMaxSize().headerGlass { if (list.firstVisibleItemIndex > 0) Int.MAX_VALUE else list.firstVisibleItemScrollOffset },
                            state = list,
                            contentPadding = PaddingValues(start = contentStart, top = SettingsHeader, end = contentEnd, bottom = 32.dp),
                        )
                    } else {
                        val scroll = rememberScrollState()
                        Column(
                            Modifier
                                .fillMaxSize()
                                .headerGlass { scroll.value }
                                .verticalScroll(scroll)
                                .padding(start = contentStart, top = SettingsHeader, end = contentEnd, bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            when (selected) {
                                SettingsPage.HomeAssistant -> {
                                    Section(null) { HomeAssistantConnect() }
                                    if (HomeAssistant.configured) AccessSettingsRow(onClick = { accessOpen = true })
                                }
                                SettingsPage.Weather -> WeatherSettings()
                                SettingsPage.Calendar -> CalendarSettings()
                                SettingsPage.Music -> MusicSettings()
                                SettingsPage.Voice -> VoiceSettings(home, assistant, wake, onOpenBench = { benchOpen = true })
                                SettingsPage.Assistant -> AssistantSettings()
                                SettingsPage.People -> PeopleSettings(wake)
                                SettingsPage.Apps -> AppSettings(nativeApps, onAddApps)
                                SettingsPage.Widgets -> WidgetSettings(widgets, onAddApps)
                                SettingsPage.Screen -> ScreenSettings()
                                SettingsPage.Permissions -> PermissionSettings(onOpenSetup)
                                SettingsPage.System -> SystemSettings(nativeApps)
                            }
                        }
                    }
                    // Zurück nur, wo die Ebene darüber nicht links zu sehen ist: Auf breiten Bildschirmen führt
                    // die Kategorie links zur Übersicht zurück, schmal gibt es die Liste nur über den Pfeil.
                    ColumnHeader(
                        title = if (showAccess) "Freigegebene Geräte" else selected.title,
                        onBack = when {
                            wide -> null
                            showAccess -> { { accessOpen = false } }
                            else -> { { detailOpen = false } }
                        },
                        // Schmal liegt links der Schließen-Knopf der App in derselben Zeile, rechts immer die Uhrzeit.
                        modifier = Modifier.padding(start = if (wide) contentStart else maxOf(contentStart, HeaderAfterClose), end = maxOf(contentEnd, 120.dp)),
                    )
                }
            }
        }
    }
}

/** Höhe des Kopfbereichs mit Schließen-Knopf und Uhrzeit; der Inhalt beginnt darunter und scrollt dahinter. */
private val SettingsHeader = 84.dp

/** Beginn eines Titels rechts vom Schließen-Knopf der App (20 dp Rand + 52 dp Knopf + Abstand). */
private val HeaderAfterClose = 88.dp

/**
 * Kopfzeile einer Spalte auf Höhe von Schließen-Knopf und Uhrzeit: Titel groß wie bei iOS, davor nur bei
 * Bedarf ein kleiner Zurück-Pfeil. Liegt über dem Glas; Antippen daneben geht an die Liste darunter.
 */
@Composable
private fun ColumnHeader(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(SettingsHeader).padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).pressable(pressedScale = 0.9f, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_chevron_left), "Zurück", tint = SetupBlue, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Weicher Übergang hinter dem Kopfbereich einer Spalte wie bei iOS (gemeinsamer Baustein [softEdges]): Der
 * Inhalt läuft bis ganz oben und unten durch und verschwindet unter dem Titel im unscharfen Hintergrund.
 * Erst wenn er unter den Kopf scrollt, blendet der Übergang ein; [scrolled] (Pixel ab oben) wird erst beim Zeichnen gelesen.
 */
@Composable
private fun Modifier.headerGlass(scrolled: () -> Int): Modifier {
    val density = LocalDensity.current
    val top = with(density) { SettingsHeader.toPx() }
    val ramp = with(density) { 24.dp.toPx() }
    return softEdges(top = { top }, bottom = 28.dp, strength = { scrolled() / ramp })
}

@Composable
private fun SettingsSidebar(selected: SettingsPage?, onSelect: (SettingsPage) -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().headerGlass { scroll.value }.verticalScroll(scroll).padding(start = 32.dp, top = SettingsHeader, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            val context = LocalContext.current
            SettingsGroups.forEach { (title, group) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
                    InsetGroup {
                        group.forEachIndexed { i, page ->
                            if (i > 0) GroupDivider(inset = 68.dp)
                            val active = page == selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (active) SetupBlue else Color.Transparent)
                                    .pressable(pressedScale = 0.98f, onClick = { onSelect(page) })
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconTile(page.icon, page.colors, 38.dp, tint = page.tint)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(page.title, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                                    sidebarStatus(page, context)?.let {
                                        Text(it, fontSize = 14.sp, color = if (active) Color.White.copy(alpha = 0.85f) else HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (selected == null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
        ColumnHeader("Einstellungen", onBack = null, Modifier.padding(start = HeaderAfterClose, end = 20.dp))
    }
}

private fun sidebarStatus(page: SettingsPage, context: Context): String? = when (page) {
    SettingsPage.HomeAssistant -> if (HomeAssistant.configured) HomeAssistant.status.label else "Nicht verbunden"
    SettingsPage.Weather -> if (WeatherService.isDemo) "Demo-Daten" else WeatherService.provider?.label
    SettingsPage.Calendar -> if (Calendars.live) "${Calendars.sources.size} Kalender" else "Demo-Daten"
    SettingsPage.System -> if (AppUpdate.state is UpdateState.Available) "Update verfügbar" else null
    SettingsPage.Music -> MusicServices.connected.joinToString(" · ") { it.label }.ifEmpty { "Nicht verbunden" }
    SettingsPage.Assistant -> when {
        !AiPrefs.hasKey(context) -> "Nicht verbunden"
        AiPrefs.model(context).isLocal -> "Ollama · " + if (AiPrefs.enabled(context)) AiPrefs.ollamaModel(context).orEmpty() else "Aus"
        !AiPrefs.enabled(context) -> "Claude · Aus"
        else -> "Claude · ${AiPrefs.model(context).label}"
    }
    SettingsPage.Screen -> if (Kiosk.available) (if (Kiosk.enabled) "Kiosk-Modus an" else "Kiosk-Modus aus") else null
    else -> null
}

/** Musikdienste verbinden und trennen, Standarddienst und Spotify-Client-ID. */
@Composable
private fun MusicSettings() {
    var connecting by remember { mutableStateOf<MusicService?>(null) }
    var editClientId by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf<MusicService?>(null) }
    var massHelp by remember { mutableStateOf(false) }
    when (connecting) {
        MusicService.YouTubeMusic -> {
            YouTubeLogin(onDone = { connecting = null }, Modifier.fillMaxWidth().height(680.dp))
            return
        }
        MusicService.Spotify -> {
            SpotifyConnect(onDone = { connecting = null; editClientId = false }, Modifier.fillMaxWidth().height(720.dp), editClientId = editClientId)
            return
        }
        MusicService.MusicAssistant, null -> Unit
    }
    Section("Dienste") {
        InsetGroup {
            MusicService.entries.forEachIndexed { i, service ->
                if (i > 0) GroupDivider(inset = 84.dp)
                // Music Assistant verbindet sich über Home Assistant: kein Anmelden und Abmelden auf dem Tablet.
                if (service == MusicService.MusicAssistant) MusicServiceRow(service, onConnect = { massHelp = true }) {
                    if (!service.connected) PillButton(null, "So geht’s", onClick = { massHelp = true })
                }
                else MusicServiceRow(service, onConnect = { if (!service.connected) connecting = service }) {
                    if (service.connected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(null, "Neu anmelden", onClick = { connecting = service })
                            PillButton(R.drawable.ic_logout, "Abmelden", onClick = { signOut = service })
                        }
                    } else {
                        PillButton(null, "Verbinden", onClick = { connecting = service }, highlighted = true)
                    }
                }
            }
            GroupDivider(inset = 84.dp)
            AppleMusicRow()
        }
    }
    if (MusicServices.connected.size > 1) {
        Section("Standard in Musik, Kachel und Face") {
            val services = MusicService.entries
            Segmented(services.map { it.label }, services.indexOf(MusicServices.preferred), onSelect = { MusicServices.select(services[it]) })
        }
    }
    Section("Spotify-Entwickler-App") {
        InsetGroup {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Client ID", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        Spotify.clientId.takeIf { it.isNotBlank() }?.let { it.take(6) + "…" + it.takeLast(4) } ?: "Noch nicht eingetragen",
                        fontSize = 15.sp, color = HdColors.TextSecondary,
                    )
                }
                PillButton(null, if (Spotify.clientId.isBlank()) "Eintragen" else "Ändern", onClick = { editClientId = true; connecting = MusicService.Spotify })
            }
        }
        Text("Redirect URI in der Spotify-App: ${SpotifyAuth.REDIRECT_URI}", fontSize = 15.sp, color = HdColors.TextSecondary)
    }
    if (massHelp) AlertDialog(
        onDismissRequest = { massHelp = false },
        title = { Text("Music Assistant") },
        text = { Text(MUSIC_ASSISTANT_SETUP) },
        confirmButton = { TextButton(onClick = { massHelp = false }) { Text("OK") } },
    )
    signOut?.let { service ->
        AlertDialog(
            onDismissRequest = { signOut = null },
            title = { Text("${service.label} abmelden?") },
            text = { Text("Der gespeicherte Kontozugang wird von diesem Tablet gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    if (service == MusicService.YouTubeMusic) DirectMusic.logout() else Spotify.logout()
                    signOut = null
                }) { Text("Abmelden") }
            },
            dismissButton = { TextButton(onClick = { signOut = null }) { Text("Abbrechen") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppSettings(nativeApps: NativeApps, onAddApps: () -> Unit) {
    Section("Android-Apps auf dem Startbildschirm") {
        if (nativeApps.pinned.isEmpty()) {
            Text("Noch keine. Installiere eine App im Play Store und füge sie hier hinzu.", fontSize = 16.sp, color = HdColors.TextSecondary)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                nativeApps.pinned.forEach { app -> PinnedApp(app, onRemove = { nativeApps.toggle(app) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(R.drawable.ic_add, "Apps hinzufügen", onAddApps)
            PillButton(null, "Play Store", nativeApps::openStore)
        }
    }
    Section("Android-Apps öffnen als") {
        Segmented(
            LaunchMode.entries.map { it.label },
            nativeApps.launchMode.ordinal,
            onSelect = { nativeApps.updateLaunchMode(LaunchMode.entries[it]) },
        )
        Text(
            "„Neben HeimDash“ und „Fenster“ brauchen ein Tablet mit geteiltem Bildschirm bzw. Fenstermodus, sonst öffnet die App im Vollbild. " +
                "Zurück zu HeimDash geht es immer über die Android-Navigation.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
    }
}

@Composable
private fun WidgetSettings(widgets: HostedWidgets, onAddApps: () -> Unit) {
    Section("Widgets anderer Apps") {
        if (widgets.ids.isEmpty()) {
            Text("Z. B. Google Kalender oder Gmail. Sie bleiben mit der Anmeldung ihrer App verbunden.", fontSize = 16.sp, color = HdColors.TextSecondary)
        }
        widgets.ids.forEach { id ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(widgets.label(id), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(widgets.appLabel(id), fontSize = 15.sp, color = HdColors.TextSecondary)
                }
                PillButton(R.drawable.ic_close, "Entfernen", onClick = { widgets.remove(id) })
            }
        }
        PillButton(R.drawable.ic_add, "Widget hinzufügen", onAddApps)
    }
}

/** Systemfreigaben mit Stand und direktem Knopf, dazu der Weg zurück in die Einrichtung. */
@Composable
private fun PermissionSettings(onOpenSetup: () -> Unit) {
    val steps = rememberPermissionSteps()
    InsetGroup {
        steps.forEachIndexed { i, step ->
            if (i > 0) GroupDivider(inset = 76.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(step.icon, step.colors, 42.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(step.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(step.description, fontSize = 15.sp, color = HdColors.TextSecondary)
                }
                Spacer(Modifier.width(12.dp))
                if (step.done) CheckBadge(size = 30.dp) else PillButton(null, "Erlauben", onClick = step.action, highlighted = true)
            }
        }
    }
    InsetGroup {
        SettingsRow(R.drawable.ic_checklist, "Einrichtung erneut starten", "Alle Schritte noch einmal der Reihe nach", onOpenSetup)
    }
}

@Composable
private fun SystemSettings(nativeApps: NativeApps) {
    val activity = LocalActivity.current
    UpdateSettings()
    InsetGroup {
        SettingsRow(R.drawable.ic_logout, "Zu Android wechseln", "Öffnet den normalen Android-Startbildschirm") {
            activity?.let(Kiosk::suspend)
            nativeApps.exitToAndroid()
        }
        GroupDivider(inset = 78.dp)
        SettingsRow(R.drawable.ic_settings, "Android-Einstellungen", "WLAN, Bluetooth, Apps und mehr", nativeApps::openAndroidSettings)
        GroupDivider(inset = 78.dp)
        SettingsRow(R.drawable.ic_home, "Standard-Startbildschirm", "Festlegen, ob HeimDash beim Home-Knopf startet", nativeApps::openHomeSettings)
    }
    DevLogSettings()
}

/** Entwicklung: Logs im Heimnetz abrufbar machen, etwa mit scripts/tablet-logs.sh vom Mac aus. */
@Composable
private fun DevLogSettings() {
    var cleared by remember { mutableStateOf(0) }
    val stored = remember(cleared, DevLog.serving) { DevLog.storedBytes() }
    val crashes = remember(cleared, DevLog.serving) { DevLog.crashCount() }
    RowSection(
        "Entwicklung",
        footnote = "Logs werden immer auf dem Tablet mitgeschrieben (höchstens etwa 12 MB). Freigegeben kann sie jedes Gerät " +
            "im selben WLAN unter der Adresse lesen, etwa mit scripts/tablet-logs.sh.",
    ) {
        ToggleRow(
            "Logs im WLAN freigeben", DevLog.shareEnabled, onChange = DevLog::setShare,
            value = when {
                !DevLog.shareEnabled -> null
                DevLog.address != null -> "http://${DevLog.address}"
                DevLog.serving -> "Port ${DevLog.Port}"
                else -> "Startet …"
            },
        )
        RowDivider()
        ValueRow("Gespeichert", megabytes(stored) + if (crashes > 0) " · $crashes Absturz" + (if (crashes > 1) "e" else "") else "") {
            PillButton(null, "Löschen", onClick = {
                DevLog.clear()
                cleared++
            })
        }
    }
}

/**
 * Auswahl als Glasfläche über dem Startbildschirm: installierte Apps anheften
 * oder ein Widget einer App hinzufügen.
 */
@Composable
fun AppPicker(nativeApps: NativeApps, widgets: HostedWidgets, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var showWidgets by rememberSaveable { mutableStateOf(false) }
    val addWidget = rememberWidgetAdder(widgets, onAdded = onDone)
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDone() } }
            .padding(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 980.dp)
                .fillMaxSize()
                .glass(RoundedCornerShape(40.dp), HdColors.GlassFillStrong)
                // Tippen in der Fläche schließt sie nicht.
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(start = 32.dp, end = 32.dp, top = 26.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (showWidgets) "Widget hinzufügen" else "Apps hinzufügen", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (showWidgets) "Widgets laufen mit der Anmeldung ihrer App" else "Installierte Android-Apps erscheinen im App-Raster",
                        fontSize = 16.sp, color = HdColors.TextSecondary,
                    )
                }
                Segmented(listOf("Apps", "Widgets"), if (showWidgets) 1 else 0, onSelect = { showWidgets = it == 1 })
                Spacer(Modifier.width(14.dp))
                PillButton(null, "Fertig", onDone, highlighted = true)
            }
            Spacer(Modifier.height(18.dp))
            if (showWidgets) {
                LaunchedEffect(Unit) { widgets.refreshProviders() }
                if (widgets.providers.isEmpty()) {
                    Text("Widgets werden geladen …", fontSize = 17.sp, color = HdColors.TextSecondary)
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(210.dp),
                    contentPadding = PaddingValues(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(widgets.providers, key = { it.info.provider.flattenToString() }) { provider ->
                        WidgetCard(provider, onClick = { addWidget(provider) })
                    }
                }
            } else {
                if (nativeApps.installed.isEmpty()) {
                    Text("Apps werden geladen …", fontSize = 17.sp, color = HdColors.TextSecondary)
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(118.dp),
                    contentPadding = PaddingValues(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(nativeApps.installed, key = { it.packageName }) { app ->
                        PickerItem(app, nativeApps.isPinned(app.packageName), onClick = { nativeApps.toggle(app) })
                    }
                }
            }
        }
    }
}

/**
 * Ablauf beim Hinzufügen eines Widgets: Android einmalig um Erlaubnis fragen,
 * dann ggf. die Einrichtungsseite der App zeigen (z. B. welches Postfach).
 */
@Composable
private fun rememberWidgetAdder(widgets: HostedWidgets, onAdded: () -> Unit): (WidgetProvider) -> Unit {
    val activity = LocalActivity.current
    var awaitingBind by remember { mutableStateOf<Int?>(null) }
    fun finish(id: Int) {
        if (widgets.needsConfiguration(id) && activity != null) {
            widgets.configure(activity, id) { ok ->
                if (ok) {
                    widgets.commit(id)
                    onAdded()
                } else {
                    widgets.discard(id)
                }
            }
        } else {
            widgets.commit(id)
            onAdded()
        }
    }
    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = awaitingBind ?: return@rememberLauncherForActivityResult
        awaitingBind = null
        if (result.resultCode == Activity.RESULT_OK) finish(id) else widgets.discard(id)
    }
    return { provider ->
        val (id, bound) = widgets.allocate(provider)
        if (bound) {
            finish(id)
        } else {
            awaitingBind = id
            bind.launch(widgets.bindIntent(id, provider))
        }
    }
}

@Composable
private fun WidgetCard(provider: WidgetProvider, onClick: () -> Unit) {
    Column(Modifier.pressable(pressedScale = 0.95f, onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.10f)).padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            provider.preview?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(8.dp))
        Text(provider.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(provider.app, fontSize = 14.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Umschalter wie bei Apple: helle Kapsel für die gewählte Option, die beim Wechsel gleitet. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) = SegmentedControl(options, selected, onSelect)

@Composable
private fun PickerItem(app: NativeApp, pinned: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onClick)) {
        Box {
            NativeAppImage(app, 76.dp)
            if (pinned) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 8.dp, y = (-8).dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(HdColors.Lock),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = "Hinzugefügt", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(app.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PinnedApp(app: NativeApp, onRemove: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
        Box {
            NativeAppImage(app, 64.dp)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-8).dp, y = (-8).dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF5A5F69))
                    .pressable(pressedScale = 0.85f, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "${app.label} entfernen", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(app.label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Software-Update aus den GitHub-Releases: anzeigen, laden und installieren. */
@Composable
private fun UpdateSettings() {
    val context = LocalContext.current
    val state = AppUpdate.state
    LaunchedEffect(Unit) { if (state is UpdateState.Idle) AppUpdate.check() }
    Section("Software-Update") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val title = when (state) {
                    is UpdateState.Available -> "HeimDash ${state.release.version} ist verfügbar"
                    is UpdateState.Downloading -> "Wird geladen … ${(state.progress * 100).toInt()} %"
                    UpdateState.Installing -> "Wird installiert …"
                    UpdateState.Checking -> "Suche nach Updates …"
                    UpdateState.UpToDate -> "HeimDash ist auf dem neuesten Stand"
                    is UpdateState.Failed -> state.message
                    UpdateState.Idle -> "HeimDash"
                }
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Installiert: Version ${AppUpdate.currentVersion}", fontSize = 15.sp, color = HdColors.TextSecondary)
            }
            Spacer(Modifier.width(12.dp))
            when (state) {
                // Fehlt noch die Freigabe, führt der erste Tipp in die Android-Einstellung, der zweite installiert.
                is UpdateState.Available -> PillButton(null, "Installieren", highlighted = true, onClick = {
                    if (AppUpdate.canInstall()) AppUpdate.install(state.release) else AppUpdate.openInstallPermission(context)
                })
                is UpdateState.Downloading, UpdateState.Installing, UpdateState.Checking -> Unit
                else -> PillButton(null, "Prüfen", onClick = { AppUpdate.check() })
            }
        }
        if (state is UpdateState.Available) {
            state.release.notes.takeIf { it.isNotBlank() }?.let {
                Text(it.trim(), fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 12, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Section(title: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

/** Einstieg zur Geräte-Freigabe mit Zähler. */
@Composable
private fun AccessSettingsRow(onClick: () -> Unit) {
    val rules by EntityAccess.rules.collectAsState()
    val summary = remember(rules, HomeAssistant.accessCatalog) { accessSummary() }
    Section("Freigabe") {
        Text(
            "Nur ausgewählte Geräte erscheinen auf dem Tablet und lassen sich von hier oder per Sprache steuern.",
            fontSize = 15.sp,
            color = HdColors.TextSecondary,
        )
        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f))) {
            SettingsRow(R.drawable.ic_checklist, "Freigegebene Geräte", summary, onClick)
        }
    }
}

@Composable
private fun SettingsRow(@DrawableRes icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = HdColors.TextSecondary, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun PillButton(@DrawableRes icon: Int?, label: String, onClick: () -> Unit, highlighted: Boolean = false) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (highlighted) HdColors.TileOn else Color.White.copy(alpha = 0.16f))
            .pressable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (highlighted) HdColors.TextOnLight else Color.White
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}
