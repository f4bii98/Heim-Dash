package de.heimdash.ui.settings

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.assistant.wake.WakeSensitivity
import de.heimdash.assistant.wake.WakeWord
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** Wakeword: an/aus, Wort, Empfindlichkeit, Modelle laden und ein Test mit Pegel- und Erkennungsanzeige. */
@Composable
internal fun WakeWordSettings(wake: WakeWordEngine, micAllowed: Boolean, checks: Int) {
    val scope = rememberCoroutineScope()
    val settings = wake.settings
    var downloading by remember { mutableStateOf<Float?>(null) }
    var failed by remember { mutableStateOf(false) }
    // Nach einem Download oder einer Rückkehr neu prüfen, ob die Dateien da sind.
    var stored by remember { mutableStateOf(0) }
    val ready = remember(settings.word, stored, checks) { wake.store.isReady(settings.word) }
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

    Section("Wakeword") {
        Text(
            "Startet die Sprachsteuerung ohne Berühren, solange HeimDash zu sehen ist, auch abgedunkelt. " +
                "Erkannt wird auf dem Tablet; bis zum Wakeword geht kein Ton ins Internet.",
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        val on = settings.enabled && micAllowed
        Segmented(listOf("Aus", "An"), if (on) 1 else 0, onSelect = { index ->
            val enable = index == 1
            if (enable && !micAllowed) return@Segmented
            // Sofort umschalten; Laden und Vorbereiten laufen im Hintergrund und zeigen sich darunter.
            wake.update(settings.copy(enabled = enable))
            if (enable && !ready) download { wake.refresh() }
        })
        if (!micAllowed) {
            Text("Braucht das Mikrofon. Erlaube es oben unter „Mikrofon“.", fontSize = 15.sp, color = HdColors.Accent)
        } else if (on) {
            val (text, ok) = when {
                downloading != null -> "Modell wird geladen …" to null
                failed -> "Modell fehlt, unten erneut laden" to false
                wake.listening -> "Hört zu" to true
                wake.preparing -> "Wird vorbereitet …" to null
                else -> "Pausiert, solange die Sprachsteuerung läuft" to null
            }
            Text(text, fontSize = 15.sp, color = if (ok == false) HdColors.Accent else HdColors.TextSecondary)
        }
    }

    Section("Wort") {
        InsetGroup {
            WakeWord.entries.forEachIndexed { i, word ->
                if (i > 0) GroupDivider()
                ChoiceRow(
                    "„${word.label}“", if (word == WakeWord.HeyJarvis) "Standard" else "",
                    selected = word == settings.word,
                    onClick = {
                        if (word != settings.word) {
                            wake.update(settings.copy(word = word))
                            // Eingeschaltet, aber das neue Wort fehlt noch: gleich laden.
                            if (settings.enabled && !wake.store.isReady(word)) download { wake.refresh() }
                        }
                    },
                )
            }
        }
        val progress = downloading
        val (status, ok) = when {
            progress != null -> "Wird geladen … ${(progress * 100).toInt()} %" to null
            ready -> "Auf dem Tablet" to true
            failed -> "Laden fehlgeschlagen" to false
            else -> "Noch nicht geladen (${megabytes(wake.store.missingBytes(settings.word))})" to false
        }
        StatusRow("Modell", status, ok) {
            PillButton(null, if (failed) "Erneut laden" else "Laden", highlighted = true, onClick = {
                download { wake.refresh() }
            })
        }
        Text(
            "Die Modelle stammen von openWakeWord und werden einmalig von GitHub geladen. Sie sind nur für private, " +
                "nicht kommerzielle Nutzung freigegeben (CC BY-NC-SA 4.0). Die Wörter sind englisch trainiert.",
            fontSize = 13.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Empfindlichkeit") {
        val levels = WakeSensitivity.entries
        Segmented(levels.map { it.label }, levels.indexOf(settings.sensitivity), onSelect = {
            wake.update(settings.copy(sensitivity = levels[it]))
        })
        Text(
            when (settings.sensitivity) {
                WakeSensitivity.Reserved -> "Reagiert seltener aus Versehen, das Wort muss deutlich kommen."
                WakeSensitivity.Normal -> "Ausgewogen für normale Entfernung im Raum."
                WakeSensitivity.Sensitive -> "Reagiert auch leise und aus der Ferne, dafür öfter aus Versehen."
            },
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
    }

    Section("Testen") {
        val testing = wake.testing
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PillButton(null, if (testing) "Test beenden" else "Test starten", highlighted = !testing, onClick = {
                when {
                    testing -> wake.test(false)
                    ready -> wake.test(true)
                    else -> download { wake.test(true) }
                }
            })
            if (testing) {
                val text = when {
                    !micAllowed -> "Mikrofon nicht erlaubt"
                    !wake.listening -> "Kurze Pause …"
                    else -> "Sag jetzt „${settings.word.label}“"
                }
                Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
        }
        if (testing) {
            Meter("Pegel", wake.level, marker = null)
            Meter("Erkennung", wake.score, marker = settings.sensitivity.threshold)
            var flash by remember { mutableStateOf(false) }
            LaunchedEffect(wake.lastTestHit) {
                if (wake.lastTestHit == 0L) return@LaunchedEffect
                flash = true
                delay(1_200)
                flash = false
            }
            Text(
                when {
                    flash -> "Erkannt!"
                    wake.testHits > 0 -> "${wake.testHits}× erkannt"
                    else -> "Noch nicht erkannt"
                },
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = if (flash) HdColors.TileOn else HdColors.TextSecondary,
            )
            Text(
                "Die Linie zeigt die Schwelle der gewählten Empfindlichkeit. Im Test öffnet sich die Sprachsteuerung nicht.",
                fontSize = 13.sp, color = HdColors.TextSecondary,
            )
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

private fun megabytes(bytes: Long) = String.format(Locale.GERMANY, "%.1f MB", bytes / 1_000_000.0)
