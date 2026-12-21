package de.heimdash.assistant.intent

import org.junit.Rule
import de.heimdash.assistant.AssistantLanguageRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandsTest {
    @get:Rule val language = AssistantLanguageRule()

    private val home = Catalog(
        rooms = listOf(
            Catalog.Room("wz", "Wohnzimmer", aliases = listOf("Stube")),
            Catalog.Room("kue", "Küche"),
            Catalog.Room("sz", "Schlafzimmer"),
            Catalog.Room("kz", "Kinderzimmer"),
            Catalog.Room("bad", "Bad"),
            Catalog.Room("flur", "Flur"),
        ),
        devices = listOf(
            Catalog.Device("wz_decke", "Deckenlicht", "wz", isLight = true),
            Catalog.Device("wz_steh", "Stehlampe", "wz", isLight = true),
            Catalog.Device("wz_lese", "Leselampe", "wz", isLight = true),
            Catalog.Device("kue_decke", "Deckenlicht", "kue", isLight = true),
            Catalog.Device("kue_schrank", "Unterschrankbeleuchtung", "kue", isLight = true, aliases = listOf("Arbeitslicht")),
            Catalog.Device("sz_nacht", "Nachttisch", "sz", isLight = true),
            Catalog.Device("kz_stern", "Sternenhimmel", "kz", isLight = true),
            Catalog.Device("bad_spiegel", "Spiegel", "bad", isLight = true),
            Catalog.Device("garten", "Gartenlicht", null, isLight = true),
            Catalog.Device("wz_tv", "Fernseher", "wz", isLight = false),
            Catalog.Device("tuer", "Haustür", "flur", isLight = false),
        ),
        scenes = listOf(
            Catalog.Scene("filmabend", "Filmabend"),
            Catalog.Scene("gute_nacht", "Gute Nacht"),
            Catalog.Scene("kochen", "Kochen"),
            Catalog.Scene("party", "Party"),
        ),
        hereRoomId = "kue",
        vacuums = listOf(
            Catalog.Vacuum(
                "robbi", "Saugroboter Robbi",
                rooms = listOf(
                    Catalog.Room("1", "Wohnzimmer"), Catalog.Room("2", "Küche"), Catalog.Room("3", "Schlafzimmer"),
                    Catalog.Room("4", "Flur"), Catalog.Room("5", "Kinderzimmer"),
                ),
            ),
        ),
    )
    private val nowhere = home.copy(hereRoomId = null)

    private val wz = "wz_decke,wz_steh,wz_lese"
    private val kue = "kue_decke,kue_schrank"
    private val all = "wz_decke,wz_steh,wz_lese,kue_decke,kue_schrank,sz_nacht,kz_stern,bad_spiegel,garten"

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
            if (actual == expected) null else "„$said“: erwartet <$expected>, war <$actual>"
        }
        assertTrue(failures.joinToString("\n", prefix = "${failures.size} von ${cases.size} falsch:\n"), failures.isEmpty())
    }

    @Test fun timerStart() = check(
        listOf(
            "Timer 5 Minuten" to "timer 300s",
            "Timer fünf Minuten" to "timer 300s",
            "Stell einen Timer auf 10 Minuten" to "timer 600s",
            "Stelle bitte einen Timer für zwölf Minuten" to "timer 720s",
            "Timer eine Minute" to "timer 60s",
            "Timer 1 Minute" to "timer 60s",
            "Timer 90 Sekunden" to "timer 90s",
            "Timer dreißig Sekunden" to "timer 30s",
            "Wecker in 20 Minuten" to "timer 1200s",
            "fünf Minuten" to "timer 300s",
            "5 Minuten" to "timer 300s",
            "dreiundzwanzig Minuten" to "timer 1380s",
            "Timer eine halbe Stunde" to "timer 1800s",
            "eine halbe Stunde" to "timer 1800s",
            "Timer eine Viertelstunde" to "timer 900s",
            "Timer dreiviertel Stunde" to "timer 2700s",
            "Timer eineinhalb Stunden" to "timer 5400s",
            "Timer anderthalb Stunden" to "timer 5400s",
            "Timer zweieinhalb Minuten" to "timer 150s",
            "Timer 2,5 Minuten" to "timer 150s",
            "Timer eine Stunde dreißig" to "timer 5400s",
            "Timer 1 Stunde und 30 Minuten" to "timer 5400s",
            "Timer 2 Stunden" to "timer 7200s",
            "Timer 1 Minute 30 Sekunden" to "timer 90s",
            "Eieruhr sieben Minuten" to "timer 420s",
            "Starte einen Timer mit 15 Minuten" to "timer 900s",
            "Kannst du mal einen Timer auf 4 Minuten stellen" to "timer 240s",
            "Timer 10 min" to "timer 600s",
            "Countdown 45 Sekunden" to "timer 45s",
            "Timer für fünfundvierzig Minuten bitte" to "timer 2700s",
        ),
    )

    @Test fun namedTimers() = check(
        listOf(
            "Stell einen Pizza-Timer auf 10 Minuten" to "timer 600s Pizza",
            "Stell einen Pizzatimer auf 10 Minuten" to "timer 600s Pizza",
            "Stelle einen Timer für die Eier auf 7 Minuten" to "timer 420s Eier",
            "Timer Nudeln 9 Minuten" to "timer 540s Nudeln",
            "Brötchen-Timer 12 Minuten" to "timer 720s Brötchen",
            "Timer namens Tee 3 Minuten" to "timer 180s Tee",
            "Wie lange läuft der Pizza-Timer noch?" to "timer? Pizza",
            "Stopp den Pizza-Timer" to "timer ab Pizza",
            "Pizza-Timer abbrechen" to "timer ab Pizza",
            "Pausiere den Eier-Timer" to "timer pause Eier",
            "Eier-Timer fortsetzen" to "timer weiter Eier",
            "Stopp alle Timer" to "timer alle ab",
            "Lösche alle Timer" to "timer alle ab",
            "Pizza-Timer" to "timer? Pizza",
        ),
    )

    @Test fun germanDurations() = check(
        listOf(
            "Timer anderthalb Stunden" to "timer 5400s",
            "Timer 1 Stunde 20" to "timer 4800s",
            "Timer eine Stunde zwanzig" to "timer 4800s",
            "Timer 90 Sekunden" to "timer 90s",
            "Timer zwei Stunden fünfzehn Minuten" to "timer 8100s",
            "Timer dreiviertel Stunde" to "timer 2700s",
            "Timer eine Minute und dreißig Sekunden" to "timer 90s",
            "Timer zweieinhalb Stunden" to "timer 9000s",
        ),
    )

    @Test fun timerControl() = check(
        listOf(
            "Wie lange noch" to "timer?",
            "Wie lange läuft der Timer noch" to "timer?",
            "Wie viel Zeit hat der Timer noch" to "timer?",
            "Timer" to "timer?",
            "Timer stopp" to "timer ab",
            "Timer stop" to "timer ab",
            "Timer abbrechen" to "timer ab",
            "Timer aus" to "timer ab",
            "Lösche den Timer" to "timer ab",
            "Timer beenden" to "timer ab",
            "Timer pausieren" to "timer pause",
            "Pausiere den Timer" to "timer pause",
            "Timer anhalten" to "timer pause",
            "Timer weiter" to "timer weiter",
            "Timer fortsetzen" to "timer weiter",
            "Wecker aus" to "timer ab",
        ),
    )

    /** Die Erkennung hört Befehle oft in der 3. Person („Macht“, „Schaltet“) oder „dem“ statt „dimm“. */
    @Test fun misheardVerbForms() = check(
        listOf(
            "Macht das Licht in der Küche an" to "an $kue",
            "Schaltet das Licht im Wohnzimmer aus" to "aus $wz",
            "Stellt das Wohnzimmer auf 30 Prozent" to "30% $wz",
            "Dimmt das Schlafzimmer auf 30 Prozent" to "30% sz_nacht",
        ),
    )

    @Test fun lightPower() = check(
        listOf(
            "Licht an" to "an $kue",
            "Licht aus" to "aus $kue",
            "Mach das Licht an" to "an $kue",
            "Schalte das Licht ein" to "an $kue",
            "Schalt das Licht aus" to "aus $kue",
            "Licht im Wohnzimmer an" to "an $wz",
            "Mach das Licht im Wohnzimmer aus" to "aus $wz",
            "Wohnzimmer Licht aus" to "aus $wz",
            "Wohnzimmerlicht aus" to "aus $wz",
            "Licht Wohnzimmer an" to "an $wz",
            "Wohnzimmer aus" to "aus $wz",
            "Schalte im Wohnzimmer das Licht ein" to "an $wz",
            "Mach mal das Licht in der Küche an" to "an $kue",
            "Küchenlicht an" to "an $kue",
            "Küchenlampe aus" to "aus $kue",
            "Licht im Schlafzimmer aus" to "aus sz_nacht",
            "Schlafzimmerlicht an" to "an sz_nacht",
            "Licht im Kinderzimmer aus" to "aus kz_stern",
            "Licht im Bad an" to "an bad_spiegel",
            "Badlicht aus" to "aus bad_spiegel",
            "Stube Licht an" to "an $wz",
            "Licht hier an" to "an $kue",
            "Licht hier aus" to "aus $kue",
            "Wohnzimmer Licht einschalten" to "an $wz",
            "Wohnzimmer Licht ausschalten" to "aus $wz",
            "Licht im Wohnzimmer ausmachen" to "aus $wz",
            "Lampen im Wohnzimmer an" to "an $wz",
            "Beleuchtung Küche aus" to "aus $kue",
            "Alle Lichter im Wohnzimmer aus" to "aus $wz",
            "Mach das ganze Licht im Wohnzimmer aus" to "aus $wz",
            "Alle Lichter aus" to "aus $all",
            "Überall das Licht aus" to "aus $all",
            "Mach alle Lampen aus" to "aus $all",
            "Licht im ganzen Haus aus" to "aus $all",
            "Alle Lichter an" to "? Ganzes Haus | Nur Küche",
        ),
    )

    @Test fun namedLights() = check(
        listOf(
            "Stehlampe an" to "an wz_steh",
            "Stehlampe aus" to "aus wz_steh",
            "Mach die Stehlampe an" to "an wz_steh",
            "Steh Lampe an" to "an wz_steh",
            "Stehleuchte aus" to "aus wz_steh",
            "Leselampe an" to "an wz_lese",
            "Leselicht aus" to "aus wz_lese",
            "Lese Lampe aus" to "aus wz_lese",
            "Nachttisch an" to "an sz_nacht",
            "Nachttischlampe aus" to "aus sz_nacht",
            "Sternenhimmel an" to "an kz_stern",
            "Spiegel an" to "an bad_spiegel",
            "Spiegellicht aus" to "aus bad_spiegel",
            "Gartenlicht an" to "an garten",
            "Licht im Garten an" to "an garten",
            "Unterschrankbeleuchtung an" to "an kue_schrank",
            "Arbeitslicht an" to "an kue_schrank",
            "Arbeitslicht in der Küche aus" to "aus kue_schrank",
            "Stehlampe im Wohnzimmer an" to "an wz_steh",
            "Deckenlicht im Wohnzimmer an" to "an wz_decke",
            "Wohnzimmer Deckenlicht aus" to "aus wz_decke",
            "Deckenlicht an" to "an kue_decke",
            "Deckenlampe aus" to "aus kue_decke",
            "Deckenlicht Küche an" to "an kue_decke",
            "Stehlampe auf 30 Prozent" to "30% wz_steh",
        ),
    )

    @Test fun recognitionErrors() = check(
        listOf(
            "Stelampe an" to "an wz_steh",
            "Wohnzimer Licht aus" to "aus $wz",
            "Nachtisch an" to "an sz_nacht",
            "Kinder Zimmer Licht aus" to "aus kz_stern",
            "Schlaf Zimmer Licht an" to "an sz_nacht",
        ),
    )

    @Test fun levels() = check(
        listOf(
            "Küche auf 40 Prozent" to "40% $kue",
            "Licht auf 40 Prozent" to "40% $kue",
            "Licht auf 40" to "40% $kue",
            "Licht 40%" to "40% $kue",
            "Licht auf vierzig Prozent" to "40% $kue",
            "Wohnzimmer auf 20 Prozent" to "20% $wz",
            "Dimme das Wohnzimmer auf 20" to "20% $wz",
            "Dimme das Licht im Wohnzimmer auf zwanzig Prozent" to "20% $wz",
            "Wohnzimmer dimmen auf 10" to "10% $wz",
            "Stelle das Licht im Schlafzimmer auf 5 Prozent" to "5% sz_nacht",
            "Wohnzimmerlicht auf fünfzig Prozent" to "50% $wz",
            "Licht halb" to "50% $kue",
            "Licht auf halbe Helligkeit" to "50% $kue",
            "Licht voll" to "100% $kue",
            "Licht auf 100 Prozent" to "100% $kue",
            "Licht auf 0 Prozent" to "aus $kue",
            "Licht auf 150 Prozent" to "100% $kue",
            "Helligkeit Wohnzimmer 30 Prozent" to "30% $wz",
            "Leselampe auf fünfundsiebzig Prozent" to "75% wz_lese",
        ),
    )

    @Test fun steps() = check(
        listOf(
            "Heller" to "+ $kue",
            "Dunkler" to "- $kue",
            "Etwas heller" to "+ $kue",
            "Ein bisschen dunkler" to "- $kue",
            "Mehr Licht" to "+ $kue",
            "Weniger Licht" to "- $kue",
            "Wohnzimmer heller" to "+ $wz",
            "Mach das Wohnzimmer dunkler" to "- $wz",
            "Licht im Schlafzimmer dunkler" to "- sz_nacht",
            "Stehlampe heller" to "+ wz_steh",
            "Dimme das Licht" to "- $kue",
            "Dimm die Stehlampe" to "- wz_steh",
        ),
    )

    @Test fun scenes() = check(
        listOf(
            "Filmabend" to "szene filmabend",
            "Szene Filmabend" to "szene filmabend",
            "Aktiviere Filmabend" to "szene filmabend",
            "Aktiviere die Szene Filmabend" to "szene filmabend",
            "Filmabend starten" to "szene filmabend",
            "Starte Filmabend" to "szene filmabend",
            "Filmabend an" to "szene filmabend",
            "Gute Nacht" to "szene gute_nacht",
            "Szene gute Nacht" to "szene gute_nacht",
            "Kochen" to "szene kochen",
            "Szene Kochen aktivieren" to "szene kochen",
            "Party" to "szene party",
            "Partymodus" to "-",
            "Film Abend" to "szene filmabend",
            "Szene Frühstück" to "nein",
        ),
    )

    @Test fun clarifiesInsteadOfGuessing() {
        check(
            listOf(
                "Licht an" to "? Wohnzimmer | Küche | Schlafzimmer | Kinderzimmer | Bad",
                "Deckenlicht an" to "? Deckenlicht · Wohnzimmer | Deckenlicht · Küche",
                "Heller" to "? Wohnzimmer | Küche | Schlafzimmer | Kinderzimmer | Bad",
                "Alle Lichter an" to "? Ganzes Haus",
            ),
            nowhere,
        )
    }

    @Test fun refusesWhatItCannotDo() = check(
        listOf(
            "Fernseher aus" to "nein",
            "Fernseher an" to "nein",
            "Haustür auf" to "-",
            "Haustür aus" to "nein",
            "Stehlampe in der Küche an" to "nein",
            "Kronleuchter an" to "nein",
            "Licht im Keller an" to "nein",
        ),
    )

    @Test fun notUnderstood() = check(
        listOf(
            "" to "-",
            "Wie wird das Wetter in Paris" to "-",
            "Spiel Musik von Queen" to "-",
            "Erzähl mir einen Witz" to "-",
            "an" to "-",
            "Hallo" to "-",
            "Licht" to "-",
            "Stehlampe" to "-",
        ),
    )

    @Test fun multipleTargetsAndMoodsAreForTheAi() {
        for (said in listOf(
            "Mach in der Küche und im Flur das Licht aus", "Mach in beiden Räumen das Licht aus",
            "Wohnzimmer aus, dann Küche an", "Licht bunt", "Küche rot und Flur blau",
        )) assertTrue(said, VoiceCommands.needsAi(said, home))
        for (said in listOf(
            "Licht aus", "Küche auf 40 Prozent", "Filmabend", "Mach das Licht im Wohnzimmer an", "Mach es hier blau",
            "Licht im Wohnzimmer warmweiß", "Licht auf rot",
        )) {
            assertFalse(said, VoiceCommands.needsAi(said, home))
        }
        // Steht das Wort in einem Namen, ist es kein Zeichen für mehrere Ziele.
        val named = home.copy(scenes = home.scenes + Catalog.Scene("essen", "Essen und Trinken"))
        assertFalse(VoiceCommands.needsAi("Essen und Trinken", named))
    }

    @Test fun normalizesNumbersAndCompounds() {
        assertEquals(listOf("wohnzimmer", "licht", "auf", "50", "prozent"), Normalizer.command("Mach bitte das Wohnzimmerlicht auf fünfzig Prozent!"))
        assertEquals(listOf("21", "99", "100", "120", "1.5", "2.5"), Normalizer.name("einundzwanzig neunundneunzig hundert hundertzwanzig anderthalb zweieinhalb"))
        assertEquals(listOf("licht", "an"), Normalizer.command("Schalt das Licht ein"))
        assertEquals(listOf("ein", "licht"), Normalizer.name("ein Licht"))
    }

    @Test fun colors() = check(
        listOf(
            "Licht auf blau" to "farbe blau $kue",
            "Mach das Licht blau" to "farbe blau $kue",
            "Mach es hier blau" to "farbe blau $kue",
            "Wohnzimmer rot" to "farbe rot $wz",
            "Schalte das Licht im Wohnzimmer auf Grün" to "farbe gruen $wz",
            "Mach das Wohnzimmerlicht rot" to "farbe rot $wz",
            "Licht im Wohnzimmer warmweiß" to "farbe warmweiss $wz",
            "Licht auf warmes Weiß" to "farbe warmweiss $kue",
            "Kaltweißes Licht im Schlafzimmer" to "farbe kaltweiss sz_nacht",
            "Licht weiß" to "farbe neutralweiss $kue",
            "Stehlampe lila" to "farbe lila wz_steh",
            "Stehlampe in Violett" to "farbe lila wz_steh",
            "Licht auf die Farbe Orange" to "farbe orange $kue",
            "Mach das Licht rosa" to "farbe pink $kue",
            "Licht blau auf 50 Prozent" to "farbe blau 50% $kue",
            "Wohnzimmer gelb 30 %" to "farbe gelb 30% $wz",
            "Leselampe türkis" to "farbe tuerkis wz_lese",
            "Gartenlicht grün" to "farbe gruen garten",
        ),
    )

    @Test fun brightnessAndRelativeDimming() = check(
        listOf(
            "Licht auf 100 %" to "100% $kue",
            "Licht auf hundert Prozent" to "100% $kue",
            "Wohnzimmer auf 30 Prozent" to "30% $wz",
            "Dimme das Licht" to "- $kue",
            "Licht etwas dimmen" to "- $kue",
            "Dimm das Wohnzimmer" to "- $wz",
            "Mach das Licht ein bisschen dunkler" to "- $kue",
            "Licht heller" to "+ $kue",
            "Mach das Licht im Wohnzimmer etwas heller" to "+ $wz",
            "Stehlampe heller" to "+ wz_steh",
            "Licht aufhellen" to "+ $kue",
            "Dimme das Licht auf 20 Prozent" to "20% $kue",
            "Licht an" to "an $kue",
            "Licht aus" to "aus $kue",
        ),
    )

    @Test fun vacuum() = check(
        listOf(
            "Sauge die Küche" to "saugen 2 robbi",
            "Saug in der Küche" to "saugen 2 robbi",
            "Staubsauge das Wohnzimmer" to "saugen 1 robbi",
            "Saugroboter Küche" to "saugen 2 robbi",
            "Sauge Küche und Flur" to "saugen 2,4 robbi",
            "Sauge den Flur und das Kinderzimmer" to "saugen 4,5 robbi",
            "Sauge im Kinder Zimmer" to "saugen 5 robbi",
            "Robbi soll die Küche saugen" to "saugen 2 robbi",
            "Bitte die Küche saugen" to "saugen 2 robbi",
            "Saugroboter starten" to "sauger start robbi",
            "Sauge die ganze Wohnung" to "sauger start robbi",
            "Staubsaugen" to "sauger start robbi",
            "Saugroboter stopp" to "sauger pause robbi",
            "Saugroboter anhalten" to "sauger pause robbi",
            "Saugroboter nach Hause" to "sauger return robbi",
            "Schick den Sauger zur Ladestation" to "sauger return robbi",
            "Robbi starten" to "sauger start robbi",
            "Sauge den Keller" to "nein",
            // Mit Zeitangabe kann der Schnellpfad nichts sicher tun.
            "Sauge die Küche in 10 Minuten" to "-",
        ),
    )

    @Test fun vacuumRoomsUseHouseAliases() {
        val catalog = home.copy(vacuums = listOf(Catalog.Vacuum("v", "Sauger", rooms = listOf(Catalog.Room("seg7", "Wohnzimmer")))))
        check(listOf("Sauge die Stube" to "saugen seg7 v"), catalog)
    }

    @Test fun vacuumChoiceWithSeveral() {
        val catalog = home.copy(vacuums = home.vacuums + Catalog.Vacuum("oben", "Saugroboter Oben", rooms = listOf(Catalog.Room("9", "Bad"))))
        check(
            listOf(
                "Sauge die Küche" to "saugen 2 robbi",
                "Saugroboter starten" to "? Saugroboter Robbi | Saugroboter Oben",
                "Oben starten" to "sauger start oben",
                "Saugroboter Robbi nach Hause" to "sauger return robbi",
            ),
            catalog,
        )
    }

    /** Wie zu Hause: Dreame „Robertus“ mit den Räumen aus seiner Karte, gerufen als „Robi“. */
    private val robertus = home.copy(
        rooms = listOf(
            Catalog.Room("bad", "Bad"), Catalog.Room("kuche", "Küche"), Catalog.Room("wohnzimmer", "Wohnzimmer"),
            Catalog.Room("flur_eingang", "Flur Eingang"), Catalog.Room("waschraum", "Waschraum"), Catalog.Room("klo", "Gäste WC"),
            Catalog.Room("flur", "Flur Schlafzimmer/Büro/Bad"),
        ),
        devices = emptyList(), scenes = emptyList(),
        vacuums = listOf(
            Catalog.Vacuum(
                "vacuum.robertus", "Robertus Robertus",
                rooms = listOf(
                    Catalog.Room("1", "Gäste Klo"), Catalog.Room("2", "Waschkammer"), Catalog.Room("3", "Badezimmer"),
                    Catalog.Room("4", "Flur"), Catalog.Room("5", "Büro"), Catalog.Room("6", "Schlafzimmer"), Catalog.Room("7", "Wohnzimmer"),
                    Catalog.Room("8", "Esszimmer"), Catalog.Room("9", "Eingang"), Catalog.Room("10", "Küche"),
                ),
            ),
        ),
    )

    @Test fun vacuumByNicknameAndRooms() = check(
        listOf(
            "Robi, sauge die Küche" to "saugen 10 vacuum.robertus",
            "Robi sauge die Küche" to "saugen 10 vacuum.robertus",
            "Robbie saug das Wohnzimmer" to "saugen 7 vacuum.robertus",
            "Mach im Bad sauber" to "saugen 3 vacuum.robertus",
            "Robi mach im Bad sauber" to "saugen 3 vacuum.robertus",
            "Staubsauger ins Wohnzimmer" to "saugen 7 vacuum.robertus",
            "Robi, Küche und Flur" to "saugen 10,4 vacuum.robertus",
            "Sauge Esszimmer, Küche und Eingang" to "saugen 8,10,9 vacuum.robertus",
            "Putz die Waschkammer" to "saugen 2 vacuum.robertus",
            "Sauge den Waschraum" to "saugen 2 vacuum.robertus",
            "Sauge das Klo" to "saugen 1 vacuum.robertus",
            "Sauge das Badezimmer" to "saugen 3 vacuum.robertus",
            "Sauge im Eingang" to "saugen 9 vacuum.robertus",
            "Sauge den Flur" to "saugen 4 vacuum.robertus",
            "Robertus saug die Küche" to "saugen 10 vacuum.robertus",
            "Robi starten" to "sauger start vacuum.robertus",
            "Robi stopp" to "sauger pause vacuum.robertus",
            "Robi nach Hause" to "sauger return vacuum.robertus",
            "Robi fahr zur Station" to "sauger return vacuum.robertus",
            "Robi, sauge die ganze Wohnung" to "sauger start vacuum.robertus",
            "Sauge den Keller" to "nein",
        ),
        robertus,
    )

    @Test fun mopOnlyWhenAsked() = check(
        listOf(
            "Wisch die Küche" to "wischen 10 vacuum.robertus",
            "Robi, wische das Bad" to "wischen 3 vacuum.robertus",
            "Sauge und wische die Küche" to "wischen 10 vacuum.robertus",
            "Küche wischen" to "wischen 10 vacuum.robertus",
            "Robi wischen" to "sauger start wischen vacuum.robertus",
            "Sauge die Küche" to "saugen 10 vacuum.robertus",
            // Stopp und Heimfahrt wischen nie.
            "Wischroboter stopp" to "sauger pause vacuum.robertus",
        ),
        robertus,
    )

    @Test fun nicknameAloneIsNoCommand() {
        assertTrue(VoiceCommands.interpret("Robi", robertus) is Interpretation.NotUnderstood)
        // „Sauber“ ohne Raum ist kein Auftrag für den Sauger.
        assertTrue(VoiceCommands.interpret("Mach sauber", robertus) is Interpretation.NotUnderstood)
    }

    @Test fun noVacuumIsForTheAi() {
        val i = VoiceCommands.interpret("Sauge die Küche", home.copy(vacuums = emptyList()))
        assertTrue(i is Interpretation.Refused && i.unmatched)
    }

    @Test fun weather() = check(
        listOf(
            "Wie ist das Wetter" to "wetter 0",
            "Wie wird das Wetter heute" to "wetter 0",
            "Wie wird das Wetter morgen?" to "wetter 1",
            "Wetter morgen" to "wetter 1",
            "Wie sieht das Wetter übermorgen aus" to "wetter 2",
            "Wird es heute regnen?" to "wetter 0",
            "Regnet es morgen" to "wetter 1",
            "Brauche ich heute einen Regenschirm" to "wetter 0",
            "Wetterbericht" to "wetter 0",
            // Andere Orte und Zeiträume kann die KI besser.
            "Wie ist das Wetter in Berlin" to "-",
            "Wie wird das Wetter am Wochenende" to "-",
        ),
    )

    @Test fun timerQueryAndStop() = check(
        listOf(
            "Wie lange läuft der Timer noch" to "timer?",
            "Wie lange noch" to "timer?",
            "Timer stoppen" to "timer ab",
            "Stopp den Timer" to "timer ab",
            "Timer aus" to "timer ab",
            "Alle Timer löschen" to "timer alle ab",
        ),
    )

    private val full = home.copy(
        devices = home.devices + listOf(
            Catalog.Device("cover.wz", "Rollladen Wohnzimmer", "wz", isLight = false, kind = Catalog.Kind.Cover),
            Catalog.Device("cover.terrasse", "Rollladen Terrassentür", "wz", isLight = false, kind = Catalog.Kind.Cover),
            Catalog.Device("cover.kue", "Jalousie", "kue", isLight = false, kind = Catalog.Kind.Cover),
            Catalog.Device("cover.markise", "Markise", null, isLight = false, kind = Catalog.Kind.Cover),
            Catalog.Device("climate.bad", "Heizung", "bad", isLight = false, kind = Catalog.Kind.Climate),
            Catalog.Device("climate.kue", "Thermostat Küche", "kue", isLight = false, kind = Catalog.Kind.Climate),
            Catalog.Device("switch.kaffee", "Kaffeemaschine", "kue", isLight = false, kind = Catalog.Kind.Switch),
            Catalog.Device("fan.sz", "Ventilator", "sz", isLight = false, kind = Catalog.Kind.Switch),
        ),
        scenes = home.scenes + listOf(Catalog.Scene("morgen", "Guten Morgen"), Catalog.Scene("gemuetlich", "Gemütlich")),
    )

    @Test fun colorTemperature() = check(
        listOf(
            "Licht warm" to "farbe warmweiss $kue",
            "Mach das Licht kalt" to "farbe kaltweiss $kue",
            "Licht im Wohnzimmer wärmer" to "farbe warmweiss $wz",
            "Mach es gemütlich" to "farbe warmweiss 40% $kue",
            "Wohnzimmer gemütlich" to "farbe warmweiss 40% $wz",
        ),
    )

    @Test fun scenesByExactName() = check(
        listOf(
            "Gemütlich" to "szene gemuetlich",
            "Guten Morgen" to "szene morgen",
            "Aktiviere Szene Filmabend" to "szene filmabend",
            "Filmabend" to "szene filmabend",
        ),
        full,
    )

    @Test fun covers() = check(
        listOf(
            "Rollladen auf" to "rollo open cover.kue",
            "Rollläden im Wohnzimmer runter" to "rollo close cover.wz,cover.terrasse",
            "Jalousie zu" to "rollo close cover.kue",
            "Rollo im Wohnzimmer auf 50 Prozent" to "rollo position 50 cover.wz,cover.terrasse",
            "Rollladen Terrassentür hoch" to "rollo open cover.terrasse",
            "Markise ausfahren" to "rollo open cover.markise",
            "Markise einfahren" to "rollo close cover.markise",
            "Rollladen stopp" to "rollo stop cover.kue",
            "Alle Rollläden zu" to "rollo close cover.wz,cover.terrasse,cover.kue,cover.markise",
            "Rollladen halb" to "rollo position 50 cover.kue",
        ),
        full,
    )

    @Test fun climate() = check(
        listOf(
            "Heizung im Bad auf 22 Grad" to "heizung 22.0 climate.bad",
            "Stell die Heizung auf 21" to "heizung 21.0 climate.kue",
            "Thermostat Küche 19 Grad" to "heizung 19.0 climate.kue",
            "Mach es wärmer" to "heizung + climate.kue",
            "Heizung im Bad kälter" to "heizung - climate.bad",
            "Heizung aus" to "heizung off climate.kue",
            "Heizung im Bad an" to "heizung heat climate.bad",
        ),
        full,
    )

    @Test fun roomClimateQuestions() = check(
        listOf(
            "Wie warm ist es im Wohnzimmer?" to "temperatur? wz",
            "Wie ist die Temperatur im Bad" to "temperatur? bad",
            "Wie warm ist es hier" to "temperatur? kue",
            "Wie kalt ist es" to "temperatur? kue",
            "Wie hoch ist die Luftfeuchtigkeit im Schlafzimmer" to "feuchte? sz",
            "Luftfeuchtigkeit" to "feuchte? kue",
            // Draußen und morgen ist Wetter.
            "Wie warm ist es draußen" to "wetter 0",
            "Wie warm wird es morgen" to "wetter 1",
            "Brauche ich eine Jacke" to "wetter 0",
            "Regnet es heute" to "wetter 0",
        ),
        full,
    )

    @Test fun switches() = check(
        listOf(
            "Kaffeemaschine an" to "an switch.kaffee",
            "Schalte die Kaffeemaschine aus" to "aus switch.kaffee",
            "Ventilator an" to "an fan.sz",
            // Raumbefehle bleiben beim Licht.
            "Küche aus" to "aus $kue",
            "Alle Lichter aus" to "aus $all",
            "Licht im Wohnzimmer aus" to "aus $wz",
        ),
        full,
    )

    @Test fun media() = check(
        listOf(
            "Pause" to "musik pause",
            "Musik pausieren" to "musik pause",
            "Musik aus" to "musik pause",
            "Weiter" to "musik resume",
            "Musik weiter" to "musik resume",
            "Spiel weiter" to "musik resume",
            "Nächstes Lied" to "musik next",
            "Nächster Titel" to "musik next",
            "Vorheriges Lied" to "musik previous",
            "Lauter" to "musik louder",
            "Etwas leiser" to "musik quieter",
            "Lautstärke auf 30" to "musik volume(percent=30)",
            "Lautstärke 30 Prozent" to "musik volume(percent=30)",
            "Stumm" to "musik mute",
            // Etwas Bestimmtes abspielen kann nur die KI.
            "Spiel Musik von Queen" to "-",
        ),
    )

    @Test fun clock() = check(
        listOf(
            "Wie spät ist es?" to "uhrzeit?",
            "Wie viel Uhr ist es" to "uhrzeit?",
            "Uhrzeit" to "uhrzeit?",
            "Welcher Tag ist heute?" to "datum?",
            "Den Wievielten haben wir heute" to "datum?",
            "Welches Datum ist heute" to "datum?",
        ),
    )

    @Test fun dismissals() = check(
        listOf(
            "Stopp" to "schluss",
            "Danke" to "schluss",
            "Danke schön" to "schluss",
            "Nichts" to "schluss",
            "Vergiss es" to "schluss",
            "Abbrechen" to "schluss",
            "Nein danke" to "schluss",
            "Das wars" to "schluss",
            "Stopp den Timer" to "timer ab",
            "Saugroboter stopp" to "sauger pause robbi",
        ),
    )
}
