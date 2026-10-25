package de.heimdash.assistant

import de.heimdash.assistant.intent.Command
import de.heimdash.assistant.intent.Interpretation
import de.heimdash.assistant.intent.VoiceCommands
import de.heimdash.data.Device
import de.heimdash.data.HomeRemote
import de.heimdash.data.HomeState
import de.heimdash.data.Scene
import de.heimdash.data.TimerPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class ActionDispatcherTest {
    /** Nimmt Aufrufe entgegen wie Home Assistant; kann ablehnen oder schweigen. */
    private class FakeRemote(var mode: String = "ok") : HomeRemote {
        val calls = mutableListOf<String>()
        override fun toggle(device: Device) = Unit
        override fun setLevel(device: Device, level: Int) = Unit
        override fun setTarget(device: Device, target: Float) = Unit
        override fun activate(scene: Scene) = Unit
        override suspend fun setLights(ids: List<String>, on: Boolean, level: Int?) = answer("${if (on) "an" else "aus"} ${level ?: "-"} ${ids.joinToString(",")}")
        override suspend fun activateAndWait(scene: Scene) = answer("szene ${scene.id}")
        private suspend fun answer(call: String) {
            calls += call
            when (mode) {
                "reject" -> throw IllegalStateException("abgelehnt")
                "silent" -> withTimeout(10) { delay(1_000) }
            }
        }
    }

    private fun demo() = HomeState()
    private fun connected(remote: FakeRemote) = HomeState().apply { replaceWith(remote, rooms.toList(), devices.toList(), scenes.toList()) }

    private fun HomeState.say(text: String, here: String? = "kitchen"): Outcome = runBlocking {
        val i = VoiceCommands.interpret(text, voiceCatalog(here))
        check(i is Interpretation.Run) { "„$text“ → $i" }
        ActionDispatcher(this@say).run(i.command, requestId = 1)
    }

    @Test fun demoHomeIsUnderstood() {
        val home = demo()
        assertEquals(Outcome.Done("Arbeitsplatte an"), home.say("Arbeitsplatte an"))
        assertEquals(Outcome.Done("Küche aus"), home.say("Licht aus"))
        assertTrue(home.devicesIn("kitchen").filter { it.id in setOf("l3", "l4") }.none { it.isOn })
        assertEquals(Outcome.Done("Wohnzimmer · 30 %"), home.say("Wohnzimmer auf 30 Prozent"))
        assertEquals(30, home.device("l2")!!.level)
        assertEquals(Outcome.Done("Gartenlicht an"), home.say("Gartenlicht an"))
        assertEquals(Outcome.Done("Alle Lichter aus"), home.say("Alle Lichter aus"))
        assertTrue(home.devices.filter { it.kind == de.heimdash.data.DeviceKind.Light }.none { it.isOn })
        assertEquals(Outcome.Done("Kochen aktiviert"), home.say("Szene Kochen"))
        assertTrue(home.device("l3")!!.isOn)
    }

    @Test fun powerOnKeepsLightsOnInsteadOfToggling() {
        val home = demo()
        assertTrue(home.device("l1")!!.isOn)
        home.say("Deckenlicht an")
        assertTrue(home.device("l1")!!.isOn)
        assertEquals(80, home.device("l1")!!.level)
    }

    @Test fun stepsFromEachLightsOwnLevel() {
        val remote = FakeRemote()
        val home = connected(remote)
        // Wohnzimmer: Deckenlicht an 80 %, Stehlampe aus (40 %)
        assertEquals(Outcome.Done("Wohnzimmer heller"), home.say("Wohnzimmer heller"))
        assertEquals(listOf("an 100 l1", "an 20 l2"), remote.calls)
        assertEquals(Outcome.Done("Deckenlicht · 80 %"), home.say("Deckenlicht dunkler", here = "living"))
    }

    @Test fun roomIsOneCallToHomeAssistant() {
        val remote = FakeRemote()
        val home = connected(remote)
        home.say("Küche auf 40 Prozent")
        home.say("Licht im Wohnzimmer aus")
        home.say("Szene Film")
        assertEquals(listOf("an 40 l3,l4", "aus - l1,l2", "szene movie"), remote.calls)
    }

    @Test fun reportsRejectionAndSilence() {
        val remote = FakeRemote("reject")
        val home = connected(remote)
        assertEquals(Outcome.Failed("Home Assistant hat abgelehnt"), home.say("Licht aus"))
        remote.mode = "silent"
        assertEquals(Outcome.Failed("Home Assistant hat nicht geantwortet"), home.say("Licht aus"))
    }

    @Test fun runsEachRequestOnlyOnce() = runBlocking {
        val remote = FakeRemote()
        val home = connected(remote)
        val dispatcher = ActionDispatcher(home)
        val command = Command.SetPower(listOf("l3"), false)
        assertTrue(dispatcher.run(command, 7) is Outcome.Done)
        assertEquals(Outcome.Duplicate, dispatcher.run(command, 7))
        assertTrue(dispatcher.run(command, 8) is Outcome.Done)
        assertEquals(2, remote.calls.size)
    }

    @Test fun timer() = runBlocking {
        val home = demo()
        val d = ActionDispatcher(home)
        assertEquals(Outcome.Done("Es läuft kein Timer", answer = true), d.run(Command.QueryTimer, 1))
        assertEquals(Outcome.Failed("Es läuft kein Timer"), d.run(Command.PauseTimer, 2))
        assertEquals(Outcome.Done("Timer 5 Minuten"), d.run(Command.StartTimer(Duration.ofMinutes(5)), 3))
        assertEquals(TimerPhase.Active, home.timer.phase)
        val replace = d.run(Command.StartTimer(Duration.ofMinutes(10)), 4)
        assertTrue(replace is Outcome.Confirm && replace.question.startsWith("Es läuft noch ein Timer (5 Minuten)"))
        assertEquals(Outcome.Done("Timer 10 Minuten"), d.run((replace as Outcome.Confirm).command, 5))
        assertEquals(Outcome.Done("Timer pausiert"), d.run(Command.PauseTimer, 6))
        assertEquals(Outcome.Done("Pausiert, noch 10 Minuten", answer = true), d.run(Command.QueryTimer, 7))
        assertEquals(Outcome.Done("Timer läuft weiter"), d.run(Command.ResumeTimer, 8))
        assertEquals(Outcome.Done("Timer beendet"), d.run(Command.CancelTimer, 9))
        assertEquals(TimerPhase.Idle, home.timer.phase)
    }

    @Test fun spokenDurations() {
        assertEquals("1 Stunde 30 Minuten", ActionDispatcher.spoken(Duration.ofMinutes(90)))
        assertEquals("45 Sekunden", ActionDispatcher.spoken(Duration.ofSeconds(45)))
        assertEquals("2 Minuten 30 Sekunden", ActionDispatcher.spoken(Duration.ofSeconds(150)))
        assertEquals("1 Minute", ActionDispatcher.spoken(Duration.ofMillis(59_100)))
    }
}
