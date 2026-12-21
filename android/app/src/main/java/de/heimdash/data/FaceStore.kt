package de.heimdash.data

import de.heimdash.ui.AppText
import de.heimdash.R
import androidx.annotation.StringRes
import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import java.time.LocalDateTime

/**
 * Welche Faces es gibt und was sich an ihnen einstellen lässt. Die Reiter im Anpassen-Editor
 * (Stil, Farbe, Schrift, Widgets) erscheinen nur, wenn ein Face sie unterstützt.
 */
enum class FaceKind(
    @StringRes val labelRes: Int,
    val lightBackground: Boolean = false,
    @StringRes val styleRes: List<Int> = emptyList(),
    val colors: Boolean = false,
    val fonts: Boolean = false,
    val widgets: Boolean = false,
    val devices: Boolean = false,
    val cameras: Boolean = false,
    val background: Boolean = false,
    val server: Boolean = false,
) {
    Home(R.string.fdata_home, devices = true, cameras = true),
    HomeModular(R.string.fdata_home_modular, styleRes = listOf(R.string.fdata_thermostat_gross, R.string.fdata_4x3, R.string.fdata_5x3, R.string.fdata_breite_kacheln, R.string.fdata_mit_infospalte), colors = true, widgets = true, background = true),
    Widgets(R.string.fdata_widgets, colors = true, widgets = true),
    Digital(R.string.fdata_digital, colors = true, fonts = true),
    Stacked(R.string.fdata_gestapelt, colors = true, fonts = true),
    Analog(R.string.fdata_analog, styleRes = listOf(R.string.fdata_ziffern, R.string.fdata_striche, R.string.fdata_minimal), colors = true),
    Sculpted(R.string.fdata_relief, lightBackground = true, colors = true),
    Weather(R.string.fdata_wetter),
    WorldClock(R.string.fdata_weltuhr),
    Music(R.string.fdata_musik),
    Photos(R.string.fdata_fotos, styleRes = listOf(R.string.fdata_tiefe, R.string.fdata_rahmen), colors = true, fonts = true),
    Calendar(R.string.fdata_kalender, lightBackground = true),
    Cameras(R.string.fdata_kameras),
    Car(R.string.fdata_auto),
    Server(R.string.fdata_server, server = true),
    ;

    val label: String get() = AppText.get(labelRes)
    val styles: List<String> get() = styleRes.map { AppText.get(it) }
    val customizable get() = styleRes.isNotEmpty() || colors || fonts || widgets || devices || cameras || background || server
}

/** Farbe eines Faces: [base] ist die Fläche oder bei Digitaluhren die Ziffernfarbe, [ink] die Schrift darauf. */
data class FaceColor(@StringRes val nameRes: Int, val base: Color, val ink: Color) {
    val name: String get() = AppText.get(nameRes)
    val isLight get() = base.red * 0.3f + base.green * 0.59f + base.blue * 0.11f > 0.5f
}

val FaceColors = listOf(
    FaceColor(R.string.fdata_gelb, Color(0xFFF4D35E), Color(0xFF2E2508)),
    FaceColor(R.string.fdata_pfirsich, Color(0xFFF5A07A), Color(0xFF3A1A0C)),
    FaceColor(R.string.fdata_pink, Color(0xFFF07CC0), Color(0xFF3A0C28)),
    FaceColor(R.string.fdata_lavendel, Color(0xFFB9B0F2), Color(0xFF1E1A45)),
    FaceColor(R.string.fdata_himmel, Color(0xFF5CC3F0), Color(0xFF0B2533)),
    FaceColor(R.string.fdata_mint, Color(0xFF7FD9A8), Color(0xFF0E2E1E)),
    FaceColor(R.string.fdata_gruen, Color(0xFF3E9B66), Color(0xFF10261A)),
    FaceColor(R.string.fdata_sand, Color(0xFFE2C6A0), Color(0xFF3A2A16)),
    FaceColor(R.string.fdata_rose, Color(0xFFE0BCB9), Color(0xFF4A2B2A)),
    FaceColor(R.string.fdata_graphit, Color(0xFF2A2F38), Color(0xFFF2F2F4)),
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

enum class FaceFont(@StringRes val labelRes: Int) { Standard(R.string.fdata_standard), Light(R.string.fdata_leicht), Heavy(R.string.fdata_kraeftig), Serif(R.string.fdata_serif), Mono(R.string.fdata_mono);
    val label: String get() = AppText.get(labelRes)
}

/** Bausteine für das Widgets-Face und den Startbildschirm. */
enum class WidgetKind(@StringRes val labelRes: Int) {
    Date(R.string.fdata_datum),
    Clock(R.string.fdata_uhr),
    Music(R.string.fdata_musik),
    Weather(R.string.fdata_wetter),
    Events(R.string.fdata_termine),
    Home(R.string.fdata_zuhause),
    Timer(R.string.fdata_timer),
    WorldClock(R.string.fdata_weltuhr),
    Pickup(R.string.fdata_abholung),
    Parcels(R.string.fdata_pakete),
    Plex(R.string.fdata_plex),
    ;
    val label: String get() = AppText.get(labelRes)
}

/** Plätze im Widgets-Face (3×2). */
const val WidgetSlots = 6

/** Oben Datum und Uhr, unten Musik und Wetter; die beiden mittleren Plätze bleiben frei. */
val DefaultWidgets: List<WidgetKind?> = listOf(WidgetKind.Date, null, WidgetKind.Clock, WidgetKind.Music, null, WidgetKind.Weather)

/**
 * Feste Kacheln des Home-Faces, die sich im Anpassen-Editor aus- und einblenden lassen. [optIn]-Kacheln kamen später
 * dazu und sind erst sichtbar, wenn man sie hinzufügt, damit bestehende Faces nicht plötzlich anders aussehen.
 */
enum class FaceTile(@StringRes val labelRes: Int, val optIn: Boolean = false) {
    Header(R.string.fdata_kopfzeile),
    Clock(R.string.fdata_uhr),
    Weather(R.string.fdata_wetter),
    Date(R.string.fdata_datum),
    Thermostat(R.string.fdata_thermostat),
    Calendar(R.string.fdata_kalender, optIn = true),
    Parcels(R.string.fdata_pakete, optIn = true),
    Car(R.string.fdata_auto, optIn = true),
    Fuel(R.string.fdata_spritpreise, optIn = true),
    ;
    val label: String get() = AppText.get(labelRes)
}

/** Was die Kalenderkachel zeigt, solange keine Person per Gesicht erkannt ist. */
enum class CalendarPrivacy(@StringRes val labelRes: Int) {
    /** Schloss und „Gesicht zeigen“, keine Angaben zu Terminen. */
    Locked(R.string.fdata_nur_schloss),

    /** Nur die Zahl der heutigen Termine, ohne Titel und Uhrzeiten. */
    Count(R.string.fdata_anzahl_heute),
    ;
    val label: String get() = AppText.get(labelRes)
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
    /** Adresse des Servers für das Server-Face: „host“, „host:port“ oder URL; leer heißt noch nicht eingerichtet. */
    val serverAddress: String = "",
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

/** Trennzeichen des Formats dürfen nicht in der Adresse stehen. */
private fun encodeServerAddress(a: String): String? = a.filterNot { it in ";|,\n" }.trim().takeIf { it.isNotEmpty() }?.let { "server=$it" }

private fun decodeServerAddress(fields: List<String>): String = fields.firstOrNull { it.startsWith("server=") }?.removePrefix("server=").orEmpty()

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

    val faces = mutableStateListOf<FaceConfig>().apply { addAll(load() ?: FaceKind.entries.filterNot { it.server }.map(::create)) }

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
    ).plus(encodeFaceDevices(f)).plus(listOfNotNull(encodeFaceCameras(f.cameras), encodeHiddenTiles(f.hiddenTiles), encodeShownTiles(f.shownTiles), encodeCalendarPrivacy(f.calendarPrivacy), encodeFaceGrid(f.arrangement), encodeModularTiles(f.tiles), encodeModularBackground(f.background), encodeGridRows(f.gridRows), encodeRoomCameras(f.roomCameras), encodeServerAddress(f.serverAddress))).joinToString("|")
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
        serverAddress = decodeServerAddress(extra),
    )
}.takeIf { it.isNotEmpty() }
