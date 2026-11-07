package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.heimdash.assistant.wake.WakeEngine
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.satellite.HaSatellite
import de.heimdash.satellite.SatelliteStatus

/**
 * Sprachsatellit für Home Assistant. Eingeschaltet ist HeimDash nur noch Satellit: Wakeword und Herunterziehen
 * starten ein Gespräch in Home Assistant, der eigene Assistent ruht, und die Spracheinstellungen zeigen nur noch,
 * was ein ESPHome-Satellit selbst einstellt.
 */
@Composable
internal fun SatelliteSettings(wake: WakeWordEngine, checks: Int) {
    val context = LocalContext.current
    val on = HaSatellite.enabled
    val address = remember(checks, on) { HaSatellite.localAddress() }
    RowSection(
        "Home Assistant Satellit",
        footnote = if (!on) {
            "Das Tablet wird zum ESPHome-Sprachsatelliten, wie ein ReSpeaker. Home Assistant versteht und antwortet dann, " +
                "HeimDashs eigener Assistent ist aus."
        } else {
            "Pipeline, Stimme und Sprechpausen-Erkennung stellst du in Home Assistant beim Gerät ein. Wird das Tablet nicht " +
                "gefunden, dort „ESPHome“ hinzufügen mit Host ${address ?: "(IP des Tablets)"} und Port ${HaSatellite.Port}."
        },
    ) {
        ToggleRow("Nur als Satellit nutzen", on, { enable ->
            HaSatellite.setEnabled(context, enable)
            // Die Wakewords des Satelliten sind die von microWakeWord; Home Assistant wählt aus ihnen.
            if (enable && wake.settings.engine != WakeEngine.Micro) wake.update(wake.settings.copy(engine = WakeEngine.Micro))
        }, icon = Sym.HomeAssistant)
        if (on) {
            RowDivider()
            val connected = HaSatellite.status == SatelliteStatus.Connected
            val (text, error) = when {
                HaSatellite.lastProblem != null -> HaSatellite.lastProblem!! to true
                connected -> "Verbunden mit ${HaSatellite.peer ?: "Home Assistant"}" to false
                HaSatellite.status == SatelliteStatus.Waiting -> "Wartet auf Home Assistant" to true
                else -> "Aus" to true
            }
            ValueRow("Status", text, error = error, icon = Sym.HomeAssistant) {
                if (connected) CheckBadge(size = 24.dp)
            }
        }
    }
}
