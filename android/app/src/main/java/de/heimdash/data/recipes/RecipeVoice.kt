package de.heimdash.data.recipes

import de.heimdash.ui.AppText
import de.heimdash.R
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
        if (hub.visible && hub.screen == RecipeScreen.Browser && isConvert(text)) {
            val convert = hub.convertPage ?: return null
            convert()
            return AppText.get(R.string.rep_make_recipe)
        }
        val recipe =hub.shown?.takeIf { hub.visible && hub.screen == RecipeScreen.Detail } ?: return null
        val command = CheckVoice.interpret(text) ?: return null
        return when (command) {
            CheckCommand.HaveAll -> {
                hub.haveAll(recipe)
                AppText.get(R.string.rep_all_here)
            }
            CheckCommand.AddMissing -> try {
                hub.addMissing(recipe, hub.shownServings).message
            } catch (e: ShoppingUnavailable) {
                e.message.orEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                AppText.get(R.string.rec_list_no_answer)
            }
            CheckCommand.ReadMissing -> {
                val factor = hub.shownServings.toDouble() / recipe.servings.coerceAtLeast(1)
                val missing = hub.missing(recipe)
                if (missing.isEmpty()) AppText.get(R.string.rep_nothing_missing) else AppText.get(R.string.rep_missing_prefix) + CookingReplies.spokenList(missing.map { it.label(factor) }) + "."
            }
            CheckCommand.StartCooking -> {
                hub.startCooking(recipe, hub.shownServings)
                AppText.get(R.string.rep_lets_go)
            }
            is CheckCommand.Missing -> mark(recipe, command.names, present = false)
            is CheckCommand.Have -> mark(recipe, command.names, present = true)
            is CheckCommand.Servings -> {
                hub.shownServings = command.count
                AppText.plural(R.plurals.rep_for_servings, command.count, command.count)
            }
        }
    }

    /** „Übernehmen“, „Als Rezept“, „Das nehm ich“ auf einer offenen Webseite. */
    internal fun isConvert(text: String): Boolean {
        if (de.heimdash.assistant.AssistantLanguage.current() == de.heimdash.assistant.Lang.En) {
            val e = text.lowercase().replace("'", "").replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
                .removePrefix("hey jarvis ").removeSuffix(" please").trim()
            return e in EnConvertPhrases
        }
        val s = de.heimdash.assistant.intent.Normalizer.fold(text.lowercase()).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
            .removePrefix("hey jarvis ").removeSuffix(" bitte").trim()
        return s in ConvertPhrases
    }

    private val ConvertPhrases = setOf(
        "uebernehmen", "uebernimm", "uebernimm das", "rezept uebernehmen", "uebernimm das rezept", "als rezept", "als rezept oeffnen",
        "mach ein rezept daraus", "mach daraus ein rezept", "umwandeln", "rezept lesen", "das nehm ich", "das nehme ich", "nimm das",
    )

    private fun mark(recipe: Recipe, names: List<String>, present: Boolean): String {
        val hit = RecipeHub.mark(recipe, names, present)
        if (hit.isEmpty()) return AppText.get(R.string.rep_not_in_recipe, names.joinToString(AppText.get(R.string.rec_and)).replaceFirstChar { it.uppercase() })
        val list = CookingReplies.spokenList(hit.map { it.name })
        if (present) return AppText.get(R.string.rep_is_here, list) + if (RecipeHub.missing(recipe).isEmpty()) AppText.get(R.string.rep_now_all_here) else ""
        return AppText.get(R.string.rep_is_missing, list)
    }
}
