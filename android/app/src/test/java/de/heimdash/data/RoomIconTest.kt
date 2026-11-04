package de.heimdash.data

import org.junit.Assert.assertEquals
import org.json.JSONObject
import org.junit.Test

class RoomIconTest {
    @Test fun guessesFromGermanNames() {
        assertEquals(RoomIcon.Bath, RoomIcon.guess("Bad"))
        assertEquals(RoomIcon.Bath, RoomIcon.guess("Badezimmer"))
        assertEquals(RoomIcon.Hallway, RoomIcon.guess("Flur"))
        assertEquals(RoomIcon.Kitchen, RoomIcon.guess("Küche"))
        assertEquals(RoomIcon.Kitchen, RoomIcon.guess("Wohnküche"))
        assertEquals(RoomIcon.Living, RoomIcon.guess("Wohnzimmer"))
        assertEquals(RoomIcon.Bedroom, RoomIcon.guess("Schlafzimmer"))
        assertEquals(RoomIcon.Kids, RoomIcon.guess("Kinderzimmer"))
        assertEquals(RoomIcon.Office, RoomIcon.guess("Büro"))
        assertEquals(RoomIcon.Office, RoomIcon.guess("Arbeitszimmer"))
        assertEquals(RoomIcon.Garden, RoomIcon.guess("Außen"))
        assertEquals(RoomIcon.Dining, RoomIcon.guess("Esszimmer"))
    }

    @Test fun specificBeatsGeneral() {
        // Gäste-WC ist ein WC, kein Gästezimmer.
        assertEquals(RoomIcon.Wc, RoomIcon.guess("Gäste-WC"))
        assertEquals(RoomIcon.Guest, RoomIcon.guess("Gästezimmer"))
        assertEquals(RoomIcon.Room, RoomIcon.guess("Zimmer 3"))
    }

    @Test fun homeAssistantIconWinsUnlessGeneric() {
        assertEquals(RoomIcon.Living, RoomIcon.resolve("Raum A", "mdi:sofa", null))
        // Das Standard-Haus aus Home Assistant sagt nichts; dann gilt der Name.
        assertEquals(RoomIcon.Bath, RoomIcon.resolve("Bad", "mdi:home", null))
        assertEquals(RoomIcon.Bath, RoomIcon.resolve("Bad", "mdi:unbekannt", null))
        // Selbst gewählt geht immer vor.
        assertEquals(RoomIcon.Pool, RoomIcon.resolve("Bad", "mdi:sofa", RoomIcon.Pool))
    }

    @Test fun assistRunReadsHandlerAndPrefixesAudio() {
        val event = JSONObject("""{"type":"run-start","data":{"pipeline":"x","runner_data":{"stt_binary_handler_id":7,"timeout":300}}}""")
        assertEquals(7, AssistRun.handlerOf(event))
        assertEquals(null, AssistRun.handlerOf(JSONObject("""{"type":"run-start","data":{"runner_data":{"stt_binary_handler_id":null}}}""")))
        val sent = mutableListOf<ByteArray>()
        val run = AssistRun(1, send = { sent += it; true }, onClose = {})
        assertEquals(false, run.audio(byteArrayOf(1, 2)))
        run.handler = 7
        run.audio(byteArrayOf(1, 2, 3), count = 2)
        run.end()
        assertEquals(listOf(7, 1, 2), sent[0].map { it.toInt() })
        assertEquals(listOf(7), sent[1].map { it.toInt() })
    }
}
