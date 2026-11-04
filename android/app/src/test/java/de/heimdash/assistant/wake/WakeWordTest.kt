package de.heimdash.assistant.wake

import de.heimdash.assistant.wake.WakeFeatures.Companion.FrameSamples
import de.heimdash.assistant.wake.WakeFeatures.Companion.MelBins
import de.heimdash.assistant.wake.WakeFeatures.Companion.MelInputSamples
import de.heimdash.assistant.wake.WakeFeatures.Companion.MelPerFrame
import de.heimdash.assistant.wake.WakeFeatures.Companion.NoScore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordTest {
    /** Merkt sich, was die Pipeline den Modellen gibt; das Melspektrogramm liefert überall [melValue]. */
    private class FakeModels(override val windowEmbeddings: Int = 16, private val melValue: Float = 10f) : WakeModels {
        var melCalls = 0
        var lastAudio = FloatArray(0)
        var lastMel = FloatArray(0)
        var scoreCalls = 0
        var nextScore = 0.9f

        override fun melspectrogram(audio: FloatArray, mel: FloatArray) {
            melCalls++
            lastAudio = audio.copyOf()
            mel.fill(melValue)
        }

        override fun embed(mel: FloatArray, embedding: FloatArray) {
            lastMel = mel.copyOf()
            embedding.fill(melCalls.toFloat())
        }

        override fun score(embeddings: FloatArray): Float {
            scoreCalls++
            return nextScore
        }

        override fun close() = Unit
    }

    private fun ramp(from: Int, count: Int) = ShortArray(count) { (from + it).toShort() }

    @Test fun framesAreCutAt1280SamplesWhateverTheChunkSize() {
        val models = FakeModels()
        val features = WakeFeatures(models)
        features.accept(ramp(0, 1000))
        assertEquals(0, models.melCalls)
        features.accept(ramp(1000, 500))
        assertEquals(1, models.melCalls)
        features.accept(ramp(1500, 1060))
        assertEquals(2, models.melCalls)
        // Zwei volle Frames (2560 Samples): Das Melspektrogramm sieht die letzten 1760 davon, in Reihenfolge.
        assertEquals(MelInputSamples, models.lastAudio.size)
        assertArrayEquals(FloatArray(MelInputSamples) { (2560 - MelInputSamples + it).toFloat() }, models.lastAudio, 0f)
    }

    @Test fun firstFrameIsPaddedWithSilence() {
        val models = FakeModels()
        WakeFeatures(models).accept(ramp(1, FrameSamples))
        val padding = MelInputSamples - FrameSamples
        assertTrue(models.lastAudio.take(padding).all { it == 0f })
        assertEquals(1f, models.lastAudio[padding], 0f)
    }

    @Test fun countLimitsWhatIsRead() {
        val models = FakeModels()
        val features = WakeFeatures(models)
        features.accept(ShortArray(FrameSamples), count = FrameSamples - 1)
        assertEquals(0, models.melCalls)
        features.accept(ShortArray(1), count = 1)
        assertEquals(1, models.melCalls)
    }

    @Test fun melspectrogramIsScaledLikeOpenWakeWord() {
        val models = FakeModels(melValue = 10f)
        WakeFeatures(models).accept(ShortArray(FrameSamples))
        // Neueste 8 Zeilen: 10 / 10 + 2 = 3; ältere Zeilen starten mit 1 wie in openWakeWord.
        val newest = models.lastMel.takeLast(MelPerFrame * MelBins)
        val older = models.lastMel.dropLast(MelPerFrame * MelBins)
        assertTrue(newest.all { it == 3f })
        assertTrue(older.all { it == 1f })
    }

    @Test fun noScoreUntilTheWindowIsFull() {
        val models = FakeModels(windowEmbeddings = 16)
        val features = WakeFeatures(models)
        repeat(15) { assertEquals(NoScore, features.accept(ShortArray(FrameSamples)), 0f) }
        assertEquals(0, models.scoreCalls)
        assertEquals(0.9f, features.accept(ShortArray(FrameSamples)), 0f)
        assertEquals(1, models.scoreCalls)
    }

    @Test fun resetStartsTheWindowAgain() {
        val models = FakeModels(windowEmbeddings = 2)
        val features = WakeFeatures(models)
        features.accept(ShortArray(FrameSamples * 2))
        assertEquals(1, models.scoreCalls)
        features.reset()
        assertEquals(NoScore, features.accept(ShortArray(FrameSamples)), 0f)
    }

    @Test fun bestScoreOfSeveralFramesInOneChunk() {
        val models = FakeModels(windowEmbeddings = 1)
        val features = WakeFeatures(models)
        assertEquals(0.9f, features.accept(ShortArray(FrameSamples * 3)), 0f)
        assertEquals(3, models.scoreCalls)
        assertEquals(NoScore, features.accept(ShortArray(10)), 0f)
    }

    @Test fun triggerNeedsTheThreshold() {
        val trigger = WakeTrigger(threshold = 0.5f)
        assertFalse(trigger.offer(0.49f, 0))
        assertTrue(trigger.offer(0.5f, 80))
    }

    @Test fun triggerIsBlockedDuringCooldown() {
        val trigger = WakeTrigger(threshold = 0.5f, cooldownMs = 2_000)
        assertTrue(trigger.offer(0.9f, 1_000))
        assertFalse(trigger.offer(0.99f, 1_080))
        assertFalse(trigger.offer(0.99f, 2_999))
        assertTrue(trigger.offer(0.99f, 3_000))
        trigger.reset()
        assertTrue(trigger.offer(0.99f, 3_080))
    }

    @Test fun triggerNeedsSeveralFramesInARow() {
        val trigger = WakeTrigger(threshold = 0.7f, patience = 3)
        assertFalse(trigger.offer(0.9f, 0))
        assertFalse(trigger.offer(0.9f, 80))
        // Ein Ausreißer nach unten setzt die Folge zurück, wie kurzer Fernsehton.
        assertFalse(trigger.offer(0.4f, 160))
        assertFalse(trigger.offer(0.9f, 240))
        assertFalse(trigger.offer(0.9f, 320))
        assertTrue(trigger.offer(0.9f, 400))
    }

    @Test fun stricterLevelsNeedLongerRuns() {
        val levels = WakeSensitivity.entries
        levels.zipWithNext().forEach { (a, b) ->
            assertTrue(a.threshold > b.threshold)
            assertTrue(a.patience >= b.patience)
        }
    }

    @Test fun settingsKeepEngineAndPipeline() {
        val s = WakeSettings(enabled = true, engine = WakeEngine.HomeAssistant, haPipeline = "abc")
        val stored = HashMap<String, String>()
        s.save { k, v -> stored[k] = v }
        assertEquals(s, WakeSettings.load { stored[it] })
        val local = WakeSettings()
        local.save { k, v -> stored[k] = v }
        assertEquals(null, WakeSettings.load { stored[it] }.haPipeline)
    }

    @Test fun sensitivityLevelsAreOrdered() {
        assertTrue(WakeSensitivity.Reserved.threshold > WakeSensitivity.Normal.threshold)
        assertTrue(WakeSensitivity.Normal.threshold > WakeSensitivity.Sensitive.threshold)
        val trigger = WakeTrigger(WakeSensitivity.Reserved.threshold)
        assertFalse(trigger.offer(0.6f, 0))
        trigger.threshold = WakeSensitivity.Sensitive.threshold
        assertTrue(trigger.offer(0.6f, 0))
    }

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
        assertEquals(WakeSettings(enabled = false, word = WakeWord.HeyJarvis, sensitivity = WakeSensitivity.Normal), s)
    }

    @Test fun settingsSurviveSaveAndLoad() {
        val store = mutableMapOf<String, String>()
        val s = WakeSettings(enabled = true, word = WakeWord.HeyRhasspy, sensitivity = WakeSensitivity.Sensitive)
        s.save { k, v -> store[k] = v }
        assertEquals(s, WakeSettings.load { store[it] })
    }

    @Test fun unknownStoredValuesFallBack() {
        val store = mapOf("wake_enabled" to "vielleicht", "wake_word" to "HeyHeimDash", "wake_sensitivity" to "Laut")
        assertEquals(WakeSettings(), WakeSettings.load { store[it] })
    }

    @Test fun modelFilesAreOfficialAndChecksummed() {
        assertEquals(listOf("Hey Jarvis", "Alexa", "Hey Mycroft", "Hey Rhasspy"), WakeWord.entries.map { it.label })
        val files = WakeWord.entries.flatMap { it.files }.distinct()
        assertEquals(files.size, files.map { it.name }.distinct().size)
        for (f in files) {
            assertTrue(f.name, Regex("[0-9a-f]{64}").matches(f.sha256))
            assertTrue(f.name, f.bytes > 100_000)
            assertTrue(f.url, f.url.startsWith("https://github.com/dscripka/openWakeWord/releases/download/"))
        }
        assertEquals(BaseModels.all, WakeWord.HeyJarvis.files.take(2))
    }

    @Test fun levelGoesFromSilentToFullScale() {
        assertEquals(0f, audioLevel(ShortArray(FrameSamples), FrameSamples), 0f)
        assertEquals(1f, audioLevel(ShortArray(FrameSamples) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }, FrameSamples), 0.01f)
        val quiet = audioLevel(ShortArray(FrameSamples) { if (it % 2 == 0) 33 else -33 }, FrameSamples)
        assertEquals(0f, quiet, 0.01f)
        assertEquals(0f, audioLevel(ShortArray(0), 0), 0f)
    }
}
