package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import de.heimdash.data.EntityAccess
import de.heimdash.data.Parcels
import de.heimdash.data.normalizeName
import de.heimdash.data.parcelReceivers

/** Einstellungen → Pakete: für wen Sendungen erscheinen, ob Artikel zu sehen sind, Freigabe der Sensoren. */
@Composable
internal fun ParcelSettingsPage() {
    val rule = Parcels.rule
    val hidden = Parcels.hiddenSources
    if (hidden.isNotEmpty()) RowSection("Home Assistant", "Die Paket-Sensoren sind für dieses Tablet gesperrt.") {
        ChoiceRow("Paket-Sensoren freigeben", selected = false, onClick = {
            val rules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + hidden))
        })
    }
    val seen = parcelReceivers(Parcels.all)
    val names = (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName)
    RowSection("Für", "Nur Sendungen an die gewählten Personen erscheinen in Kachel, Widget, Live-Aktivität und Pakete-App.") {
        ChoiceRow("Alle", selected = rule.receivers.isEmpty(), onClick = { Parcels.update(rule.copy(receivers = emptySet())) })
        names.forEach { name ->
            RowDivider()
            val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
            ChoiceRow(name, selected = on, onClick = {
                Parcels.update(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
            })
        }
    }
    RowSection("Anzeige") {
        ToggleRow("Artikel anzeigen", rule.showContents, onChange = { Parcels.update(rule.copy(showContents = it)) })
    }
}
