package de.heimdash.assistant.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowImageTest {
    @Test fun `Seite wird zur Bildkarte`() {
        val r = ShowImage.execute(JSONObject("""{"page_url":"https://de.wikipedia.org/wiki/Eiffelturm","caption":"Eiffelturm"}"""))
        assertFalse(r.isError)
        val card = r.card as AnswerCard.Image
        assertEquals("Wikipedia", card.sourceName)
        assertEquals("Eiffelturm", card.label)
    }

    @Test fun `nur oeffentliche https-Adressen`() {
        assertTrue(ShowImage.execute(JSONObject("""{"image_url":"http://example.com/a.jpg"}""")).isError)
        assertTrue(ShowImage.execute(JSONObject("""{"image_url":"https://192.168.1.10/a.jpg"}""")).isError)
        assertTrue(ShowImage.execute(JSONObject("""{"image_url":"https://nas.local/a.jpg"}""")).isError)
        assertTrue(ShowImage.execute(JSONObject("{}")).isError)
    }

    @Test fun `Kurzname der Quelle`() {
        assertEquals("Wikipedia", siteName("https://en.m.wikipedia.org/wiki/X"))
        assertEquals("spiegel.de", siteName("https://www.spiegel.de/a"))
    }
}
