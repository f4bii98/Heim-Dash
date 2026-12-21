package de.heimdash.assistant.tts

import de.heimdash.assistant.Lang
import org.junit.Assert.assertEquals
import org.junit.Test

class TtsSettingsTest {
    @Test fun voicesAreSavedPerLanguage() {
        val stored = HashMap<String, String>()
        TtsSettings(PiperVoice.ThorstenHigh).save { k, v -> stored[k] = v }
        TtsSettings(PiperVoice.LjspeechMedium).save { k, v -> stored[k] = v }
        assertEquals(PiperVoice.ThorstenHigh, TtsSettings.load({ stored[it] }, Lang.De).piper)
        assertEquals(PiperVoice.LjspeechMedium, TtsSettings.load({ stored[it] }, Lang.En).piper)
    }

    @Test fun oldKeyStillCountsForGerman() {
        val stored = mapOf("tts_piper" to "ThorstenHigh")
        assertEquals(PiperVoice.ThorstenHigh, TtsSettings.load({ stored[it] }, Lang.De).piper)
        assertEquals(PiperVoice.LjspeechMedium, TtsSettings.load({ stored[it] }, Lang.En).piper)
    }

    @Test fun oldKeyWithEnglishVoiceDoesNotLeakIntoGerman() {
        val stored = mapOf("tts_piper" to "LjspeechMedium")
        assertEquals(PiperVoice.ThorstenMedium, TtsSettings.load({ stored[it] }, Lang.De).piper)
    }
}
