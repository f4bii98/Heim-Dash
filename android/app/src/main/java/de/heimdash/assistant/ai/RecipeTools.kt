package de.heimdash.assistant.ai

import de.heimdash.data.recipes.AiRecipeReader
import de.heimdash.data.recipes.IdeaReader
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeParse
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.minutesLabel
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalTime

/**
 * Werkzeuge der Rezepte-App für die KI. Die KI liefert nur Daten; die App prüft sie, zeigt sie in ihren eigenen
 * Ansichten und rechnet Zeitplan, Portionen und Timer selbst (siehe docs/RECIPES.md).
 */
class RecipeTools(private val hub: RecipeHub = RecipeHub) {
    val names = setOf("recipe_ideas", "recipe_web", "recipe_show", "recipe_save", "recipe_check", "cooking")

    val tools: List<AiTool> = listOf(
        AiTool(
            "recipe_ideas",
            "Zeigt auf dem Tablet 4 bis 8 Gerichte-Ideen als Karten zum Aussuchen und ersetzt die bisherigen. Nur wenn noch offen ist, was es geben soll: „Was koche ich heute?“, Lust, Stimmung, „mehr wie das zweite“, „was anderes“. Nicht für ein bestimmtes Gericht, dafür recipe_show. " +
                "Mische gespeicherte Rezepte (saved_id), echte Rezepte aus dem Netz (origin web, source_url, möglichst image_url aus den Suchergebnissen) und neue Ideen (origin new). " +
                "Nur kurze Angaben pro Karte, kein vollständiges Rezept. question: höchstens eine kurze Rückfrage zum Eingrenzen.",
            mapOf(
                "cards" to mapOf(
                    "type" to "array",
                    "items" to mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "title" to mapOf("type" to "string"),
                            "summary" to mapOf("type" to "string", "description" to "Ein appetitlicher Satz"),
                            "minutes" to mapOf("type" to "integer", "description" to "Gesamtzeit"),
                            "active_minutes" to mapOf("type" to "integer", "description" to "Davon Handarbeit"),
                            "difficulty" to mapOf("type" to "integer", "minimum" to 1, "maximum" to 3),
                            "ingredient_count" to mapOf("type" to "integer"),
                            "main_ingredients" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "3 bis 6 Hauptzutaten"),
                            "tags" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                            "origin" to mapOf("type" to "string", "enum" to listOf("saved", "web", "new")),
                            "saved_id" to mapOf("type" to "string", "description" to "ID aus „Meine Rezepte“"),
                            "source_url" to mapOf("type" to "string"),
                            "image_url" to mapOf("type" to "string", "description" to "Nur echte Bild-URLs aus Suchergebnissen, nie erfinden"),
                        ),
                    ),
                ),
                "question" to mapOf("type" to "string"),
                "have" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "Zutaten, die laut Gespräch da sind („Zucchini“, „Feta“); leer lassen, wenn nichts genannt wurde"),
            ),
            listOf("cards"),
        ),
        AiTool(
            "recipe_web",
            "Öffnet eine echte Rezeptseite aus dem Netz im Rezept-Browser des Tablets (url), oder zeigt dort Suchtreffer (query). " +
                "Dort tippt man „Als Rezept öffnen“ oder sagt „übernehmen“; dann wird die Seite zum Rezept mit Prüfliste und Kochmodus. " +
                "convert=true wandelt die gerade offene Seite um.",
            mapOf(
                "url" to mapOf("type" to "string", "description" to "Adresse einer einzelnen Rezeptseite aus den Suchergebnissen, nie erfinden"),
                "query" to mapOf("type" to "string", "description" to "Suchbegriff, wenn die Person selbst unter mehreren Treffern wählen soll"),
                "convert" to mapOf("type" to "boolean"),
            ),
        ),
        AiTool(
            "recipe_show",
            "Öffnet ein vollständiges Rezept in der Rezepte-App und zeigt es als Karte in der Antwort: ein gespeichertes (saved_id) oder ein selbst geschriebenes bzw. angepasstes. Rezepte aus dem Netz stattdessen mit recipe_web als Seite öffnen. " +
                "Entweder saved_id für ein gespeichertes Rezept, oder das ganze Rezept. " +
                "Bei Änderungswünschen am offenen Rezept („ohne Sahne“, „für sechs“) das vollständige geänderte Rezept erneut senden. " +
                "Schritte als einzelne Handgriffe mit realistischen Minuten. active=false für alles, was allein läuft (vorheizen, backen, köcheln, garen, ruhen, marinieren). " +
                "after: Nummern früherer Schritte, die vorher fertig sein müssen; [] wenn der Schritt sofort gehen kann. So plant HeimDash parallel (z. B. Ofen vorheizen während man schneidet). " +
                "ingredients: Nummern der Zutaten für den Schritt. timer_minutes bei aktiven Schritten mit fester Zeit (z. B. 5 Minuten anbraten).",
            mapOf(
                "saved_id" to mapOf("type" to "string"),
                "title" to mapOf("type" to "string"),
                "summary" to mapOf("type" to "string"),
                "servings" to mapOf("type" to "integer"),
                "difficulty" to mapOf("type" to "integer", "minimum" to 1, "maximum" to 3),
                "tags" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "source" to mapOf("type" to "string", "enum" to listOf("web", "new", "own")),
                "source_url" to mapOf("type" to "string"),
                "source_name" to mapOf("type" to "string"),
                "image_url" to mapOf("type" to "string"),
                "ingredients" to mapOf(
                    "type" to "array",
                    "items" to mapOf("type" to "object", "properties" to mapOf(
                        "name" to mapOf("type" to "string"),
                        "amount" to mapOf("type" to "number"),
                        "unit" to mapOf("type" to "string", "description" to "g, ml, EL, TL, Stück, Zehen, Bund, Prise …"),
                        "group" to mapOf("type" to "string", "description" to "z. B. „Für die Soße“"),
                        "note" to mapOf("type" to "string"),
                    )),
                ),
                "steps" to mapOf(
                    "type" to "array",
                    "items" to mapOf("type" to "object", "properties" to mapOf(
                        "text" to mapOf("type" to "string"),
                        "minutes" to mapOf("type" to "integer"),
                        "active" to mapOf("type" to "boolean"),
                        "resource" to mapOf("type" to "string", "enum" to listOf("stove", "oven", "fridge")),
                        "after" to mapOf("type" to "array", "items" to mapOf("type" to "integer")),
                        "ingredients" to mapOf("type" to "array", "items" to mapOf("type" to "integer")),
                        "timer_minutes" to mapOf("type" to "number"),
                        "timer_name" to mapOf("type" to "string", "description" to "Kurz, z. B. „Kartoffeln“"),
                    )),
                ),
            ),
        ),
        AiTool(
            "recipe_check",
            "Prüfliste des offenen Rezepts: welche Zutaten da sind und welche fehlen, z. B. „Tomaten hab ich, aber Sahne und Parmesan nicht“. " +
                "have: Zutaten, die da sind; missing: Zutaten, die fehlen; all_present: alles da. Danach kurz sagen, was jetzt fehlt; auf die Einkaufsliste nur auf Wunsch (shopping_list mit missing=true).",
            mapOf(
                "have" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "missing" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "all_present" to mapOf("type" to "boolean"),
            ),
        ),
        AiTool("recipe_save", "Speichert das offene Rezept in „Meine Rezepte“. Für diktierte eigene Rezepte vorher recipe_show mit source own aufrufen."),
        AiTool(
            "cooking",
            "Kochmodus: start (offenes Rezept oder saved_id, optional servings), next, back, status, finish. Einfache Befehle wie „weiter“ versteht HeimDash selbst; das hier ist für freie Formulierungen.",
            mapOf(
                "action" to mapOf("type" to "string", "enum" to listOf("start", "next", "back", "status", "finish")),
                "saved_id" to mapOf("type" to "string"),
                "servings" to mapOf("type" to "integer"),
            ),
            listOf("action"),
        ),
    )

    suspend fun execute(call: AiEvent.ToolCall): ToolOutcome = runCatching {
        when (call.name) {
            "recipe_ideas" -> ideas(call.input)
            "recipe_show" -> show(call.input)
            "recipe_web" -> web(call.input)
            "recipe_save" -> save()
            "recipe_check" -> check(call.input)
            "cooking" -> cooking(call.input)
            else -> error("Unbekanntes Werkzeug")
        }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else error("Das hat nicht geklappt.") }

    private fun ideas(input: JSONObject): ToolOutcome {
        val raw = input.optJSONArray("cards") ?: JSONArray()
        val cards = (0 until raw.length()).mapNotNull { i -> raw.optJSONObject(i)?.let { IdeaReader.read(it, "k${System.nanoTime()}_$i", hub::recipe) } }
        if (cards.isEmpty()) return error("cards ist leer oder ohne Titel.")
        input.optJSONArray("have")?.let { a -> hub.setHave((0 until a.length()).map { a.optString(it) }) }
        // Mit genannten Zutaten zuerst, was am wenigsten fehlt.
        val sorted = if (hub.activeHave().isEmpty()) cards else cards.sortedBy { hub.missingFor(it)?.size ?: Int.MAX_VALUE }
        hub.showIdeas(sorted.take(10), input.optString("question").takeIf { it.isNotBlank() })
        hub.open()
        return ToolOutcome.Result(
            "Ideen zeigen: " + hub.ideas.mapIndexed { i, c ->
                "${i + 1}. ${c.title}" + (hub.missingFor(c)?.let { m -> if (m.isEmpty()) " (alles da)" else " (fehlt: ${m.joinToString(", ")})" } ?: "")
            }.joinToString("; ") + ". Sag kurz, dass die Ideen zu sehen sind; keine Liste vorlesen.",
            shown = "${hub.ideas.size} Ideen",
        )
    }

    private fun show(input: JSONObject): ToolOutcome {
        input.optString("saved_id").takeIf { it.isNotBlank() }?.let { id ->
            val r = hub.recipe(id) ?: return error("Kein gespeichertes Rezept mit ID $id.")
            hub.showRecipe(r, input.optInt("servings", 0).takeIf { it > 0 })
            hub.peek()
            return ToolOutcome.Result(summary(r.title, r.ingredients.size, r.steps.size, r.totalMinutes), card = card(r, hub.shownServings))
        }
        // Im Kochmodus ändert recipe_show das laufende Rezept („ohne Sahne“), der Fortschritt bleibt.
        hub.session?.takeIf { hub.screen == RecipeScreen.Cooking }?.let { s ->
            return when (val parsed = AiRecipeReader.read(input, s.recipe.id)) {
                is RecipeParse.Bad -> error("Rezept unvollständig: ${parsed.problems.joinToString("; ")}. Bitte vollständig erneut senden.")
                is RecipeParse.Ok -> {
                    val old = s.recipe
                    hub.edit(parsed.recipe.copy(saved = old.saved, imageFile = old.imageFile, imageUrl = parsed.recipe.imageUrl ?: old.imageUrl, rating = old.rating,
                        lastCooked = old.lastCooked, cookedCount = old.cookedCount, favorite = old.favorite, notes = old.notes), keep = false)
                    ToolOutcome.Result("Der Kochmodus nutzt jetzt das geänderte Rezept. Sag in einem Satz, was sich geändert hat.", shown = "Rezept geändert")
                }
            }
        }
        // Änderung am offenen, noch nicht gespeicherten Rezept behält dessen ID; gespeicherte bleiben unverändert, bis man speichert.
        val keep = hub.shown?.takeIf { hub.screen == RecipeScreen.Detail && it.title.equals(input.optString("title").trim(), true) }
        return when (val parsed = AiRecipeReader.read(input, keep?.id ?: hub.newId())) {
            is RecipeParse.Bad -> error("Rezept unvollständig: ${parsed.problems.joinToString("; ")}. Bitte vollständig erneut senden.")
            is RecipeParse.Ok -> {
                val r = parsed.recipe.copy(saved = keep?.saved ?: false, imageFile = keep?.imageFile, rating = keep?.rating, lastCooked = keep?.lastCooked, cookedCount = keep?.cookedCount ?: 0, favorite = keep?.favorite ?: false)
                if (keep?.saved == true) hub.save(r)
                hub.showRecipe(r, r.servings)
                hub.peek()
                ToolOutcome.Result(
                    summary(r.title, r.ingredients.size, r.steps.size, r.totalMinutes) +
                        (if (parsed.notes.isNotEmpty()) " Hinweise: ${parsed.notes.joinToString("; ")}." else ""),
                    card = card(r, hub.shownServings),
                )
            }
        }
    }

    private fun summary(title: String, ingredients: Int, steps: Int, minutes: Int): String {
        val ready = LocalTime.now().plusMinutes(minutes.toLong()).format(RecipeHub.TimeFormat)
        return "Rezept „$title“ ist in der Rezepte-App geöffnet und als Karte mit Bild zu sehen: $ingredients Zutaten, $steps Schritte, " +
            "${minutesLabel(minutes)} (fertig um $ready bei Start jetzt). Antworte mit genau einem kurzen Satz, z. B. „Hier ist $title, in ${minutesLabel(minutes)} fertig.“ " +
            "Zutaten und Schritte nicht vorlesen, nicht nach dem Kochmodus fragen."
    }

    private fun card(r: de.heimdash.data.recipes.Recipe, servings: Int) = AnswerCard.Recipe(
        recipeId = r.id,
        title = r.title,
        minutes = r.totalMinutes,
        ingredientCount = r.ingredients.size,
        servings = servings,
        imageFile = r.imageFile,
        imageUrl = r.imageUrl,
        sourceUrl = r.source.url,
        sourceName = r.source.label,
    )

    private fun save(): ToolOutcome {
        val r = hub.shown ?: return error("Es ist kein Rezept offen.")
        hub.save(r)
        return ToolOutcome.Result("„${r.title}“ ist gespeichert.", shown = "Gespeichert")
    }

    private fun cooking(input: JSONObject): ToolOutcome {
        val now = Instant.now()
        return when (input.optString("action")) {
            "start" -> {
                val r = input.optString("saved_id").takeIf { it.isNotBlank() }?.let(hub::recipe) ?: hub.shown ?: return error("Kein Rezept offen. Erst recipe_show.")
                val servings = input.optInt("servings", 0).takeIf { it > 0 } ?: if (hub.shown?.id == r.id) hub.shownServings else hub.prefs.servings
                hub.startCooking(r, servings, now)
                hub.open()
                val first = hub.session?.current(now)
                ToolOutcome.Result("Kochmodus läuft für ${r.title}, $servings Portionen. Erster Schritt: ${first?.text}", shown = "Kochmodus")
            }
            "next" -> {
                if (hub.session == null) return error("Kein Kochmodus aktiv.")
                hub.complete(now = now)
                val s = hub.session ?: return ToolOutcome.Result("Alles erledigt.")
                ToolOutcome.Result(s.current(now)?.let { "Jetzt: ${it.text}" } ?: "Alles angestoßen, nur noch warten.")
            }
            "back" -> {
                hub.back()
                ToolOutcome.Result(hub.session?.current(now)?.let { "Zurück bei: ${it.text}" } ?: "Kein Kochmodus aktiv.")
            }
            "status" -> ToolOutcome.Result(hub.contextLine(now) ?: "Kein Kochmodus aktiv.")
            "finish" -> {
                if (hub.session == null) return error("Kein Kochmodus aktiv.")
                hub.finishCooking()
                hub.open()
                ToolOutcome.Result("Kochmodus beendet, die Abschlussseite fragt nach Bewertung und Foto.")
            }
            else -> error("Unbekannte action.")
        }
    }

    private fun web(input: JSONObject): ToolOutcome {
        if (input.optBoolean("convert")) {
            val convert = hub.convertPage ?: return error("Gerade ist keine Webseite offen.")
            convert()
            return ToolOutcome.Result("Die Seite wird als Rezept geöffnet.", shown = "Als Rezept")
        }
        val url = input.optString("url").trim()
        val query = input.optString("query").trim()
        when {
            url.isNotEmpty() -> if (!hub.openPage(url)) return error("url muss mit https:// beginnen.")
            query.isNotEmpty() -> hub.searchRecipes(query)
            else -> return error("url oder query angeben.")
        }
        hub.peek()
        return ToolOutcome.Result(
            (if (url.isNotEmpty()) "Seite offen: $url." else "Suchtreffer für „$query“ offen.") +
                " Sag in einem Satz, was zu sehen ist, und dass „Als Rezept öffnen“ oder „übernehmen“ daraus ein Rezept macht.",
            shown = "Webseite",
        )
    }

    private fun check(input: JSONObject): ToolOutcome {
        val r = hub.shown ?: return error("Kein Rezept offen.")
        fun list(key: String) = input.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()
        if (input.optBoolean("all_present")) hub.haveAll(r)
        val unknown = mutableListOf<String>()
        list("have").forEach { n -> if (hub.mark(r, listOf(n), present = true).isEmpty()) unknown += n }
        list("missing").forEach { n -> if (hub.mark(r, listOf(n), present = false).isEmpty()) unknown += n }
        val factor = hub.shownServings.toDouble() / r.servings.coerceAtLeast(1)
        val missing = hub.missing(r)
        return ToolOutcome.Result(
            buildString {
                append(if (missing.isEmpty()) "Jetzt ist alles da." else "Es fehlt: ${missing.joinToString(", ") { it.label(factor) }}.")
                if (unknown.isNotEmpty()) append(" Nicht im Rezept: ${unknown.joinToString(", ")}.")
            },
            shown = "Prüfliste · ${missing.size} fehlen",
        )
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)

    companion object {
        val Rules = """
            - Rezepte und Kochen laufen über die Rezepte-App. Rezepte nie im Text ausschreiben, sondern zeigen.
            - Steht das Gericht fest („mach mir Spaghetti Carbonara“, „ich will Pfannkuchen backen“, „zeig mir ein Rezept für Linsensuppe“): Gibt es in „Meine Rezepte“ ein passendes, recipe_show mit dessen saved_id. Sonst im Internet ein gut bewertetes, echtes Rezept suchen (am liebsten deutschsprachig, z. B. chefkoch.de, lecker.de, kitchenstories.com, eatsmarter.de) und die Seite mit recipe_web (url) öffnen, statt selbst ein Rezept zu schreiben. Danach genau ein kurzer Satz wie „Hier ist Spaghetti Carbonara von Chefkoch. Sag „übernehmen“, dann wird es ein Rezept.“ Will die Person selbst stöbern, recipe_web mit query.
            - Ist die Webseite offen und sagt jemand „übernehmen“, „als Rezept“, „das nehm ich“: recipe_web mit convert=true.
            - Ein Rezept selbst schreiben (recipe_show mit vollständigem Rezept) nur, wenn es gewünscht ist, es nichts Passendes im Netz gibt oder ein Rezept angepasst werden soll („ohne Sahne“, „mit dem, was da ist“). „Das dritte“ bezieht sich auf die Ideen im Kontext: Ideen mit source_url öffnet recipe_web, erfundene schreibt recipe_show.
            - Ist noch offen, was es geben soll („was koche ich heute?“, „was mit Hähnchen?“), führe ein kurzes Gespräch mit Sinn und Verstand:
              · Fehlt Wichtiges, genau eine Rückfrage, die mit „?“ endet, z. B. „Hast du noch was da, das weg soll, oder gehst du eh einkaufen?“. Nennt jemand schon Zutaten oder sagt, dass er einkaufen geht, keine Rückfrage, sofort recipe_ideas.
              · Genannte Zutaten immer als have an recipe_ideas geben und Gerichte bevorzugen, die damit auskommen; die App zeigt pro Karte „Alles da“ oder was fehlt. main_ingredients vollständig angeben (ohne Salz, Pfeffer, Öl).
              · Auf das Ergebnis reagieren: Fehlt fürs beste Gericht nur eine Kleinigkeit, fragen, ob er noch losgeht oder lieber etwas ohne will. Passt mit dem Vorhandenen nichts Vernünftiges, das ehrlich sagen und etwas mit kurzer Einkaufsliste anbieten. „Lieber was anderes“ heißt eine andere Richtung, nicht dieselben Gerichte.
              · Wissen aus dem Kontext nutzen statt fragen: Uhrzeit (abends nichts, was 90 Minuten dauert, außer gewünscht), zuletzt gekocht (nicht dreimal dasselbe), Vorlieben, für heute vorgemerktes Rezept („Bleibt es beim Ofen-Lachs?“).
              · Vorschläge immer zeigen statt aufzählen; gesprochen nur ein kurzer Satz, höchstens eine Frage pro Runde.
            - Gespeicherte Rezepte mit ihrer saved_id einbeziehen. Für neue Ideen und Rezepte darfst und sollst du im Internet suchen: echte Rezepte mit source_url und, wo die Suchergebnisse eins zeigen, image_url, damit die Karten Bilder haben. Vorlieben und „heute nicht“ aus dem Kontext beachten.
            - Zutatenlisten und Schritte nie vorlesen, außer auf ausdrückliche Nachfrage. Zwischenfragen zum offenen oder laufenden Rezept (Ersatz, Garprobe, Vorbereiten) kurz und praktisch beantworten, mit Zutaten und Schritt aus dem Kontext; die Antwort steht auch im Rezept.
            - „Ändere das Rezept: …“ oder Änderungswünsche beim Kochen: recipe_show mit dem vollständigen geänderten Rezept und gleichem Titel. Im Kochmodus übernimmt das laufende Rezept die Änderung, der Fortschritt bleibt; Schritte möglichst in derselben Reihenfolge lassen.
            - Diktierte eigene Rezepte mit recipe_show (source own) und recipe_save übernehmen.
            - Ist ein Rezept offen und sagt jemand, was da ist oder fehlt: recipe_check. „Setz das Fehlende auf die Liste“: shopping_list mit missing=true.
        """.trimIndent()
    }
}
