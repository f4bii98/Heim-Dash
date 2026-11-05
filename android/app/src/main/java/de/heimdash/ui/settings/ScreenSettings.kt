package de.heimdash.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.heimdash.data.Kiosk

/**
 * Bildschirm: alles, was das Tablet an der Wand betrifft. Hierher gehören auch Ruhezustand und
 * Helligkeit des Displays, jeweils als eigene [RowSection] über dem Kiosk-Modus.
 */
@Composable
internal fun ScreenSettings() {
    DisplaySettingsPage()
    KioskSettings()
}

/** Kiosk-Modus an/aus und die Device-Owner-Rechte wieder abgeben. */
@Composable
private fun KioskSettings() {
    val activity = LocalActivity.current
    var release by remember { mutableStateOf(false) }
    if (Kiosk.available && activity != null) {
        RowSection("Kiosk", footnote = "HeimDash bleibt im Vordergrund, Statusleiste und Navigation sind gesperrt.") {
            ToggleRow("Kiosk-Modus", Kiosk.enabled, { Kiosk.updateEnabled(activity, it) }, icon = Sym.Kiosk)
            RowDivider()
            ActionRow("Kiosk-Rechte abgeben", icon = Sym.Lock, onClick = { release = true })
        }
    } else {
        RowSection("Kiosk", footnote = "Geht nur, wenn HeimDash einmalig per ADB als Geräteinhaber eingetragen wurde.") {
            ValueRow("Kiosk-Modus", "Nicht verfügbar", icon = Sym.Kiosk)
        }
    }
    if (release && activity != null) {
        AlertDialog(
            onDismissRequest = { release = false },
            title = { Text("Kiosk-Rechte abgeben?") },
            text = { Text("HeimDash ist danach wieder eine normale App. Für den Kiosk-Modus muss es erneut per ADB eingetragen werden.") },
            confirmButton = {
                TextButton(onClick = {
                    Kiosk.release(activity)
                    release = false
                }) { Text("Abgeben") }
            },
            dismissButton = { TextButton(onClick = { release = false }) { Text("Abbrechen") } },
        )
    }
}
