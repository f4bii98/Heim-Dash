package de.heimdash.assistant.stt

import de.heimdash.assistant.Hearing
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SttModelsTest {
    @Test fun settingsSurviveSaveAndLoad() {
        val stored = mutableMapOf<String, String>()
        val settings = SpeechSettings(SpeechEngine.OpenAi, SherpaModel.Kroko)
        settings.save { k, v -> stored[k] = v }
        assertEquals(settings, SpeechSettings.load { stored[it] })
    }

    @Test fun unknownValuesFallBackToKroko() {
        val loaded = SpeechSettings.load { "Gibtsnicht" }
        // Die Pipeline ist eine freie ID aus Home Assistant und wird so übernommen, wie sie gespeichert ist.
        assertEquals(SpeechSettings(haPipeline = "Gibtsnicht"), loaded)
        assertEquals(SpeechEngine.HeimDash, loaded.engine)
        assertEquals(SherpaModel.Kroko, loaded.model)
    }

    @Test fun removedChoicesBecomeKroko() {
        val stored = mapOf("stt_engine" to "Android", "stt_model" to "FastConformer")
        assertEquals(SpeechSettings(SpeechEngine.HeimDash, SherpaModel.Kroko), SpeechSettings.load { stored[it] })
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
        assertEquals(setOf("kroko"), SherpaModel.entries.map { it.dirName }.toSet())
    }

    @Test fun selectedEngineIsReadOnEveryCall() = runBlocking {
        class Fake(val name: String, val availability: SpeechAvailability) : SpeechToText {
            var downloads = 0
            override suspend fun availability() = availability
            override fun listen(): Flow<Hearing> = flowOf(Hearing.Final(name))
            override fun download() { downloads++ }
        }
        val android = Fake("android", SpeechAvailability.Ready)
        val sherpa = Fake("sherpa", SpeechAvailability.NeedsDownload)
        var engine = SpeechEngine.Android
        val selected = SelectedSpeechToText(android, sherpa) { engine }
        assertEquals(listOf(Hearing.Final("android")), selected.listen(null).toList())
        engine = SpeechEngine.HeimDash
        // Kein stiller Wechsel: Fehlt das Modell, meldet die gewählte Erkennung das.
        assertEquals(SpeechAvailability.NeedsDownload, selected.availability())
        assertEquals(listOf(Hearing.Final("sherpa")), selected.listen().toList())
        selected.download()
        assertEquals(1, sherpa.downloads)
        assertEquals(0, android.downloads)
    }
}
