package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.heimdash.data.LockPin
import de.heimdash.ui.home.PinEditMode
import de.heimdash.ui.home.PinEditor

/**
 * Sicherheit: PIN zum Aufschließen von Schlössern und Öffnen von Toren. Ohne PIN fragt HeimDash nur per Dialog
 * nach; per Sprache wird beides nie geöffnet. Die PIN liegt nur als gesalzener Hash verschlüsselt auf dem Tablet.
 */
@Composable
internal fun SecuritySettings() {
    val context = LocalContext.current
    remember(context) { LockPin.load(context) }
    val set = LockPin.isSet
    RowSection(
        tr(R.string.sec_locks_gates),
        footnote = if (set) {
            tr(R.string.sec_pin_note1) +
                tr(R.string.sec_pin_note2)
        } else {
            tr(R.string.sec_nopin_note)
        },
    ) {
        val result = PinEditor.result
        if (!set) {
            ActionRow(
                tr(R.string.sec_set_pin), value = result, icon = Sym.Key,
                onClick = { PinEditor.start(PinEditMode.Set) },
            )
        } else {
            ValueRow("PIN", result ?: tr(R.string.sec_4_digits), icon = Sym.Lock)
            RowDivider()
            ActionRow(tr(R.string.sec_change_pin), icon = Sym.Key, onClick = { PinEditor.start(PinEditMode.Change) })
            RowDivider()
            ActionRow(tr(R.string.sec_remove_pin), icon = Sym.Lock, onClick = { PinEditor.start(PinEditMode.Remove) })
        }
    }
}
