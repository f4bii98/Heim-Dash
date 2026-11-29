package de.heimdash.ui.live

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailLineTest {
    private val sep = " · "

    @Test fun zeilenWerdenZuEinerZeile() {
        assertEquals("Losgefahren um 17:00${sep}Noch 17,7 km${sep}Verkehr: frei", detailLine(listOf("Losgefahren um 17:00", "Noch 17,7 km", "Verkehr: frei")))
    }

    @Test fun ueberschriftLeitetEin() {
        assertEquals(
            "Nächste Abholungen: Mo. 7. Dez. · Restmüll${sep}Mo. 14. Dez. · Bio",
            detailLine(listOf("Nächste Abholungen:", "Mo. 7. Dez. · Restmüll", "Mo. 14. Dez. · Bio")),
        )
    }

    @Test fun leereZeilenFallenWeg() {
        assertEquals("A${sep}B", detailLine(listOf(" A ", "", "B")))
    }
}
