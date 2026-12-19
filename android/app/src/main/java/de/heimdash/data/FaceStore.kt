package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import java.time.LocalDateTime

/**
 * Welche Faces es gibt und was sich an ihnen einstellen lässt. Die Reiter im Anpassen-Editor
 * (Stil, Farbe, Schrift, Widgets) erscheinen nur, wenn ein Face sie unterstützt.
 */
enum class FaceKind(
    val label: String,
    val lightBackground: Boolean = false,
    val styles: List<String> = emptyList(),
    val colors: Boolean = false,
    val fonts: Boolean = false,
    val widgets: Boolean = false,
    val devices: Boolean = false,
    val cameras: Boolean = false,
    val background: Boolean = false,
) {
    Home("Home", devices = true, cameras = true),
    HomeModular("Home Modular", styles = listOf("Thermostat groß", "4×3", "5×3", "Breite Kacheln", "Mit Infospalte"), colors = true, widgets = true, background = true),
    Widgets("Widgets", colors = true, widgets = true),
    Digital("Digital", colors = true, fonts = true),
    Stacked("Gestapelt", colors = true, fonts = true),
    Analog("Analog", styles = listOf("Ziffern", "Striche", "Minimal"), colors = true),
    Sculpted("Relief", lightBackground = true, colors = true),
    Weather("Wetter"),
    WorldClock("Weltuhr"),
    Music("Musik"),
    Photos("Fotos", styles = listOf("Tiefe", "Rahmen"), colors = true, fonts = true),
    Calendar("Kalender", lightBackground = true),
    Cameras("Kameras"),
    Car("Auto"),
    ;

    val customizable get() = styles.isNotEmpty() || colors || fonts || widgets || devices || cameras || background
}

/** Farbe eines Faces: [base] ist die Fläche oder bei Digitaluhren die Ziffernfarbe, [ink] die Schrift darauf. */
data class FaceColor(val name: String, val base: Color, val ink: Color) {
    val isLight get() = base.red * 0.3f + base.green * 0.59f + base.blue * 0.11f > 0.5f
}

val FaceColors = listOf(
    FaceColor("Gelb", Color(0xFFF4D35E), Color(0xFF2E2508)),
    FaceColor("Pfirsich", Color(0xFFF5A07A), Color(0xFF3A1A0C)),
    FaceColor("Pink", Color(0xFFF07CC0), Color(0xFF3A0C28)),
    FaceColor("Lavendel", Color(0xFFB9B0F2), Color(0xFF1E1A45)),
    FaceColor("Himmel", Color(0xFF5CC3F0), Color(0xFF0B2533)),
    FaceColor("Mint", Color(0xFF7FD9A8), Color(0xFF0E2E1E)),
    FaceColor("Grün", Color(0xFF3E9B66), Color(0xFF10261A)),
    FaceColor("Sand", Color(0xFFE2C6A0), Color(0xFF3A2A16)),
    FaceColor("Rosé", Color(0xFFE0BCB9), Color(0xFF4A2B2A)),
    FaceColor("Graphit", Color(0xFF2A2F38), Color(0xFFF2F2F4)),
)

/** Die ursprüngliche Farbe des Faces. */
const val ColorOriginal = -1

/** Farbe wandert mit der Tageszeit: morgens warm, mittags hell, abends violett, nachts gedämpft. */
const val ColorAuto = -2

/** Farbe nach Uhrzeit für [ColorAuto]. */
fun autoColor(now: LocalDateTime): FaceColor = FaceColors[
    when (now.hour) {
        in 5..7 -> 1
        in 8..10 -> 0
        in 11..14 -> 4
        in 15..17 -> 5
        in 18..20 -> 3
        in 21..22 -> 2
        else -> 9
    },
]

/** Index aus der Konfiguration in eine Farbe; null heißt Originalfarbe des Faces. */
fun resolveFaceColor(index: Int, now: LocalDateTime): FaceColor? = when (index) {
    ColorAuto -> autoColor(now)
    in FaceColors.indices -> FaceColors[index]
    else -> null
}

enum class FaceFont(val label: String) { Standard("Standard"), Light("Leicht"), Heavy("Kräftig"), Serif("Serif"), Mono("Mono") }

/** Bausteine für das Widgets-Face und den Startbildschirm. */
enum class WidgetKind(val label: String) {
    Date("Datum"),
    Clock("Uhr"),
    Music("Musik"),
    Weather("Wetter"),
    Events("Termine"),
    Home("Zuhause"),
    Timer("Timer"),
    WorldClock("Weltuhr"),
    Pickup("Abholung"),
    Parcels("Pakete"),
}

/** Plätze im Widgets-Face (3×2). */
const val WidgetSlots = 6

/** Oben Datum und Uhr, unten Musik und Wetter; die beiden mittleren Plätze bleiben frei. */
val DefaultWidgets: List<WidgetKind?> = listOf(WidgetKind.Date, null, WidgetKind.Clock, WidgetKind.Music, null, WidgetKind.Weather)

/**
 * Feste Kacheln des Home-Faces, die sich im Anpassen-Editor aus- und einblenden lassen. [optIn]-Kacheln kamen später
 * dazu und sind erst sichtbar, wenn man sie hinzufügt, damit bestehende Faces nicht plötzlich anders aussehen.
 */
enum class FaceTile(val label: String, val optIn: Boolean = false) {
    Header("Kopfzeile"),
    Clock("Uhr"),
    Weather("Wetter"),
    Date("Datum"),
    Thermostat("Thermostat"),
    Calendar("Kalender", optIn = true),
    Parcels("Pakete", optIn = true),
    Car("Auto", optIn = true),
    Fuel("Spritpreise", optIn = true),
}

/** Was die Kalenderkachel zeigt, solange keine Person per Gesicht erkannt ist. */
enum class CalendarPrivacy(val label: String) {
    /** Schloss und „Gesicht zeigen“, keine Angaben zu Terminen. */
    Locked("Nur Schloss"),

    /** Nur die Zahl der heutigen Termine, ohne Titel und Uhrzeiten. */
    Count("Anzahl heute"),
}

data class FaceConfig(
    val id: Long,
    val kind: FaceKind,
    val style: Int = 0,
    val color: Int = ColorOriginal,
    val font: FaceFont = FaceFont.Standard,
    val widgets: List<WidgetKind?> = DefaultWidgets,
    /** Eigene Geräteauswahl des Home-Faces statt der automatischen Raum-Hauptschalter, siehe [faceLayout]. */
    val customDevices: Boolean = false,
    /**
     * Einträge der eigenen Auswahl in Anzeigereihenfolge: Entitäten und Raum-Hauptschalter ([roomEntry]).
     * Bleibt beim Wechsel auf „Automatisch“ erhalten; leer heißt bei eigener Auswahl wirklich leer.
     */
    val devices: List<String> = emptyList(),
    /** Kamera-Entitäten auf dem Face; null heißt automatisch (die erste Kamera), leer heißt keine. */
    val cameras: List<String>? = null,
    /** Ausgeblendete feste Kacheln; ihre Plätze bekommen Geräte und Räume. Für [FaceTile.optIn] zählt [shownTiles]. */
    val hiddenTiles: Set<FaceTile> = emptySet(),
    /** Hinzugefügte [FaceTile.optIn]-Kacheln, etwa der Kalender. */
    val shownTiles: Set<FaceTile> = emptySet(),
    /** Kalenderkachel ohne erkannte Person: nur Schloss oder die Zahl der heutigen Termine. */
    val calendarPrivacy: CalendarPrivacy = CalendarPrivacy.Locked,
    /**
     * Frei angeordnete Kacheln (Reiter „Anordnen“), nur bei eigener Auswahl. Null heißt die automatische Anordnung;
     * die erste Bearbeitung übernimmt sie als Startpunkt.
     */
    val arrangement: List<GridSlot>? = null,
    /** Belegung der Plätze von „Home Modular“ ([ModularSlots] Einträge, null = leer); null heißt automatisch. */
    val tiles: List<String?>? = null,
    /** Hintergrund hinter dem Raster von „Home Modular“. */
    val background: ModularBackground = ModularBackground.Wallpaper,
    /** Reihen des Home-Faces: 3 (große Kacheln) oder 4 (kompakt, mehr Platz); die Spalten folgen der Breite. */
    val gridRows: Int = FaceRows,
    /** Raum-Kacheln zeigen das Bild einer Kamera im selben Bereich als Hintergrund. */
    val roomCameras: Boolean = true,
)

/** Wählbare Reihen des Home-Faces, siehe [FaceConfig.gridRows]. */
val FaceGridRows = listOf(3, 4)

/** Ob die feste Kachel [tile] auf dem Home-Face steht. */
fun FaceConfig.shows(tile: FaceTile): Boolean = if (tile.optIn) tile in shownTiles else tile !in hiddenTiles

/** Blendet die feste Kachel [tile] ein oder aus, je nach Art über [FaceConfig.shownTiles] oder [FaceConfig.hiddenTiles]. */
fun FaceConfig.withTile(tile: FaceTile, show: Boolean): FaceConfig = when {
    tile.optIn -> copy(shownTiles = if (show) shownTiles + tile else shownTiles - tile)
    else -> copy(hiddenTiles = if (show) hiddenTiles - tile else hiddenTiles + tile)
}

/** Alle festen Kacheln, die gerade nicht auf dem Face stehen. */
val FaceConfig.absentTiles: Set<FaceTile> get() = FaceTile.entries.filterNot { shows(it) }.toSet()

// ---------------------------------------------------------------- Kameras im Face

/** Mehr Kamerakacheln passen nicht sinnvoll ins Home-Face. */
const val MaxFaceCameras = 4

/**
 * Kameras werden als benanntes Zusatzfeld „cameras=a,b“ hinter den festen Feldern gespeichert,
 * damit weitere Zusatzfelder ohne feste Position dazukommen können. Fehlt es, gilt automatisch.
 */
internal fun encodeFaceCameras(cameras: List<String>?): String? = cameras?.let { "cameras=" + it.joinToString(",") }

internal fun decodeFaceCameras(fields: List<String>): List<String>? =
    fields.firstOrNull { it.startsWith("cameras=") }?.removePrefix("cameras=")?.split(",")?.filter { it.isNotBlank() }?.take(MaxFaceCameras)

// ---------------------------------------------------------------- Geräte und feste Kacheln im Face

/**
 * Geräte als benannte Zusatzfelder: „devices=a,b“ für die Liste und „custom=1“ für die eigene Auswahl.
 * Früher stand die Liste ohne Namen an sechster Stelle, und eine leere Liste hieß automatisch.
 */
private data class FaceDeviceFields(val custom: Boolean, val devices: List<String>)

private fun encodeFaceDevices(f: FaceConfig): List<String> = listOfNotNull(
    f.devices.takeIf { it.isNotEmpty() }?.let { "devices=" + it.joinToString(",") },
    "custom=1".takeIf { f.customDevices },
)

private fun decodeFaceDevices(fields: List<String>): FaceDeviceFields {
    fun list(raw: String?) = raw?.split(",")?.filter { it.isNotBlank() }.orEmpty()
    val named = fields.firstOrNull { it.startsWith("devices=") }?.removePrefix("devices=")
    val legacy = fields.firstOrNull()?.takeUnless { '=' in it }
    val custom = "custom=1" in fields
    return when {
        named != null || custom -> FaceDeviceFields(custom, list(named))
        else -> list(legacy).let { FaceDeviceFields(custom = it.isNotEmpty(), devices = it) }
    }
}

private fun encodeHiddenTiles(hidden: Set<FaceTile>): String? =
    hidden.takeIf { it.isNotEmpty() }?.let { set -> "hide=" + FaceTile.entries.filter { it in set }.joinToString(",") { it.name } }

private fun decodeHiddenTiles(fields: List<String>): Set<FaceTile> = decodeTileSet(fields, "hide=")

private fun encodeShownTiles(shown: Set<FaceTile>): String? =
    shown.filter { it.optIn }.takeIf { it.isNotEmpty() }?.let { set -> "show=" + FaceTile.entries.filter { it in set }.joinToString(",") { it.name } }

private fun decodeShownTiles(fields: List<String>): Set<FaceTile> = decodeTileSet(fields, "show=").filterTo(HashSet()) { it.optIn }

private fun decodeTileSet(fields: List<String>, prefix: String): Set<FaceTile> =
    fields.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)?.split(",")
        ?.mapNotNull { n -> FaceTile.entries.firstOrNull { it.name == n } }?.toSet().orEmpty()

private fun encodeCalendarPrivacy(p: CalendarPrivacy): String? = p.takeIf { it != CalendarPrivacy.Locked }?.let { "calpriv=" + it.name }

private fun encodeRoomCameras(on: Boolean): String? = if (on) null else "roomcam=0"

private fun decodeRoomCameras(fields: List<String>): Boolean = fields.none { it == "roomcam=0" }

private fun encodeGridRows(rows: Int): String? = rows.takeIf { it != FaceRows }?.let { "rows=$it" }

private fun decodeGridRows(fields: List<String>): Int =
    fields.firstOrNull { it.startsWith("rows=") }?.removePrefix("rows=")?.toIntOrNull()?.takeIf { it in FaceGridRows } ?: FaceRows

private fun decodeCalendarPrivacy(fields: List<String>): CalendarPrivacy =
    fields.firstOrNull { it.startsWith("calpriv=") }?.removePrefix("calpriv=")
        ?.let { n -> CalendarPrivacy.entries.firstOrNull { it.name == n } } ?: CalendarPrivacy.Locked

/** Reihenfolge und Einstellungen der Faces, gespeichert in den SharedPreferences. */
class FaceStore(context: Context) {
    private val prefs = context.getSharedPreferences("faces", Context.MODE_PRIVATE)
    private var nextId = 1L

    val faces = mutableStateListOf<FaceConfig>().apply { addAll(load() ?: FaceKind.entries.map(::create)) }

    fun create(kind: FaceKind) = FaceConfig(nextId++, kind)

    fun add(kind: FaceKind, at: Int): Int {
        val index = at.coerceIn(0, faces.size)
        faces.add(index, create(kind))
        save()
        return index
    }

    fun remove(id: Long) {
        if (faces.size <= 1) return
        faces.removeAll { it.id == id }
        save()
    }

    fun update(config: FaceConfig) {
        val i = faces.indexOfFirst { it.id == config.id }
        if (i >= 0) faces[i] = config
        save()
    }

    private fun save() {
        prefs.edit().putString("list", encodeFaces(faces)).apply()
    }

    private fun load(): List<FaceConfig>? = prefs.getString("list", null)?.let { decodeFaces(it) { nextId++ } }
}

/**
 * Faces als Text für die SharedPreferences: Faces durch „;“ getrennt, Felder durch „|“, Listen durch „,“.
 * Hinter den fünf festen Feldern folgen benannte Zusatzfelder („name=…“) in beliebiger Reihenfolge,
 * damit ältere Einträge lesbar bleiben.
 */
internal fun encodeFaces(faces: List<FaceConfig>): String = faces.joinToString(";") { f ->
    listOfNotNull(
        f.kind.name, f.style, f.color, f.font.name,
        f.widgets.joinToString(",") { it?.name ?: "-" },
    ).plus(encodeFaceDevices(f)).plus(listOfNotNull(encodeFaceCameras(f.cameras), encodeHiddenTiles(f.hiddenTiles), encodeShownTiles(f.shownTiles), encodeCalendarPrivacy(f.calendarPrivacy), encodeFaceGrid(f.arrangement), encodeModularTiles(f.tiles), encodeModularBackground(f.background), encodeGridRows(f.gridRows), encodeRoomCameras(f.roomCameras))).joinToString("|")
}

/** Gegenstück zu [encodeFaces]; [newId] vergibt die Laufzeit-IDs. Null, wenn nichts Brauchbares darin steht. */
internal fun decodeFaces(raw: String, newId: () -> Long): List<FaceConfig>? = raw.split(";").mapNotNull { entry ->
    val p = entry.split("|")
    val kind = FaceKind.entries.firstOrNull { it.name == p.getOrNull(0) } ?: return@mapNotNull null
    val extra = p.drop(5)
    val devices = decodeFaceDevices(extra)
    FaceConfig(
        id = newId(),
        kind = kind,
        style = p.getOrNull(1)?.toIntOrNull() ?: 0,
        color = p.getOrNull(2)?.toIntOrNull() ?: ColorOriginal,
        font = FaceFont.entries.firstOrNull { it.name == p.getOrNull(3) } ?: FaceFont.Standard,
        widgets = p.getOrNull(4)?.split(",")?.map { w -> WidgetKind.entries.firstOrNull { it.name == w } }?.let { list ->
            when (list.size) {
                WidgetSlots -> list
                // Früher vier Plätze im 2×2-Raster: die Mitte bleibt frei
                4 -> listOf(list[0], null, list[1], list[2], null, list[3])
                else -> null
            }
        } ?: DefaultWidgets,
        customDevices = devices.custom,
        devices = devices.devices,
        cameras = decodeFaceCameras(extra),
        hiddenTiles = decodeHiddenTiles(extra),
        shownTiles = decodeShownTiles(extra),
        calendarPrivacy = decodeCalendarPrivacy(extra),
        arrangement = decodeFaceGrid(extra),
        tiles = decodeModularTiles(extra),
        background = decodeModularBackground(extra),
        gridRows = decodeGridRows(extra),
        roomCameras = decodeRoomCameras(extra),
    )
}.takeIf { it.isNotEmpty() }
