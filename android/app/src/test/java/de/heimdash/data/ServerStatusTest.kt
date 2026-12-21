package de.heimdash.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerStatusTest {
    private fun player(id: String, state: String, attrs: String) =
        JSONObject("""{"entity_id":"$id","state":"$state","attributes":$attrs}""")

    @Test
    fun streamsNurPlexUndNurWennAktiv() {
        val list = ServerStatus.streams(
            listOf(
                player("media_player.plex_tv", "playing", """{"media_title":"Pilot","media_series_title":"Serie","username":"anna","friendly_name":"Plex (TV)"}"""),
                player("media_player.plex_tablet", "idle", """{"media_title":"X"}"""),
                player("media_player.wohnzimmer", "playing", """{"media_title":"Y"}"""),
                player("media_player.plex_phone", "paused", """{"media_title":"Film","username":"ben"}"""),
            ),
        )
        assertEquals(listOf("Serie – Pilot", "Film"), list.map { it.title })
        assertEquals(listOf(true, false), list.map { it.playing })
        assertEquals("TV", list[0].device)
    }

    @Test
    fun adresseWirdZerlegt() {
        assertEquals("plex.example.com" to 32400, ServerStatus.parseAddress("plex.example.com"))
        assertEquals("10.0.0.5" to 8096, ServerStatus.parseAddress(" 10.0.0.5:8096 "))
        assertEquals("plex.example.com" to 443, ServerStatus.parseAddress("https://plex.example.com/web"))
        assertEquals("plex.example.com" to 80, ServerStatus.parseAddress("http://plex.example.com"))
        assertNull(ServerStatus.parseAddress(""))
        assertNull(ServerStatus.parseAddress("host:abc"))
    }

    @Test
    fun serverAdresseUeberlebtSpeichern() {
        val faces = listOf(FaceConfig(1, FaceKind.Server, serverAddress = "plex.example.com:32400"), FaceConfig(2, FaceKind.Car))
        var id = 0L
        val back = decodeFaces(encodeFaces(faces)) { id++ }!!
        assertEquals("plex.example.com:32400", back[0].serverAddress)
        assertEquals("", back[1].serverAddress)
    }
}
