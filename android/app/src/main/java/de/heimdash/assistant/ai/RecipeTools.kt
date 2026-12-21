package de.heimdash.assistant.ai

import de.heimdash.R
import de.heimdash.assistant.pick
import de.heimdash.assistant.tx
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
            pick(
                "Zeigt auf dem Tablet 4 bis 8 Gerichte-Ideen als Karten zum Aussuchen und ersetzt die bisherigen. Nur wenn noch offen ist, was es geben soll: „Was koche ich heute?“, Lust, Stimmung, „mehr wie das zweite“, „was anderes“. Nicht für ein bestimmtes Gericht, dafür recipe_show. " +
                    "Mische gespeicherte Rezepte (saved_id), echte Rezepte aus dem Netz (origin web, source_url, möglichst image_url aus den Suchergebnissen) und neue Ideen (origin new). " +
                    "Nur kurze Angaben pro Karte, kein vollständiges Rezept. question: höchstens eine kurze Rückfrage zum Eingrenzen.",
                "Shows 4 to 8 dish ideas on the tablet as cards to choose from and replaces the previous ones. Only while it is still open what to cook: \"What should I cook today?\", a craving, a mood, \"more like the second\", \"something else\". Not for a specific dish, use recipe_show for that. " +
                    "Mix saved recipes (saved_id), real recipes from the web (origin web, source_url, ideally image_url from the search results) and new ideas (origin new). " +
                    "Only short details per card, no full recipe. question: at most one short follow-up question to narrow it down.",
            ),
            mapOf(
                "cards" to mapOf(
                    "type" to "array",
                    "items" to mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "title" to mapOf("type" to "string"),
                            "summary" to mapOf("type" to "string", "description" to pick("Ein appetitlicher Satz", "One appetizing sentence")),
                            "minutes" to mapOf("type" to "integer", "description" to pick("Gesamtzeit", "Total time")),
                            "active_minutes" to mapOf("type" to "integer", "description" to pick("Davon Handarbeit", "Of which hands-on time")),
                            "difficulty" to mapOf("type" to "integer", "minimum" to 1, "maximum" to 3),
                            "ingredient_count" to mapOf("type" to "integer"),
                            "main_ingredients" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to pick("3 bis 6 Hauptzutaten", "3 to 6 main ingredients")),
                            "tags" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                            "origin" to mapOf("type" to "string", "enum" to listOf("saved", "web", "new")),
                            "saved_id" to mapOf("type" to "string", "description" to pick("ID aus „Meine Rezepte“", "ID from “My recipes”")),
                            "source_url" to mapOf("type" to "string"),
                            "image_url" to mapOf("type" to "string", "description" to pick("Nur echte Bild-URLs aus Suchergebnissen, nie erfinden", "Only real image URLs from search results, never invent them")),
                        ),
                    ),
                ),
                "question" to mapOf("type" to "string"),
                "have" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to pick("Zutaten, die laut Gespräch da sind („Zucchini“, „Feta“); leer lassen, wenn nichts genannt wurde", "Ingredients the person said they have (“zucchini”, “feta”); leave empty if none were mentioned")),
            ),
            listOf("cards"),
        ),
        AiTool(
            "recipe_web",
            pick(
                "Öffnet eine echte Rezeptseite aus dem Netz im Rezept-Browser des Tablets (url), oder zeigt dort Suchtreffer (query). " +
                    "Dort tippt man „Als Rezept öffnen“ oder sagt „übernehmen“; dann wird die Seite zum Rezept mit Prüfliste und Kochmodus. " +
                    "convert=true wandelt die gerade offene Seite um.",
                "Opens a real recipe page from the web in the tablet's recipe browser (url), or shows search results there (query). " +
                    "There one taps \"Open as recipe\" or says \"take it\"; the page then becomes a recipe with a checklist and cooking mode. " +
                    "convert=true converts the currently open page.",
            ),
            mapOf(
                "url" to mapOf("type" to "string", "description" to pick("Adresse einer einzelnen Rezeptseite aus den Suchergebnissen, nie erfinden", "Address of a single recipe page from the search results, never invent it")),
                "query" to mapOf("type" to "string", "description" to pick("Suchbegriff, wenn die Person selbst unter mehreren Treffern wählen soll", "Search term, if the person should pick among several results")),
                "convert" to mapOf("type" to "boolean"),
            ),
        ),
        AiTool(
            "recipe_show",
            pick(
                "Öffnet ein vollständiges Rezept in der Rezepte-App und zeigt es als Karte in der Antwort: ein gespeichertes (saved_id) oder ein selbst geschriebenes bzw. angepasstes. Rezepte aus dem Netz stattdessen mit recipe_web als Seite öffnen. " +
                    "Entweder saved_id für ein gespeichertes Rezept, oder das ganze Rezept. " +
                    "Bei Änderungswünschen am offenen Rezept („ohne Sahne“, „für sechs“) das vollständige geänderte Rezept erneut senden. " +
                    "Schritte als einzelne Handgriffe mit realistischen Minuten. active=false für alles, was allein läuft (vorheizen, backen, köcheln, garen, ruhen, marinieren). " +
                    "after: Nummern früherer Schritte, die vorher fertig sein müssen; [] wenn der Schritt sofort gehen kann. So plant HeimDash parallel (z. B. Ofen vorheizen während man schneidet). " +
                    "ingredients: Nummern der Zutaten für den Schritt. timer_minutes bei aktiven Schritten mit fester Zeit (z. B. 5 Minuten anbraten).",
                "Opens a full recipe in the recipes app and shows it as a card in the answer: a saved one (saved_id) or one you wrote or adapted yourself. Open recipes from the web as a page with recipe_web instead. " +
                    "Either saved_id for a saved recipe, or the whole recipe. " +
                    "For change requests to the open recipe (\"without cream\", \"for six\") send the complete changed recipe again. " +
                    "Steps as single actions with realistic minutes. active=false for everything that runs on its own (preheating, baking, simmering, cooking, resting, marinating). " +
                    "after: numbers of earlier steps that must be finished first; [] if the step can start right away. This lets HeimDash plan in parallel (e.g. preheat the oven while chopping). " +
                    "ingredients: numbers of the ingredients for the step. timer_minutes for active steps with a fixed time (e.g. fry for 5 minutes).",
            ),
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
                        "unit" to mapOf("type" to "string", "description" to pick("g, ml, EL, TL, Stück, Zehen, Bund, Prise …", "g, ml, tbsp, tsp, piece, cloves, bunch, pinch …")),
                        "group" to mapOf("type" to "string", "description" to pick("z. B. „Für die Soße“", "e.g. “For the sauce”")),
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
                        "timer_name" to mapOf("type" to "string", "description" to pick("Kurz, z. B. „Kartoffeln“", "Short, e.g. “potatoes”")),
                    )),
                ),
            ),
        ),
        AiTool(
            "recipe_check",
            pick(
                "Prüfliste des offenen Rezepts: welche Zutaten da sind und welche fehlen, z. B. „Tomaten hab ich, aber Sahne und Parmesan nicht“. " +
                    "have: Zutaten, die da sind; missing: Zutaten, die fehlen; all_present: alles da. Danach kurz sagen, was jetzt fehlt; auf die Einkaufsliste nur auf Wunsch (shopping_list mit missing=true).",
                "Checklist of the open recipe: which ingredients are there and which are missing, e.g. \"I have tomatoes, but no cream or parmesan\". " +
                    "have: ingredients that are there; missing: ingredients that are missing; all_present: everything is there. Then briefly say what is missing now; put it on the shopping list only on request (shopping_list with missing=true).",
            ),
            mapOf(
                "have" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "missing" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "all_present" to mapOf("type" to "boolean"),
            ),
        ),
        AiTool("recipe_save", pick(
                "Speichert das offene Rezept in „Meine Rezepte“. Für diktierte eigene Rezepte vorher recipe_show mit source own aufrufen.",
                "Saves the open recipe to \"My recipes\". For dictated own recipes call recipe_show with source own first.",
            )),
        AiTool(
            "cooking",
            pick(
                "Kochmodus: start (offenes Rezept oder saved_id, optional servings), next, back, status, finish. Einfache Befehle wie „weiter“ versteht HeimDash selbst; das hier ist für freie Formulierungen.",
                "Cooking mode: start (open recipe or saved_id, optional servings), next, back, status, finish. Simple commands like \"next\" are understood by HeimDash itself; this is for free-form phrasing.",
            ),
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
            else -> error(pick("Unbekanntes Werkzeug", "Unknown tool"))
        }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else error(pick("Das hat nicht geklappt.", "That didn't work.")) }

    private fun ideas(input: JSONObject): ToolOutcome {
        val raw = input.optJSONArray("cards") ?: JSONArray()
        val cards = (0 until raw.length()).mapNotNull { i -> raw.optJSONObject(i)?.let { IdeaReader.read(it, "k${System.nanoTime()}_$i", hub::recipe) } }
        if (cards.isEmpty()) return error(pick("cards ist leer oder ohne Titel.", "cards is empty or has no title."))
        input.optJSONArray("have")?.let { a -> hub.setHave((0 until a.length()).map { a.optString(it) }) }
        // Mit genannten Zutaten zuerst, was am wenigsten fehlt.
        val sorted = if (hub.activeHave().isEmpty()) cards else cards.sortedBy { hub.missingFor(it)?.size ?: Int.MAX_VALUE }
        hub.showIdeas(sorted.take(10), input.optString("question").takeIf { it.isNotBlank() })
        hub.open()
        return ToolOutcome.Result(
            "Ideen zeigen: " + hub.ideas.mapIndexed { i, c ->
                "${i + 1}. ${c.title}" + (hub.missingFor(c)?.let { m -> if (m.isEmpty()) " (alles da)" else " (fehlt: ${m.joinToString(", ")})" } ?: "")
            }.joinToString("; ") + ". Sag kurz, dass die Ideen zu sehen sind; keine Liste vorlesen.",
            shown = tx(R.string.assistant_ai_recipe_ideas, hub.ideas.size),
        )
    }

    private fun show(input: JSONObject): ToolOutcome {
        input.optString("saved_id").takeIf { it.isNotBlank() }?.let { id ->
            val r = hub.recipe(id) ?: return error(pick("Kein gespeichertes Rezept mit ID $id.", "No saved recipe with ID $id."))
            hub.showRecipe(r, input.optInt("servings", 0).takeIf { it > 0 })
            hub.peek()
            return ToolOutcome.Result(summary(r.title, r.ingredients.size, r.steps.size, r.totalMinutes), card = card(r, hub.shownServings))
        }
        // Im Kochmodus ändert recipe_show das laufende Rezept („ohne Sahne“), der Fortschritt bleibt.
        hub.session?.takeIf { hub.screen == RecipeScreen.Cooking }?.let { s ->
            return when (val parsed = AiRecipeReader.read(input, s.recipe.id)) {
                is RecipeParse.Bad -> error(pick("Rezept unvollständig: ${parsed.problems.joinToString("; ")}. Bitte vollständig erneut senden.", "Recipe incomplete: ${parsed.problems.joinToString("; ")}. Please send it again in full."))
                is RecipeParse.Ok -> {
                    val old = s.recipe
                    hub.edit(parsed.recipe.copy(saved = old.saved, imageFile = old.imageFile, imageUrl = parsed.recipe.imageUrl ?: old.imageUrl, rating = old.rating,
                        lastCooked = old.lastCooked, cookedCount = old.cookedCount, favorite = old.favorite, notes = old.notes), keep = false)
                    ToolOutcome.Result(pick("Der Kochmodus nutzt jetzt das geänderte Rezept. Sag in einem Satz, was sich geändert hat.", "Cooking mode now uses the changed recipe. Say in one sentence what changed."), shown = tx(R.string.assistant_ai_recipe_changed))
                }
            }
        }
        // Änderung am offenen, noch nicht gespeicherten Rezept behält dessen ID; gespeicherte bleiben unverändert, bis man speichert.
        val keep = hub.shown?.takeIf { hub.screen == RecipeScreen.Detail && it.title.equals(input.optString("title").trim(), true) }
        return when (val parsed = AiRecipeReader.read(input, keep?.id ?: hub.newId())) {
            is RecipeParse.Bad -> error(pick("Rezept unvollständig: ${parsed.problems.joinToString("; ")}. Bitte vollständig erneut senden.", "Recipe incomplete: ${parsed.problems.joinToString("; ")}. Please send it again in full."))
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
        val r = hub.shown ?: return error(pick("Es ist kein Rezept offen.", "No recipe is open."))
        hub.save(r)
        return ToolOutcome.Result(pick("„${r.title}“ ist gespeichert.", "“${r.title}” is saved."), shown = tx(R.string.assistant_ai_recipe_saved))
    }

    private fun cooking(input: JSONObject): ToolOutcome {
        val now = Instant.now()
        return when (input.optString("action")) {
            "start" -> {
                val r = input.optString("saved_id").takeIf { it.isNotBlank() }?.let(hub::recipe) ?: hub.shown ?: return error(pick("Kein Rezept offen. Erst recipe_show.", "No recipe open. Call recipe_show first."))
                val servings = input.optInt("servings", 0).takeIf { it > 0 } ?: if (hub.shown?.id == r.id) hub.shownServings else hub.prefs.servings
                hub.startCooking(r, servings, now)
                hub.open()
                val first = hub.session?.current(now)
                ToolOutcome.Result(pick("Kochmodus läuft für ${r.title}, $servings Portionen. Erster Schritt: ${first?.text}", "Cooking mode is running for ${r.title}, $servings servings. First step: ${first?.text}"), shown = tx(R.string.assistant_ai_recipe_cooking))
            }
            "next" -> {
                if (hub.session == null) return error(pick("Kein Kochmodus aktiv.", "No cooking mode active."))
                hub.complete(now = now)
                val s = hub.session ?: return ToolOutcome.Result(pick("Alles erledigt.", "All done."))
                ToolOutcome.Result(s.current(now)?.let { "Jetzt: ${it.text}" } ?: "Alles angestoßen, nur noch warten.")
            }
            "back" -> {
                hub.back()
                ToolOutcome.Result(hub.session?.current(now)?.let { "Zurück bei: ${it.text}" } ?: pick("Kein Kochmodus aktiv.", "No cooking mode active."))
            }
            "status" -> ToolOutcome.Result(hub.contextLine(now) ?: pick("Kein Kochmodus aktiv.", "No cooking mode active."))
            "finish" -> {
                if (hub.session == null) return error(pick("Kein Kochmodus aktiv.", "No cooking mode active."))
                hub.finishCooking()
                hub.open()
                ToolOutcome.Result(pick("Kochmodus beendet, die Abschlussseite fragt nach Bewertung und Foto.", "Cooking mode ended; the final page asks for a rating and photo."))
            }
            else -> error(pick("Unbekannte action.", "Unknown action."))
        }
    }

    private fun web(input: JSONObject): ToolOutcome {
        if (input.optBoolean("convert")) {
            val convert = hub.convertPage ?: return error(pick("Gerade ist keine Webseite offen.", "No web page is open right now."))
            convert()
            return ToolOutcome.Result(pick("Die Seite wird als Rezept geöffnet.", "The page is being opened as a recipe."), shown = tx(R.string.assistant_ai_recipe_as_recipe))
        }
        val url = input.optString("url").trim()
        val query = input.optString("query").trim()
        when {
            url.isNotEmpty() -> if (!hub.openPage(url)) return error(pick("url muss mit https:// beginnen.", "url must start with https://."))
            query.isNotEmpty() -> hub.searchRecipes(query)
            else -> return error(pick("url oder query angeben.", "Give url or query."))
        }
        hub.peek()
        return ToolOutcome.Result(
            (if (url.isNotEmpty()) "Seite offen: $url." else "Suchtreffer für „$query“ offen.") +
                " Sag in einem Satz, was zu sehen ist, und dass „Als Rezept öffnen“ oder „übernehmen“ daraus ein Rezept macht.",
            shown = tx(R.string.assistant_ai_recipe_webpage),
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
            shown = tx(R.string.assistant_ai_recipe_checklist, missing.size),
        )
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)

    companion object {
        val Rules: String get() = pick(RulesDe, RulesEn)

        private val RulesDe = """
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

        private val RulesEn = """
            - Recipes and cooking run through the recipes app. Never write recipes out in the text, show them instead.
            - If the dish is settled ("make me spaghetti carbonara", "I want to bake pancakes", "show me a recipe for lentil soup"): if "My recipes" has a matching one, use recipe_show with its saved_id. Otherwise search the web for a well-rated, real recipe (preferably English-language, e.g. bbcgoodfood.com, allrecipes.com, seriouseats.com, kingarthurbaking.com) and open the page with recipe_web (url) instead of writing a recipe yourself. Then say exactly one short sentence like "Here is spaghetti carbonara from BBC Good Food. Say "take it" and it becomes a recipe." If the person wants to browse, use recipe_web with query.
            - If the web page is open and someone says "take it", "as a recipe", "I'll take that one": recipe_web with convert=true.
            - Write a recipe yourself (recipe_show with a full recipe) only if it is wanted, there is nothing suitable on the web, or a recipe is to be adapted ("without cream", "with what we have"). "The third one" refers to the ideas in the context: ideas with source_url are opened with recipe_web, invented ones are written with recipe_show.
            - If it is still open what to cook ("what should I cook today?", "something with chicken?"), have a short, sensible conversation:
              · If something important is missing, exactly one follow-up question ending in "?", e.g. "Do you have something that needs using up, or are you going shopping anyway?". If the person already names ingredients or says they are going shopping, no question, call recipe_ideas right away.
              · Always pass named ingredients as have to recipe_ideas and prefer dishes that work with them; the app shows "All there" or what is missing per card. Give main_ingredients completely (without salt, pepper, oil).
              · React to the result: if only a small thing is missing for the best dish, ask whether they will still go out or prefer something without it. If nothing sensible works with what is there, say so honestly and offer something with a short shopping list. "Rather something else" means a different direction, not the same dishes.
              · Use knowledge from the context instead of asking: time of day (nothing that takes 90 minutes in the evening unless wanted), last cooked (not the same thing three times), preferences, a recipe planned for today ("Are we still on for the oven salmon?").
              · Always show suggestions instead of listing them; speak only one short sentence, at most one question per round.
            - Include saved recipes with their saved_id. For new ideas and recipes you may and should search the web: real recipes with source_url and, where the search results show one, image_url so the cards have pictures. Respect preferences and "not today" from the context.
            - Never read out ingredient lists and steps unless explicitly asked. Answer in-between questions about the open or running recipe (substitutes, doneness test, prep) briefly and practically, using ingredients and step from the context; the answer is also in the recipe.
            - "Change the recipe: …" or change requests while cooking: recipe_show with the complete changed recipe and the same title. In cooking mode the running recipe takes the change and progress stays; keep the steps in the same order where possible.
            - Take dictated own recipes with recipe_show (source own) and recipe_save.
            - If a recipe is open and someone says what is there or missing: recipe_check. "Put what's missing on the list": shopping_list with missing=true.
        """.trimIndent()
    }
}
