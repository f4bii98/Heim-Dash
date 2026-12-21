package de.heimdash.assistant.ai

import de.heimdash.R
import de.heimdash.assistant.pick
import de.heimdash.assistant.tx

import de.heimdash.assistant.intent.ShoppingCommands
import de.heimdash.data.ShoppingList
import de.heimdash.data.ShoppingUnavailable
import de.heimdash.data.recipes.RecipeHub
import org.json.JSONObject

/**
 * Einkaufsliste in Home Assistant für die KI, unabhängig von der Rezepte-App: hinzufügen, vorlesen, abhaken,
 * streichen. Welche Liste gemeint ist, entscheidet [ShoppingList], genau wie beim Sprach-Schnellpfad.
 */
class ShoppingTools(private val hub: RecipeHub = RecipeHub) {
    val names = setOf("shopping_list")

    val tools: List<AiTool> = listOf(
        AiTool(
            "shopping_list",
            pick(
                "Einkaufsliste in Home Assistant (auch auf dem iPhone sichtbar). add: items daraufsetzen, ein Eintrag pro Artikel, " +
                    "großgeschrieben ohne Artikel („Milch“, „2 Liter Milch“); missing=true setzt die Zutaten, die in der Prüfliste des offenen Rezepts fehlen, mit Menge und Rezeptname drauf (nichts doppelt). " +
                    "list: offene Einträge lesen („Was steht auf der Einkaufsliste?“). complete: Einträge abhaken („Hak Milch ab“). " +
                    "remove: Einträge ganz löschen, nur wenn ausdrücklich gestrichen oder gelöscht werden soll.",
                "Shopping list in Home Assistant (also visible on the iPhone). add: put items on it, one entry per item, " +
                    "capitalized without article (\"Milk\", \"2 liters of milk\"); missing=true puts the ingredients missing from the open recipe's checklist on it, with amount and recipe name (nothing twice). " +
                    "list: read the open entries (\"What's on the shopping list?\"). complete: tick off entries (\"tick off milk\"). " +
                    "remove: delete entries entirely, only when explicitly told to cross them out or delete them.",
            ),
            mapOf(
                "action" to mapOf("type" to "string", "enum" to listOf("add", "list", "complete", "remove")),
                "items" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "missing" to mapOf("type" to "boolean"),
            ),
        ),
    )

    suspend fun execute(call: AiEvent.ToolCall): ToolOutcome = try {
        val input = call.input
        when (input.optString("action").ifBlank { "add" }) {
            "add" -> add(input)
            "list" -> list()
            "complete" -> finish(input, remove = false)
            "remove" -> finish(input, remove = true)
            else -> error(pick("Unbekannte action.", "Unknown action."))
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: ShoppingUnavailable) {
        error(e.message.orEmpty())
    } catch (_: Exception) {
        error(tx(R.string.assistant_shopping_no_answer))
    }

    private suspend fun add(input: JSONObject): ToolOutcome {
        val explicit = strings(input)
        if (explicit.isEmpty()) {
            if (!input.optBoolean("missing")) return error(pick("items oder missing angeben.", "Give items or missing."))
            val r = hub.shown ?: return error(pick("Kein Rezept offen.", "No recipe open."))
            val result = hub.addMissing(r, hub.shownServings)
            return ToolOutcome.Result(result.message, shown = result.added.takeIf { it.isNotEmpty() }?.let { tx(R.string.assistant_ai_shop_shown, it.joinToString(", ")) })
        }
        val items = explicit
        val list = ShoppingList.add(items)
        return ToolOutcome.Result(pick("${ShoppingCommands.reply(items)} (Liste „${list.name}“)", "${ShoppingCommands.reply(items)} (list “${list.name}”)"), shown = tx(R.string.assistant_ai_shop_shown, items.joinToString(", ")))
    }

    private suspend fun list(): ToolOutcome {
        val (list, entries) = ShoppingList.openItems()
        return ToolOutcome.Result(
            if (entries.isEmpty()) "Die Liste „${list.name}“ ist leer."
            else "Offen auf „${list.name}“: ${entries.joinToString(", ") { it.summary }}. Kurz vorlesen, ohne Nummern und ohne die Rezeptnamen in Klammern.",
        )
    }

    private suspend fun finish(input: JSONObject, remove: Boolean): ToolOutcome {
        val spoken = strings(input)
        if (spoken.isEmpty()) return error(pick("items angeben.", "Give items."))
        val (done, missing) = ShoppingList.finish(spoken, remove)
        val verb = tx(if (remove) R.string.assistant_ai_shop_removed else R.string.assistant_ai_shop_ticked)
        return ToolOutcome.Result(
            buildString {
                if (done.isNotEmpty()) append("${done.joinToString(", ")} $verb.")
                if (missing.isNotEmpty()) append(" Nicht auf der Liste: ${missing.joinToString(", ")}.")
            }.trim(),
            isError = done.isEmpty(),
            shown = done.takeIf { it.isNotEmpty() }?.let { tx(R.string.assistant_ai_shop_shown, "${it.joinToString(", ")} $verb") },
        )
    }

    private fun strings(input: JSONObject) =
        input.optJSONArray("items")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)
}
