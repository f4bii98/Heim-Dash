package de.heimdash.data

import de.heimdash.tr
import androidx.annotation.StringRes
import de.heimdash.R
import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.edit

/**
 * Schlüssel der Einträge im App-Raster. Gespeichert wird pro Profil nur die Reihenfolge dieser Schlüssel;
 * wo ein Eintrag landet, ergibt sich daraus beim Packen ([GridPacking.pack]).
 */
object LauncherKeys {
    const val Add = "add"
    const val Stack = "w:stack"
    const val Music = "w:music"
    const val Weather = "w:weather"
    const val Events = "w:events"
    const val Home = "w:home"
    const val Photos = "w:photos"

    /** Eigene Widgets von HeimDash; sie stehen nur im Raster, solange sie in der gespeicherten Reihenfolge vorkommen. */
    val builtInWidgets = listOf(Stack, Music, Weather, Events, Home, Photos)

    fun app(name: String) = "app:$name"
    fun native(packageName: String) = "native:$packageName"
    fun hosted(id: Int) = "hosted:$id"
    fun hostedId(key: String): Int? = key.removePrefix("hosted:").takeIf { key.startsWith("hosted:") }?.toIntOrNull()

    /** Widgets belegen 2×2 Zellen, alles andere eine. */
    fun isWidget(key: String) = key.startsWith("w:") || key.startsWith("hosted:")
}

/** Ein Eintrag an seiner Stelle im Raster: Spalte [x], Zeile [y], [span]×[span] Zellen. */
data class Placed(val key: String, val x: Int, val y: Int, val span: Int)

/** Reine Rasterlogik ohne Android, damit sie im Unit-Test läuft. */
object GridPacking {
    /**
     * Gespeicherte Reihenfolge ([stored], ohne gespeicherte: [defaults]) mit dem abgleichen, was es gerade gibt:
     * [auto] sind Einträge, die immer im Raster stehen (eigene Apps, angeheftete Android-Apps, Widgets anderer Apps,
     * das Plus). Verschwundene fallen weg, neue kommen ans Ende, das Plus bleibt immer letztes.
     * Eigene Widgets bleiben nur, wenn sie in der Reihenfolge stehen; entfernte kommen so nicht wieder.
     */
    fun merge(stored: List<String>?, defaults: List<String>, auto: List<String>): List<String> {
        val autoSet = auto.toSet()
        val base = (stored ?: defaults)
            .filter { it != LauncherKeys.Add && (it in autoSet || it in LauncherKeys.builtInWidgets) }
            .distinct()
        val known = base.toSet()
        val missing = auto.filter { it != LauncherKeys.Add && it !in known }
        return base + missing + if (LauncherKeys.Add in autoSet) listOf(LauncherKeys.Add) else emptyList()
    }

    /**
     * Legt [order] zeilenweise in ein Raster mit [columns] Spalten und beliebig vielen Zeilen: Jeder Eintrag kommt an
     * die erste freie Stelle, an der er Platz hat. So bleiben keine Lücken, und Icons füllen den Platz neben Widgets.
     */
    fun pack(order: List<String>, columns: Int): List<Placed> {
        val cols = columns.coerceAtLeast(1)
        val rows = mutableListOf<BooleanArray>()
        fun taken(x: Int, y: Int) = y < rows.size && rows[y][x]
        fun fits(x: Int, y: Int, span: Int) =
            x + span <= cols && (y until y + span).all { yy -> (x until x + span).none { taken(it, yy) } }
        return order.map { key ->
            val span = if (LauncherKeys.isWidget(key)) minOf(2, cols) else 1
            var y = 0
            var placed: Placed? = null
            while (placed == null) {
                for (x in 0..cols - span) {
                    if (fits(x, y, span)) {
                        while (rows.size < y + span) rows += BooleanArray(cols)
                        for (yy in y until y + span) for (xx in x until x + span) rows[yy][xx] = true
                        placed = Placed(key, x, y, span)
                        break
                    }
                }
                y++
            }
            placed
        }
    }

    /**
     * Neue Reihenfolge, wenn [dragged] über Zelle ([col], [row]) gezogen wird. Liegt dort ein anderer Eintrag, nimmt
     * [dragged] dessen Platz ein (vorwärts gezogen dahinter, rückwärts davor), und die übrigen rücken nach. Über einer
     * freien Zelle kommt er vor den ersten Eintrag, der danach beginnt, sonst ans Ende. Das Plus bleibt letztes.
     */
    fun reorder(order: List<String>, placed: List<Placed>, dragged: String, col: Int, row: Int): List<String> {
        val from = order.indexOf(dragged)
        if (from < 0 || dragged == LauncherKeys.Add) return order
        val rest = order - dragged
        val hit = placed.firstOrNull { it.key != dragged && col in it.x until it.x + it.span && row in it.y until it.y + it.span }
        val to = when {
            hit != null && hit.key != LauncherKeys.Add -> rest.indexOf(hit.key) + if (from < order.indexOf(hit.key)) 1 else 0
            hit != null -> rest.size
            else -> placed
                .filter { it.key != dragged && (it.y > row || (it.y == row && it.x > col)) }
                .minWithOrNull(compareBy({ it.y }, { it.x }))
                ?.let { rest.indexOf(it.key) }
                ?: rest.size
        }
        return move(rest, dragged, to)
    }

    /** [key] an Stelle [to] von [rest] einfügen, aber nie hinter das Plus. */
    private fun move(rest: List<String>, key: String, to: Int): List<String> {
        val addAt = rest.indexOf(LauncherKeys.Add)
        val limit = if (addAt >= 0) addAt else rest.size
        return rest.toMutableList().apply { add(to.coerceIn(0, limit), key) }
    }
}

/** Icon-Stile wie bei HomeView: Standard, Dunkel, Klar, Getönt. Umgesetzt als Farbfilter auf die vorhandenen Icons. */
enum class IconStyle(@StringRes val labelRes: Int) { Standard(R.string.is_standard), Dark(R.string.is_dark), Clear(R.string.is_clear), Tinted(R.string.is_tinted);

    val label: String get() = tr(labelRes)
 }

/** Gewählter Icon-Stil; mit [auto] gilt er nur nachts (20–7 Uhr), tagsüber Standard. */
data class IconLook(val style: IconStyle = IconStyle.Standard, val auto: Boolean = false) {
    fun effective(hour: Int): IconStyle = if (!auto || hour >= 20 || hour < 7) style else IconStyle.Standard

    fun encode() = style.name + if (auto) ":auto" else ""

    companion object {
        fun decode(text: String?): IconLook {
            if (text.isNullOrBlank()) return IconLook()
            val parts = text.split(':')
            val style = IconStyle.entries.firstOrNull { it.name == parts[0] } ?: IconStyle.Standard
            return IconLook(style, parts.getOrNull(1) == "auto")
        }
    }
}

/**
 * Anordnung des App-Rasters und Icon-Stil pro Profil. Ohne gespeicherte Anordnung gilt die Grundanordnung.
 * Alle Methoden auf dem Hauptthread aufrufen.
 */
class LauncherLayouts internal constructor(private val storage: ProfileStorage) {
    private val orders = mutableStateMapOf<String, List<String>>()
    private val looks = mutableStateMapOf<String, IconLook>()

    /** Gespeicherte Reihenfolge des Profils oder `null`, wenn es noch keine gibt. */
    fun stored(profileId: String): List<String>? =
        orders[profileId] ?: storage.load(KEY_ORDER + profileId)?.split('\n')?.filter { it.isNotBlank() }

    fun save(profileId: String, order: List<String>) {
        orders[profileId] = order
        storage.save(KEY_ORDER + profileId, order.joinToString("\n"))
    }

    fun look(profileId: String): IconLook = looks[profileId] ?: IconLook.decode(storage.load(KEY_LOOK + profileId))

    fun setLook(profileId: String, look: IconLook) {
        looks[profileId] = look
        storage.save(KEY_LOOK + profileId, look.encode())
    }

    companion object {
        internal const val KEY_ORDER = "order."
        internal const val KEY_LOOK = "look."
        private var instance: LauncherLayouts? = null

        fun of(context: Context): LauncherLayouts = instance ?: run {
            val prefs = context.applicationContext.getSharedPreferences("launcher", Context.MODE_PRIVATE)
            LauncherLayouts(object : ProfileStorage {
                override fun load(key: String) = prefs.getString(key, null)
                override fun save(key: String, value: String?) = prefs.edit { if (value == null) remove(key) else putString(key, value) }
            })
        }.also { instance = it }
    }
}
