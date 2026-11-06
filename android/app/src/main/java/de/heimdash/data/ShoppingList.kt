package de.heimdash.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Eine `todo.*`-Entität aus Home Assistant; [allowed]: in der Geräte-Freigabe abgehakt. */
data class TodoList(val id: String, val name: String, val allowed: Boolean)

/** Ein Eintrag einer To-do-Liste, wie `todo.get_items` ihn liefert. */
data class TodoEntry(val uid: String?, val summary: String, val done: Boolean)

/** Die Einkaufsliste ist gerade nicht nutzbar; [message] ist ein fertiger Satz für Sprachblase und KI. */
class ShoppingUnavailable(message: String) : Exception(message)

/**
 * Die Einkaufsliste in Home Assistant, für Rezepte-App, KI-Werkzeug und Sprach-Schnellpfad gleich aufgelöst:
 * die in den Einstellungen gewählte Liste, sonst [pick].
 */
object ShoppingList {
    private var prefs: SharedPreferences? = null

    /** In den Einstellungen gewählte Liste; `null` heißt automatisch. */
    var selectedId by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("shopping_list", Context.MODE_PRIVATE)
        prefs = p
        selectedId = p.getString(KEY_SELECTED, null)
    }

    fun select(id: String?) {
        selectedId = id
        prefs?.edit()?.apply { if (id == null) remove(KEY_SELECTED) else putString(KEY_SELECTED, id) }?.apply()
    }

    /**
     * Welche Liste gemeint ist. Die gewählte, solange es sie gibt; sonst eine, die genau „Einkaufsliste“ heißt
     * (oder `todo.einkaufsliste` bzw. „Shopping List“), vor Listen, in denen „einkauf“ oder „shopping“ nur vorkommt.
     * Gesucht wird auch unter nicht freigegebenen Listen, damit nicht still eine andere Liste beschrieben wird.
     */
    fun pick(lists: List<TodoList>, selected: String?): TodoList? {
        selected?.let { id -> lists.firstOrNull { it.id == id }?.let { return it } }
        return lists
            .map { it to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<TodoList, Int>> { it.second }.thenByDescending { it.first.allowed }.thenBy { it.first.name.lowercase(Locale.GERMAN) })
            .firstOrNull()?.first
    }

    /**
     * Darf [list] einmalig von selbst freigegeben werden? Nur die eindeutige „Einkaufsliste“ ohne eigene Auswahl, und
     * nur, solange das noch nie passiert ist: Freigaben von vor den To-do-Listen in „Empfohlen“ sperren sie sonst, und
     * wer sie danach selbst wieder sperrt, bekommt sie nicht erneut freigegeben.
     */
    fun autoAllow(list: TodoList, selected: String?, alreadyDone: Boolean): Boolean =
        !list.allowed && !alreadyDone && selected == null && score(list) == 2

    private fun score(list: TodoList): Int {
        val name = list.name.trim().lowercase(Locale.GERMAN)
        val objectId = list.id.substringAfter('.').lowercase(Locale.ROOT)
        return when {
            name in ExactNames || objectId in ExactIds -> 2
            listOf(name, objectId).any { "einkauf" in it || "shopping" in it } -> 1
            else -> 0
        }
    }

    /** Die Zielliste oder [ShoppingUnavailable] mit einem Satz, der sagt, was fehlt. */
    fun target(): TodoList {
        if (HomeAssistant.status != HaStatus.Connected) throw ShoppingUnavailable("Home Assistant ist gerade nicht verbunden.")
        val list = pick(HomeAssistant.allTodoLists(), selectedId)
            ?: throw ShoppingUnavailable("Ich finde keine Einkaufsliste in Home Assistant. In den Einstellungen unter Home Assistant lässt sie sich wählen.")
        if (autoAllow(list, selectedId, prefs?.getBoolean(KEY_AUTO_ALLOWED, false) ?: true)) {
            val rules = EntityAccess.rules.value
            EntityAccess.update(rules.copy(entities = rules.entities + list.id))
            prefs?.edit()?.putBoolean(KEY_AUTO_ALLOWED, true)?.apply()
            return list.copy(allowed = true)
        }
        if (!list.allowed) throw ShoppingUnavailable(notAllowed(list))
        return list
    }

    fun notAllowed(list: TodoList) =
        "Die Liste „${list.name}“ ist für das Tablet nicht freigegeben. Unter Einstellungen › Home Assistant › Einkaufsliste lässt sie sich freigeben."

    suspend fun add(items: List<String>): TodoList = target().also { HomeAssistant.addTodoItems(it.id, items) }

    /** Offene Einträge der Liste. */
    suspend fun openItems(): Pair<TodoList, List<TodoEntry>> {
        val list = target()
        return list to HomeAssistant.todoItems(list.id).filter { !it.done }
    }

    /** Hakt ab ([remove] = false) oder löscht; liefert die gefundenen Einträge und was nicht auf der Liste stand. */
    suspend fun finish(spoken: List<String>, remove: Boolean): Pair<List<String>, List<String>> {
        val (list, entries) = openItems()
        val found = mutableListOf<TodoEntry>()
        val missing = mutableListOf<String>()
        for (s in spoken) match(entries - found.toSet(), s)?.let { found += it } ?: missing.add(s)
        if (found.isNotEmpty()) {
            if (remove) HomeAssistant.removeTodoItems(list.id, found.map { it.uid ?: it.summary })
            else found.forEach { HomeAssistant.completeTodoItem(list.id, it.uid ?: it.summary) }
        }
        return found.map { it.summary } to missing
    }

    /** Der Eintrag, der zu [spoken] passt: gleich (ohne Groß/klein), sonst der einzige, der es enthält oder umgekehrt. */
    fun match(entries: List<TodoEntry>, spoken: String): TodoEntry? {
        val s = spoken.trim().lowercase(Locale.GERMAN)
        if (s.isEmpty()) return null
        entries.firstOrNull { it.summary.trim().lowercase(Locale.GERMAN) == s }?.let { return it }
        return entries.filter { e -> e.summary.lowercase(Locale.GERMAN).let { s in it || (it.length >= 3 && it in s) } }.singleOrNull()
    }

    private val ExactNames = setOf("einkaufsliste", "einkaufszettel", "shopping list", "shopping-liste", "shoppingliste")
    private val ExactIds = setOf("einkaufsliste", "einkaufszettel", "shopping_list", "shoppingliste")
    private const val KEY_SELECTED = "selected"
    private const val KEY_AUTO_ALLOWED = "auto_allowed"
}
