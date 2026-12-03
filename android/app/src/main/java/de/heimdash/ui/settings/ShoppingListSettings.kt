package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import de.heimdash.data.EntityAccess
import de.heimdash.data.HaStatus
import de.heimdash.data.HomeAssistant
import de.heimdash.data.ShoppingList

/**
 * Welche To-do-Liste aus Home Assistant die Einkaufsliste ist (Sprache, KI, Rezepte). Ist die Zielliste nicht
 * freigegeben, steht das hier mit einem Knopf zum Freigeben, statt dass das Hinzufügen still scheitert.
 */
@Composable
internal fun ShoppingListSettings() {
    if (HomeAssistant.status != HaStatus.Connected) return
    val rules by EntityAccess.rules.collectAsState()
    val allowedIds by EntityAccess.allowedIds.collectAsState()
    val lists = remember(rules, allowedIds, HomeAssistant.weatherEntities, HomeAssistant.calendarEntities) { HomeAssistant.allTodoLists() }
    val selected = ShoppingList.selectedId
    val target = ShoppingList.pick(lists, selected)
    RowSection(
        "Einkaufsliste",
        footnote = "Hierhin schreibt der Sprachassistent, etwa bei „Setz Milch auf die Einkaufsliste“.",
    ) {
        if (lists.isEmpty()) EmptyRow("Keine To-do-Liste in Home Assistant")
        else ChoiceRow("Automatisch", target?.let { "Jetzt: ${listName(it.name, it.id)}" } ?: "Keine Liste mit „Einkauf“ im Namen", selected = selected == null || lists.none { it.id == selected }, icon = Sym.Auto, onClick = { ShoppingList.select(null) })
        lists.forEach { list ->
            RowDivider()
            ChoiceRow(
                listName(list.name, list.id),
                if (list.allowed) null else "Nicht freigegeben",
                selected = list.id == selected,
                icon = Sym.HomeAssistant,
                onClick = { ShoppingList.select(list.id) },
            )
        }
        if (target != null && !target.allowed) {
            RowDivider()
            ValueRow("Nicht freigegeben", "„${listName(target.name, target.id)}“ ist gesperrt, Einträge schlagen fehl", error = true, icon = Sym.Lock) {
                PillButton(null, "Freigeben", highlighted = true, onClick = {
                    EntityAccess.update(rules.copy(entities = rules.entities + target.id))
                })
            }
        }
    }
}

/** Anzeigename einer Liste: der Name aus Home Assistant; fehlt er, wird aus `todo.einkaufsliste` „Einkaufsliste“. */
private fun listName(name: String, id: String): String =
    name.takeIf { it.isNotBlank() && it != id }
        ?: id.substringAfter('.').replace('_', ' ').replaceFirstChar { it.titlecase(java.util.Locale.GERMAN) }
