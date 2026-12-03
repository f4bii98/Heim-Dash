package de.heimdash.ui.settings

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
        "Schlösser und Tore",
        footnote = if (set) {
            "Aufschließen und Tore öffnen nur mit PIN. Nach fünf falschen Eingaben ist die Eingabe eine Minute gesperrt. " +
                "Absperren und Schließen gehen ohne PIN, per Sprache wird nichts geöffnet."
        } else {
            "Ohne PIN fragt HeimDash vor dem Aufschließen und Öffnen von Toren nur nach. Per Sprache wird nichts geöffnet."
        },
    ) {
        val result = PinEditor.result
        if (!set) {
            ActionRow(
                "PIN festlegen", value = result, icon = Sym.Key,
                onClick = { PinEditor.start(PinEditMode.Set) },
            )
        } else {
            ValueRow("PIN", result ?: "4 Ziffern", icon = Sym.Lock)
            RowDivider()
            ActionRow("PIN ändern", icon = Sym.Key, onClick = { PinEditor.start(PinEditMode.Change) })
            RowDivider()
            ActionRow("PIN entfernen", icon = Sym.Lock, onClick = { PinEditor.start(PinEditMode.Remove) })
        }
    }
}
