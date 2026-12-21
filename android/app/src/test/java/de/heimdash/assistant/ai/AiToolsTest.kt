package de.heimdash.assistant.ai

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import de.heimdash.assistant.AssistantCoordinator
import de.heimdash.assistant.AssistantState
import de.heimdash.assistant.Hearing
import de.heimdash.assistant.SpeechAvailability
import de.heimdash.assistant.SpeechToText
import de.heimdash.data.ColorSupport
import de.heimdash.data.DeviceKind
import de.heimdash.data.HomeState
import de.heimdash.data.NamedColor
import de.heimdash.data.demoWeather
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class AiToolsTest {
    @get:Rule val language = AssistantLanguageRule()

    private class Said(val heard: String) : SpeechToText {
        override suspend fun availability() = SpeechAvailability.Ready
        override fun listen(): Flow<Hearing> = flowOf(Hearing.Final(heard))
    }

    /** Spielt pro Zug eine vorbereitete Runde ab; danach immer die letzte. */
    private class ScriptedProvider(private val rounds: List<List<AiEvent>>) : AiProvider {
        val requests = mutableListOf<AiRequest>()
        override fun turn(request: AiRequest): Flow<AiEvent> = flow {
            requests += request
            delay(5)
            rounds[minOf(requests.size - 1, rounds.lastIndex)].forEach { emit(it) }
        }
    }

    private class FakeMusic(override var status: String? = null) : MusicControl {
        val played = mutableListOf<String>()
        override val available = true
        override fun pause() { status = status?.replace("Läuft", "Pausiert") }
        override fun resume() { status = status?.replace("Pausiert", "Läuft") }
        override fun next() = Unit
        override fun previous() = Unit
        override suspend fun play(query: String): String? = query.takeIf { it != "nichts" }?.also {
            played += it
            status = "Läuft: $it"
        }
    }

    private fun call(name: String, input: String, id: String = "t1") = AiEvent.ToolCall(id, name, JSONObject(input))
    private fun tools(vararg calls: AiEvent.ToolCall) = calls.toList() + AiEvent.Finished(AiStop.ToolUse, AiUsage(), reply = "werkzeug")
    private fun answer(text: String) = listOf(AiEvent.Text(text), AiEvent.Finished(AiStop.Done, AiUsage(), reply = "antwort"))

    private fun run(
        heard: String,
        provider: ScriptedProvider,
        home: HomeState = HomeState(),
        music: MusicControl? = null,
        opened: MutableList<String> = mutableListOf(),
    ): AssistantCoordinator = runBlocking {
        val toolbox = AiToolbox(home, hereRoomId = { "kitchen" }, music = music, apps = mapOf("weather" to "Wetter"), openApp = { opened += it })
        val c = AssistantCoordinator(
            home, Said(heard), this, hereRoomId = { "kitchen" },
            silenceLimit = 300, listenLimit = 800, firstAnswerLimit = 500,
            ai = { AiAssistant(provider, toolbox) },
            followUps = 0,
        )
        c.start(micAllowed = true)
        withTimeout(3_000) {
            delay(20)
            while (c.active) delay(10)
        }
        c
    }

    @Test fun freeWishDimsTheRoomAndReportsBack() {
        val home = HomeState()
        val provider = ScriptedProvider(
            listOf(
                tools(call("set_lights", """{"room_ids":["kitchen"],"brightness":30}""")),
                answer("Erledigt, die Küche ist jetzt gemütlich gedimmt."),
            ),
        )
        val c = run("mach es in der küche kuschelig", provider, home)
        assertEquals(30, home.device("l3")!!.level)
        assertTrue(home.device("l4")!!.isOn)
        val state = c.state as AssistantState.Answer
        assertTrue(state.finished)
        assertEquals(listOf("Küche · 30 %"), state.actions)
        // Zweite Anfrage: Frage, Antwort mit Tool-Aufruf, Ergebnis, nur angehängt.
        val history = provider.requests[1].history
        assertEquals(3, history.size)
        assertEquals(AiTurn.Reply("werkzeug"), history[1])
        val result = (history[2] as AiTurn.ToolResults).results.single()
        assertEquals("t1", result.id)
        assertFalse(result.isError)
    }

    @Test fun colorHereAppliesToColorLightsAndNamesTheRest() {
        val home = HomeState()
        val i = home.devices.indexOfFirst { it.id == "l3" }
        home.devices[i] = home.devices[i].copy(colorSupport = ColorSupport.Full)
        val provider = ScriptedProvider(
            listOf(
                tools(call("set_lights", """{"room_ids":["kitchen"],"color":"blau"}""")),
                answer("Die Arbeitsplatte leuchtet jetzt blau."),
            ),
        )
        val c = run("mach es hier gemütlich blau", provider, home)
        assertEquals(NamedColor.Blue.color, home.device("l3")!!.color)
        assertEquals(null, home.device("l4")!!.color)
        val result = (provider.requests[1].history[2] as AiTurn.ToolResults).results.single()
        assertFalse(result.isError)
        assertTrue(result.content, result.content.contains("Esstisch"))
        assertEquals(listOf("Arbeitsplatte · Blau"), (c.state as AssistantState.Answer).actions)
        assertTrue(provider.requests[0].catalog!!.contains("Arbeitsplatte [l3], Licht, Farbe"))
    }

    @Test fun shortCommandsStayLocalWithAiConfigured() {
        // Farbe, Dimmen, Saugen, Wetter und Timer brauchen keine KI: Der Schnellpfad schaltet sofort.
        for (said in listOf("Licht auf blau", "Licht etwas dimmen", "Sauge die Küche", "Wie wird das Wetter morgen", "Timer 5 Minuten", "Wie lange noch",
            "Lauter", "Heizung auf 22 Grad", "Wie spät ist es", "Mach es gemütlich", "Wie warm ist es hier")) {
            val home = HomeState()
            val i = home.devices.indexOfFirst { it.id == "l3" }
            home.devices[i] = home.devices[i].copy(colorSupport = ColorSupport.Full)
            val provider = ScriptedProvider(listOf(answer("KI")))
            val c = run(said, provider, home)
            assertTrue(said, provider.requests.isEmpty())
            assertTrue("$said → ${c.state}", c.state is AssistantState.Done || c.state is AssistantState.Failed || c.state is AssistantState.Choose)
        }
    }

    @Test fun twoRoomsGoToTheAiInsteadOfHalfDone() {
        val home = HomeState()
        val provider = ScriptedProvider(
            listOf(
                tools(call("set_lights", """{"room_ids":["kitchen","living"],"on":false}""")),
                answer("Beide Räume sind aus."),
            ),
        )
        // Lokal würde „und“ verworfen und nur die Küche geschaltet.
        run("mach in der küche und im wohnzimmer das licht aus", provider, home)
        assertTrue(provider.requests.isNotEmpty())
        assertTrue(home.devices.filter { it.roomId in setOf("kitchen", "living") && it.kind == DeviceKind.Light }.none { it.isOn })
    }

    @Test fun inventedIdsAndLocksAreRejected() {
        val home = HomeState()
        val provider = ScriptedProvider(
            listOf(
                tools(
                    call("set_lights", """{"device_ids":["gibts_nicht"],"on":true}""", id = "a"),
                    call("set_lights", """{"device_ids":["k1"],"on":false}""", id = "b"),
                ),
                answer("Das geht leider nicht."),
            ),
        )
        run("schließ die haustür auf", provider, home)
        assertTrue(home.device("k1")!!.isOn)
        val results = (provider.requests[1].history[2] as AiTurn.ToolResults).results
        assertTrue(results.all { it.isError })
        assertTrue(results[1].content.contains("kein Licht"))
    }

    @Test fun actionsWithoutTextStillConfirm() {
        val provider = ScriptedProvider(
            listOf(
                tools(call("activate_scene", """{"scene_id":"movie"}""")),
                listOf(AiEvent.Finished(AiStop.Done, AiUsage(), reply = "leer")),
            ),
        )
        val c = run("zeit für einen film", provider)
        assertEquals(AssistantState.Done("zeit für einen film", "Film aktiviert"), c.state)
    }

    @Test fun replacingATimerAsksTheHuman() {
        val home = HomeState()
        home.timers.start(Duration.ofMinutes(5), "Nudeln")
        val provider = ScriptedProvider(listOf(tools(call("timer", """{"action":"start","seconds":600,"name":"Nudeln"}"""))))
        val c = run("die nudeln brauchen jetzt doch länger", provider, home)
        val state = c.state as AssistantState.Choose
        assertTrue(state.question.startsWith("Es läuft schon"))
        assertEquals(1, provider.requests.size)
    }

    @Test fun endlessToolLoopsStop() {
        val provider = ScriptedProvider(listOf(tools(call("get_home", "{}"))))
        val c = run("was ist los", provider)
        assertTrue(c.state is AssistantState.Failed)
        assertEquals(AssistantCoordinator.MaxToolRounds + 1, provider.requests.size)
    }

    @Test fun musicSearchAndPause() {
        val music = FakeMusic()
        val provider = ScriptedProvider(
            listOf(
                tools(call("music", """{"action":"play","query":"Queen"}""")),
                answer("Ich spiele Queen."),
            ),
        )
        val c = run("spiel was von queen", provider, music = music)
        assertEquals(listOf("Queen"), music.played)
        assertEquals(listOf("Queen"), (c.state as AssistantState.Answer).actions)
    }

    @Test fun pausingWithoutMusicIsAnError() = runBlocking {
        val toolbox = AiToolbox(HomeState(), music = FakeMusic())
        val outcome = toolbox.execute(call("music", """{"action":"pause"}""")) { error("kein Befehl") } as ToolOutcome.Result
        assertTrue(outcome.isError)
    }

    @Test fun openAppOnlyFromTheList() = runBlocking {
        val opened = mutableListOf<String>()
        val toolbox = AiToolbox(HomeState(), apps = mapOf("weather" to "Wetter"), openApp = { opened += it })
        val ok = toolbox.execute(call("open_app", """{"app":"weather"}""")) { error("kein Befehl") } as ToolOutcome.Result
        val bad = toolbox.execute(call("open_app", """{"app":"browser"}""")) { error("kein Befehl") } as ToolOutcome.Result
        assertFalse(ok.isError)
        assertTrue(bad.isError)
        assertEquals(listOf("weather"), opened)
    }

    @Test fun weatherForAPlaceShowsTheWeatherApp() = runBlocking {
        val asked = mutableListOf<String?>()
        val shown = mutableListOf<String>()
        val toolbox = AiToolbox(
            HomeState(),
            weather = { place -> asked += place; if (place == "Nirgendwo") null else demoWeather().copy(location = place ?: "Zuhause") },
            showApp = { shown += it },
        )
        val there = toolbox.execute(call("get_weather", """{"place":"Freiburg"}""")) { error("kein Befehl") } as ToolOutcome.Result
        val missing = toolbox.execute(call("get_weather", """{"place":"Nirgendwo"}""")) { error("kein Befehl") } as ToolOutcome.Result
        assertTrue(there.content.startsWith("Ort: Freiburg"))
        assertTrue(missing.isError)
        assertEquals(listOf("Freiburg", "Nirgendwo"), asked)
        assertEquals(listOf("weather"), shown)
    }

    @Test fun catalogIsStableAndHasIds() {
        val toolbox = AiToolbox(HomeState(), hereRoomId = { "kitchen" })
        val catalog = toolbox.catalog()
        assertEquals(catalog, toolbox.catalog())
        assertTrue(catalog.contains("Arbeitsplatte [l3], Licht"))
        assertTrue(catalog.contains("Das Tablet hängt in: Küche [kitchen]"))
        assertTrue(catalog.contains("Film [movie]"))
    }

    @Test fun vacuumToolSweepsRoomsAndAsksBeforeMopping() = runBlocking {
        val home = HomeState()
        val toolbox = AiToolbox(home)
        assertTrue(toolbox.catalog().contains("Räume des Saugers: Wohnzimmer [1], Küche [2]"))
        val dispatcher = de.heimdash.assistant.ActionDispatcher(home)
        var request = 0L
        val run: suspend (de.heimdash.assistant.intent.Command) -> de.heimdash.assistant.Outcome = { dispatcher.run(it, request++) }

        val bad = toolbox.execute(call("vacuum", """{"action":"start","room_ids":["99"]}"""), run) as ToolOutcome.Result
        assertTrue(bad.isError)

        val mop = toolbox.execute(call("vacuum", """{"action":"start","room_ids":["2"],"mop":true}"""), run)
        assertTrue("$mop", mop is ToolOutcome.Ask)
        assertEquals(de.heimdash.assistant.ActionDispatcher.MopQuestion, (mop as ToolOutcome.Ask).question)
        assertEquals(de.heimdash.data.VacuumActivity.Docked, home.device("v1")?.vacuum?.activity)

        val sweep = toolbox.execute(call("vacuum", """{"action":"start","room_ids":["2","4"]}"""), run) as ToolOutcome.Result
        assertFalse(sweep.content, sweep.isError)
        assertEquals("Saugroboter saugt Küche und Flur", sweep.shown)
        assertEquals(false, home.device("v1")?.vacuum?.mopping)

        val back = toolbox.execute(call("vacuum", """{"action":"return"}"""), run) as ToolOutcome.Result
        assertEquals("Saugroboter fährt zur Station", back.shown)
    }
}
