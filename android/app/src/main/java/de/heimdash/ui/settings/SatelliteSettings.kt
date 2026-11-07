package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.heimdash.satellite.HaSatellite
import de.heimdash.satellite.SatelliteStatus

/**
 * Sprachsatellit für Home Assistant: ein Schalter; eingeschaltet der Verbindungsstand und die Adresse zum Hinzufügen
 * von Hand. Das Wakeword muss dafür an sein.
 */
@Composable
internal fun SatelliteSettings(wakeOn: Boolean, checks: Int) {
    val context = LocalContext.current
    val on = HaSatellite.enabled
    val address = remember(checks, on) { HaSatellite.localAddress() }
    RowSection(
        "Home Assistant Satellit",
        footnote = if (!on) {
            "Das Tablet meldet sich als ESPHome-Sprachsatellit, wie ein ReSpeaker. Nach dem Wakeword versteht und antwortet " +
                "dann Home Assistant mit der Pipeline des Satelliten, nicht HeimDash."
        } else {
            "Home Assistant findet das Tablet unter Einstellungen → Geräte & Dienste als neues ESPHome-Gerät. Sonst dort " +
                "„ESPHome“ hinzufügen mit Host ${address ?: "(IP des Tablets)"} und Port ${HaSatellite.Port}, ohne Verschlüsselung. " +
                "Das Audio geht nur nach dem Wakeword ins Heimnetz."
        },
    ) {
        ToggleRow("Als Satellit nutzen", on, { HaSatellite.setEnabled(context, it) }, icon = Sym.HomeAssistant)
        if (on) {
            RowDivider()
            val (text, error) = when {
                HaSatellite.lastProblem != null -> HaSatellite.lastProblem!! to true
                !wakeOn -> "Braucht das Wakeword" to true
                HaSatellite.status == SatelliteStatus.Connected -> "Verbunden mit ${HaSatellite.peer ?: "Home Assistant"}" to false
                HaSatellite.status == SatelliteStatus.Waiting -> "Wartet auf Home Assistant" to false
                else -> "Aus" to true
            }
            ValueRow("Status", text, error = error, icon = Sym.WakeWord) {
                if (HaSatellite.status == SatelliteStatus.Connected && wakeOn) CheckBadge(size = 24.dp)
            }
        }
    }
}
