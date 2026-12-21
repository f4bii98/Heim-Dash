package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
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
        tr(R.string.shop_title),
        footnote = tr(R.string.shop_note),
    ) {
        if (lists.isEmpty()) EmptyRow(tr(R.string.shop_no_todo))
        else ChoiceRow(tr(R.string.shop_auto), target?.let { tr(R.string.shop_now, listName(it.name, it.id)) } ?: tr(R.string.shop_no_list), selected = selected == null || lists.none { it.id == selected }, icon = Sym.Auto, onClick = { ShoppingList.select(null) })
        lists.forEach { list ->
            RowDivider()
            ChoiceRow(
                listName(list.name, list.id),
                if (list.allowed) null else tr(R.string.shop_not_shared),
                selected = list.id == selected,
                icon = Sym.HomeAssistant,
                onClick = { ShoppingList.select(list.id) },
            )
        }
        if (target != null && !target.allowed) {
            RowDivider()
            ValueRow(tr(R.string.shop_not_shared), tr(R.string.shop_blocked, listName(target.name, target.id)), error = true, icon = Sym.Lock) {
                PillButton(null, tr(R.string.shop_share), highlighted = true, onClick = {
                    EntityAccess.update(rules.copy(entities = rules.entities + target.id))
                })
            }
        }
    }
}

/** Anzeigename einer Liste: der Name aus Home Assistant; fehlt er, wird aus `todo.einkaufsliste` „Einkaufsliste“. */
private fun listName(name: String, id: String): String =
    name.takeIf { it.isNotBlank() && it != id }
        ?: id.substringAfter('.').replace('_', ' ').replaceFirstChar { it.titlecase(de.heimdash.AppLanguage.locale) }
