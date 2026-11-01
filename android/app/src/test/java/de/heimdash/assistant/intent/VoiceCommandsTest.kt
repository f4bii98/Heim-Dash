package de.heimdash.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandsTest {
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
        is Command.SetColor -> "farbe " + c.deviceIds.joinToString(",")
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
            "Wie wird das Wetter morgen" to "-",
            "Spiel Musik von Queen" to "-",
            "Erzähl mir einen Witz" to "-",
            "an" to "-",
            "Hallo" to "-",
            "Licht" to "-",
            "Stehlampe" to "-",
        ),
    )

    @Test fun multipleTargetsAndColorsAreForTheAi() {
        for (said in listOf(
            "Mach in der Küche und im Flur das Licht aus", "Mach in beiden Räumen das Licht aus", "Mach es hier blau",
            "Licht im Wohnzimmer warmweiß", "Wohnzimmer aus, dann Küche an",
        )) assertTrue(said, VoiceCommands.needsAi(said, home))
        for (said in listOf("Licht aus", "Küche auf 40 Prozent", "Filmabend", "Mach das Licht im Wohnzimmer an")) {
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
}
