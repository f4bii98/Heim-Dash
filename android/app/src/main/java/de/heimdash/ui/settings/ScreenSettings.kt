package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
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
        RowSection(tr(R.string.set_kiosk), footnote = tr(R.string.set_kiosk_note)) {
            ToggleRow(tr(R.string.set_kiosk_mode), Kiosk.enabled, { Kiosk.updateEnabled(activity, it) }, icon = Sym.Kiosk)
            RowDivider()
            ActionRow(tr(R.string.set_kiosk_release), icon = Sym.Lock, onClick = { release = true })
        }
    } else {
        RowSection(tr(R.string.set_kiosk), footnote = tr(R.string.set_kiosk_adb_note)) {
            ValueRow(tr(R.string.set_kiosk_mode), tr(R.string.cmn_unavailable), icon = Sym.Kiosk)
        }
    }
    SettingsDialog(
        visible = release && activity != null,
        title = tr(R.string.set_kiosk_release_q),
        text = tr(R.string.set_kiosk_release_text),
        confirmLabel = tr(R.string.set_release),
        destructive = true,
        onConfirm = { activity?.let(Kiosk::release); release = false },
        onDismiss = { release = false },
    )
}
