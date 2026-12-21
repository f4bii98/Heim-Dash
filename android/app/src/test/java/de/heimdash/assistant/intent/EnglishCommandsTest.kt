package de.heimdash.assistant.intent

import de.heimdash.assistant.AssistantLanguageRule
import de.heimdash.assistant.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Dieselben Befehle auf Englisch: gleiche [Command]s wie beim Deutschen, nur andere Sätze. */
class EnglishCommandsTest {
    @get:Rule val language = AssistantLanguageRule(Lang.En)

    private val home = Catalog(
        rooms = listOf(
            Catalog.Room("lr", "Living Room", aliases = listOf("Lounge")),
            Catalog.Room("ki", "Kitchen"),
            Catalog.Room("be", "Bedroom"),
            Catalog.Room("ba", "Bathroom"),
        ),
        devices = listOf(
            Catalog.Device("lr_ceiling", "Ceiling light", "lr", isLight = true),
            Catalog.Device("lr_floor", "Floor lamp", "lr", isLight = true),
            Catalog.Device("ki_ceiling", "Ceiling light", "ki", isLight = true),
            Catalog.Device("be_night", "Nightstand", "be", isLight = true),
            Catalog.Device("garden", "Garden light", null, isLight = true),
            Catalog.Device("lr_tv", "Television", "lr", isLight = false),
        ),
        scenes = listOf(
            Catalog.Scene("movie", "Movie night"),
            Catalog.Scene("good_night", "Good night"),
        ),
        hereRoomId = "ki",
        vacuums = listOf(
            Catalog.Vacuum(
                "robbi", "Robbi",
                rooms = listOf(Catalog.Room("1", "Living Room"), Catalog.Room("2", "Kitchen"), Catalog.Room("3", "Bedroom")),
            ),
        ),
    )

    /** Kurzschreibweise des Ergebnisses, damit die Tabellen lesbar bleiben. */
    private fun describe(i: Interpretation): String = when (i) {
        is Interpretation.Run -> describe(i.command)
        is Interpretation.Clarify -> "? " + i.options.joinToString(" | ") { it.label }
        is Interpretation.Refused -> "nein"
        is Interpretation.NotUnderstood -> "-"
    }

    private fun describe(c: Command): String = when (c) {
        is Command.StartTimer -> "timer ${c.duration.seconds}s" + named(c.name)
        is Command.QueryTimer -> "timer?" + named(c.name)
        is Command.PauseTimer -> "timer pause" + named(c.name)
        is Command.ResumeTimer -> "timer weiter" + named(c.name)
        is Command.CancelTimer -> (if (c.all) "timer alle ab" else "timer ab") + named(c.name)
        is Command.SetPower -> (if (c.on) "an " else "aus ") + c.deviceIds.joinToString(",")
        is Command.SetLevel -> "${c.percent}% " + c.deviceIds.joinToString(",")
        is Command.StepLevel -> (if (c.delta > 0) "+ " else "- ") + c.deviceIds.joinToString(",")
        is Command.ActivateScene -> "szene ${c.sceneId}"
        is Command.SetColor -> "farbe ${de.heimdash.data.NamedColor.closest(c.color)?.key}" + (c.percent?.let { " $it%" } ?: "") +
            " " + c.deviceIds.joinToString(",")
        is Command.Vacuum -> "sauger ${c.command.name.lowercase()}${if (c.mop) " wischen" else ""} ${c.vacuumId}"
        is Command.CleanRooms -> "${if (c.mop) "wischen" else "saugen"} ${c.roomIds.joinToString(",")} ${c.vacuumId}"
        is Command.QueryWeather -> "wetter ${c.day}"
        is Command.Cover -> "rollo ${c.action}" + (c.position?.let { " $it" } ?: "") + " " + c.deviceIds.joinToString(",")
        is Command.Climate -> "heizung " + (c.temperature?.let { "$it" } ?: c.delta?.let { if (it > 0) "+" else "-" } ?: c.mode) +
            " " + c.deviceIds.joinToString(",")
        is Command.QueryClimate -> (if (c.humidity) "feuchte? " else "temperatur? ") + c.roomId
        is Command.Media -> "musik " + c.action.toString().lowercase()
        is Command.QueryTime -> if (c.date) "datum?" else "uhrzeit?"
        Command.Dismiss -> "schluss"
    }

    private fun named(name: String?) = name?.let { " $it" }.orEmpty()

    private fun check(cases: List<Pair<String, String>>, catalog: Catalog = home) {
        val failures = cases.mapNotNull { (said, expected) ->
            val actual = describe(VoiceCommands.interpret(said, catalog))
            if (actual == expected) null else "\"$said\": expected <$expected>, was <$actual>"
        }
        assertTrue(failures.joinToString("\n", prefix = "${failures.size} of ${cases.size} wrong:\n"), failures.isEmpty())
    }

    @Test fun timers() = check(
        listOf(
            "timer 5 minutes" to "timer 300s",
            "set a timer for five minutes" to "timer 300s",
            "set a timer for ten minutes please" to "timer 600s",
            "timer for one minute" to "timer 60s",
            "timer 90 seconds" to "timer 90s",
            "timer thirty seconds" to "timer 30s",
            "set a timer for half an hour" to "timer 1800s",
            "timer an hour and a half" to "timer 5400s",
            "timer two and a half minutes" to "timer 150s",
            "five minutes" to "timer 300s",
            "set a pizza timer for 12 minutes" to "timer 720s Pizza",
            "how long is left on the timer" to "timer?",
            "pause the timer" to "timer pause",
            "resume the timer" to "timer weiter",
            "cancel the timer" to "timer ab",
            "cancel all timers" to "timer alle ab",
        ),
    )

    @Test fun lights() = check(
        listOf(
            "turn on the ceiling light in the living room" to "an lr_ceiling",
            "turn off the lights in the living room" to "aus lr_ceiling,lr_floor",
            "lights on" to "an ki_ceiling",
            "turn off the lights everywhere" to "aus lr_ceiling,lr_floor,ki_ceiling,be_night,garden",
            "turn on the floor lamp" to "an lr_floor",
            "dim the living room to 30 percent" to "30% lr_ceiling,lr_floor",
            "set the lights to fifty percent" to "50% ki_ceiling",
            "brighter" to "+ ki_ceiling",
            "dimmer" to "- ki_ceiling",
            "activate movie night" to "szene movie",
            "good night scene" to "szene good_night",
        ),
    )

    @Test fun vacuumWeatherTimeDismissal() = check(
        listOf(
            "start the vacuum" to "sauger start robbi",
            "vacuum the kitchen" to "saugen 2 robbi",
            "send the vacuum home" to "sauger return robbi",
            "what's the weather like" to "wetter 0",
            "what time is it" to "uhrzeit?",
            "what's the date today" to "datum?",
            "thanks that's all" to "schluss",
        ),
    )

    @Test fun unknownIsNotUnderstood() = check(listOf("blah blah dishwasher" to "-"))

    @Test fun shoppingEnglish() {
        val lang = CommandLanguages.of(Lang.En)
        assertEquals(listOf("milk"), lang.shoppingItems("add milk to the shopping list")?.map { it.lowercase() })
    }
}
