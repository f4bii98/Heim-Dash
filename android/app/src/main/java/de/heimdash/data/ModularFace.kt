package de.heimdash.data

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
    const val CameraPrefix = "@cam:"

    fun camera(id: String) = CameraPrefix + id
}

/** Ein Platz im Raster, in Rastereinheiten (Spalte, Zeile, Breite, Höhe). */
data class ModularCell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1) {
    val big get() = w > 1 || h > 1
}

/** Layouts des Reiters Stil, in der Reihenfolge von [FaceKind.HomeModular]s `styles`. */
enum class ModularLayout(val units: Int, val cells: List<ModularCell>) {
    /** Neun gleich große Kacheln. */
    Grid3(3, List(9) { ModularCell(it % 3, it / 3) }),

    /** Links oben eine große Kachel (2×2, meist das Thermostat), rechts zwei kleine, unten drei. */
    Mixed(3, listOf(ModularCell(0, 0, 2, 2), ModularCell(2, 0), ModularCell(2, 1), ModularCell(0, 2), ModularCell(1, 2), ModularCell(2, 2))),

    /** Vier große Kacheln. */
    Grid2(2, List(4) { ModularCell(it % 2, it / 2) }),
    ;

    companion object {
        fun of(style: Int): ModularLayout = entries.getOrElse(style) { Grid3 }
    }
}

/** So viele Plätze speichert das Face; Layouts mit weniger Plätzen nutzen die ersten. */
const val ModularSlots = 9

/**
 * Kachelfarbe: [fill] ist die Fläche, [ink] die Schrift, [secondary] der Untertitel. [glass] heißt Milchglas über dem
 * Hintergrund statt einer deckenden Fläche (Standard, kostet pro Frame keinen Blur).
 */
data class ModularTint(val name: String, val fill: Color, val ink: Color, val secondary: Color, val glass: Boolean = false) {
    val isLight get() = !glass && fill.red * 0.3f + fill.green * 0.59f + fill.blue * 0.11f > 0.5f
}

/** Dunkles Glas, die Standardfarbe ([ColorOriginal]). */
val ModularGlass = ModularTint("Dunkles Glas", Color(0x1FFFFFFF), Color.White, Color(0xB3FFFFFF), glass = true)

/** Die Farbpunkte rechts im Reiter Farbe; Index wie [FaceConfig.color]. */
val ModularTints = listOf(
    ModularTint("Hell", Color(0xFFE9E9EB), Color(0xFF1C1C1E), Color(0xFF6E6E73)),
    ModularTint("Grau", Color(0xFF8E8E93), Color.White, Color(0xD9FFFFFF)),
    ModularTint("Rosé", Color(0xFFD9BDB8), Color(0xFF3B2523), Color(0xFF7A5D59)),
    ModularTint("Sand", Color(0xFFE3D5BF), Color(0xFF3A2E1C), Color(0xFF7D6C52)),
    ModularTint("Salbei", Color(0xFFC3D0C0), Color(0xFF1F2B1E), Color(0xFF5B6B58)),
    ModularTint("Nacht", Color(0xFF1C1C1F), Color.White, Color(0xA6FFFFFF)),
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
enum class ModularBackground(val label: String) { Wallpaper("Hintergrundbild"), Dimmed("Abgedunkelt"), Black("Schwarz") }

/**
 * Belegung ohne eigene Auswahl: vorne das Thermostat (passt in die große Kachel des gemischten Layouts), dann das
 * Home-Symbol, Lichter, Schlösser und andere Geräte (Favoriten zuerst), Szenen zum Auffüllen und am Ende bis zu zwei
 * Kameras, wie in der untersten Reihe bei HomeView.
 */
fun defaultModularTiles(devices: List<Device>, scenes: List<Scene>, cameraIds: List<String>, allowed: (String) -> Boolean): List<String?> {
    val usable = devices.filter { allowed(it.id) }
    val climate = usable.firstOrNull { it.kind == DeviceKind.Climate }
    val order = listOf(DeviceKind.Light, DeviceKind.Lock, DeviceKind.Blinds, DeviceKind.Plug, DeviceKind.Fan, DeviceKind.Tv, DeviceKind.Speaker, DeviceKind.Vacuum)
    val others = usable.filter { it != climate && it.kind != DeviceKind.Climate }
        .sortedWith(compareBy<Device>({ !it.favorite }, { order.indexOf(it.kind) }))
    val cams = cameraIds.take(2).map(ModularKeys::camera)
    val head = listOfNotNull(climate?.id, ModularKeys.Home)
    val fill = (others.map { it.id } + scenes.filter { allowed(it.id) }.map { it.id }).take(ModularSlots - head.size - cams.size)
    // Kameras immer auf die letzten Plätze, also in die unterste Reihe; leer bleibt, was davor nicht gefüllt ist.
    val front = head + fill
    return List(ModularSlots - cams.size) { front.getOrNull(it) } + cams
}

/** Belegung als „tiles=a,-,b“ (Minus für leere Plätze); fehlt das Feld, gilt [defaultModularTiles]. */
internal fun encodeModularTiles(tiles: List<String?>?): String? = tiles?.let { list -> "tiles=" + list.joinToString(",") { it ?: "-" } }

internal fun decodeModularTiles(fields: List<String>): List<String?>? =
    fields.firstOrNull { it.startsWith("tiles=") }?.removePrefix("tiles=")?.split(",")?.map { it.takeUnless { v -> v == "-" || v.isBlank() } }
        ?.let { list -> List(ModularSlots) { list.getOrNull(it) } }

internal fun encodeModularBackground(bg: ModularBackground): String? = bg.takeIf { it != ModularBackground.Wallpaper }?.let { "bg=" + it.name }

internal fun decodeModularBackground(fields: List<String>): ModularBackground =
    fields.firstOrNull { it.startsWith("bg=") }?.removePrefix("bg=")?.let { n -> ModularBackground.entries.firstOrNull { it.name == n } } ?: ModularBackground.Wallpaper

/** Rubriken in „Neues Face hinzufügen“, mit Überschrift und kurzer Beschreibung. */
enum class FaceCategory(val title: String, val description: String) {
    Home("Zuhause", "Geräte, Szenen und Kameras auf einen Blick und direkt vom Face aus schaltbar."),
    Clocks("Uhren", "Digital oder analog, in deiner Farbe und Schrift."),
    Photos("Fotos", "Zeige Menschen, Haustiere, Natur und gemeinsame Alben oder stelle eigene Fotos zusammen."),
    Info("Info", "Wetter, Termine, Musik und Widgets für den Tag."),
}

/** Bewusst ohne `else`: Eine neue Face-Art muss hier eine Rubrik bekommen, sonst kompiliert es nicht. */
val FaceKind.category: FaceCategory
    get() = when (this) {
        FaceKind.Home, FaceKind.HomeModular, FaceKind.Cameras -> FaceCategory.Home
        FaceKind.Digital, FaceKind.Stacked, FaceKind.Analog, FaceKind.Sculpted, FaceKind.WorldClock -> FaceCategory.Clocks
        FaceKind.Photos -> FaceCategory.Photos
        FaceKind.Weather, FaceKind.Calendar, FaceKind.Widgets, FaceKind.Music -> FaceCategory.Info
    }
