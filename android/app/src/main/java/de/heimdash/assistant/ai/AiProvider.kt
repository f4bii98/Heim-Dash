package de.heimdash.assistant.ai

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.assistant.tx

import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

/**
 * Eine KI hinter gemeinsamer Schnittstelle (Anthropic, OpenAI oder Ollama im Heimnetz). Bekommt nur Text, nie Audio,
 * Gesichts- oder Stimmvorlagen. Siehe docs/AI-PHASE2.md.
 */
interface AiProvider {
    /** Ein Zug: Antwort als Strom von Textstücken, dann Tool-Aufrufe, am Ende [AiEvent.Finished]. Fehler als [AiException]. */
    fun turn(request: AiRequest): Flow<AiEvent>
}

/**
 * Eine Anfrage, von stabil nach veränderlich geordnet, damit der Anfang zwischengespeichert werden kann:
 * [tools], [system] und [catalog] bleiben über Anfragen gleich; alles Wechselnde steht in [history].
 */
data class AiRequest(
    val system: String,
    val history: List<AiTurn>,
    val tools: List<AiTool> = emptyList(),
    /** Räume, Geräte und Szenen mit IDs; ändert sich selten. */
    val catalog: String? = null,
    val webSearch: Boolean = false,
)

/** Ein Schritt des Gesprächs. Der Verlauf wird nur angehängt, nie nachträglich verändert. */
sealed interface AiTurn {
    data class User(val text: String) : AiTurn
    /** Antwort der KI im Format des Anbieters, unverändert zurückzugeben (enthält auch Denk- und Tool-Blöcke). */
    data class Reply(val raw: Any) : AiTurn
    data class ToolResults(val results: List<AiToolResult>) : AiTurn
}

/** Ein Werkzeug für die KI. [properties] und [required] bilden das JSON-Schema der Eingabe. */
data class AiTool(
    val name: String,
    val description: String,
    val properties: Map<String, Map<String, Any>> = emptyMap(),
    val required: List<String> = emptyList(),
)

data class AiToolResult(val id: String, val content: String, val isError: Boolean = false)

sealed interface AiEvent {
    data object Progress : AiEvent
    data class Text(val delta: String) : AiEvent
    data class Source(val source: AiSource) : AiEvent
    data class ToolCall(val id: String, val name: String, val input: JSONObject) : AiEvent
    /** [reply]: die vollständige Antwort für den Verlauf ([AiTurn.Reply]). */
    data class Finished(val stop: AiStop, val usage: AiUsage, val reply: Any? = null) : AiEvent
}

enum class AiStop {
    Done,
    /** Die KI will Werkzeuge benutzen; ihre Aufrufe kamen als [AiEvent.ToolCall]. */
    ToolUse,
    Continue,
    /** Antwort am Längenlimit abgeschnitten. */
    Truncated,
    /** Die KI lehnt die Anfrage ab. */
    Refused,
    Other,
}

/** Abgerechnete Tokens einer Anfrage, für die Verbrauchsanzeige. */
data class AiUsage(val input: Long = 0, val cacheRead: Long = 0, val cacheWrite: Long = 0, val output: Long = 0)

/** Was schiefging, in Worten für die Sprachblase. */
class AiException(val kind: Kind, cause: Throwable? = null) : Exception(kind.name, cause) {
    enum class Kind(@StringRes private val textRes: Int) {
        NoKey(R.string.assistant_ai_err_no_key),
        BadKey(R.string.assistant_ai_err_bad_key),
        Billing(R.string.assistant_ai_err_billing),
        RateLimit(R.string.assistant_ai_err_rate_limit),
        Offline(R.string.assistant_ai_err_offline),
        LocalOffline(R.string.assistant_ai_err_local_offline),
        LocalModel(R.string.assistant_ai_err_local_model),
        Timeout(R.string.assistant_ai_err_timeout),
        Other(R.string.assistant_ai_err_other),
        ;

        val text: String get() = tx(textRes)
    }
}

data class AiSource(val title: String, val url: String)
internal fun aiSource(title: String, url: String): AiSource? = runCatching {
    val uri = java.net.URI(url)
    if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) null
    else AiSource(title.ifBlank { uri.host }, url)
}.getOrNull()
