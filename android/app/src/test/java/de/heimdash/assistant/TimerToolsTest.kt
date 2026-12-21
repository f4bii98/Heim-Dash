package de.heimdash.assistant

import org.junit.Rule
import de.heimdash.assistant.intent.Command
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration

class TimerToolsTest {
    @get:Rule val language = AssistantLanguageRule()

    @Test fun schemasAreValidJson() {
        for (spec in TimerTools.specs) assertEquals("object", JSONObject(spec.schema).getString("type"))
    }

    @Test fun toolCallsBecomeCommands() {
        assertEquals(
            Command.StartTimer(Duration.ofMinutes(10), "Pizza"),
            TimerTools.command("timer_start", mapOf("duration_seconds" to 600, "name" to " Pizza ")),
        )
        assertEquals(Command.StartTimer(Duration.ofSeconds(90)), TimerTools.command("timer_start", mapOf("duration_seconds" to 90.0, "name" to "")))
        assertNull(TimerTools.command("timer_start", mapOf("duration_seconds" to 0)))
        assertNull(TimerTools.command("timer_start", emptyMap()))
        assertEquals(Command.QueryTimer("Pizza"), TimerTools.command("timer_query", mapOf("name" to "Pizza")))
        assertEquals(Command.CancelTimer(all = true), TimerTools.command("timer_cancel", mapOf("all" to true)))
        assertNull(TimerTools.command("licht_an", emptyMap()))
    }
}
