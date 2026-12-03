package de.heimdash.ui.settings

import androidx.activity.compose.LocalActivity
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
    SettingsDialog(
        visible = release && activity != null,
        title = "Kiosk-Rechte abgeben?",
        text = "HeimDash ist danach wieder eine normale App. Für den Kiosk-Modus muss es erneut per ADB eingetragen werden.",
        confirmLabel = "Abgeben",
        destructive = true,
        onConfirm = { activity?.let(Kiosk::release); release = false },
        onDismiss = { release = false },
    )
}
