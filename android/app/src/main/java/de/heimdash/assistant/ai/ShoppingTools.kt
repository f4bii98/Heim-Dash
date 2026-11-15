package de.heimdash.assistant.ai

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
            "Einkaufsliste in Home Assistant (auch auf dem iPhone sichtbar). add: items daraufsetzen, ein Eintrag pro Artikel, " +
                "großgeschrieben ohne Artikel („Milch“, „2 Liter Milch“); missing=true setzt die Zutaten, die in der Prüfliste des offenen Rezepts fehlen, mit Menge und Rezeptname drauf (nichts doppelt). " +
                "list: offene Einträge lesen („Was steht auf der Einkaufsliste?“). complete: Einträge abhaken („Hak Milch ab“). " +
                "remove: Einträge ganz löschen, nur wenn ausdrücklich gestrichen oder gelöscht werden soll.",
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
            else -> error("Unbekannte action.")
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: ShoppingUnavailable) {
        error(e.message.orEmpty())
    } catch (_: Exception) {
        error("Die Einkaufsliste hat nicht geantwortet.")
    }

    private suspend fun add(input: JSONObject): ToolOutcome {
        val explicit = strings(input)
        if (explicit.isEmpty()) {
            if (!input.optBoolean("missing")) return error("items oder missing angeben.")
            val r = hub.shown ?: return error("Kein Rezept offen.")
            val result = hub.addMissing(r, hub.shownServings)
            return ToolOutcome.Result(result.message, shown = result.added.takeIf { it.isNotEmpty() }?.let { "Einkaufsliste · ${it.joinToString(", ")}" })
        }
        val items = explicit
        val list = ShoppingList.add(items)
        return ToolOutcome.Result("${ShoppingCommands.reply(items)} (Liste „${list.name}“)", shown = "Einkaufsliste · ${items.joinToString(", ")}")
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
        if (spoken.isEmpty()) return error("items angeben.")
        val (done, missing) = ShoppingList.finish(spoken, remove)
        val verb = if (remove) "gestrichen" else "abgehakt"
        return ToolOutcome.Result(
            buildString {
                if (done.isNotEmpty()) append("${done.joinToString(", ")} $verb.")
                if (missing.isNotEmpty()) append(" Nicht auf der Liste: ${missing.joinToString(", ")}.")
            }.trim(),
            isError = done.isEmpty(),
            shown = done.takeIf { it.isNotEmpty() }?.let { "Einkaufsliste · ${it.joinToString(", ")} $verb" },
        )
    }

    private fun strings(input: JSONObject) =
        input.optJSONArray("items")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()

    private fun error(text: String) = ToolOutcome.Result(text, isError = true)
}
