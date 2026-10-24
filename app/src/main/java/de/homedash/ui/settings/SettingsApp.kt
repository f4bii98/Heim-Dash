package de.homedash.ui.settings

import android.app.Activity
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.data.HostedWidgets
import de.homedash.data.LaunchMode
import de.homedash.data.NativeApp
import de.homedash.data.NativeApps
import de.homedash.data.WidgetProvider
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.launcher.NativeAppImage
import de.homedash.ui.theme.HdColors

/** Einstellungen: Android-Apps im Raster, wie sie sich öffnen, und der Weg zurück ins normale Android. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsApp(
    nativeApps: NativeApps,
    widgets: HostedWidgets,
    onAddApps: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, top = 90.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Text("Einstellungen", fontSize = 34.sp, fontWeight = FontWeight.Bold)

            Section("Home Assistant") {
                HomeAssistantConnect()
            }

            Section("Android-Apps auf dem Startbildschirm") {
                if (nativeApps.pinned.isEmpty()) {
                    Text(
                        "Noch keine. Installiere eine App wie Spotify im Play Store und füge sie hier hinzu.",
                        fontSize = 16.sp, color = HdColors.TextSecondary,
                    )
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

            Section("Widgets anderer Apps") {
                if (widgets.ids.isEmpty()) {
                    Text(
                        "Z. B. Google Kalender, Gmail oder Spotify. Sie bleiben mit der Anmeldung ihrer App verbunden.",
                        fontSize = 16.sp, color = HdColors.TextSecondary,
                    )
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

            Section("Android-Apps öffnen als") {
                Segmented(
                    LaunchMode.entries.map { it.label },
                    nativeApps.launchMode.ordinal,
                    onSelect = { nativeApps.updateLaunchMode(LaunchMode.entries[it]) },
                )
                Text(
                    "„Neben Home-Dash“ und „Fenster“ brauchen ein Tablet mit geteiltem Bildschirm bzw. Fenstermodus, sonst öffnet die App im Vollbild. " +
                        "Zurück zu Home-Dash geht es immer über die Android-Navigation.",
                    fontSize = 15.sp, color = HdColors.TextSecondary,
                )
            }

            Section("System") {
                SettingsRow(R.drawable.ic_check, "Freigaben", "Home Assistant, Startbildschirm, Musik, Kalender und Widgets auf einen Blick", onOpenSetup)
                SettingsRow(R.drawable.ic_logout, "Zu Android wechseln", "Öffnet den normalen Android-Startbildschirm", nativeApps::exitToAndroid)
                SettingsRow(R.drawable.ic_settings, "Android-Einstellungen", "WLAN, Bluetooth, Apps und mehr", nativeApps::openAndroidSettings)
                SettingsRow(R.drawable.ic_home, "Standard-Startbildschirm", "Festlegen, ob Home-Dash beim Home-Knopf startet", nativeApps::openHomeSettings)
            }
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

/** Umschalter wie bei Apple: helle Kapsel für die gewählte Option. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val active = i == selected
            Text(
                label,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) HdColors.TextOnLight else Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (active) HdColors.TileOn else Color.Transparent)
                    .pressable(onClick = { onSelect(i) })
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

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

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary)
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Composable
private fun SettingsRow(@DrawableRes icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 15.sp, color = HdColors.TextSecondary)
        }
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
