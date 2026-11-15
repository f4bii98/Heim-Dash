package de.heimdash.ui.panels

import de.heimdash.assistant.VoiceActivity
import de.heimdash.assistant.VoiceActivity.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

/** Die Blase zeigt den Zustand nur über Farbe und Bewegung; für Screenreader braucht jeder Zustand eigene Worte. */
class VoiceActivityDescriptionTest {
    @Test fun everyStateHasItsOwnDescription() {
        val all = Phase.entries.flatMap { listOf(VoiceActivity(it), VoiceActivity(it, followUp = true)) }
            // Nur Zuhören und Sprechen unterscheiden die Folgerunde in Worten.
            .filter { !it.followUp || it.phase == Phase.Listening || it.phase == Phase.Speaking }
        val descriptions = all.map { it.description() }
        assertEquals(descriptions.size, descriptions.toSet().size)
    }

    @Test fun followUpIsSaidOutLoud() {
        assertEquals("Hört deine Antwort", VoiceActivity(Phase.Listening, followUp = true).description())
        assertEquals("Stellt eine Rückfrage", VoiceActivity(Phase.Speaking, followUp = true).description())
    }
}
