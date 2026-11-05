package de.heimdash.data.recipes

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class RecipeDataTest {
    @Test fun amountsAreRoundedSensibly() {
        assertEquals("600", formatAmount(600.0, "g"))
        assertEquals("900", formatAmount(600.0 * 1.5, "g"))
        assertEquals("135", formatAmount(133.3, "g"))
        assertEquals("1 ½", formatAmount(1.5, "EL"))
        assertEquals("½", formatAmount(0.5, "TL"))
        assertEquals("¼", formatAmount(0.25, "TL"))
        assertEquals("2", formatAmount(2.1, "Stück"))
        assertEquals("1,5", formatAmount(1.5, "kg"))
    }

    @Test fun ingredientLabelScales() {
        val i = Ingredient("i1", "Lachsfilet", 2.0, "Stück", note = "à 150 g")
        assertEquals("4 Stück Lachsfilet, à 150 g", i.label(2.0))
        assertEquals("Salz", Ingredient("i2", "Salz").label())
    }

    @Test fun codecRoundTrip() {
        for (r in SampleRecipes.all) assertEquals(r, RecipeCodec.decode(RecipeCodec.encode(r)))
    }

    @Test fun readsAiRecipe() {
        val json = JSONObject(
            """
            {"title": "Ofengemüse", "servings": 3, "source_url": "https://www.chefkoch.de/x",
             "ingredients": [{"name": "Zucchini", "amount": 1, "unit": "Stück"}, {"name": "Feta", "amount": 200, "unit": "g"}],
             "steps": [
               {"text": "Ofen vorheizen", "minutes": 10, "active": false, "resource": "oven", "after": []},
               {"text": "Gemüse schneiden", "minutes": 10, "after": [], "ingredients": [1]},
               {"text": "Gemüse backen", "minutes": 25, "active": false, "resource": "oven", "after": [1, 2, 7], "ingredients": [1, 9]},
               {"text": "Feta darüber bröseln", "minutes": 1, "ingredients": [2]}
             ]}
            """.trimIndent(),
        )
        val parsed = AiRecipeReader.read(json, "r1") as RecipeParse.Ok
        val r = parsed.recipe
        assertEquals(SourceKind.Web, r.source.kind)
        assertEquals("chefkoch.de", r.source.label)
        assertEquals(listOf("s1", "s2"), r.steps[2].after)
        assertEquals(listOf("i1"), r.steps[2].ingredients)
        // Ohne after hängt ein Schritt am vorherigen.
        assertEquals(listOf("s3"), r.steps[3].after)
        // Passive Schritte bekommen automatisch einen Timer.
        assertEquals(25 * 60, r.steps[2].timer!!.seconds)
        assertEquals("Gemüse", r.steps[2].timer!!.name)
        assertTrue(parsed.notes.any { "after" in it })
    }

    @Test fun rejectsEmptyRecipe() {
        val parsed = AiRecipeReader.read(JSONObject("""{"title": "", "ingredients": [], "steps": []}"""), "r1")
        assertTrue(parsed is RecipeParse.Bad)
    }

    @Test fun pantryMatchesReceiptNames() {
        assertTrue(Pantry.matches("Speisekartoffeln festk.", "Kartoffeln, festkochend"))
        assertTrue(Pantry.matches("Lachs Filet 2x125g", "Lachsfilet"))
        assertTrue(Pantry.matches("Zwiebeln rot", "Zwiebel"))
        assertFalse(Pantry.matches("Milch 1,5%", "Kokosmilch"))
        assertTrue(Pantry.matches("Hähnchen", "Hähnchenbrust"))
        assertFalse(Pantry.matches("Bananen", "Zucchini"))
    }

    @Test fun readsReceipt() {
        val today = LocalDate.of(2026, 11, 4)
        var n = 0
        val items = ReceiptCodec.read(
            JSONObject(
                """{"store": "Lidl", "date": "2026-11-03", "items": [
                  {"name": "Hackfleisch gemischt", "quantity": "500 g", "category": "meat"},
                  {"name": "Spülmittel", "category": "non_food"},
                  {"name": "Rucola", "category": "salad", "shelf_days": 2}]}""",
            ),
            today,
        ) { "p${++n}" }
        assertEquals(2, items.size)
        assertEquals(LocalDate.of(2026, 11, 5), items[0].bestBefore)
        assertEquals(Urgency.Soon, Pantry.urgency(items[0], today))
        assertEquals(LocalDate.of(2026, 11, 5), items[1].bestBefore)
        assertEquals("Lidl", items[0].store)
    }

    @Test fun ideaUsesSavedRecipe() {
        val card = IdeaReader.read(JSONObject("""{"saved_id": "sample_aglio"}"""), "k1") { id -> SampleRecipes.all.firstOrNull { it.id == id } }!!
        assertEquals("Spaghetti Aglio e Olio", card.title)
        assertEquals(IdeaOrigin.Saved, card.origin)
        assertEquals(7, card.ingredientCount)
        assertNull(IdeaReader.read(JSONObject("{}"), "k2") { null })
    }

    @Test fun sessionWalksThroughSteps() {
        val start = Instant.parse("2026-11-04T17:00:00Z")
        var s = CookingSession(SampleRecipes.aglio, 4, start)
        assertEquals(2.0, s.factor, 0.0)
        // Zuerst das Wasser: passiv, läuft danach allein weiter.
        val first = s.current(start)!!
        assertEquals("s1", first.id)
        s = s.complete(first, start)
        assertTrue(s.progress["s1"] is StepProgress.Running)
        assertEquals("s2", s.current(start)!!.id)
        s = s.complete(s.current(start)!!, start.plusSeconds(300))
        s = s.back()
        assertEquals("s2", s.current(start.plusSeconds(300))!!.id)
        assertEquals(start.plusSeconds(600), s.endOf(SampleRecipes.aglio.steps[0]))
        val decoded = CookingSessionCodec.decode(CookingSessionCodec.encode(s))!!
        assertEquals(s.progress, decoded.progress)
        assertEquals(s.history, decoded.history)
    }

    @Test fun voiceCommands() {
        val r = SampleRecipes.salmon
        assertEquals(CookingCommand.Next, CookingVoice.interpret("Weiter", r))
        assertEquals(CookingCommand.Next, CookingVoice.interpret("Okay, nächster Schritt", r))
        assertEquals(CookingCommand.Back, CookingVoice.interpret("Zurück", r))
        assertEquals(CookingCommand.FinishTime, CookingVoice.interpret("Wann ist das Essen fertig?", r))
        assertEquals(CookingCommand.StartTimer, CookingVoice.interpret("Starte den Timer", r))
        assertNull(CookingVoice.interpret("Starte einen Timer für 5 Minuten", r))
        assertNull(CookingVoice.interpret("Wie lange noch die Kartoffeln", r))
        val amount = CookingVoice.interpret("Wie viel Olivenöl brauche ich?", r) as CookingCommand.Amount
        assertEquals("i4", amount.ingredient!!.id)
        val unknown = CookingVoice.interpret("Wie viel Mehl?", r) as CookingCommand.Amount
        assertNull(unknown.ingredient)
        assertNull(CookingVoice.interpret("Kann ich statt Butter Öl nehmen?", r))
    }

    @Test fun onlyPublicAddresses() {
        fun ip(s: String) = java.net.InetAddress.getByName(s)
        assertFalse(PublicOnlyDns.isPublic(ip("192.168.1.10")))
        assertFalse(PublicOnlyDns.isPublic(ip("10.0.0.1")))
        assertFalse(PublicOnlyDns.isPublic(ip("127.0.0.1")))
        assertFalse(PublicOnlyDns.isPublic(ip("169.254.1.1")))
        assertFalse(PublicOnlyDns.isPublic(ip("100.100.1.1")))
        assertFalse(PublicOnlyDns.isPublic(ip("fd00::1")))
        assertFalse(PublicOnlyDns.isPublic(ip("::ffff:192.168.1.1")))
        assertTrue(PublicOnlyDns.isPublic(ip("8.8.8.8")))
    }

    @Test fun blocksIpLiteralInUrl() {
        // IP-Adressen in der URL umgehen die DNS-Prüfung; der Interceptor muss sie trotzdem abweisen.
        val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())
        server.use {
            val client = okhttp3.OkHttpClient.Builder().dns(PublicOnlyDns).proxy(java.net.Proxy.NO_PROXY)
                .addNetworkInterceptor(PublicOnlyDns.Guard).build()
            val error = runCatching {
                client.newCall(okhttp3.Request.Builder().url("http://127.0.0.1:${it.localPort}/").build()).execute()
            }.exceptionOrNull()
            assertEquals("Nur öffentliche Adressen", error?.message)
        }
    }

    @Test fun findsMetaImage() {
        assertEquals("https://img.example/a.jpg", metaImage("""<head><meta property="og:image" content="https://img.example/a.jpg"></head>"""))
        assertEquals("/b.jpg", metaImage("""<meta content="/b.jpg" name="twitter:image" />"""))
    }
}
