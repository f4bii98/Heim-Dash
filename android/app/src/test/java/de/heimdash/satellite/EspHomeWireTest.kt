package de.heimdash.satellite

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Referenzbytes aus aioesphomeapi (`api_pb2`, protobuf), damit Home Assistant genau das liest, was gemeint ist. */
class EspHomeWireTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private val identity = SatelliteIdentity("heimdash-abc123", "HeimDash Pad", "02:00:00:AB:C1:23", "Pad", "Honor", "1.0")

    @Test fun voiceRequestMatchesProtobuf() {
        assertArrayEquals(hex("080122051d0000803f2a094f6b6179204e616275"), EspCodec.voiceRequest(true, "", "Okay Nabu"))
    }

    @Test fun helloMatchesProtobuf() {
        assertArrayEquals(hex("0801100e1a0c4865696d4461736820312e30220f6865696d646173682d616263313233"), EspCodec.helloResponse(identity))
    }

    @Test fun configurationMatchesProtobuf() {
        assertArrayEquals(
            hex("0a1a0a096f6b61795f6e61627512094f6b6179204e6162751a02656e12096f6b61795f6e6162751801"),
            EspCodec.configuration(listOf("okay_nabu" to "Okay Nabu"), listOf("okay_nabu")),
        )
    }

    @Test fun readsEvent() {
        val e = EspCodec.parseEvent(hex("080412100a047465787412084c6963687420616e"))
        assertEquals(VoiceEvent.SttEnd, e.type)
        assertEquals("Licht an", e.data["text"])
    }

    @Test fun readsAnnouncement() {
        val a = EspCodec.parseAnnounce(hex("0a0e687474703a2f2f782f612e6d7033120548616c6c6f2001"))
        assertEquals(AnnounceMessage("http://x/a.mp3", "Hallo", "", startConversation = true), a)
    }

    @Test fun voiceResponseError() {
        assertTrue(EspCodec.parseVoiceResponse(ByteArray(0)))
        assertFalse(EspCodec.parseVoiceResponse(ProtoWriter().bool(2, true).toByteArray()))
    }

    @Test fun deviceInfoCarriesVoiceFeatures() {
        val fields = protoFields(EspCodec.deviceInfo(identity, 53))
        assertEquals("heimdash-abc123", fields.first { it.number == 2 }.string)
        assertEquals("02:00:00:AB:C1:23", fields.first { it.number == 3 }.string)
        assertEquals(53, fields.first { it.number == 17 }.int)
    }

    @Test fun framesRoundTrip() {
        val out = ByteArrayOutputStream()
        val big = ByteArray(300) { it.toByte() }
        EspHomeFraming.write(out, EspMsg.VoiceAssistantAudio, EspCodec.audio(big, big.size))
        EspHomeFraming.write(out, EspMsg.PingRequest, ByteArray(0))
        val bytes = out.toByteArray()
        // 0x00, Länge 303 als Varint (af 02), Typ 106 (6a)
        assertArrayEquals(hex("00af026a"), bytes.copyOfRange(0, 4))
        val input = ByteArrayInputStream(bytes)
        val first = EspHomeFraming.read(input)!!
        assertEquals(EspMsg.VoiceAssistantAudio, first.type)
        assertArrayEquals(big, protoFields(first.payload).first { it.number == 1 }.data)
        val second = EspHomeFraming.read(input)!!
        assertEquals(EspMsg.PingRequest, second.type)
        assertEquals(0, second.payload.size)
        assertEquals(null, EspHomeFraming.read(input))
    }

    @Test fun selectMatchesProtobuf() {
        assertArrayEquals(
            hex("0a0761757367616265157074756f1a07417573676162652a0b6d64693a737065616b657232065461626c65743205536f6e6f734001"),
            EspCodec.listSelect("ausgabe", 0x6F757470, "Ausgabe", "mdi:speaker", listOf("Tablet", "Sonos")),
        )
        assertArrayEquals(hex("0d7074756f1205536f6e6f73"), EspCodec.selectState(0x6F757470, "Sonos"))
        assertEquals(0x6F757470 to "Sonos", EspCodec.parseSelectCommand(hex("0d7074756f1205536f6e6f73")))
    }

    @Test fun actionCarriesDataAndCallId() {
        val f = protoFields(EspCodec.action("media_player.play_media", mapOf("entity_id" to "media_player.sonos", "announce" to "true"), 7))
        assertEquals("media_player.play_media", f.first { it.number == 1 }.string)
        val data = f.filter { it.number == 2 }.map { protoFields(it.data!!).let { m -> m[0].string to m[1].string } }
        assertEquals(listOf("entity_id" to "media_player.sonos", "announce" to "true"), data)
        assertEquals(7, f.first { it.number == 6 }.int)
        assertEquals(Triple(7, true, ""), EspCodec.parseActionResponse(ProtoWriter().uint(1, 7).bool(2, true).toByteArray()))
    }
}
