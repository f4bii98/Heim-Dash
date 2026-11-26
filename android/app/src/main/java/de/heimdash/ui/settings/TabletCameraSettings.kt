package de.heimdash.ui.settings

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import de.heimdash.data.TabletCamera
import de.heimdash.data.TabletLens
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay

/** Front- und Rückkamera für Home Assistant freigeben (siehe [TabletCamera]). */
@Composable
internal fun TabletCameraSettings() {
    var renewing by remember { mutableStateOf(false) }
    LaunchedEffect(TabletCamera.serving) {
        while (TabletCamera.serving) {
            TabletCamera.refreshAddress()
            delay(10_000)
        }
    }

    RowSection(
        "Kameras des Tablets",
        footnote = "Home Assistant zeigt Front- und Rückkamera als Kameras, über HomeKit auch auf dem iPhone. " +
            "Die Kamera geht nur an, solange jemand hinschaut; die Gesichtserkennung pausiert so lange.",
    ) {
        ToggleRow(
            "Für Home Assistant freigeben", TabletCamera.enabled, onChange = TabletCamera::updateEnabled,
            value = when {
                !TabletCamera.enabled -> null
                TabletCamera.activeLens != null -> "${TabletCamera.activeLens?.label} an"
                TabletCamera.address != null -> TabletCamera.address
                TabletCamera.serving -> "Kein WLAN"
                else -> "Startet …"
            },
            icon = Sym.Videocam,
        )
        TabletCamera.lastAccess?.takeIf { TabletCamera.enabled }?.let {
            RowDivider()
            ValueRow("Zuletzt abgerufen", it, icon = Sym.PhotoCamera)
        }
        if (TabletCamera.enabled && TabletCamera.address != null) {
            RowDivider()
            InputRow {
                Text("Adressen für „MJPEG IP Camera“ in Home Assistant", fontSize = 15.sp, color = HdColors.TextSecondary)
                SelectionContainer {
                    androidx.compose.foundation.layout.Column {
                        TabletLens.entries.forEach { lens ->
                            Text("${lens.label}: ${TabletCamera.streamUrl(lens)}", fontSize = 14.sp)
                            Text("Standbild: ${TabletCamera.snapshotUrl(lens)}", fontSize = 14.sp, color = HdColors.TextSecondary)
                        }
                    }
                }
            }
            RowDivider()
            ActionRow("Neuen Schlüssel erzeugen", icon = Sym.Key, onClick = { renewing = true })
        }
    }

    if (renewing) {
        AlertDialog(
            onDismissRequest = { renewing = false },
            title = { Text("Neuen Schlüssel erzeugen?") },
            text = { Text("Die Kameras in Home Assistant zeigen danach nichts mehr, bis dort die neuen Adressen eingetragen sind.") },
            confirmButton = {
                TextButton(onClick = {
                    TabletCamera.renewKey()
                    renewing = false
                }) { Text("Erzeugen") }
            },
            dismissButton = { TextButton(onClick = { renewing = false }) { Text("Abbrechen") } },
        )
    }
}
