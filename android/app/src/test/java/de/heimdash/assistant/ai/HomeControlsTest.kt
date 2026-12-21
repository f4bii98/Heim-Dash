package de.heimdash.assistant.ai

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import de.heimdash.data.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HomeControlsTest {
    @get:Rule val language = AssistantLanguageRule()

    private fun call(name: String, json: String) = AiEvent.ToolCall("call", name, JSONObject(json))
    private suspend fun AiToolbox.invoke(name: String, json: String) = execute(call(name, json)) { error("No local command expected") } as ToolOutcome.Result

    @Test fun climateAndCoversResolveRoomsAndPreserveOtherDeviceTypes() = runBlocking {
        val home = HomeState()
        val toolbox = AiToolbox(home, hereRoomId = { "living" })
        assertFalse(toolbox.invoke("set_climate", """{"temperature":22,"mode":"heat"}""").isError)
        assertEquals(22f, home.device("c1")!!.target)
        assertFalse(toolbox.invoke("set_covers", """{"room_ids":["living"],"action":"position","position":35}""").isError)
        assertEquals(35, home.device("b1")!!.level)
        assertTrue(home.device("k1")!!.isOn)
        assertEquals(80, home.device("l1")!!.level)
    }

    @Test fun inventedIdsWrongTypesAndOutOfRangeValuesHaveNoEffect() = runBlocking {
        val home = HomeState()
        val before = home.devices.toList()
        val toolbox = AiToolbox(home)
        assertTrue(toolbox.invoke("set_climate", """{"device_ids":["c1"],"temperature":60}""").isError)
        assertTrue(toolbox.invoke("set_covers", """{"device_ids":["b1"],"action":"position","position":101}""").isError)
        assertTrue(toolbox.invoke("set_covers", """{"device_ids":["k1"],"action":"open"}""").isError)
        assertTrue(toolbox.invoke("set_climate", """{"device_ids":["invented"],"temperature":22}""").isError)
        assertEquals(before, home.devices.toList())
    }

    @Test fun rejectedRemoteCommandIsNotReportedAsSuccess() = runBlocking {
        val remote = object : HomeRemote {
            override fun toggle(device: Device) = Unit
            override fun setLevel(device: Device, level: Int) = Unit
            override fun setTarget(device: Device, target: Float) = Unit
            override fun activate(scene: Scene) = Unit
            override suspend fun setLights(ids: List<String>, on: Boolean, level: Int?) = Unit
            override suspend fun activateAndWait(scene: Scene) = Unit
            override suspend fun controlClimate(ids: List<String>, temperature: Float?, mode: String?) { error("Rejected") }
        }
        val home = HomeState().apply { replaceWith(remote, rooms.toList(), devices.toList(), scenes.toList()) }
        val before = home.device("c1")
        val result = AiToolbox(home).invoke("set_climate", """{"device_ids":["c1"],"temperature":23}""")
        assertTrue(result.isError)
        assertEquals(before, home.device("c1"))
    }

    @Test fun relativeVolumeUsesTheActiveOutputAndRejectsContradictoryInput() = runBlocking {
        val music = object : MusicControl {
            override val available = true
            override val status = "Läuft"
            override var volume: Int? = 50
            override fun pause() = Unit
            override fun resume() = Unit
            override fun next() = Unit
            override fun previous() = Unit
            override suspend fun play(query: String): String? = null
            override suspend fun setVolume(percent: Int): Boolean { volume = percent; return true }
        }
        val toolbox = AiToolbox(HomeState(), music = music)
        assertFalse(toolbox.invoke("music", """{"action":"volume","change":-20}""").isError)
        assertEquals(30, music.volume)
        assertTrue(toolbox.invoke("music", """{"action":"volume","percent":80,"change":10}""").isError)
        assertEquals(30, music.volume)
    }
}
