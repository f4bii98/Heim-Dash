package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import de.heimdash.data.HomeState
import de.heimdash.satellite.HaSatellite
import de.heimdash.satellite.SatelliteSpeaker
import de.heimdash.satellite.SatelliteStatus

/**
 * Modus „Home-Assistant-Satellit“: Verbindung und wohin die Antworten gehen. Wakeword und Herunterziehen starten ein
 * Gespräch in Home Assistant; Pipeline, Stimme und Sprechpausen stellt man dort beim Gerät ein.
 */
@Composable
internal fun SatelliteSettings(home: HomeState, checks: Int) {
    val address = remember(checks) { HaSatellite.localAddress() }
    val connected = HaSatellite.status == SatelliteStatus.Connected
    RowSection(
        "Verbindung",
        footnote = if (connected) "Pipeline, Stimme und Sprechpausen-Erkennung stellst du in Home Assistant beim Gerät ein."
        else "Home Assistant findet das Tablet meist von selbst. Sonst dort „ESPHome“ hinzufügen mit Host " +
            "${address ?: "(IP des Tablets)"} und Port ${HaSatellite.Port}.",
    ) {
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
            val levels = listOf(0) + (10..100 step 10)
            PickerRow(
                "Lautstärke",
                levels.map { if (it == 0) "Wie eingestellt" else "$it %" },
                levels.indexOf(HaSatellite.volume).coerceAtLeast(0),
                onSelect = { HaSatellite.changeVolume(levels[it]) },
                icon = Sym.Speaker,
            )
        }
    }
    SpeakerList(home)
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
