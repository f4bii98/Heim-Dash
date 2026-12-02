package de.heimdash.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Test

class NameCorrectorTest {
    /** Namen wie in Home Assistant der Wohnung. */
    private val catalog = Catalog(
        rooms = listOf(Catalog.Room("wz", "Wohnzimmer"), Catalog.Room("fe", "Flur Eingang"), Catalog.Room("fu", "Flur Übergang Treppenhaus")),
        devices = listOf(
            Catalog.Device("light.vicky", "Vickys Schreibtischlampe", "wz", true),
            Catalog.Device("light.mond", "Mondlampe", "wz", true),
            Catalog.Device("light.papier", "Stehlampe Papier", "wz", true),
            Catalog.Device("light.k1", "Küche Licht 1", null, true),
            Catalog.Device("light.k2", "Küche Licht 2", null, true),
        ),
        scenes = emptyList(),
    )

    private fun fix(text: String) = NameCorrector.correct(text, catalog)

    @Test fun misheardNamesFromTheBenchmarkAreFixed() {
        assertEquals("Sag mir, ob Vickys Schreibtischlampe noch brennt.", fix("Sag mir, ob Wiki Schreibtischlampe noch brennt."))
        assertEquals("Lass das Licht im Flur Eingang an", fix("Lass das Licht im Flureingang an"))
        assertEquals("Schalte im Flur Übergang Treppenhaus das Licht aus", fix("Schalte im Flurübergang Treppenhaus das Licht aus"))
        assertEquals("lass die Mondlampe noch an", fix("lass die Mundlampe noch an"))
    }

    @Test fun aSpokenRoomIsNotStretchedIntoALongerOne() {
        val house = Catalog(
            rooms = listOf(Catalog.Room("sz", "Schlafzimmer"), Catalog.Room("fs", "Flur Schlafzimmer")),
            devices = emptyList(),
            scenes = emptyList(),
        )
        assertEquals("Licht vom Schlafzimmer aus", NameCorrector.correct("Licht vom Schlafzimmer aus", house))
        assertEquals("Licht im Schlafzimmer aus", NameCorrector.correct("Licht im Schlafzimmer aus", house))
        assertEquals("Licht im Flur Schlafzimmer aus", NameCorrector.correct("Licht im Flurschlafzimmer aus", house))
    }

    @Test fun correctTextStaysUntouched() {
        val text = "Mach die Mondlampe und die Stehlampe Papier an, dann das Wohnzimmer auf 30 Prozent."
        assertEquals(text, fix(text))
    }

    @Test fun numbersMustMatchExactly() {
        assertEquals("Schalte Küche Licht 3 aus", fix("Schalte Küche Licht 3 aus"))
        assertEquals("Schalte Küche Licht 2 aus", fix("Schalte Küche Licht 2 aus"))
    }

    @Test fun differentSoundingWordsAreNotForcedIntoNames() {
        assertEquals("Wie wird das Wetter morgen?", fix("Wie wird das Wetter morgen?"))
        assertEquals("Stell einen Timer auf zwölf Minuten", fix("Stell einen Timer auf zwölf Minuten"))
    }
}
