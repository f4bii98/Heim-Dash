package de.heimdash.assistant.stt

import de.heimdash.assistant.Hearing
import de.heimdash.assistant.HearingError
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudSpeechTest {
    @Test fun sessionUsesLiveGermanPcmAndLocalTurnDetection() {
        val session = cloudTranscriptionConfig().getJSONObject("session")
        assertEquals("transcription", session.getString("type"))
        val input = session.getJSONObject("audio").getJSONObject("input")
        assertEquals(24000, input.getJSONObject("format").getInt("rate"))
        assertEquals("gpt-live-transcribe", input.getJSONObject("transcription").getString("model"))
        assertEquals("de", input.getJSONObject("transcription").getJSONArray("languages").getString(0))
        assertTrue(input.isNull("turn_detection"))
    }

    @Test fun emptyCreditAndRejectedKeyGetTheirOwnError() {
        fun error(type: String, code: String) = JSONObject().put("type", "error").put("error", JSONObject().put("type", type).put("code", code))
        assertEquals(HearingError.CloudQuota, cloudError(error("insufficient_quota", "credit_balance_exhausted")))
        assertEquals(HearingError.CloudKeyRejected, cloudError(error("invalid_request_error", "invalid_api_key")))
        assertEquals(HearingError.CloudFailed, cloudError(error("server_error", "")))
        assertEquals(HearingError.CloudFailed, cloudError(JSONObject().put("type", "conversation.item.input_audio_transcription.failed")))
    }

    @Test fun transcriptDeltasFromAnotherTurnAreNotMixed() {
        val transcript = CloudTranscript()
        fun event(id: String, delta: String) = JSONObject().put("item_id", id).put("delta", delta)
        assertEquals("Wie ", transcript.delta(event("a", "Wie ")))
        assertNull(transcript.delta(event("b", "Fremde Sprache")))
        assertEquals("Wie spät", transcript.delta(event("a", "spät")))
    }

    @Test fun resamplingHasCorrectRateAndIsIndependentOfChunkBoundaries() {
        val samples = ShortArray(1600) { (it * 10).toShort() }
        val whole = Pcm16To24().convert(samples, samples.size)
        val split = Pcm16To24()
        val a = split.convert(samples.copyOfRange(0, 101), 101)
        val b = split.convert(samples.copyOfRange(101, 1600), 1499)
        assertArrayEquals(whole, a + b)
        assertTrue(whole.size in 4796..4800)
        val decoded = ShortArray(whole.size / 2)
        PcmAssembler().assemble(whole, whole.size, decoded)
        assertEquals(0, decoded[0].toInt())
        assertEquals(6, decoded[1].toInt())
        assertEquals(13, decoded[2].toInt())
        assertEquals(20, decoded[3].toInt())
    }

    @Test fun unavailableCloudDoesNotSilentlySelectAnOfflineEngine() = runBlocking {
        var used = false
        val offline = object : SpeechToText {
            override suspend fun availability(): SpeechAvailability { used = true; return SpeechAvailability.Ready }
            override fun listen() = flowOf<Hearing>(Hearing.Final("offline"))
        }
        val selected = SelectedSpeechToText(offline, offline) { SpeechEngine.OpenAi }
        assertEquals(SpeechAvailability.MissingCloudKey, selected.availability())
        assertFalse(used)
    }
}
