package de.heimdash.ui.settings

import de.heimdash.AppLanguage

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.assistant.wake.MicroWakeWord
import de.heimdash.assistant.wake.WakeSensitivity
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Wakeword mit microWakeWord (Modelle in der APK, kein Download): Schalter, eingeschaltet Wort, Empfindlichkeit und
 * Test mit Pegelanzeige. Als Satellit erkennt das Tablet das Wort genauso selbst; Home Assistant kann es umstellen.
 */
@Composable
internal fun WakeWordSettings(wake: WakeWordEngine, micAllowed: Boolean, checks: Int, satellite: Boolean = false) {
    val settings = wake.settings
    // Der Test endet, wenn man die Seite verlässt; die Pegelanzeige gibt es nur hier.
    DisposableEffect(wake) { onDispose { wake.test(false) } }
    LaunchedEffect(checks) { wake.refresh() }

    val on = settings.enabled && micAllowed
    RowSection(
        "Wakeword",
        footnote = when {
            satellite && !on -> tr(R.string.wake_off_note)
            satellite -> tr(R.string.wake_satellite_note)
            !on -> tr(R.string.wake_without)
            else -> tr(R.string.wake_tv_note)
        },
    ) {
        ToggleRow(
            tr(R.string.wake_listen), on,
            onChange = { enable ->
                if (enable && !micAllowed) return@ToggleRow
                if (!enable) wake.test(false)
                wake.update(settings.copy(enabled = enable))
            },
            value = if (!micAllowed) tr(R.string.people_needs_mic) else wakeStatus(wake),
            error = !micAllowed,
            icon = Sym.WakeOn,
        )
        if (on) {
            RowDivider()
            val words = MicroWakeWord.entries
            PickerRow("Wakeword", words.map { it.label }, words.indexOf(settings.microWord), onSelect = { i ->
                if (words[i] != settings.microWord) wake.update(settings.copy(microWord = words[i]))
            }, icon = Sym.WakeWord)
            RowDivider()
            val levels = WakeSensitivity.entries
            SegmentedRow(tr(R.string.wake_sensitivity), levels.map { it.label }, levels.indexOf(settings.sensitivity), onSelect = {
                wake.update(settings.copy(sensitivity = levels[it]))
            }, icon = Sym.Sensitivity)
            RowDivider()
            WakeTest(wake, micAllowed, onStart = { wake.test(true) })
        }
    }
}

/** Zustand der Engine neben dem Schalter; nur bei eingeschaltetem Wakeword. */
private fun wakeStatus(wake: WakeWordEngine): String? = when {
    !wake.settings.enabled -> null
    wake.listening -> tr(R.string.wake_listening)
    wake.preparing -> tr(R.string.wake_preparing)
    else -> tr(R.string.wake_paused)
}

/** Test-Zeile; Pegel und Erkennung klappen nur während des Tests auf. Im Test öffnet sich die Sprachsteuerung nicht. */
@Composable
private fun WakeTest(wake: WakeWordEngine, micAllowed: Boolean, onStart: () -> Unit) {
    val testing = wake.testing
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(wake.lastTestHit) {
        if (wake.lastTestHit == 0L) return@LaunchedEffect
        flash = true
        delay(1_200)
        flash = false
    }
    val value = when {
        !testing -> null
        !micAllowed -> tr(R.string.wake_mic_not_allowed)
        flash -> tr(R.string.wake_detected)
        wake.testHits > 0 -> tr(R.string.wake_n_hits, wake.testHits)
        !wake.listening -> tr(R.string.wake_short_pause)
        else -> tr(R.string.wake_say, wake.settings.label)
    }
    ActionRow(
        if (testing) tr(R.string.wake_end_test) else tr(R.string.wake_test), value,
        valueColor = if (flash) HdColors.TileOn else HdColors.TextSecondary,
        icon = Sym.Test,
        onClick = { if (testing) wake.test(false) else onStart() },
    )
    AnimatedVisibility(testing) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Meter(tr(R.string.wake_level), wake.level, marker = null)
            // Die Linie ist die Schwelle der gewählten Empfindlichkeit.
            Meter(tr(R.string.people_recognition), wake.score, marker = wake.settings.microWord.tuning(wake.settings.sensitivity).first)
        }
    }
}

/** Waagrechter Balken 0..1, optional mit Schwellen-Markierung. */
@Composable
private fun Meter(label: String, value: Float, marker: Float?) {
    val shown by animateFloatAsState(value.coerceIn(0f, 1f), label = "meter")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, fontSize = 15.sp, color = HdColors.TextSecondary, modifier = Modifier.width(96.dp))
        Box(
            Modifier
                .weight(1f)
                .height(12.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(HdColors.TileOn))
            if (marker != null) {
                Box(
                    Modifier
                        .fillMaxWidth(marker)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd,
                ) { Box(Modifier.width(2.dp).fillMaxHeight().offset(x = 1.dp).background(Color.White)) }
            }
        }
    }
}

internal fun megabytes(bytes: Long) = String.format(AppLanguage.locale, "%.1f MB", bytes / 1_000_000.0)
