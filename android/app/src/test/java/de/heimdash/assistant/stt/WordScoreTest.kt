package de.heimdash.assistant.stt

import org.junit.Assert.*
import org.junit.Test

class WordScoreTest {
    @Test fun identicalTextHasNoErrors() {
        val score = scoreWords("Mach im Wohnzimmer das Licht an.", "mach im wohnzimmer das licht an")
        assertEquals(0, score.errors)
        assertEquals(1f, score.accuracy)
        assertTrue(score.words.all { it.mark == WordMark.Ok })
    }

    @Test fun digitsSharpSAndPercentCountAsTheSameWords() {
        val score = scoreWords("Dimm auf dreißig Prozent und stell zwölf Minuten.", "Dimm auf 30% und stell 12 Minuten")
        assertEquals(0, score.errors)
    }

    @Test fun substitutionsInsertionsAndOmissionsAreMarked() {
        val score = scoreWords("schalte das licht im flur aus", "schalte das nicht im flur bitte")
        // „licht“ → „nicht“, „aus“ → „bitte“
        assertEquals(2, score.errors)
        assertEquals(listOf("schalte", "das", "nicht", "im", "flur", "bitte"), score.words.map { it.text })
        assertEquals(WordMark.Wrong, score.words[2].mark)

        val missing = scoreWords("mach das licht an", "mach licht an")
        assertEquals(1, missing.errors)
        assertEquals(ScoredWord("das", WordMark.Missing), missing.words[1])
        assertEquals(0.75f, missing.accuracy)
    }

    @Test fun germanNumbersAreWrittenOut() {
        assertEquals("eins", germanNumber(1))
        assertEquals("einundzwanzig", germanNumber(21))
        assertEquals("dreissig", germanNumber(30))
        assertEquals("siebenundneunzig", germanNumber(97))
        assertEquals("zweihundertvierzig", germanNumber(240))
        assertEquals("hunderteins", germanNumber(101))
    }

    @Test fun hundredsMatchWithOrWithoutDigits() {
        assertEquals(0, scoreWords("siebzehn Prozent von zweihundertvierzig Euro", "17 % von 240 Euro").errors)
        assertEquals(0, scoreWords("einhundert Gramm", "100 Gramm").errors)
    }
}
