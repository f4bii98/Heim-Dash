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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.VoicePrefs
import de.heimdash.assistant.stt.BenchPhase
import de.heimdash.assistant.stt.BenchRun
import de.heimdash.assistant.stt.SpeechBench
import de.heimdash.assistant.stt.SpeechEngine
import de.heimdash.assistant.stt.WordMark
import de.heimdash.assistant.stt.WordScore
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.ui.theme.HdColors

private val Good = Color(0xFF4CD486)

/**
 * Erkennungstest: Satz vorlesen oder frei sprechen, per Knopf oder Wakeword, und sehen, was erkannt wurde, wie genau
 * und wie schnell. Es wird nichts verstanden oder ausgeführt.
 */
@Composable
internal fun SpeechBenchSection(assistant: AssistantCoordinator, wake: WakeWordEngine, micAllowed: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bench = remember(assistant, wake) {
        SpeechBench(assistant::listenOnly, wake, scope) {
            val speech = VoicePrefs.speech(context)
            if (speech.engine == SpeechEngine.HeimDash) speech.model.label else speech.engine.label
        }
    }
    DisposableEffect(bench) { onDispose { bench.cancel() } }
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    val options = listOf("Frei sprechen") + SpeechBench.Sentences
    val reference = SpeechBench.Sentences.getOrNull(sentence - 1)
    val wakeOn = wake.settings.enabled && micAllowed && wake.store.isReady(wake.settings.word)
    val word = wake.settings.word.label

    RowSection(
        "Erkennung testen",
        footnote = "Prüft nur die Spracherkennung, es wird nichts ausgeführt. " +
            if (wakeOn) "Mit „$word“ startest du wie im Alltag: erst das Wort, dann den Satz." else "Für den Test mit Wakeword das Wakeword unten einschalten.",
    ) {
        PickerRow("Vorlesen", options, sentence, onSelect = { sentence = it })
        if (reference != null) {
            Text(
                reference, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
            )
        }
        RowDivider()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (bench.phase == BenchPhase.Idle) {
                PillButton(null, "Jetzt sprechen", highlighted = true, onClick = { if (micAllowed) bench.start(reference) })
                if (wakeOn) PillButton(null, "Mit „$word“", onClick = { bench.startWithWake(reference) })
            } else {
                PillButton(null, if (bench.phase == BenchPhase.WaitingForWake) "Abbrechen" else "Stopp", highlighted = true, onClick = bench::stop)
            }
        }
        if (bench.phase != BenchPhase.Idle) LiveArea(bench, word)
        bench.runs.firstOrNull()?.let {
            RowDivider()
            RunResult(it, detailed = true)
        }
    }

    if (bench.runs.size > 1) {
        val scored = bench.runs.mapNotNull { it.score }
        RowSection(
            "Bisherige Tests",
            footnote = if (scored.isEmpty()) null else
                "Im Schnitt ${percent(scored.sumOf { it.accuracy.toDouble() * it.referenceWords }.toFloat() / scored.sumOf { it.referenceWords })} der Wörter richtig (${scored.size} vorgelesene Sätze).",
        ) {
            bench.runs.drop(1).forEachIndexed { i, run ->
                if (i > 0) RowDivider()
                RunResult(run, detailed = false)
            }
            RowDivider()
            ActionRow("Liste leeren", onClick = bench::clear)
        }
    }
}

/** Während des Tests: Zustand, Pegel und der laufende Text. */
@Composable
private fun LiveArea(bench: SpeechBench, word: String) {
    val level by animateFloatAsState(bench.level, label = "benchLevel")
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            when (bench.phase) {
                BenchPhase.WaitingForWake -> "Warte auf „$word“ …"
                BenchPhase.Recognizing -> "Wird erkannt …"
                else -> "Hört zu …"
            },
            fontSize = 15.sp, color = HdColors.TextSecondary,
        )
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(level.coerceIn(0f, 1f)).clip(CircleShape).background(Good))
        }
        if (bench.partial.isNotBlank()) Text(bench.partial, fontSize = 20.sp)
    }
}

/** Ein Testlauf: Erkanntes (mit markierten Fehlern, wenn vorgelesen wurde), Genauigkeit und Zeiten. */
@Composable
private fun RunResult(run: BenchRun, detailed: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val score = run.score
        when {
            run.error != null -> Text(errorText(run.error), fontSize = 18.sp, color = HdColors.Accent)
            score != null -> ScoredText(score, if (detailed) 20 else 17)
            else -> Text(run.heard.ifBlank { "–" }, fontSize = if (detailed) 20.sp else 17.sp)
        }
        Text(facts(run), fontSize = 14.sp, color = HdColors.TextSecondary)
    }
}

/** Richtige Wörter normal, falsche rot, fehlende durchgestrichen und blass. */
@Composable
private fun ScoredText(score: WordScore, size: Int) {
    Text(
        buildAnnotatedString {
            score.words.forEachIndexed { i, w ->
                if (i > 0) append(' ')
                when (w.mark) {
                    WordMark.Ok -> append(w.text)
                    WordMark.Wrong -> withStyle(SpanStyle(color = HdColors.Accent, fontWeight = FontWeight.SemiBold)) { append(w.text) }
                    WordMark.Missing -> withStyle(SpanStyle(color = HdColors.TextSecondary.copy(alpha = 0.5f), textDecoration = TextDecoration.LineThrough)) { append(w.text) }
                }
            }
        },
        fontSize = size.sp,
    )
}

private fun facts(run: BenchRun) = buildList {
    add(run.engine + if (run.viaWake) " · Wakeword" else "")
    run.score?.let { add("${percent(it.accuracy)} richtig (${it.errors} Fehler bei ${it.referenceWords} Wörtern)") }
    run.afterSpeechMs?.let { add("Ergebnis ${seconds(it)} nach Sprechende") }
    run.readyMs?.let { add("bereit nach ${seconds(it)}") }
}.joinToString(" · ")

private fun percent(value: Float) = "${(value * 100).toInt()} %"

private fun seconds(ms: Long) = if (ms < 1_000) "$ms ms" else "%.1f s".format(ms / 1_000f).replace('.', ',')

private fun errorText(error: HearingError) = when (error) {
    HearingError.NothingHeard -> "Nichts verstanden"
    HearingError.LanguageMissing -> "Modell fehlt oder lässt sich nicht laden"
    HearingError.NoPermission -> "Mikrofon nicht erlaubt"
    HearingError.Busy -> "Mikrofon belegt"
    HearingError.CloudKeyMissing -> "OpenAI-Schlüssel fehlt"
    HearingError.CloudFailed -> "Cloud-Erkennung fehlgeschlagen"
    HearingError.Other -> "Fehler bei der Erkennung"
}
