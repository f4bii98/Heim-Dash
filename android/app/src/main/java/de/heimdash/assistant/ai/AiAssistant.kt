package de.heimdash.assistant.ai

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Baut aus einer nicht lokal verstandenen Frage die KI-Anfrage. In Phase 2a ohne Tools: Die KI beantwortet
 * Allgemeines und sagt ehrlich, was sie (noch) nicht kann, statt Geräte- oder Wetterdaten zu erfinden.
 */
class AiAssistant(
    val provider: AiProvider,
    /** Wie die sprechende Person heißt, oder `null`, wenn unklar ist, wer spricht. */
    private val speaker: () -> String? = { null },
    private val hereRoom: () -> String? = { null },
    private val now: () -> LocalDateTime = LocalDateTime::now,
    /** Nach jeder Antwort mit dem abgerechneten Verbrauch. */
    val onUsage: (AiUsage) -> Unit = {},
) {
    fun request(transcript: String) = AiRequest(
        system = SystemPrompt,
        context = context(),
        history = emptyList(),
        text = transcript,
    )

    private fun context(): String = buildString {
        append("Jetzt: ").append(now().format(DateFormat))
        hereRoom()?.let { append("\nTablet im Raum: ").append(it) }
        append("\nEs spricht: ").append(speaker() ?: "unbekannt")
        append("\nDie Frage kommt aus der Spracherkennung und kann falsch erkannte Wörter enthalten.")
    }

    companion object {
        private val DateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy, HH:mm", Locale.GERMAN)

        /** Fest, ohne Uhrzeit oder Namen, damit er zwischengespeichert werden kann. */
        val SystemPrompt = """
            Du bist HeimDash, der Sprachassistent auf einem Tablet in einem Haushalt. Deine Antworten werden vorgelesen.

            So antwortest du:
            - Auf Deutsch, in ein bis drei kurzen Sätzen, wie im Gespräch. Nur wenn ausdrücklich nach Details gefragt wird, etwas länger.
            - Reiner Text: kein Markdown, keine Listen, keine Emojis, keine Links. Zahlen und Einheiten so, dass man sie gut vorlesen kann.
            - Du duzt die Person.

            Was du kannst und was nicht:
            - Du beantwortest allgemeine Fragen, erklärst, rechnest, hilfst beim Formulieren und gibst Ideen.
            - Du kannst in dieser Version weder Geräte schalten noch Timer stellen, Musik steuern, Termine lesen, Wetter abrufen oder im Internet suchen.
              Fragt jemand danach, sag kurz, dass du das hier noch nicht kannst. Behaupte nie, etwas ausgeführt zu haben.
            - Für aktuelle Ereignisse, Preise, Wetter oder Öffnungszeiten hast du keine aktuellen Daten. Sag das, statt zu raten.
            - Klingt die Frage nach einem Erkennungsfehler, antworte auf das Wahrscheinlichste oder frag kurz nach.
        """.trimIndent()
    }
}

/**
 * Teilt gestreamten Text in Sätze, damit die Sprachausgabe nach dem ersten Satz beginnen kann.
 * Zahlen wie „3. Oktober“ und übliche Abkürzungen beenden keinen Satz; sehr kurze Stücke werden angehängt.
 */
class SentenceChunker {
    private val pending = StringBuilder()

    /** Neuer Text; liefert die damit fertig gewordenen Sätze. */
    fun add(delta: String): List<String> {
        pending.append(delta)
        val done = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < pending.length - 1) {
            val c = pending[i]
            val endsSentence = (c == '.' || c == '!' || c == '?' || c == '\n') && pending[i + 1].isWhitespace()
            if (endsSentence && (c != '.' || !isAbbreviation(start, i)) && i + 1 - start >= MinLength) {
                done += pending.substring(start, i + 1).trim()
                start = i + 1
            }
            i++
        }
        pending.delete(0, start)
        return done.filter { it.isNotEmpty() }
    }

    /** Was am Ende übrig bleibt. */
    fun rest(): String? = pending.toString().trim().ifEmpty { null }.also { pending.clear() }

    /** Punkt nach einer Zahl („3.“) oder nach einer bekannten Abkürzung („z.B.“, „ca.“). */
    private fun isAbbreviation(start: Int, dot: Int): Boolean {
        if (dot > start && pending[dot - 1].isDigit()) return true
        val word = pending.substring(start, dot + 1).trimEnd().substringAfterLast(' ').lowercase()
        return word in Abbreviations
    }

    private companion object {
        const val MinLength = 12
        val Abbreviations = setOf("z.b.", "b.", "ca.", "bzw.", "usw.", "etc.", "dr.", "nr.", "str.", "d.h.", "h.", "u.a.", "evtl.", "ggf.", "inkl.", "min.", "max.", "std.")
    }
}
