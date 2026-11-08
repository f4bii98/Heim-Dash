package de.heimdash.assistant.wake

import de.heimdash.assistant.VoiceMode
import de.heimdash.assistant.wake.WakeAudio.FrameSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordTest {
    private fun gate(
        enabled: Boolean = true,
        testing: Boolean = false,
        mic: Boolean = true,
        models: Boolean = true,
        visible: Boolean = true,
        busy: Boolean = false,
        now: Long = 10_000,
        hold: Long = 0,
    ) = WakeGate.shouldListen(enabled, testing, mic, models, visible, busy, now, hold)

    @Test fun gateListensOnlyWhenEverythingFits() {
        assertTrue(gate())
        assertFalse(gate(enabled = false))
        assertTrue(gate(enabled = false, testing = true))
        assertFalse(gate(mic = false))
        assertFalse(gate(mic = false, testing = true))
        assertFalse(gate(models = false))
        assertFalse(gate(visible = false))
        assertFalse(gate(busy = true))
        assertFalse(gate(now = 1_000, hold = 2_000))
        assertTrue(gate(now = 2_000, hold = 2_000))
    }

    @Test fun settingsDefaultToOffWithHeyJarvis() {
        val s = WakeSettings.load { null }
        assertEquals(WakeSettings(enabled = false, sensitivity = WakeSensitivity.Normal, microWord = MicroWakeWord.HeyJarvis), s)
    }

    @Test fun settingsSurviveSaveAndLoad() {
        val store = mutableMapOf<String, String>()
        val s = WakeSettings(enabled = true, sensitivity = WakeSensitivity.Sensitive, microWord = MicroWakeWord.OkayNabu)
        s.save { k, v -> store[k] = v }
        assertEquals(s, WakeSettings.load { store[it] })
    }

    @Test fun unknownStoredValuesFallBack() {
        val store = mapOf("wake_enabled" to "vielleicht", "wake_word" to "HeyHeimDash", "wake_sensitivity" to "Laut", "wake_micro_word" to "Hallo")
        assertEquals(WakeSettings(), WakeSettings.load { store[it] })
    }

    @Test fun oldOpenWakeWordChoiceCarriesOver() {
        // Wer früher openWakeWord mit „Alexa“ hatte und nie ein microWakeWord-Wort gewählt hat, hört weiter auf „Alexa“.
        assertEquals(MicroWakeWord.Alexa, WakeSettings.load { mapOf("wake_word" to "Alexa")[it] }.microWord)
        // Ein gewähltes microWakeWord-Wort geht vor.
        assertEquals(MicroWakeWord.OkayNabu, WakeSettings.load { mapOf("wake_word" to "Alexa", "wake_micro_word" to "OkayNabu")[it] }.microWord)
    }

    @Test fun voiceModeKeepsWhatWasUsedBefore() {
        assertEquals(VoiceMode.Satellite, VoiceMode.migrate(null, satelliteOn = true))
        assertEquals(VoiceMode.Local, VoiceMode.migrate(null, satelliteOn = false))
        assertEquals(VoiceMode.Off, VoiceMode.migrate("Off", satelliteOn = true))
        assertEquals(VoiceMode.Local, VoiceMode.migrate("Unbekannt", satelliteOn = false))
    }

    @Test fun levelGoesFromSilentToFullScale() {
        assertEquals(0f, audioLevel(ShortArray(FrameSamples), FrameSamples), 0f)
        assertEquals(1f, audioLevel(ShortArray(FrameSamples) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }, FrameSamples), 0.01f)
        val quiet = audioLevel(ShortArray(FrameSamples) { if (it % 2 == 0) 33 else -33 }, FrameSamples)
        assertEquals(0f, quiet, 0.01f)
        assertEquals(0f, audioLevel(ShortArray(0), 0), 0f)
    }
}
