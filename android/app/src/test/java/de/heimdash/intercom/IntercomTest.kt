package de.heimdash.intercom

import de.heimdash.assistant.intent.Catalog
import de.heimdash.assistant.intent.IntercomCommand
import de.heimdash.data.Device
import de.heimdash.data.DeviceKind
import de.heimdash.data.HaMusicPlayer
import de.heimdash.data.Room
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntercomTest {
    private val rooms = listOf(Catalog.Room("kitchen", "Küche"), Catalog.Room("living", "Wohnzimmer", listOf("Stube")))

    @Test fun `Durchsage oeffnet an alle`() {
        assertEquals(IntercomCommand.Request(), IntercomCommand.parse("Durchsage", rooms))
        assertEquals(IntercomCommand.Request(), IntercomCommand.parse("Mach eine Durchsage an alle", rooms))
        assertEquals(IntercomCommand.Request(), IntercomCommand.parse("Gegensprechen", rooms))
    }

    @Test fun `Durchsage mit Raum waehlt ihn vor`() {
        assertEquals("kitchen", IntercomCommand.parse("Durchsage in die Küche", rooms)?.roomId)
        assertEquals("living", IntercomCommand.parse("Mach eine Durchsage in der Stube", rooms)?.roomId)
    }

    @Test fun `Fragen zur Durchsage gehen weiter`() {
        assertNull(IntercomCommand.parse("Was ist eine Durchsage?", rooms))
        assertNull(IntercomCommand.parse("Licht in der Küche an", rooms))
    }

    private fun player(id: String, name: String, platform: String = "sonos", features: Int = 512 or (1 shl 20), attrs: JSONObject = JSONObject()) =
        HaMusicPlayer(id, name, platform, "idle", attrs.put("supported_features", features))

    @Test fun `Ziele ohne Fernseher, YouTube-Steuerung und eigenes Tablet`() {
        val players = listOf(
            player("media_player.kueche", "Küche Sonos"),
            player("media_player.tv", "Fernseher"),
            player("media_player.ytube", "YouTube", platform = "ytube_music_player"),
            player("media_player.flur_tablet", "Flur-Tablet", platform = IntercomChoices.TabletPlatform, features = 512),
            player("media_player.ich", "Ich", platform = IntercomChoices.TabletPlatform, attrs = JSONObject().put("tablet_id", "abc")),
        )
        val devices = listOf(
            Device("media_player.kueche", "Küche Sonos", "kitchen", DeviceKind.Speaker, isOn = false),
            Device("media_player.tv", "Fernseher", "living", DeviceKind.Tv, isOn = false),
        )
        val choices = IntercomChoices.from(players, devices, listOf(Room("kitchen", "Küche"), Room("living", "Wohnzimmer")), ownTabletId = "abc")
        assertEquals(listOf("media_player.kueche", "media_player.flur_tablet"), choices.speakers.map { it.entityId })
        assertTrue(choices.speakers[0].announce)
        assertTrue(choices.speakers[1].tablet)
        assertEquals(listOf(IntercomTarget.Room("kitchen", "Küche")), choices.rooms)
        assertEquals(IntercomTarget.Everywhere, choices.targets.first())
        assertEquals(1, choices.resolve(IntercomTarget.Room("kitchen", "Küche")).size)
        assertEquals(IntercomTarget.Room("kitchen", "Küche"), choices.target(Intercom.Preset.Room("kitchen")))
        assertEquals(IntercomTarget.Everywhere, choices.target(Intercom.Preset.Room("bad")))
    }

    @Test fun `WAV-Kopf und Lautstaerke`() {
        val wav = IntercomAudio.wav(ShortArray(16_000) { 1000 }, 16_000)
        assertEquals(44 + 32_000, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        val louder = IntercomAudio.normalized(shortArrayOf(1000, -1000))
        assertEquals(6000, louder[0].toInt())
        assertEquals(0f, IntercomAudio.level(0.0))
        assertEquals(1f, IntercomAudio.level(0.5))
        assertNotNull(louder)
    }
}
