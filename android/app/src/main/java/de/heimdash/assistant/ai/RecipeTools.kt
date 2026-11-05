package de.heimdash.assistant.ai

import de.heimdash.data.recipes.AiRecipeReader
import de.heimdash.data.recipes.FoodCategory
import de.heimdash.data.recipes.IdeaReader
import de.heimdash.data.recipes.PantryItem
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeParse
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.minutesLabel
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Werkzeuge der Rezepte-App für die KI. Die KI liefert nur Daten; die App prüft sie, zeigt sie in ihren eigenen
 * Ansichten und rechnet Zeitplan, Portionen und Timer selbst (siehe docs/RECIPES.md).
 */
class RecipeTools(private val hub: RecipeHub = RecipeHub) {
    val names = setOf("recipe_ideas", "recipe_compare", "recipe_show", "recipe_save", "cooking", "shopping_list", "pantry")

    val tools: List<AiTool> = listOf(
        AiTool(
            "recipe_ideas",
            "Zeigt auf dem Tablet ein Moodboard mit 4 bis 8 Gerichte-Ideen zum Aussuchen und ersetzt das bisherige. Für „Was koche ich heute?“, Lust, Stimmung, „mehr wie das zweite“, „was anderes“. " +
                "Mische gespeicherte Rezepte (saved_id), echte Rezepte aus dem Netz (origin web, source_url, möglichst image_url aus den Suchergebnissen) und neue Ideen (origin new, image_prompt). " +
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
                            "main_ingredients" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "3 bis 6 Hauptzutaten für den Vorratsabgleich"),
                            "tags" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                            "origin" to mapOf("type" to "string", "enum" to listOf("saved", "web", "new")),
                            "saved_id" to mapOf("type" to "string", "description" to "ID aus „Meine Rezepte“"),
                            "source_url" to mapOf("type" to "string"),
                            "image_url" to mapOf("type" to "string", "description" to "Nur echte Bild-URLs aus Suchergebnissen, nie erfinden"),
                            "image_prompt" to mapOf("type" to "string", "description" to "Kurze englische Beschreibung des Gerichts für ein Symbolbild"),
                        ),
                    ),
                ),
                "question" to mapOf("type" to "string"),
            ),
            listOf("cards"),
        ),
        AiTool(
            "recipe_compare",
            "Stellt 2 oder 3 Ideen des Moodboards nebeneinander, z. B. „vergleich das erste und das dritte“.",
            mapOf("numbers" to mapOf("type" to "array", "items" to mapOf("type" to "integer"), "description" to "Nummern auf dem Moodboard, ab 1")),
            listOf("numbers"),
        ),
        AiTool(
            "recipe_show",
            "Zeigt ein vollständiges Rezept auf der Detailseite. Entweder saved_id für ein gespeichertes Rezept, oder das ganze Rezept. " +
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
        AiTool(
            "shopping_list",
            "Setzt Einträge auf die Einkaufsliste in Home Assistant. missing=true nimmt die fehlenden Zutaten des offenen Rezepts (nach Vorrat).",
            mapOf(
                "items" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "missing" to mapOf("type" to "boolean"),
            ),
        ),
        AiTool(
            "pantry",
            "Vorrat: list (alles mit Haltbarkeit), add (gekaufte Lebensmittel, mit category und geschätzten days bis es weg muss), remove (aufgebraucht, per Name).",
            mapOf(
                "action" to mapOf("type" to "string", "enum" to listOf("list", "add", "remove")),
                "items" to mapOf("type" to "array", "items" to mapOf("type" to "object", "properties" to mapOf(
                    "name" to mapOf("type" to "string"),
                    "quantity" to mapOf("type" to "string"),
                    "category" to mapOf("type" to "string", "enum" to FoodCategory.entries.map { it.key }),
                    "days" to mapOf("type" to "integer"),
                ))),
            ),
            listOf("action"),
        ),
    )

    suspend fun execute(call: AiEvent.ToolCall): ToolOutcome = runCatching {
        when (call.name) {
            "recipe_ideas" -> ideas(call.input)
            "recipe_compare" -> compare(call.input)
            "recipe_show" -> show(call.input)
            "recipe_save" -> save()
            "cooking" -> cooking(call.input)
            "shopping_list" -> shopping(call.input)
            "pantry" -> pantry(call.input)
            else -> error("Unbekanntes Werkzeug")
        }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else error("Das hat nicht geklappt.") }

    private fun ideas(input: JSONObject): ToolOutcome {
        val raw = input.optJSONArray("cards") ?: JSONArray()
        val cards = (0 until raw.length()).mapNotNull { i -> raw.optJSONObject(i)?.let { IdeaReader.read(it, "k${System.nanoTime()}_$i", hub::recipe) } }
        if (cards.isEmpty()) return error("cards ist leer oder ohne Titel.")
        hub.showIdeas(cards.take(10), input.optString("question").takeIf { it.isNotBlank() })
        hub.open()
        return ToolOutcome.Result(
            "Moodboard zeigt: " + hub.ideas.mapIndexed { i, c -> "${i + 1}. ${c.title}" }.joinToString("; ") +
                ". Sag kurz, dass die Ideen zu sehen sind; keine Liste vorlesen.",
            shown = "${hub.ideas.size} Ideen",
        )
    }

    private fun compare(input: JSONObject): ToolOutcome {
        val numbers = input.optJSONArray("numbers")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty()
        val cards = numbers.mapNotNull { hub.ideas.getOrNull(it - 1) }.distinct()
        if (cards.size < 2) return error("Mindestens zwei gültige Nummern vom Moodboard angeben (1 bis ${hub.ideas.size}).")
        hub.compareIdeas(cards)
        hub.open()
        return ToolOutcome.Result("Vergleich zeigt: ${cards.joinToString(" und ") { it.title }}.", shown = "Vergleich")
    }

    private fun show(input: JSONObject): ToolOutcome {
        input.optString("saved_id").takeIf { it.isNotBlank() }?.let { id ->
            val r = hub.recipe(id) ?: return error("Kein gespeichertes Rezept mit ID $id.")
            hub.showRecipe(r, input.optInt("servings", 0).takeIf { it > 0 })
            hub.open()
            return ToolOutcome.Result(summary(r.title, r.ingredients.size, r.steps.size, r.totalMinutes), shown = r.title)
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
                hub.open()
                ToolOutcome.Result(
                    summary(r.title, r.ingredients.size, r.steps.size, r.totalMinutes) +
                        (if (parsed.notes.isNotEmpty()) " Hinweise: ${parsed.notes.joinToString("; ")}." else ""),
                    shown = r.title,
                )
            }
        }
    }

    private fun summary(title: String, ingredients: Int, steps: Int, minutes: Int): String {
        val ready = LocalTime.now().plusMinutes(minutes.toLong()).format(RecipeHub.TimeFormat)
        return "Rezept „$title“ wird angezeigt: $ingredients Zutaten, $steps Schritte, ${minutesLabel(minutes)} (fertig um $ready bei Start jetzt). Fasse in einem Satz zusammen; nichts vorlesen."
    }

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

    private suspend fun shopping(input: JSONObject): ToolOutcome {
        val explicit = input.optJSONArray("items")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()
        val items = explicit.ifEmpty {
            if (!input.optBoolean("missing")) return error("items oder missing angeben.")
            val r = hub.shown ?: return error("Kein Rezept offen.")
            val factor = hub.shownServings.toDouble() / r.servings.coerceAtLeast(1)
            hub.missing(r).map { it.label(factor) }
        }
        if (items.isEmpty()) return ToolOutcome.Result("Es fehlt nichts, alles ist im Vorrat.")
        val message = hub.addToShoppingList(items)
        return ToolOutcome.Result(message, isError = !message.contains("auf „"), shown = "Einkaufsliste")
    }

    private fun pantry(input: JSONObject): ToolOutcome {
        val today = LocalDate.now()
        val items = input.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        return when (input.optString("action")) {
            "list" -> ToolOutcome.Result(
                if (hub.pantry.isEmpty()) "Der Vorrat ist leer."
                else hub.pantry.sortedBy { it.bestBefore }.joinToString("; ") { "${it.name}${it.quantity?.let { q -> " ($q)" } ?: ""}, noch ${it.daysLeft(today)} Tage" },
            )
            "add" -> {
                val added = items.mapNotNull { o ->
                    val name = o.optString("name").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val category = FoodCategory.of(o.optString("category"))
                    val days = o.optInt("days", 0).takeIf { it in 1..730 } ?: category.days
                    PantryItem(hub.newId("p"), name.take(60), o.optString("quantity").takeIf { it.isNotBlank() }, category, today, today.plusDays(days.toLong()))
                }
                if (added.isEmpty()) return error("items mit name angeben.")
                hub.addPantry(added)
                ToolOutcome.Result("Im Vorrat: ${added.joinToString(", ") { it.name }}.", shown = "Vorrat")
            }
            "remove" -> {
                val names = items.map { it.optString("name") }.filter { it.isNotBlank() }
                val gone = hub.pantry.filter { p -> names.any { de.heimdash.data.recipes.Pantry.matches(p.name, it) } }
                gone.forEach { hub.removePantry(it.id) }
                ToolOutcome.Result(if (gone.isEmpty()) "Nichts Passendes im Vorrat." else "Ausgetragen: ${gone.joinToString(", ") { it.name }}.")
            }
            else -> error("Unbekannte action.")
        }
    }

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)

    companion object {
        val Rules = """
            - Rezepte und Kochen laufen über die Rezepte-App: Ideen mit recipe_ideas zeigen, statt sie aufzuzählen. Danach sehr kurz antworten und höchstens eine Frage stellen.
            - Erst wenn sich die Person entschieden hat („das dritte“, „das nehm ich“), mit recipe_show das vollständige Rezept zeigen. Nummern beziehen sich auf das Moodboard im Kontext.
            - Gespeicherte Rezepte mit ihrer saved_id einbeziehen. Für neue Ideen und Rezepte darfst und sollst du im Internet suchen: echte Rezepte mit source_url und, wo die Suchergebnisse eins zeigen, image_url, damit die Karten Bilder haben. Vorlieben, „heute nicht“ und den Vorrat aus dem Kontext beachten; was bald weg muss, bevorzugen und das kurz erwähnen.
            - Zutatenlisten und Schritte nie vorlesen, außer auf ausdrückliche Nachfrage. Zwischenfragen zum offenen oder laufenden Rezept (Ersatz, Garprobe, Vorbereiten) kurz und praktisch beantworten, mit Zutaten und Schritt aus dem Kontext; die Antwort steht auch im Rezept.
            - „Ändere das Rezept: …“ oder Änderungswünsche beim Kochen: recipe_show mit dem vollständigen geänderten Rezept und gleichem Titel. Im Kochmodus übernimmt das laufende Rezept die Änderung, der Fortschritt bleibt; Schritte möglichst in derselben Reihenfolge lassen.
            - Diktierte eigene Rezepte mit recipe_show (source own) und recipe_save übernehmen.
        """.trimIndent()
    }
}
