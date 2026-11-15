package de.heimdash.data.recipes

import de.heimdash.data.ShoppingUnavailable

/**
 * Lokale Sprachbefehle der Rezepte-App: im Kochmodus [CookingReplies], auf der Rezeptseite die Prüfliste
 * ([CheckVoice]). `null`, wenn der Satz nicht dazugehört; dann übernehmen Schnellpfad oder KI.
 */
object RecipeVoice {
    suspend fun handle(text: String): String? {
        CookingReplies.handle(text)?.let { return it }
        val hub = RecipeHub
        if (hub.session != null) return null
        val recipe = hub.shown?.takeIf { hub.visible && hub.screen == RecipeScreen.Detail } ?: return null
        val command = CheckVoice.interpret(text) ?: return null
        return when (command) {
            CheckCommand.HaveAll -> {
                hub.haveAll(recipe)
                "Alles da. Sag „Fang an zu kochen“, wenn es losgehen soll."
            }
            CheckCommand.AddMissing -> try {
                hub.addMissing(recipe, hub.shownServings).message
            } catch (e: ShoppingUnavailable) {
                e.message.orEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                "Die Einkaufsliste hat nicht geantwortet."
            }
            CheckCommand.ReadMissing -> {
                val factor = hub.shownServings.toDouble() / recipe.servings.coerceAtLeast(1)
                val missing = hub.missing(recipe)
                if (missing.isEmpty()) "Es fehlt nichts." else "Es fehlt " + CookingReplies.spokenList(missing.map { it.label(factor) }) + "."
            }
            CheckCommand.StartCooking -> {
                hub.startCooking(recipe, hub.shownServings)
                "Los geht's."
            }
            is CheckCommand.Missing -> mark(recipe, command.names, present = false)
            is CheckCommand.Have -> mark(recipe, command.names, present = true)
            is CheckCommand.Servings -> {
                hub.shownServings = command.count
                "Für ${command.count} ${if (command.count == 1) "Portion" else "Portionen"}."
            }
        }
    }

    private fun mark(recipe: Recipe, names: List<String>, present: Boolean): String {
        val hit = RecipeHub.mark(recipe, names, present)
        if (hit.isEmpty()) return "${names.joinToString(" und ").replaceFirstChar { it.uppercase() }} kommt in diesem Rezept nicht vor."
        val list = CookingReplies.spokenList(hit.map { it.name })
        if (present) return "$list ist da." + if (RecipeHub.missing(recipe).isEmpty()) " Jetzt ist alles da." else ""
        return "$list fehlt. Sag „Rest auf die Liste“, dann setze ich alles Fehlende auf die Einkaufsliste."
    }
}
