package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Timernamen bekommen in der Anzeige ein passendes Emoji, ohne falsche Treffer in Wortteilen. */
class TimerEmojiTest {
    @Test fun typischeNamen() {
        assertEquals("🍝", TimerEmoji.of("Nudeln"))
        assertEquals("🍝", TimerEmoji.of("Bandnudeln"))
        assertEquals("🍕", TimerEmoji.of("Pizza im Ofen"))
        assertEquals("🔥", TimerEmoji.of("Backofen vorheizen"))
        assertEquals("🥚", TimerEmoji.of("Eier"))
        assertEquals("🥚", TimerEmoji.of("Ei"))
        assertEquals("🍚", TimerEmoji.of("Reis"))
        assertEquals("🧺", TimerEmoji.of("Wäsche"))
        assertEquals("🍵", TimerEmoji.of("Tee"))
        assertEquals("🥔", TimerEmoji.of("Bratkartoffeln"))
    }

    @Test fun kurzeSchluesselNurAlsGanzesWort() {
        assertEquals("🍚", TimerEmoji.of("Reis")) // nicht 🥚 oder 🧊
        assertNull(TimerEmoji.of("Teilen"))
        assertNull(TimerEmoji.of("Kleine Pause"))
    }

    @Test fun ohnePassendesWortOderMitEigenemEmoji() {
        assertNull(TimerEmoji.of(null))
        assertNull(TimerEmoji.of(""))
        assertNull(TimerEmoji.of("Timer 2"))
        assertNull(TimerEmoji.of("🍝 Nudeln"))
    }

    @Test fun label() {
        assertEquals("🍝 Nudeln", TimerEmoji.label("Nudeln"))
        assertEquals("Timer 2", TimerEmoji.label("Timer 2"))
    }
}
