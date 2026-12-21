package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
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
    if (hidden.isNotEmpty()) RowSection("Home Assistant", tr(R.string.sparcel_sensors_blocked)) {
        ChoiceRow(tr(R.string.sparcel_share_sensors), selected = false, onClick = {
            val rules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + hidden))
        })
    }
    val seen = parcelReceivers(Parcels.all)
    val names = (seen + rule.receivers.filter { r -> seen.none { normalizeName(it) == normalizeName(r) } }).sortedBy(::normalizeName)
    RowSection(tr(R.string.sparcel_for), tr(R.string.sparcel_for_note)) {
        ChoiceRow(tr(R.string.ent_all), selected = rule.receivers.isEmpty(), onClick = { Parcels.update(rule.copy(receivers = emptySet())) })
        names.forEach { name ->
            RowDivider()
            val on = rule.receivers.any { normalizeName(it) == normalizeName(name) }
            ChoiceRow(name, selected = on, onClick = {
                Parcels.update(rule.copy(receivers = if (on) rule.receivers.filterTo(HashSet()) { normalizeName(it) != normalizeName(name) } else rule.receivers + name))
            })
        }
    }
    RowSection(tr(R.string.sparcel_display)) {
        ToggleRow(tr(R.string.sparcel_show_items), rule.showContents, onChange = { Parcels.update(rule.copy(showContents = it)) })
    }
}
