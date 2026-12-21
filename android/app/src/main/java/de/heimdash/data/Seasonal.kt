package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** Wann ein Anlass zu sehen ist: nie, in seinem Zeitraum oder immer. */
enum class OccasionMode { Off, Season, Always }

/**
 * Jahreszeiten und Anlässe mit eigener Dekoration, jeder mit Zeitraum und eigenem Schalter in den Einstellungen.
 * Bisher nur Weihnachten; weitere (Halloween, Frühling …) kommen hier als neuer Eintrag dazu, mit [inSeason] und
 * einem eigenen Abschnitt in den Einstellungen. [key] ist der Name in den gespeicherten Einstellungen.
 */
enum class SeasonalOccasion(@StringRes val labelRes: Int, @StringRes val seasonLabelRes: Int, val key: String) {
    Christmas(R.string.seas_christmas, R.string.seas_christmas_range, "christmas");

    val label: String get() = tr(labelRes)
    val seasonLabel: String get() = tr(seasonLabelRes)

    fun inSeason(date: LocalDate): Boolean = when (this) {
        Christmas -> isChristmasSeason(date)
    }

    fun modeLabel(mode: OccasionMode): String = when (mode) {
        OccasionMode.Off -> tr(R.string.alm_off)
        OccasionMode.Season -> seasonLabel
        OccasionMode.Always -> tr(R.string.launcher_always)
    }
}

/**
 * Saisonale Dekoration auf Sperrbildschirm und Faces.
 * - [enabled]: Hauptschalter für alle saisonalen Effekte
 * - [modes]: je Anlass, wann er zu sehen ist (fehlt einer, gilt sein Zeitraum)
 *
 * Weihnachten:
 * - [snow]: Schneefall in drei Tiefen, mit Schneewehe am unteren Rand
 * - [snowOnTiles]: Schnee bleibt auf den Kacheln der Faces liegen und rutscht beim Wischen oder Antippen herunter
 * - [visitors]: ab und zu kommt Besuch vorbei (Schlitten, Weihnachtsmann, Schneemann, Geschenk, Sternschnuppe …)
 * - [lights]: Lichterkette oben am Sperrbildschirm
 * - [advent]: vier Adventskerzen auf dem Sperrbildschirm, an jedem Adventssonntag brennt eine mehr
 */
data class SeasonalSettings(
    val enabled: Boolean = true,
    val modes: Map<SeasonalOccasion, OccasionMode> = emptyMap(),
    val snow: Boolean = true,
    val snowOnTiles: Boolean = true,
    val visitors: Boolean = true,
    val lights: Boolean = true,
    val advent: Boolean = true,
) {
    fun mode(occasion: SeasonalOccasion): OccasionMode = modes[occasion] ?: OccasionMode.Season

    fun withMode(occasion: SeasonalOccasion, mode: OccasionMode) = copy(modes = modes + (occasion to mode))

    /** Ist die Dekoration für [occasion] heute zu sehen? */
    fun active(occasion: SeasonalOccasion, date: LocalDate): Boolean = enabled && when (mode(occasion)) {
        OccasionMode.Off -> false
        OccasionMode.Always -> true
        OccasionMode.Season -> occasion.inSeason(date)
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
 * Wie viele Adventskerzen brennen: ab dem ersten Advent eine, an jedem weiteren Adventssonntag eine mehr, ab
 * dem vierten Advent bis zum 6. Januar alle vier. Außerhalb der Weihnachtszeit keine (dann stehen keine da).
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
            enabled = p.getBoolean("enabled", d.enabled),
            modes = SeasonalOccasion.entries.associateWith { o ->
                p.getString(o.key, null)?.let { raw -> OccasionMode.entries.firstOrNull { it.name == raw } } ?: OccasionMode.Season
            },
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
            putBoolean("enabled", settings.enabled)
            for (o in SeasonalOccasion.entries) putString(o.key, settings.mode(o).name)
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
