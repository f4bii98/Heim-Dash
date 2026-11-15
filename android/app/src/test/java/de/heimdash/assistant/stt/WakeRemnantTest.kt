package de.heimdash.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeRemnantTest {
    private fun drop(vararg pieces: Pair<String, Float>) =
        dropWakeRemnant(pieces.map { it.first }.toTypedArray(), pieces.map { it.second }.toFloatArray(), untilSec = 0.7f)

    @Test fun remnantsOfJarvisInThePreRollAreDropped() {
        // So kam es im Test: „Das macht bitte das Licht …“, „Aber ich schalte …“
        assertEquals("macht bitte das Licht", drop("▁Das" to 0.36f, "▁macht" to 0.9f, "▁bitte" to 1.2f, "▁das" to 1.4f, "▁Lic" to 1.5f, "ht" to 1.6f))
        assertEquals("schalte im Flur", drop("▁Aber" to 0.2f, "▁ich" to 0.44f, "▁schal" to 0.95f, "te" to 1.0f, "▁im" to 1.2f, "▁Flur" to 1.3f))
    }

    @Test fun wordsAfterTheWakewordStay() {
        // „Es ist schon spät“ beginnt erst nach dem Treffer: bleibt.
        assertNull(drop("▁Es" to 0.9f, "▁ist" to 1.1f, "▁schon" to 1.3f))
        // Ein echtes Befehlswort im Vorlauf ist kein Rest des Wakewords.
        assertNull(drop("▁Mach" to 0.6f, "▁das" to 0.8f, "▁Licht" to 1.0f))
    }

    @Test fun remnantsOfNabuInThePreRollAreDropped() {
        assertEquals("Licht aus", drop("▁bu" to 0.3f, "▁Licht" to 0.9f, "▁aus" to 1.1f))
        assertEquals("mach das Licht an", drop("▁Na" to 0.2f, "▁bu" to 0.4f, "▁mach" to 0.9f, "▁das" to 1.0f, "▁Licht" to 1.1f, "▁an" to 1.3f))
        assertEquals("Timer fünf Minuten", drop("▁Nabu" to 0.3f, "▁Timer" to 0.9f, "▁fünf" to 1.1f, "▁Minuten" to 1.3f))
    }

    @Test fun neverDropsEverything() {
        assertNull(drop("▁Das" to 0.3f))
    }
}
