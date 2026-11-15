package de.heimdash.assistant.wake

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WakeHandOverTest {
    @Test fun ringTailKeepsTimeOrderAcrossTheWrap() {
        // Ring mit 8 Plätzen, Samples 0..10 geschrieben: Schreibposition 3, ältestes Sample dort.
        val ring = ShortArray(8)
        var head = 0
        for (v in 0..10) {
            ring[head] = v.toShort()
            head = (head + 1) % ring.size
        }
        val out = ShortArray(5)
        ringTail(ring, head, 5, out)
        assertArrayEquals(shortArrayOf(6, 7, 8, 9, 10), out)
        val all = ShortArray(8)
        ringTail(ring, head, 8, all)
        assertArrayEquals(shortArrayOf(3, 4, 5, 6, 7, 8, 9, 10), all)
    }

    @Test fun ringTailWithoutWrap() {
        val ring = shortArrayOf(1, 2, 3, 4, 0, 0)
        val out = ShortArray(3)
        ringTail(ring, 4, 3, out)
        assertArrayEquals(shortArrayOf(2, 3, 4), out)
    }

    @Test fun pcmIsLittleEndian() {
        val out = ByteArray(6)
        pcmBytes(shortArrayOf(9, 0x1234, -2), 0, 3, out)
        assertArrayEquals(byteArrayOf(0x34, 0x12, 0xFE.toByte(), 0xFF.toByte()), out.copyOfRange(2, 6))
        assertEquals(9.toByte(), out[0])
    }

    private fun strip(text: String, word: String = "Hey Jarvis") = stripWakeWord(text, word)

    @Test fun wakeWordIsRemovedFromTheTranscript() {
        assertEquals("mach das Licht im Wohnzimmer an", strip("Hey Jarvis, mach das Licht im Wohnzimmer an"))
        assertEquals("mach das Licht an", strip("hey jarvis mach das Licht an"))
        assertEquals("Timer 5 Minuten", strip("Jarvis Timer 5 Minuten"))
        assertEquals("wie spät ist es", strip("Alexa, wie spät ist es?".removeSuffix("?"), "Alexa"))
    }

    @Test fun slightlyMisheardWakeWordIsRemovedToo() {
        assertEquals("Licht aus", strip("He Jervis Licht aus"))
        assertEquals("Licht aus", strip("hey Javis, Licht aus"))
        assertEquals("Licht aus", strip("Hi Travis Licht aus"))
        assertEquals("Licht aus", strip("Hey Mike Roft Licht aus".replace("Mike Roft", "Mycroft"), "Hey Mycroft"))
    }

    @Test fun onlyTheWakeWordLeavesNothing() {
        assertEquals("", strip("Hey Jarvis"))
        assertEquals("", strip("Jarvis."))
    }

    @Test fun aLeftoverOfTheWakeWordIsNoCommand() {
        // Ging „Jarvis“ im Vorlauf unter, blieb früher „Hey“ stehen und wurde als Befehl ausgeführt.
        assertEquals("", strip("Hey"))
        assertEquals("", strip("Hey Jar"))
        assertEquals("mach das Licht aus", strip("Hey, mach das Licht aus"))
        assertEquals("Licht aus", strip("Jar Licht aus"))
    }

    @Test fun splitWakeNameIsRemovedCompletely() {
        assertEquals("Licht aus", strip("Hey Jar Vis, Licht aus"))
        assertEquals("Timer 5 Minuten", strip("Jar Vis Timer 5 Minuten"))
        assertEquals("", strip("Hey Jar Vis."))
        assertEquals("wie ist das Wetter", strip("wie ist das Wetter"))
        assertEquals("an", strip("Jarvis an"))
        assertEquals("Timer", strip("Hey Jarvis Timer"))
    }

    @Test fun normalCommandsStayUntouched() {
        assertEquals("Licht im Wohnzimmer an", strip("Licht im Wohnzimmer an"))
        assertEquals("mach das Licht an", strip("mach das Licht an"))
        // Ähnliches Wort erst weiter hinten: kein Wakeword-Anfang.
        assertEquals("schalte im Wohnzimmer Jarvis an", strip("schalte im Wohnzimmer Jarvis an"))
        assertEquals("Hallo Welt", strip("Hallo Welt"))
    }

    @Test fun stripsRemnantsOfOkayNabu() {
        assertEquals("Licht aus", strip("bu Licht aus", "Okay Nabu"))
        assertEquals("Licht aus", strip("abu, Licht aus", "Okay Nabu"))
        assertEquals("mach das Licht an", strip("na bu mach das Licht an", "Okay Nabu"))
        assertEquals("wie wird das Wetter", strip("Okay Nabu, wie wird das Wetter", "Okay Nabu"))
        // Ein echter Befehl am Anfang bleibt ganz.
        assertEquals("mach das Licht an", strip("mach das Licht an", "Okay Nabu"))
        assertEquals("Danke", strip("Danke", "Okay Nabu"))
    }
}
