package de.heimdash.assistant.bench

import de.heimdash.assistant.intent.Command
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration

class AssistantBenchTest {
    @Test fun speechEndIsLastLevelNearThePeak() {
        // Leise gesprochen (Spitze 0,3): Eine feste Schwelle von 0,4 fände kein Ende.
        val levels = listOf(0L to 0.05f, 100L to 0.3f, 200L to 0.25f, 300L to 0.16f, 400L to 0.06f, 500L to 0.05f)
        assertEquals(300L, AssistantBench.speechEnd(levels))
    }

    @Test fun noSpeechEndInSilence() {
        assertNull(AssistantBench.speechEnd(listOf(0L to 0.05f, 100L to 0.1f)))
        assertNull(AssistantBench.speechEnd(emptyList()))
    }

    @Test fun localCommandsMapToTheToolTheAiWouldUse() {
        assertEquals("set_lights", Command.SetLevel(listOf("light.kuche"), 30).toolName())
        assertEquals("timer", Command.StartTimer(Duration.ofMinutes(12), "Nudeln").toolName())
        assertEquals("activate_scene", Command.ActivateScene("scene.abend").toolName())
    }

    @Test fun sentenceIdsAreUnique() {
        assertEquals(BenchSentences.All.size, BenchSentences.All.map { it.id }.toSet().size)
        assertTrue(BenchSentences.All.size in 15..20)
    }
}
