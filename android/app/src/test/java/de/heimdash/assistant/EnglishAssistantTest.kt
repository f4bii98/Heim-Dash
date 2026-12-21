package de.heimdash.assistant

import de.heimdash.assistant.stt.SherpaModel
import de.heimdash.assistant.tts.PiperVoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Sprachwahl für Erkennung, Stimme, Ausgabe-Text und Ressourcen; Englisch und Deutsch bleiben getrennt. */
class EnglishAssistantTest {
    @get:Rule val language = AssistantLanguageRule(Lang.En)

    @Test fun modelFollowsLanguage() {
        assertEquals(Lang.En, SherpaModel.defaultFor(Lang.En).language)
        assertEquals(Lang.De, SherpaModel.defaultFor(Lang.De).language)
        assertEquals(SherpaModel.KrokoEn, SherpaModel.Kroko.forLanguage(Lang.En))
        assertEquals(SherpaModel.Kroko, SherpaModel.KrokoEn.forLanguage(Lang.De))
        assertNotEquals(SherpaModel.Kroko.dirName, SherpaModel.KrokoEn.dirName)
    }

    @Test fun voiceFollowsLanguage() {
        assertEquals(Lang.En, PiperVoice.defaultFor(Lang.En).language)
        assertEquals(Lang.De, PiperVoice.defaultFor(Lang.De).language)
        assertEquals(PiperVoice.LjspeechMedium, PiperVoice.ThorstenHigh.forLanguage(Lang.En))
    }

    @Test fun spokenTextIsEnglish() {
        assertEquals("Kitchen, 40 percent", spokenText("Kitchen · 40 %"))
        assertEquals("Outside 14 degrees, feels like 12 degrees", spokenText("Outside 14 °C, feels like 12°"))
    }

    @Test fun spokenTextStaysGermanInGerman() {
        val old = AssistantLanguage.provider
        AssistantLanguage.provider = { Lang.De }
        try {
            assertEquals("Küche, 40 Prozent", spokenText("Küche · 40 %"))
        } finally {
            AssistantLanguage.provider = old
        }
    }

    @Test fun everyEnglishStringHasGermanCounterpartWithSamePlaceholders() {
        val en = java.io.File("src/main/res/values/strings_assistant.xml").readText()
        val de = java.io.File("src/main/res/values-de/strings_assistant.xml").readText()
        val pattern = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        val enMap = pattern.findAll(en).associate { it.groupValues[1] to it.groupValues[2] }
        val deMap = pattern.findAll(de).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(enMap.keys, deMap.keys)
        val placeholder = Regex("""%\d\$[sd]""")
        for ((name, text) in enMap) {
            assertEquals(name, placeholder.findAll(text).map { it.value }.toSet(), placeholder.findAll(deMap.getValue(name)).map { it.value }.toSet())
        }
        assertTrue(enMap.size > 150)
    }
}
