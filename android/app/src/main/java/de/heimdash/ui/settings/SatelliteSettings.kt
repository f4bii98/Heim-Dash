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
        footnote = if (connected) "Pipeline, Stimme und Raum stellst du in Home Assistant beim Gerät ein."
        else "Taucht das Tablet in Home Assistant nicht auf: „ESPHome“ hinzufügen, Host " +
            "${address ?: "(IP des Tablets)"}, Port ${HaSatellite.Port}.",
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
        // Zur Wahl stehen alle Lautsprecher aus Home Assistant; wer einen wählt, nimmt ihn damit auch in die Liste auf,
        // die Home Assistant beim Gerät unter „Ausgabe“ anbietet.
        val candidates = speakerCandidates(home)
        PickerRow(
            "Antworten über",
            listOf("Tablet") + candidates.map { it.name },
            selected = candidates.indexOfFirst { it.entityId == HaSatellite.output } + 1,
            onSelect = { i ->
                val speaker = candidates.getOrNull(i - 1)
                if (speaker != null && speakers.none { it.entityId == speaker.entityId }) {
                    HaSatellite.updateSpeakers(speakers + speaker)
                }
                HaSatellite.selectOutput(speaker?.entityId)
            },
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
    // Antworten laufen über das Tablet: dann gibt es nichts zu Lautsprechern einzustellen.
    if (HaSatellite.output != null) SpeakerList(speakerCandidates(home))
}

/** Lautsprecher aus Home Assistant; gewählte, die HeimDash gerade nicht anzeigt (ausgeblendet), bleiben dabei. */
private fun speakerCandidates(home: HomeState): List<SatelliteSpeaker> {
    val players = home.devices.filter { it.id.startsWith("media_player.") }.sortedBy { it.name.lowercase() }
    val chosen = HaSatellite.speakers
    return players.map { SatelliteSpeaker(it.name, it.id) } + chosen.filter { c -> players.none { it.id == c.entityId } }
}

/**
 * Lautsprecher, die Home Assistant beim Gerät in der Auswahl „Ausgabe“ anbietet. Zuhören, Wakeword und Töne bleiben
 * auf dem Tablet.
 */
@Composable
private fun SpeakerList(rows: List<SatelliteSpeaker>) {
    val chosen = HaSatellite.speakers
    RowSection(
        "Auch in Home Assistant wählbar",
        footnote = "Diese Lautsprecher bietet Home Assistant beim Gerät unter „Ausgabe“ an. Braucht dort „Aktionen ausführen " +
            "erlauben“. Bei Sonos den Player der Sonos-Integration nehmen, der von Music Assistant ist langsamer.",
    ) {
        rows.forEachIndexed { i, speaker ->
            if (i > 0) RowDivider()
            val selected = chosen.any { it.entityId == speaker.entityId }
            ToggleRow(speaker.name, selected, { on ->
                HaSatellite.updateSpeakers(if (on) chosen + speaker else chosen.filter { it.entityId != speaker.entityId })
            }, value = speaker.entityId.removePrefix("media_player."))
        }
    }
}
