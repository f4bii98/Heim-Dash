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

    @Test fun cancellingKitchenTimersKeepsScheduledAlerts() = runBlocking {
        val home = HomeState()
        home.timers.start(Duration.ofMinutes(5))
        val alarm = home.timers.start(Duration.ofHours(10), "Morgen", de.heimdash.data.TimerKind.Alarm)
        val dispatcher = ActionDispatcher(home)
        dispatcher.run(Command.CancelTimer(all = true), 1)
        assertEquals(listOf(alarm), home.timers.entries.toList())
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
        assertEquals(Outcome.Done("Es läuft kein Timer", answer = true), d.run(Command.QueryTimer(), 1))
        assertEquals(Outcome.Failed("Es läuft kein Timer"), d.run(Command.PauseTimer(), 2))
        assertEquals(Outcome.Done("Timer 5 Minuten"), d.run(Command.StartTimer(Duration.ofMinutes(5)), 3))
        assertEquals(TimerPhase.Running, home.timers.entries.single().phase)
        assertEquals(Outcome.Done("Timer pausiert"), d.run(Command.PauseTimer(), 6))
        assertEquals(Outcome.Done("Pausiert, noch 5 Minuten", answer = true), d.run(Command.QueryTimer(), 7))
        assertEquals(Outcome.Done("Timer läuft weiter"), d.run(Command.ResumeTimer(), 8))
        assertEquals(Outcome.Done("Timer beendet"), d.run(Command.CancelTimer(), 9))
        assertTrue(home.timers.entries.isEmpty())
    }

    @Test fun namedTimers() = runBlocking {
        val home = demo()
        val d = ActionDispatcher(home)
        assertEquals(Outcome.Done("Pizza-Timer 10 Minuten"), d.run(Command.StartTimer(Duration.ofMinutes(10), "Pizza"), 1))
        assertEquals(Outcome.Done("Eier-Timer 7 Minuten"), d.run(Command.StartTimer(Duration.ofMinutes(7), "Eier"), 2))
        assertEquals(2, home.timers.entries.size)

        // Gleicher Name: erst fragen, dann ersetzen.
        val replace = d.run(Command.StartTimer(Duration.ofMinutes(12), "pizza"), 3)
        assertTrue(replace is Outcome.Confirm && replace.question.startsWith("Es läuft schon ein Pizza-Timer (10 Minuten)"))
        assertEquals(Outcome.Done("pizza-Timer 12 Minuten"), d.run((replace as Outcome.Confirm).command, 4))
        assertEquals(2, home.timers.entries.size)

        val query = d.run(Command.QueryTimer("Eier"), 5) as Outcome.Done
        assertEquals("Eier-Timer: noch 7 Minuten", query.text)
        val all = d.run(Command.QueryTimer(), 6) as Outcome.Done
        assertTrue(all.text, all.text.startsWith("Eier noch 7 Minuten, pizza noch 12 Minuten") || all.text.startsWith("Eier noch 7 Minuten, pizza noch 11 Minuten"))
        assertEquals(Outcome.Failed("Kein Nudeln-Timer"), d.run(Command.CancelTimer("Nudeln"), 7))

        // Ohne Namen und mit zwei Timern: nachfragen, welcher.
        val which = d.run(Command.CancelTimer(), 8) as Outcome.Choose
        assertEquals(listOf("Eier", "pizza", "Alle"), which.options.map { it.label.substringBefore(" ·") })
        assertEquals(Outcome.Done("Eier-Timer beendet"), d.run(which.options.first().command, 9))
        assertEquals(Outcome.Done("pizza-Timer pausiert"), d.run(Command.PauseTimer(), 10))
        assertEquals(Outcome.Done("Alle Timer beendet"), d.run(Command.CancelTimer(all = true), 11))
    }

    @Test fun stopsRingingTimer() = runBlocking {
        val home = demo()
        val d = ActionDispatcher(home)
        home.timers.start(Duration.ofMinutes(1), "Tee")
        home.timers.start(Duration.ofMinutes(30), "Braten")
        home.timers.tick(java.time.Instant.now().plusSeconds(61))
        assertEquals(Outcome.Done("Timer gestoppt"), d.run(Command.CancelTimer(), 1))
        assertEquals(listOf("Braten"), home.timers.entries.map { it.name })
    }

    @Test fun spokenDurations() {
        assertEquals("1 Stunde 30 Minuten", ActionDispatcher.spoken(Duration.ofMinutes(90)))
        assertEquals("45 Sekunden", ActionDispatcher.spoken(Duration.ofSeconds(45)))
        assertEquals("2 Minuten 30 Sekunden", ActionDispatcher.spoken(Duration.ofSeconds(150)))
        assertEquals("1 Minute", ActionDispatcher.spoken(Duration.ofMillis(59_100)))
    }

    @Test fun vacuumCleansSpokenRoomsLocally() {
        val home = demo()
        assertEquals(Outcome.Done("Saugroboter saugt Küche und Flur"), home.say("Sauge die Küche und den Flur"))
        assertEquals(de.heimdash.data.VacuumActivity.Cleaning, home.device("v1")?.vacuum?.activity)
        assertEquals(Outcome.Done("Saugroboter pausiert"), home.say("Saugroboter stopp"))
        assertEquals(Outcome.Done("Saugroboter fährt zur Station"), home.say("Saugroboter nach Hause"))
        assertEquals(Outcome.Done("Saugroboter ist schon an der Station"), home.say("Saugroboter zur Ladestation"))
    }

    @Test fun colorOnlyForCapableLights() = runBlocking {
        val home = demo()
        val noColor = home.say("Licht auf blau")
        assertTrue("$noColor", noColor is Outcome.Failed)
        home.updateDevice(home.device("l3")!!.copy(colorSupport = de.heimdash.data.ColorSupport.Full))
        assertEquals(Outcome.Done("Arbeitsplatte · Blau"), home.say("Licht auf blau"))
        assertEquals(de.heimdash.data.NamedColor.Blue.color, home.device("l3")?.color)
    }

    @Test fun weatherAnswersWithoutAi() = runBlocking {
        val now = java.time.LocalDateTime.of(2026, 11, 14, 9, 0)
        val report = de.heimdash.data.demoWeather(now)
        val dispatcher = ActionDispatcher(demo(), weather = { report }, today = { now.toLocalDate() })
        val today = dispatcher.run(Command.QueryWeather(0), requestId = 1)
        assertTrue("$today", today is Outcome.Done && today.answer && today.text.startsWith("Jetzt ${report.temp} °C"))
        val tomorrow = dispatcher.run(Command.QueryWeather(1), requestId = 2) as Outcome.Done
        val forecast = report.daily.first { it.date == now.toLocalDate().plusDays(1) }
        assertTrue(tomorrow.text, tomorrow.text.startsWith("Morgen ${forecast.low} bis ${forecast.high} °C"))
        val none = ActionDispatcher(demo()).run(Command.QueryWeather(0), requestId = 3)
        assertTrue(none is Outcome.Failed)
    }
}
