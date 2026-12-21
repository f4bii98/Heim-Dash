package de.heimdash.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SttModelsTest {
    @Test fun settingsSurviveSaveAndLoad() {
        val stored = mutableMapOf<String, String>()
        val settings = SpeechSettings(SherpaModel.Kroko)
        settings.save { k, v -> stored[k] = v }
        assertEquals(settings, SpeechSettings.load { stored[it] })
    }

    @Test fun unknownValuesFallBackToKroko() {
        val loaded = SpeechSettings.load { "Gibtsnicht" }
        assertEquals(SpeechSettings(), loaded)
        assertEquals(SherpaModel.Kroko, loaded.model)
    }

    @Test fun removedChoicesBecomeKroko() {
        val stored = mapOf("stt_engine" to "OpenAi", "stt_model" to "FastConformer")
        assertEquals(SpeechSettings(SherpaModel.Kroko), SpeechSettings.load { stored[it] })
    }

    @Test fun everyFileIsPinnedAndChecked() {
        val pinned = Regex("https://(huggingface\\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}|github\\.com/k2-fsa/sherpa-onnx/releases/download/asr-models)/[^/]+")
        for (model in SherpaModel.entries) {
            assertEquals(model.files.size, model.files.map { it.name }.toSet().size)
            assertTrue(model.vad in model.files)
            for (file in model.files) {
                assertTrue(file.url, pinned.matches(file.url))
                assertTrue(file.url.endsWith("/" + file.name))
                assertTrue(file.name, Regex("[0-9a-f]{64}").matches(file.sha256))
                assertTrue(file.bytes > 0)
            }
        }
        assertEquals(setOf("kroko", "krokoen"), SherpaModel.entries.map { it.dirName }.toSet())
    }
}
