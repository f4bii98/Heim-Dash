package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.heimdash.assistant.wake.WakeEngine
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.HomeState
import de.heimdash.satellite.HaSatellite
import de.heimdash.satellite.SatelliteSpeaker
import de.heimdash.satellite.SatelliteStatus

/**
 * Sprachsatellit für Home Assistant. Eingeschaltet ist HeimDash nur noch Satellit: Wakeword und Herunterziehen
 * starten ein Gespräch in Home Assistant, der eigene Assistent ruht, und die Spracheinstellungen zeigen nur noch,
 * was ein ESPHome-Satellit selbst einstellt.
 */
@Composable
internal fun SatelliteSettings(wake: WakeWordEngine, home: HomeState, checks: Int) {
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
            RowDivider()
            val speakers = HaSatellite.speakers
            val options = listOf("Tablet") + speakers.map { it.name }
            PickerRow(
                "Antworten über",
                options,
                selected = speakers.indexOfFirst { it.entityId == HaSatellite.output } + 1,
                onSelect = { i -> HaSatellite.selectOutput(speakers.getOrNull(i - 1)?.entityId) },
                icon = Sym.Speaker,
            )
            if (HaSatellite.output != null) {
                RowDivider()
                val levels = listOf(0, 30, 40, 50, 60, 70)
                SegmentedRow(
                    "Lautstärke",
                    levels.map { if (it == 0) "Wie eingestellt" else "$it %" },
                    levels.indexOf(HaSatellite.volume).coerceAtLeast(0),
                    onSelect = { HaSatellite.changeVolume(levels[it]) },
                    icon = Sym.Speaker,
                )
            }
        }
    }
    if (on) SpeakerList(home)
}

/**
 * Lautsprecher aus Home Assistant, die als Ausgabe zur Wahl stehen; in HA erscheinen sie in der Auswahl „Ausgabe“.
 * Zuhören, Wakeword und Töne bleiben auf dem Tablet.
 */
@Composable
private fun SpeakerList(home: HomeState) {
    val players = home.devices.filter { it.id.startsWith("media_player.") }.sortedBy { it.name.lowercase() }
    val chosen = HaSatellite.speakers
    // Gewählte Lautsprecher, die HeimDash gerade nicht anzeigt (ausgeblendet), bleiben in der Liste.
    val rows = players.map { SatelliteSpeaker(it.name, it.id) } + chosen.filter { c -> players.none { it.id == c.entityId } }
    RowSection(
        "Lautsprecher für Antworten",
        footnote = "Die Antwort spielt dann der Lautsprecher, zuhören tut weiter das Tablet. In Home Assistant muss dafür beim Gerät " +
            "„Aktionen ausführen erlauben“ an sein; sonst antwortet das Tablet selbst. Für Sonos den Player der Sonos-Integration " +
            "nehmen, nicht den von Music Assistant, der ist langsamer.",
    ) {
        if (rows.isEmpty()) ValueRow("Lautsprecher", "Keine in Home Assistant gefunden", icon = Sym.Speaker)
        rows.forEachIndexed { i, speaker ->
            if (i > 0) RowDivider()
            val selected = chosen.any { it.entityId == speaker.entityId }
            ToggleRow(speaker.name, selected, { on ->
                HaSatellite.updateSpeakers(if (on) chosen + speaker else chosen.filter { it.entityId != speaker.entityId })
            }, value = speaker.entityId.removePrefix("media_player."))
        }
    }
}
