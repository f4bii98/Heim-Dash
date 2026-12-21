package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.satellite.HaSatellite
import de.heimdash.ui.components.softEdges
import androidx.compose.ui.platform.LocalDensity
import android.app.Activity
import android.content.Context
import de.heimdash.assistant.ai.AiPrefs
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.material3.TextButton
import de.heimdash.data.AppUpdate
import de.heimdash.data.DevLog
import de.heimdash.data.PhotoDrop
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
import de.heimdash.AppLanguage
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

private enum class SettingsPage(@StringRes val titleRes: Int, @DrawableRes val icon: Int, val colors: List<Color>, val tint: Color = Color.White) {
    HomeAssistant(R.string.set_page_ha, R.drawable.ic_logo_homeassistant, haColors, HaBlue),
    Music(R.string.set_page_music, R.drawable.ic_music_note, listOf(Color(0xFFFF7A8E), Color(0xFFE5294B))),
    Assistant(R.string.set_page_ai, R.drawable.ic_sparkle, listOf(Color(0xFFFFB86B), Color(0xFFE5733B))),
    Calendar(R.string.set_page_calendar, R.drawable.ic_calendar_month, listOf(Color(0xFFFF6B6B), Color(0xFFE0313B))),
    Weather(R.string.set_page_weather, R.drawable.ic_partly_cloudy_day, listOf(Color(0xFF6FC3FF), Color(0xFF2F7BEA))),
    Parcels(R.string.set_page_parcels, R.drawable.ic_local_shipping, listOf(Color(0xFFE6B57E), Color(0xFFB0753A))),
    People(R.string.set_page_people, R.drawable.ic_person, listOf(Color(0xFF5BC8F5), Color(0xFF1E88C7))),
    Voice(R.string.set_page_voice, R.drawable.ic_mic, listOf(Color(0xFFB98CFF), Color(0xFF6A3DE8))),
    Apps(R.string.set_page_apps, R.drawable.ic_add, listOf(Color(0xFF7BE07F), Color(0xFF2DAA4F))),
    Widgets(R.string.set_page_widgets, R.drawable.ic_faces, listOf(Color(0xFFC39BFF), Color(0xFF7A4DF0))),
    Wallpaper(R.string.set_page_appearance, R.drawable.ic_wallpaper, listOf(Color(0xFF5FD4E0), Color(0xFF1F8FA8))),
    Photos(R.string.set_page_photos, R.drawable.ic_photo_library, listOf(Color(0xFFFF8FB1), Color(0xFFE5407A))),
    Screen(R.string.set_page_screen, R.drawable.ic_wb_sunny, listOf(Color(0xFF6E8BFF), Color(0xFF3A4FD8))),
    Security(R.string.set_page_security, R.drawable.ic_key, listOf(Color(0xFF6FD08C), Color(0xFF2E9E57))),
    Permissions(R.string.set_page_permissions, R.drawable.ic_lock, listOf(Color(0xFFFFA25C), Color(0xFFF0532B))),
    System(R.string.set_page_system, R.drawable.ic_settings, listOf(Color(0xFFA7ADB8), Color(0xFF636A76))),
    Developer(R.string.set_page_developer, R.drawable.ic_science, listOf(Color(0xFF5E6470), Color(0xFF2E323A))),
}

/**
 * Gliederung der Seitenleiste: erst die Konten und Dienste, mit denen HeimDash spricht, dann wer im
 * Haushalt lebt und wie man mit dem Tablet spricht, dann der Startbildschirm, dann das Gerät selbst und ganz unten
 * die Werkzeuge für Entwickler.
 */
private val SettingsGroups = listOf(
    R.string.set_group_accounts to listOf(SettingsPage.HomeAssistant, SettingsPage.Music, SettingsPage.Assistant, SettingsPage.Calendar, SettingsPage.Weather, SettingsPage.Parcels),
    R.string.set_group_household to listOf(SettingsPage.People, SettingsPage.Voice),
    R.string.set_group_home to listOf(SettingsPage.Apps, SettingsPage.Widgets, SettingsPage.Wallpaper, SettingsPage.Photos),
    R.string.set_group_device to listOf(SettingsPage.Screen, SettingsPage.Security, SettingsPage.Permissions, SettingsPage.System),
    R.string.set_group_development to listOf(SettingsPage.Developer),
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
    // Testlabor des Sprachassistenten (Bereich Entwickler) als ganze Seite, ohne Seitenleiste.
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
        SettingsDialogLayer {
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
                            contentPadding = PaddingValues(start = contentStart, top = SettingsHeader, end = contentEnd, bottom = SettingsBottom),
                        )
                    } else {
                        val scroll = rememberScrollState()
                        Column(
                            Modifier
                                .fillMaxSize()
                                .headerGlass { scroll.value }
                                .verticalScroll(scroll)
                                .padding(start = contentStart, top = SettingsHeader, end = contentEnd, bottom = SettingsBottom),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            when (selected) {
                                SettingsPage.HomeAssistant -> {
                                    Section(null) { HomeAssistantConnect() }
                                    if (HomeAssistant.configured) AccessSettingsRow(onClick = { accessOpen = true })
                                    if (HomeAssistant.configured) ShoppingListSettings()
                                    TabletCameraSettings()
                                }
                                SettingsPage.Weather -> WeatherSettings()
                                SettingsPage.Parcels -> ParcelSettingsPage()
                                SettingsPage.Calendar -> CalendarSettings()
                                SettingsPage.Music -> MusicSettings()
                                SettingsPage.Voice -> VoiceSettings(home, assistant, wake)
                                SettingsPage.Assistant -> AssistantSettings()
                                SettingsPage.People -> PeopleSettings(wake)
                                SettingsPage.Apps -> AppSettings(nativeApps, onAddApps)
                                SettingsPage.Widgets -> WidgetSettings(widgets, onAddApps)
                                SettingsPage.Wallpaper -> WallpaperSettings()
                                SettingsPage.Photos -> PhotoDropSettings()
                                SettingsPage.Screen -> ScreenSettings()
                                SettingsPage.Security -> SecuritySettings()
                                SettingsPage.Permissions -> PermissionSettings(onOpenSetup)
                                SettingsPage.System -> SystemSettings(nativeApps)
                                SettingsPage.Developer -> DeveloperSettings(onOpenBench = { benchOpen = true })
                            }
                        }
                    }
                    // Zurück nur, wo die Ebene darüber nicht links zu sehen ist: Auf breiten Bildschirmen führt
                    // die Kategorie links zur Übersicht zurück, schmal gibt es die Liste nur über den Pfeil.
                    ColumnHeader(
                        title = if (showAccess) tr(R.string.set_shared_devices) else tr(selected.titleRes),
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
}

/** Höhe des Kopfbereichs mit Schließen-Knopf und Uhrzeit; der Inhalt beginnt darunter und scrollt dahinter. */
private val SettingsHeader = 84.dp

/** Platz unter dem letzten Eintrag, damit der Griff unten (App schließen) nichts verdeckt. */
private val SettingsBottom = 96.dp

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
            Box(Modifier.size(48.dp).clip(CircleShape).pressable(pressedScale = 0.9f, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_chevron_left), tr(R.string.set_back), tint = SetupBlue, modifier = Modifier.size(30.dp))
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
    // Ganz verdeckt bis unter Titel und Schließen-Knopf (Kopf + 20 dp − Verlauf), darunter weich auslaufend.
    val top = with(density) { (SettingsHeader + 20.dp).toPx() }
    val ramp = with(density) { 24.dp.toPx() }
    return softEdges(top = { top }, fade = 40.dp, bottom = 28.dp, strength = { scrolled() / ramp })
}

@Composable
private fun SettingsSidebar(selected: SettingsPage?, onSelect: (SettingsPage) -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().headerGlass { scroll.value }.verticalScroll(scroll).padding(start = 32.dp, top = SettingsHeader, end = 20.dp, bottom = SettingsBottom),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            val context = LocalContext.current
            SettingsGroups.forEach { (titleRes, all) ->
                val title = tr(titleRes)
                // Nur als Satellit gibt es keinen eigenen Assistenten und damit keine KI-Anbieter.
                val group = if (HaSatellite.enabled) all - SettingsPage.Assistant else all
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
                    InsetGroup {
                        group.forEachIndexed { i, page ->
                            if (i > 0) GroupDivider(inset = 68.dp)
                            val active = page == selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (active) Tint.Blue else Color.Transparent)
                                    .pressable(pressedScale = 0.98f, onClick = { onSelect(page) })
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconTile(page.icon, page.colors, 38.dp, tint = page.tint)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(tr(page.titleRes), fontSize = 18.sp, fontWeight = FontWeight.Medium)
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
        ColumnHeader(tr(R.string.set_title), onBack = null, Modifier.padding(start = HeaderAfterClose, end = 20.dp))
    }
}

private fun sidebarStatus(page: SettingsPage, context: Context): String? = when (page) {
    SettingsPage.HomeAssistant -> if (HomeAssistant.configured) HomeAssistant.status.label else tr(R.string.cmn_not_connected)
    SettingsPage.Weather -> if (WeatherService.isDemo) tr(R.string.cmn_demo_data) else WeatherService.provider?.label
    SettingsPage.Calendar -> if (Calendars.live) tr(R.string.set_n_calendars, Calendars.sources.size) else tr(R.string.cmn_demo_data)
    SettingsPage.System -> if (AppUpdate.state is UpdateState.Available) tr(R.string.set_update_available) else null
    SettingsPage.Music -> MusicServices.connected.joinToString(" · ") { it.label }.ifEmpty { tr(R.string.cmn_not_connected) }
    SettingsPage.Voice -> de.heimdash.assistant.VoicePrefs.mode(context).label
    SettingsPage.Assistant -> when {
        !AiPrefs.hasKey(context) -> tr(R.string.cmn_not_connected)
        AiPrefs.model(context).isLocal -> "Ollama · " + if (AiPrefs.enabled(context)) AiPrefs.ollamaModel(context).orEmpty() else tr(R.string.cmn_off)
        !AiPrefs.enabled(context) -> tr(R.string.set_claude_off)
        else -> tr(R.string.set_claude_model, AiPrefs.model(context).label)
    }
    SettingsPage.Photos -> if (PhotoDrop.enabled) tr(R.string.set_reception_on) else null
    SettingsPage.Security -> if (de.heimdash.data.LockPin.isSet) tr(R.string.set_pin_for_locks) else tr(R.string.set_confirm_no_pin)
    SettingsPage.Wallpaper -> de.heimdash.ui.components.WallpaperChoice.appearance.label
    SettingsPage.Screen -> if (Kiosk.available) (if (Kiosk.enabled) tr(R.string.set_kiosk_on) else tr(R.string.set_kiosk_off)) else null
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
    RowSection(tr(R.string.set_services)) {
        MusicService.entries.forEachIndexed { i, service ->
            if (i > 0) GroupDivider(inset = 88.dp)
            // Music Assistant verbindet sich über Home Assistant: kein Anmelden und Abmelden auf dem Tablet.
            if (service == MusicService.MusicAssistant) MusicServiceRow(service, onConnect = { massHelp = true }) {
                if (!service.connected) PillButton(null, tr(R.string.set_how_to), onClick = { massHelp = true })
            }
            else MusicServiceRow(service, onConnect = { if (!service.connected) connecting = service }) {
                if (service.connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(null, tr(R.string.set_sign_in_again), onClick = { connecting = service })
                        PillButton(R.drawable.ic_logout, tr(R.string.set_sign_out), onClick = { signOut = service }, destructive = true)
                    }
                } else {
                    PillButton(null, tr(R.string.set_connect), onClick = { connecting = service }, highlighted = true)
                }
            }
        }
        GroupDivider(inset = 88.dp)
        AppleMusicRow()
    }
    if (MusicServices.connected.size > 1) {
        RowSection(tr(R.string.set_default)) {
            val services = MusicService.entries
            PickerRow(tr(R.string.set_music_plays_on), services.map { it.label }, services.indexOf(MusicServices.preferred), onSelect = { MusicServices.select(services[it]) }, icon = Sym.Music)
        }
    }
    RowSection(tr(R.string.set_spotify_dev_app), footnote = "Redirect URI: ${SpotifyAuth.REDIRECT_URI}") {
        ValueRow("Client ID", Spotify.clientId.takeIf { it.isNotBlank() }?.let { it.take(6) + "…" + it.takeLast(4) } ?: tr(R.string.set_missing), icon = Sym.Spotify) {
            PillButton(null, if (Spotify.clientId.isBlank()) tr(R.string.set_enter) else tr(R.string.set_change), onClick = { editClientId = true; connecting = MusicService.Spotify })
        }
    }
    SettingsDialog(massHelp, "Music Assistant", onConfirm = { massHelp = false }, onDismiss = { massHelp = false }, text = MUSIC_ASSISTANT_SETUP, dismissLabel = null)
    val leaving = signOut
    SettingsDialog(
        visible = leaving != null,
        title = tr(R.string.set_sign_out_of, leaving?.label),
        text = tr(R.string.set_account_deleted),
        confirmLabel = tr(R.string.set_sign_out),
        destructive = true,
        onConfirm = {
            if (leaving == MusicService.YouTubeMusic) DirectMusic.logout() else Spotify.logout()
            signOut = null
        },
        onDismiss = { signOut = null },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppSettings(nativeApps: NativeApps, onAddApps: () -> Unit) {
    RowSection(tr(R.string.set_on_home)) {
        if (nativeApps.pinned.isEmpty()) {
            EmptyRow(tr(R.string.set_no_android_apps))
        } else {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                nativeApps.pinned.forEach { app -> PinnedApp(app, onRemove = { nativeApps.toggle(app) }) }
            }
        }
        RowDivider()
        ActionRow(tr(R.string.set_add_apps), icon = Sym.Apps, onClick = onAddApps)
        RowDivider()
        LinkRow("Play Store", icon = Sym.Store, onClick = nativeApps::openStore)
    }
    RowSection(
        tr(R.string.set_open),
        footnote = tr(R.string.set_open_fullscreen_note),
    ) {
        SegmentedRow(
            tr(R.string.set_open_android_apps),
            LaunchMode.entries.map { it.label },
            nativeApps.launchMode.ordinal,
            onSelect = { nativeApps.updateLaunchMode(LaunchMode.entries[it]) },
            icon = Sym.Window,
        )
    }
}

@Composable
private fun WidgetSettings(widgets: HostedWidgets, onAddApps: () -> Unit) {
    RowSection("Widgets", footnote = if (widgets.ids.isEmpty()) tr(R.string.set_widgets_example) else null) {
        widgets.ids.forEach { id ->
            DetailRow(widgets.label(id), widgets.appLabel(id), leading = { RowIconTile(Sym.Widgets) }) {
                PillButton(null, tr(R.string.set_remove), onClick = { widgets.remove(id) })
            }
            RowDivider()
        }
        ActionRow(tr(R.string.set_add_widget), icon = Sym.Add, onClick = onAddApps)
    }
}

/** Systemfreigaben mit Stand und direktem Knopf, dazu der Weg zurück in die Einrichtung. */
@Composable
private fun PermissionSettings(onOpenSetup: () -> Unit) {
    val steps = rememberPermissionSteps()
    RowSection(tr(R.string.set_permissions_section)) {
        steps.forEachIndexed { i, step ->
            if (i > 0) RowDivider()
            // Symbol in Zeilengröße, damit die Seite wie alle anderen aussieht.
            DetailRow(step.title, step.description, leading = { IconTile(step.icon, step.colors, 32.dp) }) {
                if (step.done) CheckBadge(size = 26.dp) else PillButton(null, tr(R.string.set_allow), onClick = step.action, highlighted = true)
            }
        }
    }
    RowSection(null) {
        LinkRow(tr(R.string.set_restart_setup), icon = Sym.Restart, onClick = onOpenSetup)
    }
}

@Composable
private fun SystemSettings(nativeApps: NativeApps) {
    val activity = LocalActivity.current
    UpdateSettings()
    LanguageSettings()
    RowSection("Android") {
        LinkRow(tr(R.string.set_switch_android), subtitle = tr(R.string.set_android_launcher), icon = Sym.ExitToAndroid) {
            activity?.let(Kiosk::suspend)
            nativeApps.exitToAndroid()
        }
        RowDivider()
        LinkRow(tr(R.string.set_android_settings), subtitle = tr(R.string.set_android_settings_sub), icon = Sym.AndroidSettings, onClick = nativeApps::openAndroidSettings)
        RowDivider()
        LinkRow(tr(R.string.set_default_launcher), subtitle = tr(R.string.set_default_launcher_sub), icon = Sym.Home, onClick = nativeApps::openHomeSettings)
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
                    Text(if (showWidgets) tr(R.string.set_add_widget) else tr(R.string.set_add_apps), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (showWidgets) tr(R.string.set_widgets_use_login) else tr(R.string.set_apps_in_grid),
                        fontSize = 16.sp, color = HdColors.TextSecondary,
                    )
                }
                Segmented(listOf("Apps", "Widgets"), if (showWidgets) 1 else 0, onSelect = { showWidgets = it == 1 })
                Spacer(Modifier.width(14.dp))
                PillButton(null, tr(R.string.cmn_done), onDone, highlighted = true)
            }
            Spacer(Modifier.height(18.dp))
            if (showWidgets) {
                LaunchedEffect(Unit) { widgets.refreshProviders() }
                if (widgets.providers.isEmpty()) {
                    Text(tr(R.string.set_loading_widgets), fontSize = 17.sp, color = HdColors.TextSecondary)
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
                    Text(tr(R.string.set_loading_apps), fontSize = 17.sp, color = HdColors.TextSecondary)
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
internal fun rememberWidgetAdder(widgets: HostedWidgets, onAdded: () -> Unit): (WidgetProvider) -> Unit {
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
                    Icon(painterResource(R.drawable.ic_check), contentDescription = tr(R.string.set_added), tint = Color.White, modifier = Modifier.size(20.dp))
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
                Icon(painterResource(R.drawable.ic_close), contentDescription = tr(R.string.set_remove_app, app.label), tint = Color.White, modifier = Modifier.size(16.dp))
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
    RowSection(tr(R.string.set_software_update), footnote = (state as? UpdateState.Available)?.release?.notes?.trim()?.takeIf { it.isNotBlank() }) {
        val status = when (state) {
            is UpdateState.Available -> tr(R.string.set_version_available, state.release.version)
            is UpdateState.Downloading -> tr(R.string.onb_loading_pct, (state.progress * 100).toInt())
            UpdateState.Installing -> tr(R.string.set_installing)
            UpdateState.Checking -> tr(R.string.ai_searching)
            UpdateState.UpToDate -> tr(R.string.set_up_to_date)
            is UpdateState.Failed -> state.message
            UpdateState.Idle -> null
        }
        ValueRow(tr(R.string.set_version, AppUpdate.currentVersion), status, error = state is UpdateState.Failed, icon = Sym.Update) {
            when (state) {
                // Fehlt noch die Freigabe, führt der erste Tipp in die Android-Einstellung, der zweite installiert.
                is UpdateState.Available -> PillButton(null, tr(R.string.set_install), highlighted = true, onClick = {
                    if (AppUpdate.canInstall()) AppUpdate.install(state.release) else AppUpdate.openInstallPermission(context)
                })
                is UpdateState.Downloading, UpdateState.Installing, UpdateState.Checking -> Unit
                else -> PillButton(null, tr(R.string.set_check), onClick = { AppUpdate.check() })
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
    RowSection(tr(R.string.set_devices), footnote = tr(R.string.set_devices_note)) {
        LinkRow(tr(R.string.set_shared_devices), value = summary, icon = Sym.Devices, onClick = onClick)
    }
}

@Composable
internal fun PillButton(@DrawableRes icon: Int?, label: String, onClick: () -> Unit, highlighted: Boolean = false, destructive: Boolean = false) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (highlighted) HdColors.TileOn else Color.White.copy(alpha = 0.16f))
            .pressable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = when {
            highlighted -> HdColors.TextOnLight
            destructive -> HdColors.SystemRed
            else -> Color.White
        }
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Sprache der App: Automatisch, Deutsch oder English. Ein Wechsel baut die Oberfläche neu auf (siehe [AppLanguage]). */
@Composable
private fun LanguageSettings() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var choice by remember { mutableStateOf(AppLanguage.choice(context)) }
    RowSection(tr(R.string.set_language_title), footnote = tr(R.string.set_language_footnote)) {
        SegmentedRow(
            tr(R.string.set_language),
            listOf(tr(R.string.set_language_auto), tr(R.string.set_language_de), tr(R.string.set_language_en)),
            choice.ordinal,
            onSelect = {
                val next = AppLanguage.Choice.entries[it]
                if (next != choice) {
                    choice = next
                    AppLanguage.setChoice(context, next)
                    activity?.recreate()
                }
            },
        )
    }
}
