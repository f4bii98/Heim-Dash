package de.heimdash.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.heimdash.assistant.ai.AiAssistant
import de.heimdash.assistant.ai.AiEvent
import de.heimdash.assistant.ai.AiException
import de.heimdash.assistant.ai.AiModel
import de.heimdash.assistant.ai.AiPrefs
import de.heimdash.assistant.ai.AiRequest
import de.heimdash.assistant.ai.AiStop
import de.heimdash.assistant.ai.AiTurn
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Locale

/**
 * Assistent: KI für alles, was HeimDash nicht selbst versteht. Schlüssel eingeben, Modell wählen, Verbindung
 * testen und den geschätzten Verbrauch sehen. Der Schlüssel wird nach dem Speichern nie wieder angezeigt.
 */
@Composable
internal fun AssistantSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf(AiPrefs.model(context)) }
    var hasKey by remember(model) { mutableStateOf(AiPrefs.hasKey(context)) }
    var enabled by remember { mutableStateOf(AiPrefs.enabled(context)) }
    var test by remember { mutableStateOf<TestResult?>(null) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    // Nach einem Test hat sich der Verbrauch geändert.
    var usageVersion by remember { mutableIntStateOf(0) }

    fun runTest() {
        testJob?.cancel()
        val provider = AiPrefs.provider(context) ?: return
        test = TestResult.Running
        testJob = scope.launch {
            test = try {
                val events = withTimeout(20_000) {
                    provider.turn(AiRequest(AiAssistant.SystemPrompt, listOf(AiTurn.User("Verbindungstest aus den Einstellungen. Sag nur: Verbindung steht.")))).toList()
                }
                events.filterIsInstance<AiEvent.Finished>().firstOrNull()?.let {
                    AiPrefs.record(context, model, it.usage)
                    usageVersion++
                }
                val finished = events.lastOrNull() as? AiEvent.Finished
                if (finished?.stop == AiStop.Done) TestResult.Ok else TestResult.Problem("Unerwartete Antwort")
            } catch (e: AiException) {
                TestResult.Problem(e.kind.text)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                TestResult.Problem(AiException.Kind.Timeout.text)
            }
        }
    }

    RowSection("Modell", footnote = "Claude, OpenAI und Ollama nutzen dieselben HeimDash-Aktionen. OpenAI verwendet denselben Schlüssel wie Cloud-Erkennung und Stimme. Ollama läuft auf deinem eigenen Rechner im Heimnetz.") {
        val models = AiModel.entries
        PickerRow("Modell", models.map { it.label }, models.indexOf(model), onSelect = {
            model = models[it]
            AiPrefs.setModel(context, model)
        })
    }

    RowSection(
        "KI-Assistent",
        footnote = if (model.isLocal) "Ollama erhält den erkannten Text und freigegebene Werkzeugdaten; nichts verlässt das Heimnetz. " +
            "Das Modell muss Werkzeuge aufrufen können, etwa Qwen 3 oder Llama 3.1. Websuche gibt es dabei nicht."
        else "Der gewählte KI-Anbieter erhält den erkannten Text und freigegebene Werkzeugdaten. Cloud-Spracherkennung und Stimme werden separat unter Sprache gewählt. Abgerechnet wird über dein eigenes API-Konto.",
    ) {
        ToggleRow("Fragen an die KI", enabled && hasKey, onChange = {
            enabled = it
            AiPrefs.setEnabled(context, it)
        }, value = if (!hasKey) (if (model.isLocal) "Nicht eingerichtet" else "Schlüssel fehlt") else null)
        RowDivider()
        if (model.isLocal) {
            OllamaRows(onSaved = {
                hasKey = AiPrefs.hasKey(context)
                test = null
                if (hasKey) runTest()
            })
            if (hasKey) {
                RowDivider()
                ActionRow(
                    "Verbindung testen",
                    value = test?.label,
                    valueColor = if (test is TestResult.Problem) HdColors.Accent else HdColors.TextSecondary,
                    onClick = ::runTest,
                )
            }
        } else if (hasKey) {
            ValueRow(if (model.isOpenAi) "OpenAI-Schlüssel" else "Anthropic-Schlüssel", "Gespeichert") {
                PillButton(null, "Entfernen", onClick = {
                    if (model.isOpenAi) AiPrefs.setOpenAiKey(context, null) else AiPrefs.setKey(context, null)
                    hasKey = false
                    test = null
                })
            }
            RowDivider()
            ActionRow(
                "Verbindung testen",
                value = test?.label,
                valueColor = if (test is TestResult.Problem) HdColors.Accent else HdColors.TextSecondary,
                onClick = ::runTest,
            )
        } else {
            KeyEntry(label = if (model.isOpenAi) "OpenAI-Schlüssel" else "Anthropic-Schlüssel", prefix = if (model.isOpenAi) "sk-" else "sk-ant-", onSave = { key ->
                if (model.isOpenAi) AiPrefs.setOpenAiKey(context, key) else AiPrefs.setKey(context, key)
                hasKey = true
                runTest()
            })
        }
    }

    var web by remember { mutableStateOf(AiPrefs.webSearch(context)) }
    RowSection("Websuche", footnote = "Aktuelle Informationen mit Quellen. Suchanfragen gehen an den gewählten Anbieter; es können zusätzliche API-Kosten entstehen.") {
        ToggleRow("Im Internet nachschlagen", web, { web = it; AiPrefs.setWebSearch(context, it) })
    }

    val month = remember(usageVersion) { AiPrefs.month(context) }
    RowSection("Diesen Monat", footnote = "Geschätzt aus den gemeldeten Text-Tokens beider Anbieter. Websuche, Cloud-Erkennung und Stimme sind nicht enthalten; maßgeblich ist die Anbieterabrechnung.") {
        ValueRow("Anfragen", month.requests.toString())
        RowDivider()
        ValueRow("Kosten", String.format(Locale.GERMANY, "ca. %.2f $", month.cost))
    }
}

/**
 * Ollama im Heimnetz: Adresse eingeben, „Suchen“ fragt die installierten Modelle ab, eins auswählen. Ohne Schema
 * und Port wird `http://…:11434` ergänzt.
 */
@Composable
private fun OllamaRows(onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(AiPrefs.ollamaUrl(context).orEmpty()) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var selected by remember { mutableStateOf(AiPrefs.ollamaModel(context)) }
    var problem by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    fun normalized(): String {
        var u = url.trim().trimEnd('/')
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        if (Regex(":\\d+$").find(u.substringAfter("://")) == null) u += ":11434"
        return u
    }
    fun search() {
        if (url.isBlank()) return
        val address = normalized()
        url = address
        loading = true
        problem = null
        scope.launch {
            try {
                val found = de.heimdash.assistant.ai.OllamaProvider.models(address)
                models = found
                if (found.isEmpty()) problem = "Keine Modelle installiert (ollama pull …)"
                // Bisher gewähltes Modell behalten, wenn es noch da ist, sonst das erste nehmen.
                val keep = selected?.takeIf { it in found } ?: found.firstOrNull()
                selected = keep
                AiPrefs.setOllama(context, address, keep)
                onSaved()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Unter dieser Adresse antwortet kein Ollama"
            } finally {
                loading = false
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(url, { url = it.trim() }, "Adresse, z. B. 192.168.1.20 oder mini-pc:11434", KeyboardType.Uri, onDone = ::search)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, if (loading) "Sucht …" else "Modelle suchen", highlighted = url.isNotBlank() && !loading, onClick = ::search)
        }
    }
    problem?.let {
        RowDivider()
        ValueRow("Ollama", it, error = true)
    }
    val list = models ?: selected?.let { listOf(it) }
    if (!list.isNullOrEmpty()) {
        RowDivider()
        PickerRow("Sprachmodell", list, list.indexOf(selected).coerceAtLeast(0), onSelect = { i ->
            selected = list[i]
            AiPrefs.setOllama(context, AiPrefs.ollamaUrl(context) ?: normalized(), list[i])
            onSaved()
        })
    }
}

/** Eingabe eines Schlüssels mit Anfang [prefix]; „Speichern“ erst bei plausiblem Format. */
@Composable
internal fun KeyEntry(label: String = "Anthropic-Schlüssel", prefix: String = "sk-ant-", onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    val trimmed = key.trim()
    val plausible = trimmed.startsWith(prefix) && trimmed.length > 20
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(key, { key = it }, "$label ($prefix…)", KeyboardType.Password, secret = true, onDone = { if (plausible) onSave(trimmed) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, "Speichern", highlighted = plausible, onClick = { if (plausible) onSave(trimmed) })
        }
    }
}

private sealed interface TestResult {
    val label: String
    data object Running : TestResult { override val label = "Wird geprüft …" }
    data object Ok : TestResult { override val label = "Verbunden" }
    data class Problem(override val label: String) : TestResult
}
