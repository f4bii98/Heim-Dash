package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** Wann die Weihnachtsdekoration zu sehen ist. */
enum class ChristmasMode(val label: String) {
    Off("Aus"),
    Season("Advent bis 6. Januar"),
    Always("Immer"),
}

/**
 * Saisonale Dekoration auf Sperrbildschirm und Faces. Bisher nur Weihnachten.
 * - [snow]: Schneefall in drei Tiefen, mit Schneewehe am unteren Rand
 * - [snowOnTiles]: Schnee bleibt auf den Kacheln der Faces liegen und rutscht beim Wischen oder Antippen herunter
 * - [visitors]: ab und zu kommt Besuch vorbei (Schlitten, Weihnachtsmann, Schneemann, Geschenk, Sternschnuppe …)
 * - [lights]: Lichterkette oben am Sperrbildschirm
 * - [advent]: Adventskranz auf dem Sperrbildschirm, an jedem Adventssonntag brennt eine Kerze mehr
 */
data class SeasonalSettings(
    val christmas: ChristmasMode = ChristmasMode.Season,
    val snow: Boolean = true,
    val snowOnTiles: Boolean = true,
    val visitors: Boolean = true,
    val lights: Boolean = true,
    val advent: Boolean = true,
) {
    fun christmasActive(date: LocalDate): Boolean = when (christmas) {
        ChristmasMode.Off -> false
        ChristmasMode.Always -> true
        ChristmasMode.Season -> isChristmasSeason(date)
    }
}

/** Vom ersten Advent bis Heilige Drei Könige (6. Januar). */
fun isChristmasSeason(date: LocalDate): Boolean {
    if (date.month == Month.JANUARY) return date.dayOfMonth <= 6
    return !date.isBefore(firstAdvent(date.year))
}

/** Der vierte Advent ist der letzte Sonntag vor dem 25. Dezember; der erste liegt drei Wochen davor. */
fun firstAdvent(year: Int): LocalDate =
    LocalDate.of(year, Month.DECEMBER, 24).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).minusWeeks(3)

/**
 * Wie viele Kerzen am Adventskranz brennen: ab dem ersten Advent eine, an jedem weiteren Adventssonntag eine mehr, ab
 * dem vierten Advent bis zum 6. Januar alle vier. Außerhalb der Weihnachtszeit keine (dann gibt es keinen Kranz).
 */
fun adventCandles(date: LocalDate): Int {
    if (date.month == Month.JANUARY) return if (date.dayOfMonth <= 6) 4 else 0
    val first = firstAdvent(date.year)
    if (date.isBefore(first)) return 0
    return (1 + java.time.temporal.ChronoUnit.DAYS.between(first, date) / 7).toInt().coerceAtMost(4)
}

object Seasonal {
    private const val Prefs = "seasonal"

    var settings by mutableStateOf(SeasonalSettings())
        private set

    /** „Besuch jetzt vorführen“ gedrückt: Sobald die Weihnachtsebene zu sehen ist, kommt der nächste Besuch sofort. */
    private var demoPending = false

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        val d = SeasonalSettings()
        settings = SeasonalSettings(
            christmas = p.getString("christmas", null)?.let { raw -> ChristmasMode.entries.firstOrNull { it.name == raw } } ?: d.christmas,
            snow = p.getBoolean("snow", d.snow),
            snowOnTiles = p.getBoolean("snow_on_tiles", d.snowOnTiles),
            visitors = p.getBoolean("visitors", d.visitors),
            lights = p.getBoolean("lights", d.lights),
            advent = p.getBoolean("advent", d.advent),
        )
    }

    fun update(context: Context, settings: SeasonalSettings) {
        this.settings = settings
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit {
            putString("christmas", settings.christmas.name)
            putBoolean("snow", settings.snow)
            putBoolean("snow_on_tiles", settings.snowOnTiles)
            putBoolean("visitors", settings.visitors)
            putBoolean("lights", settings.lights)
            putBoolean("advent", settings.advent)
        }
    }

    fun demo() {
        demoPending = true
    }

    /** Holt eine offene Vorführung ab; danach ist sie erledigt. */
    fun takeDemo(): Boolean = demoPending.also { demoPending = false }
}
