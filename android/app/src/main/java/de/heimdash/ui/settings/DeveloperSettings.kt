package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.heimdash.data.DevLog
import de.heimdash.data.LiveActivities
import de.heimdash.data.OccasionMode
import de.heimdash.data.Seasonal
import de.heimdash.data.SeasonalOccasion
import java.time.LocalDate

/**
 * Entwickler: Werkzeuge zum Ausprobieren und Fehlersuchen, gesammelt an einer Stelle statt verstreut zwischen den
 * Einstellungen für den Alltag. Testlabor des Sprachassistenten, Vorschau der Live-Aktivitäten ohne Home Assistant,
 * Weihnachtsbesuch auf Knopfdruck und Logs im WLAN.
 */
@Composable
internal fun DeveloperSettings(onOpenBench: () -> Unit) {
    val context = LocalContext.current
    remember(context) {
        LiveActivities.load(context.applicationContext)
        Seasonal.load(context.applicationContext)
    }

    RowSection("Sprachassistent", footnote = "Erkennung, KI und Stimme einzeln ausprobieren und messen.") {
        LinkRow("Testlabor", value = "Erkennung, KI und Stimme", icon = Sym.Lab, onClick = onOpenBench)
    }

    val live = LiveActivities.settings
    RowSection("Live-Aktivitäten", footnote = "Zeigt Beispiel-Aktivitäten in der Lasche, auch ohne Home Assistant.") {
        ToggleRow(
            "Vorschau ohne Home Assistant", live.preview, { LiveActivities.update(context, live.copy(preview = it)) },
            value = "Live-Aktivitäten sind aus".takeIf { !live.enabled },
            icon = Sym.LivePreview,
        )
    }

    val seasonal = Seasonal.settings
    val christmasOn = seasonal.enabled && seasonal.mode(SeasonalOccasion.Christmas) != OccasionMode.Off
    val inSeason = SeasonalOccasion.Christmas.inSeason(LocalDate.now())
    RowSection("Weihnachten") {
        ActionRow(
            "Besuch jetzt vorführen",
            value = when {
                !christmasOn -> "Weihnachten ist aus"
                seasonal.mode(SeasonalOccasion.Christmas) == OccasionMode.Season && !inSeason -> "Erst ab dem 1. Advent"
                else -> null
            },
            icon = Sym.Visitors,
            onClick = { Seasonal.demo() },
        )
    }

    DevLogSettings()
}

/** Logs im Heimnetz abrufbar machen, etwa mit scripts/tablet-logs.sh vom Mac aus. */
@Composable
private fun DevLogSettings() {
    var cleared by remember { mutableIntStateOf(0) }
    val stored = remember(cleared, DevLog.serving) { DevLog.storedBytes() }
    val crashes = remember(cleared, DevLog.serving) { DevLog.crashCount() }
    RowSection(
        "Logs",
        footnote = "Höchstens etwa 12 MB. Freigegeben kann jedes Gerät im WLAN sie abrufen.",
    ) {
        ToggleRow(
            "Logs im WLAN freigeben", DevLog.shareEnabled, onChange = DevLog::setShare,
            value = when {
                !DevLog.shareEnabled -> null
                DevLog.address != null -> "http://${DevLog.address}"
                DevLog.serving -> "Port ${DevLog.Port}"
                else -> "Startet …"
            },
            icon = Sym.Logs,
        )
        RowDivider()
        ValueRow("Gespeichert", megabytes(stored) + if (crashes > 0) " · $crashes Absturz" + (if (crashes > 1) "e" else "") else "", icon = Sym.Storage) {
            PillButton(null, "Löschen", onClick = {
                DevLog.clear()
                cleared++
            }, destructive = true)
        }
    }
}
