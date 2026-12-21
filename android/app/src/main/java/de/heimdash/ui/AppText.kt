package de.heimdash.ui

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Zugriff auf Texte außerhalb von Compose (Singletons, Datenklassen); folgt der gewählten App-Sprache
 * ([de.heimdash.AppLanguage]).
 */
object AppText {
    fun get(@StringRes id: Int, vararg args: Any): String = de.heimdash.AppLanguage.string(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = de.heimdash.AppLanguage.plural(id, count, *args)
}

/** Datumsformate in der Sprache der App. Muster stammen aus den Skeletons des Systems („EEEEdMMMM“ …). */
object AppFormat {
    private val cache = HashMap<Pair<String, Locale>, java.time.format.DateTimeFormatter>()

    /** Formatter für ein Datums-Skeleton, z. B. `"EEEEdMMMM"` → „Montag, 5. Januar“ bzw. „Monday, January 5“. */
    fun date(skeleton: String): java.time.format.DateTimeFormatter {
        val locale = Locale.getDefault()
        return cache.getOrPut(skeleton to locale) {
            java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        }
    }

    /** Wie [date], aber mit Zeilenumbruch statt des ersten Trennzeichens („Montag⏎5. Januar“). */
    fun stackedDate(skeleton: String): java.time.format.DateTimeFormatter {
        val locale = Locale.getDefault()
        return cache.getOrPut(("stacked:" + skeleton) to locale) {
            val p = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton).replaceFirst(Regex(",?\\s+"), "\n")
            java.time.format.DateTimeFormatter.ofPattern(p, locale)
        }
    }

    /** Tag im Monat, im Deutschen mit Punkt („5.“). */
    fun dayOfMonth(day: Int): String = if (de.heimdash.AppLanguage.isGerman) "$day." else day.toString()
}
