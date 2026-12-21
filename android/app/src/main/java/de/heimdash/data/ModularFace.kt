package de.heimdash.data

import de.heimdash.ui.AppText
import de.heimdash.R
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import java.time.LocalDateTime

/*
 * Face „Home Modular“ nach HomeView: ein quadratisches Kachelraster mit festen Plätzen. Jeder Platz zeigt ein Gerät,
 * eine Szene, eine Uhr, das Home-Symbol oder ein Kamerabild. Welche Plätze es gibt, bestimmt das Layout (Reiter Stil),
 * was darauf liegt, der Reiter Widgets, die Kachelfarbe der Reiter Farbe.
 */

/** Besondere Kacheln, die kein Gerät und keine Szene sind. Kameras als [camera]. */
object ModularKeys {
    const val ClockNumbers = "@clock1"
    const val ClockTicks = "@clock2"
    const val Home = "@home"
    const val Plex = "@plex"
    const val CameraPrefix = "@cam:"

    fun camera(id: String) = CameraPrefix + id
}

/** Ein Platz im Raster, in Rastereinheiten (Spalte, Zeile, Breite, Höhe). */
data class ModularCell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1) {
    /** 2×2: große Kachel (Thermostat mit ↓ ↑). */
    val big get() = w > 1 && h > 1

    /** 2×1: breite Kachel, Symbol links und Text daneben. */
    val wide get() = w > h
}

private fun row(y: Int, from: Int, count: Int) = List(count) { ModularCell(from + it, y) }

/**
 * Layouts des Reiters Stil, in der Reihenfolge von [FaceKind.HomeModular]s `styles`. Anders als bei HomeView (Quadrat)
 * sind sie fürs Querformat des Tablets gebaut: drei Reihen, vier oder fünf Spalten. [info] ist eine feste Spalte mit
 * Uhr, Datum und Wetter, die kein Platz ist.
 */
enum class ModularLayout(val columns: Int, val rows: Int, val cells: List<ModularCell>, val info: ModularCell? = null) {
    /** Links ein großes Thermostat (2×2) mit drei Spalten daneben, unten eine breite und drei kleine Kacheln. */
    Thermostat(5, 3, listOf(ModularCell(0, 0, 2, 2)) + row(0, 2, 3) + row(1, 2, 3) + listOf(ModularCell(0, 2, 2, 1)) + row(2, 2, 3)),

    /** Zwölf gleich große Kacheln. */
    Grid4(4, 3, List(12) { ModularCell(it % 4, it / 4) }),

    /** Fünfzehn kleinere Kacheln für viele Geräte. */
    Grid5(5, 3, List(15) { ModularCell(it % 5, it / 5) }),

    /** Oben und unten breite Kacheln (gut für Kameras und Szenen), in der Mitte vier kleine. */
    Wide(4, 3, listOf(ModularCell(0, 0, 2, 1), ModularCell(2, 0, 2, 1)) + row(1, 0, 4) + listOf(ModularCell(0, 2, 2, 1), ModularCell(2, 2, 2, 1))),

    /** Links eine Infospalte (Uhr, Datum, Wetter), daneben zwölf Kacheln. */
    Info(5, 3, List(12) { ModularCell(1 + it % 4, it / 4) }, info = ModularCell(0, 0, 1, 3)),
    ;

    companion object {
        fun of(style: Int): ModularLayout = entries.getOrElse(style) { Thermostat }
    }
}

/** So viele Plätze speichert das Face (das größte Layout); Layouts mit weniger Plätzen nutzen die ersten. */
val ModularSlots = ModularLayout.entries.maxOf { it.cells.size }

/**
 * Kachelfarbe: [fill] ist die Fläche, [ink] die Schrift, [secondary] der Untertitel. [glass] heißt Milchglas über dem
 * Hintergrund statt einer deckenden Fläche (Standard, kostet pro Frame keinen Blur).
 */
data class ModularTint(@StringRes val nameRes: Int, val fill: Color, val ink: Color, val secondary: Color, val glass: Boolean = false) {
    val name: String get() = AppText.get(nameRes)
    val isLight get() = !glass && fill.red * 0.3f + fill.green * 0.59f + fill.blue * 0.11f > 0.5f
}

/** Dunkles Glas, die Standardfarbe ([ColorOriginal]). */
val ModularGlass = ModularTint(R.string.fdata_tint_dunkles_glas, Color(0x1FFFFFFF), Color.White, Color(0xB3FFFFFF), glass = true)

/** Die Farbpunkte rechts im Reiter Farbe; Index wie [FaceConfig.color]. */
val ModularTints = listOf(
    ModularTint(R.string.fdata_tint_hell, Color(0xFFE9E9EB), Color(0xFF1C1C1E), Color(0xFF6E6E73)),
    ModularTint(R.string.fdata_tint_grau, Color(0xFF8E8E93), Color.White, Color(0xD9FFFFFF)),
    ModularTint(R.string.fdata_tint_rose, Color(0xFFD9BDB8), Color(0xFF3B2523), Color(0xFF7A5D59)),
    ModularTint(R.string.fdata_tint_sand, Color(0xFFE3D5BF), Color(0xFF3A2E1C), Color(0xFF7D6C52)),
    ModularTint(R.string.fdata_tint_salbei, Color(0xFFC3D0C0), Color(0xFF1F2B1E), Color(0xFF5B6B58)),
    ModularTint(R.string.fdata_tint_nacht, Color(0xFF1C1C1F), Color.White, Color(0xA6FFFFFF)),
)

/** „Automatisch“: tagsüber hell, abends warm, nachts dunkles Glas, damit das Face im dunklen Raum nicht blendet. */
fun autoModularTint(now: LocalDateTime): ModularTint = when (now.hour) {
    in 7..17 -> ModularTints[0]
    in 18..20 -> ModularTints[2]
    else -> ModularGlass
}

fun resolveModularTint(index: Int, now: LocalDateTime): ModularTint = when (index) {
    ColorAuto -> autoModularTint(now)
    in ModularTints.indices -> ModularTints[index]
    else -> ModularGlass
}

/** Hintergrund hinter dem Raster (Reiter Hintergrund). */
enum class ModularBackground(@StringRes val labelRes: Int) { Wallpaper(R.string.fdata_bg_hintergrundbild), Dimmed(R.string.fdata_bg_abgedunkelt), Black(R.string.fdata_bg_schwarz);
    val label: String get() = AppText.get(labelRes)
}

/**
 * Belegung ohne eigene Auswahl: vorne das Thermostat (passt in die große Kachel des gemischten Layouts), dann das
 * Home-Symbol, Lichter, Schlösser und andere Geräte (Favoriten zuerst), Szenen zum Auffüllen und auf den letzten Plätzen
 * des [layout] bis zu zwei Kameras, wie in der untersten Reihe bei HomeView.
 */
fun defaultModularTiles(
    devices: List<Device>,
    scenes: List<Scene>,
    cameraIds: List<String>,
    allowed: (String) -> Boolean,
    layout: ModularLayout = ModularLayout.Thermostat,
): List<String?> {
    val slots = layout.cells.size
    val usable = devices.filter { allowed(it.id) }
    val climate = usable.firstOrNull { it.kind == DeviceKind.Climate }
    val order = listOf(DeviceKind.Light, DeviceKind.Lock, DeviceKind.Blinds, DeviceKind.Plug, DeviceKind.Fan, DeviceKind.Tv, DeviceKind.Speaker, DeviceKind.Vacuum)
    val others = usable.filter { it != climate && it.kind != DeviceKind.Climate }
        .sortedWith(compareBy<Device>({ !it.favorite }, { order.indexOf(it.kind) }))
    val cams = cameraIds.take(2).map(ModularKeys::camera)
    val head = listOfNotNull(climate?.id, ModularKeys.Home)
    val fill = (others.map { it.id } + scenes.filter { allowed(it.id) }.map { it.id }).take(slots - head.size - cams.size)
    // Kameras auf die letzten Plätze des Layouts, also in die unterste Reihe; leer bleibt, was davor nicht gefüllt ist.
    val front = head + fill
    val tiles = List(slots - cams.size) { front.getOrNull(it) } + cams
    return List(ModularSlots) { tiles.getOrNull(it) }
}

/** Belegung als „tiles=a,-,b“ (Minus für leere Plätze); fehlt das Feld, gilt [defaultModularTiles]. Kürzere Listen werden aufgefüllt. */
internal fun encodeModularTiles(tiles: List<String?>?): String? = tiles?.let { list -> "tiles=" + list.joinToString(",") { it ?: "-" } }

internal fun decodeModularTiles(fields: List<String>): List<String?>? =
    fields.firstOrNull { it.startsWith("tiles=") }?.removePrefix("tiles=")?.split(",")?.map { it.takeUnless { v -> v == "-" || v.isBlank() } }
        ?.let { list -> List(ModularSlots) { list.getOrNull(it) } }

internal fun encodeModularBackground(bg: ModularBackground): String? = bg.takeIf { it != ModularBackground.Wallpaper }?.let { "bg=" + it.name }

internal fun decodeModularBackground(fields: List<String>): ModularBackground =
    fields.firstOrNull { it.startsWith("bg=") }?.removePrefix("bg=")?.let { n -> ModularBackground.entries.firstOrNull { it.name == n } } ?: ModularBackground.Wallpaper

/** Rubriken in „Neues Face hinzufügen“, mit Überschrift und kurzer Beschreibung. */
enum class FaceCategory(@StringRes val titleRes: Int, @StringRes val descriptionRes: Int) {
    Home(R.string.fdata_cat_home_title, R.string.fdata_cat_home_desc),
    Clocks(R.string.fdata_cat_clocks_title, R.string.fdata_cat_clocks_desc),
    Photos(R.string.fdata_cat_photos_title, R.string.fdata_cat_photos_desc),
    Info(R.string.fdata_cat_info_title, R.string.fdata_cat_info_desc),
    ;
    val title: String get() = AppText.get(titleRes)
    val description: String get() = AppText.get(descriptionRes)
}

/** Bewusst ohne `else`: Eine neue Face-Art muss hier eine Rubrik bekommen, sonst kompiliert es nicht. */
val FaceKind.category: FaceCategory
    get() = when (this) {
        FaceKind.Home, FaceKind.HomeModular, FaceKind.Cameras, FaceKind.Car -> FaceCategory.Home
        FaceKind.Server -> FaceCategory.Info
        FaceKind.Digital, FaceKind.Stacked, FaceKind.Analog, FaceKind.Sculpted, FaceKind.WorldClock -> FaceCategory.Clocks
        FaceKind.Photos -> FaceCategory.Photos
        FaceKind.Weather, FaceKind.Calendar, FaceKind.Widgets, FaceKind.Music -> FaceCategory.Info
    }
