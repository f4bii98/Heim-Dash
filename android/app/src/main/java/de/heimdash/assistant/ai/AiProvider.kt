package de.heimdash.assistant.ai

import kotlinx.coroutines.flow.Flow

/**
 * Eine Cloud-KI hinter gemeinsamer Schnittstelle (Anthropic, später OpenAI). Bekommt nur Text, nie Audio,
 * Gesichts- oder Stimmvorlagen. Siehe docs/AI-PHASE2.md.
 */
interface AiProvider {
    /** Ein Zug: Antwort als Strom von Textstücken, am Ende [AiEvent.Finished]. Fehler als [AiException]. */
    fun turn(request: AiRequest): Flow<AiEvent>
}

/** Eine Anfrage. [context] wechselt pro Anfrage (Uhrzeit, wer spricht) und steht deshalb nach dem festen [system]. */
data class AiRequest(
    val system: String,
    val context: String,
    val history: List<AiMessage>,
    val text: String,
)

data class AiMessage(val fromUser: Boolean, val text: String)

sealed interface AiEvent {
    data class Text(val delta: String) : AiEvent
    data class Finished(val stop: AiStop, val usage: AiUsage) : AiEvent
}

enum class AiStop {
    Done,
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
    enum class Kind(val text: String) {
        NoKey("Für Fragen fehlt noch der KI-Schlüssel"),
        BadKey("Der KI-Schlüssel wurde abgelehnt"),
        Billing("Beim KI-Konto fehlt Guthaben"),
        RateLimit("Die KI ist gerade ausgelastet"),
        Offline("Ohne Internet kann ich das nicht beantworten"),
        Timeout("Das dauert gerade zu lange"),
        Other("Die KI hat nicht geantwortet"),
    }
}
