package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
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

    RowSection(tr(R.string.dev_voice_assistant), footnote = tr(R.string.dev_voice_note)) {
        LinkRow(tr(R.string.dev_lab), value = tr(R.string.dev_lab_sub), icon = Sym.Lab, onClick = onOpenBench)
    }

    val live = LiveActivities.settings
    RowSection(tr(R.string.set_live_activities), footnote = tr(R.string.dev_live_note)) {
        ToggleRow(
            tr(R.string.dev_preview_no_ha), live.preview, { LiveActivities.update(context, live.copy(preview = it)) },
            value = tr(R.string.dev_live_off).takeIf { !live.enabled },
            icon = Sym.LivePreview,
        )
    }

    val seasonal = Seasonal.settings
    val christmasOn = seasonal.enabled && seasonal.mode(SeasonalOccasion.Christmas) != OccasionMode.Off
    val inSeason = SeasonalOccasion.Christmas.inSeason(LocalDate.now())
    RowSection(tr(R.string.set_christmas)) {
        ActionRow(
            tr(R.string.dev_show_visit),
            value = when {
                !christmasOn -> tr(R.string.dev_christmas_off)
                seasonal.mode(SeasonalOccasion.Christmas) == OccasionMode.Season && !inSeason -> tr(R.string.dev_from_advent)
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
        tr(R.string.dev_logs),
        footnote = tr(R.string.dev_logs_note),
    ) {
        ToggleRow(
            tr(R.string.dev_share_logs), DevLog.shareEnabled, onChange = DevLog::setShare,
            value = when {
                !DevLog.shareEnabled -> null
                DevLog.address != null -> "http://${DevLog.address}"
                DevLog.serving -> "Port ${DevLog.Port}"
                else -> tr(R.string.photo_starting)
            },
            icon = Sym.Logs,
        )
        RowDivider()
        ValueRow(tr(R.string.set_saved), megabytes(stored) + if (crashes > 0) tr(if (crashes > 1) R.string.dev_crash_many else R.string.dev_crash_one, crashes) else "", icon = Sym.Storage) {
            PillButton(null, tr(R.string.cmn_delete), onClick = {
                DevLog.clear()
                cleared++
            }, destructive = true)
        }
    }
}
