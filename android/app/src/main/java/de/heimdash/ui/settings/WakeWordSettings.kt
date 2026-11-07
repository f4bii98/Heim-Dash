package de.heimdash.ui.settings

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.produceState
import de.heimdash.assistant.wake.MicroWakeWord
import de.heimdash.assistant.wake.WakeEngine
import de.heimdash.assistant.wake.WakeSensitivity
import de.heimdash.data.AssistPipeline
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.assistant.wake.WakeWord
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** Wakeword: Schalter, bei Bedarf Modellstatus; eingeschaltet Wort, Empfindlichkeit und Test mit Pegelanzeige. */
@Composable
internal fun WakeWordSettings(wake: WakeWordEngine, micAllowed: Boolean, checks: Int, satellite: Boolean = false) {
    val scope = rememberCoroutineScope()
    val settings = wake.settings
    var downloading by remember { mutableStateOf<Float?>(null) }
    var failed by remember { mutableStateOf(false) }
    // Nach einem Download oder einer Rückkehr neu prüfen, ob die Dateien da sind.
    var stored by remember { mutableStateOf(0) }
    // „local“: openWakeWord mit Download; microWakeWord bringt seine Modelle in der APK mit.
    val local = settings.engine == WakeEngine.Tablet
    val micro = settings.engine == WakeEngine.Micro
    val ready = !local || remember(settings.word, stored, checks) { wake.store.isReady(settings.word) }
    // Der Test endet, wenn man die Seite verlässt; die Pegelanzeige gibt es nur hier.
    DisposableEffect(wake) { onDispose { wake.test(false) } }
    LaunchedEffect(checks) { wake.refresh() }

    fun download(then: () -> Unit = {}) {
        if (downloading != null) return
        failed = false
        downloading = 0f
        scope.launch {
            try {
                wake.store.download(wake.settings.word) { downloading = it }
                stored++
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            } finally {
                downloading = null
            }
        }
    }

    val on = settings.enabled && micAllowed
    val progress = downloading
    RowSection(
        "Wakeword",
        footnote = when {
            satellite && !on -> "Ausgeschaltet ist der Satellit stumm, wie ein ReSpeaker mit Stummschalter."
            satellite -> "Das Tablet erkennt das Wort selbst. Erst danach geht Audio an Home Assistant. Das Wort lässt sich auch in Home Assistant beim Gerät umstellen."
            !on -> null
            micro -> "Das Tablet hört selbst zu, nichts verlässt das Gerät. Am zuverlässigsten ist „Okay Nabu“. Läuft der Fernseher, hilft „Streng“."
            local -> "Das Tablet hört selbst zu, nichts verlässt das Gerät. Läuft der Fernseher, hilft „Streng“."
            else -> "Das Mikrofon-Audio geht laufend an Home Assistant im Heimnetz. Die Pipeline braucht dafür eine Wakeword-Erkennung."
        },
    ) {
        ToggleRow(
            "Auf Wakeword hören", on,
            onChange = { enable ->
                if (enable && !micAllowed) return@ToggleRow
                // Sofort umschalten; Laden und Vorbereiten laufen im Hintergrund und zeigen sich am Schalter.
                if (!enable) wake.test(false)
                wake.update(settings.copy(enabled = enable))
                if (enable && !ready && local) download { wake.refresh() }
            },
            value = if (!micAllowed) "Braucht das Mikrofon" else wakeStatus(wake),
            error = !micAllowed,
            icon = Sym.WakeOn,
        )
        // Modellstatus nur, solange etwas zu tun ist: Laden, Fortschritt oder Fehler.
        if (local && (progress != null || (on && !ready) || (failed && !ready))) {
            RowDivider()
            val (status, error) = when {
                progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to false
                failed -> "Laden fehlgeschlagen" to true
                else -> "Fehlt (${megabytes(wake.store.missingBytes(settings.word))})" to true
            }
            ValueRow("Modell", status, error, icon = Sym.Download) {
                if (progress == null) PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = {
                    download { wake.refresh() }
                })
            }
        }
        if (on) {
            // Erst das Wort, dann wo zugehört wird. Auf dem Tablet hört microWakeWord zu (in der APK, kein Download);
            // openWakeWord bleibt nur für bestehende Einstellungen und wird beim nächsten Wortwechsel abgelöst.
            val ha = settings.engine == WakeEngine.HomeAssistant
            RowDivider()
            if (ha) {
                ValueRow("Wakeword", "Wie in Home Assistant eingestellt", icon = Sym.WakeWord)
            } else {
                val words = MicroWakeWord.entries
                val current = if (micro) settings.microWord else words.firstOrNull { it.label == settings.word.label } ?: settings.microWord
                PickerRow("Wakeword", words.map { it.label }, words.indexOf(current), onSelect = { i ->
                    if (!micro || words[i] != settings.microWord) wake.update(settings.copy(engine = WakeEngine.Micro, microWord = words[i]))
                }, icon = Sym.WakeWord)
            }
            if (!satellite) RowDivider()
            if (!satellite) PickerRow("Hört zu auf", listOf("Tablet", "Home Assistant"), if (ha) 1 else 0, onSelect = { i ->
                val engine = if (i == 1) WakeEngine.HomeAssistant else WakeEngine.Micro
                if (engine != settings.engine && !(i == 0 && !ha)) wake.update(settings.copy(engine = engine))
            }, optionIcons = listOf(Sym.Tablet, Sym.HomeAssistant))
            if (ha) {
                RowDivider()
                HaWakeRows(wake)
            }
        }
        if (on && (local || micro)) {
            RowDivider()
            val levels = WakeSensitivity.entries
            SegmentedRow("Empfindlichkeit", levels.map { it.label }, levels.indexOf(settings.sensitivity), onSelect = {
                wake.update(settings.copy(sensitivity = levels[it]))
            }, icon = Sym.Sensitivity)
        }
        if (on) {
            RowDivider()
            WakeTest(wake, micAllowed, onStart = { if (ready) wake.test(true) else download { wake.test(true) } })
        }
    }
}

/** Wakeword in Home Assistant: Verbindung, Pipeline mit Wakeword-Erkennung und der letzte Fehler. */
@Composable
private fun HaWakeRows(wake: WakeWordEngine) {
    val settings = wake.settings
    val connected = HomeAssistant.status == HaStatus.Connected
    val pipelines by produceState<List<AssistPipeline>?>(null, connected) {
        value = if (connected) runCatching { HomeAssistant.assistPipelines() }.getOrElse { emptyList() } else null
    }
    if (!connected) {
        ValueRow("Home Assistant", if (HomeAssistant.configured) HomeAssistant.status.label else "Nicht eingerichtet", error = true, icon = Sym.HomeAssistant)
        return
    }
    val list = pipelines
    when {
        list == null -> ValueRow("Pipeline", "Wird geladen …", icon = Sym.HomeAssistant)
        list.isEmpty() -> ValueRow("Pipeline", "Keine Assist-Pipeline gefunden", error = true, icon = Sym.HomeAssistant)
        else -> {
            val selected = list.indexOfFirst { it.id == settings.haPipeline }.takeIf { it >= 0 }
                ?: list.indexOfFirst { it.preferred }.coerceAtLeast(0)
            PickerRow(
                "Pipeline",
                list.map { it.name + if (it.preferred) " (bevorzugt)" else "" },
                selected = selected,
                onSelect = { i -> wake.update(settings.copy(haPipeline = list[i].id.takeUnless { list[i].preferred })) },
                icon = Sym.HomeAssistant,
            )
            RowDivider()
            val entity = list[selected].wakeWord
            val problem = wake.haProblem
            ValueRow(
                "Wakeword-Erkennung",
                problem ?: entity ?: "In der Pipeline nicht eingerichtet",
                error = problem != null || entity == null,
                icon = Sym.WakeWord,
            )
        }
    }
}

/** Zustand der Engine neben dem Schalter; nur bei eingeschaltetem Wakeword. */
private fun wakeStatus(wake: WakeWordEngine): String? = when {
    !wake.settings.enabled -> null
    wake.listening -> "Hört zu"
    wake.preparing -> "Wird vorbereitet …"
    else -> "Pausiert"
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
        wake.settings.engine == WakeEngine.HomeAssistant && wake.testHits == 0 && !flash && wake.listening -> "Sag dein Wakeword aus Home Assistant"
        !micAllowed -> "Mikrofon nicht erlaubt"
        flash -> "Erkannt!"
        wake.testHits > 0 -> "${wake.testHits}× erkannt"
        !wake.listening -> "Kurze Pause …"
        else -> "Sag „${wake.settings.label}“"
    }
    ActionRow(
        if (testing) "Test beenden" else "Testen", value,
        valueColor = if (flash) HdColors.TileOn else HdColors.TextSecondary,
        icon = Sym.Test,
        onClick = { if (testing) wake.test(false) else onStart() },
    )
    AnimatedVisibility(testing) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Meter("Pegel", wake.level, marker = null)
            // Die Linie ist die Schwelle der gewählten Empfindlichkeit; Home Assistant meldet keinen Wert, nur Treffer.
            when (wake.settings.engine) {
                WakeEngine.Tablet -> Meter("Erkennung", wake.score, marker = wake.settings.sensitivity.threshold)
                WakeEngine.Micro -> Meter("Erkennung", wake.score, marker = wake.settings.microWord.tuning(wake.settings.sensitivity).first)
                WakeEngine.HomeAssistant -> Unit
            }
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

internal fun megabytes(bytes: Long) = String.format(Locale.GERMANY, "%.1f MB", bytes / 1_000_000.0)
