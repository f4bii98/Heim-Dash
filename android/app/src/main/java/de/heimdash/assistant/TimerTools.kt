package de.heimdash.assistant

import de.heimdash.assistant.intent.Command
import java.time.Duration

/** Ein Werkzeug für den KI-Loop; [schema] ist JSON Schema, passt zu `input_schema` (Claude) und `parameters` (OpenAI). */
data class ToolSpec(val name: String, val description: String, val schema: String)

/**
 * Timer als Werkzeuge für den Claude- bzw. OpenAI-Loop. Die KI liefert Name und Dauer; ausgeführt wird über
 * dieselben [Command]s wie beim lokalen Schnellpfad, also auch mit denselben Rückfragen im [ActionDispatcher].
 */
object TimerTools {
    private val NameProp get() = """"name": {"type": "string", "description": "${pick("Name des Timers, z. B. Pizza. Weglassen, wenn keiner genannt wurde.", "Name of the timer, e.g. pizza. Omit if none was given.")}"}"""

    val specs get() = listOf(
        ToolSpec(
            "timer_start",
            pick("Startet einen Timer. Mehrere Timer können gleichzeitig laufen; ein Name unterscheidet sie.", "Starts a timer. Several timers can run at the same time; a name tells them apart."),
            """{"type": "object", "properties": {"duration_seconds": {"type": "integer", "minimum": 1, "maximum": 86400, "description": "${pick("Dauer in Sekunden", "Duration in seconds")}"}, $NameProp}, "required": ["duration_seconds"]}""",
        ),
        ToolSpec(
            "timer_query",
            pick("Sagt, wie lange ein Timer (oder alle Timer) noch läuft.", "Says how much time is left on a timer (or all timers)."),
            """{"type": "object", "properties": {$NameProp}}""",
        ),
        ToolSpec(
            "timer_pause",
            pick("Hält einen laufenden Timer an.", "Pauses a running timer."),
            """{"type": "object", "properties": {$NameProp}}""",
        ),
        ToolSpec(
            "timer_resume",
            pick("Setzt einen pausierten Timer fort.", "Resumes a paused timer."),
            """{"type": "object", "properties": {$NameProp}}""",
        ),
        ToolSpec(
            "timer_cancel",
            pick("Bricht einen Timer ab oder stoppt einen klingelnden Timer.", "Cancels a timer or stops a ringing timer."),
            """{"type": "object", "properties": {$NameProp, "all": {"type": "boolean", "description": "${pick("Alle Timer beenden", "End all timers")}"}}}""",
        ),
    )

    /** Werkzeugaufruf der KI → Befehl; `null` bei unbekanntem Werkzeug oder ungültiger Eingabe. */
    fun command(tool: String, input: Map<String, Any?>): Command? {
        val name = (input["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        return when (tool) {
            "timer_start" -> {
                val seconds = (input["duration_seconds"] as? Number)?.toLong() ?: return null
                if (seconds !in 1..86_400) return null
                Command.StartTimer(Duration.ofSeconds(seconds), name)
            }
            "timer_query" -> Command.QueryTimer(name)
            "timer_pause" -> Command.PauseTimer(name)
            "timer_resume" -> Command.ResumeTimer(name)
            "timer_cancel" -> Command.CancelTimer(name, all = input["all"] == true)
            else -> null
        }
    }
}
