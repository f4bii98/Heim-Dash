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
) {
    Home("Home", devices = true, cameras = true),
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
    ;

    val customizable get() = styles.isNotEmpty() || colors || fonts || widgets || devices || cameras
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
}

/** Plätze im Widgets-Face (3×2). */
const val WidgetSlots = 6

/** Oben Datum und Uhr, unten Musik und Wetter; die beiden mittleren Plätze bleiben frei. */
val DefaultWidgets: List<WidgetKind?> = listOf(WidgetKind.Date, null, WidgetKind.Clock, WidgetKind.Music, null, WidgetKind.Weather)

data class FaceConfig(
    val id: Long,
    val kind: FaceKind,
    val style: Int = 0,
    val color: Int = ColorOriginal,
    val font: FaceFont = FaceFont.Standard,
    val widgets: List<WidgetKind?> = DefaultWidgets,
    /** Geräte des Home-Faces in Anzeigereihenfolge; leer heißt automatisch (Favoriten aus Home Assistant). */
    val devices: List<String> = emptyList(),
    /** Kamera-Entitäten auf dem Face; null heißt automatisch (die erste Kamera), leer heißt keine. */
    val cameras: List<String>? = null,
)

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


/** Was das Home-Face zeigt: das große Thermostat und die übrigen Geräte in Kachelreihenfolge. */
data class FaceDevices(val thermostat: Device?, val tiles: List<Device>)

/**
 * Ohne Auswahl die Favoriten, das erste Favoriten-Thermostat bekommt die große Kachel. Mit Auswahl genau
 * die gewählten Geräte in ihrer Reihenfolge; Geräte, die Home Assistant gerade nicht kennt, fallen weg.
 */
fun faceDevices(devices: List<Device>, selection: List<String>): FaceDevices {
    if (selection.isEmpty()) {
        return FaceDevices(
            thermostat = devices.firstOrNull { it.kind == DeviceKind.Climate && it.favorite },
            tiles = devices.filter { it.favorite && it.kind != DeviceKind.Climate },
        )
    }
    val byId = devices.associateBy { it.id }
    val chosen = selection.mapNotNull(byId::get)
    val thermostat = chosen.firstOrNull { it.kind == DeviceKind.Climate }
    return FaceDevices(thermostat, chosen.filter { it !== thermostat })
}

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
 * Neue Felder kommen hinten dazu, damit ältere Einträge lesbar bleiben.
 */
internal fun encodeFaces(faces: List<FaceConfig>): String = faces.joinToString(";") { f ->
    listOfNotNull(
        f.kind.name, f.style, f.color, f.font.name,
        f.widgets.joinToString(",") { it?.name ?: "-" },
        f.devices.joinToString(","),
        encodeFaceCameras(f.cameras),
    ).joinToString("|")
}

/** Gegenstück zu [encodeFaces]; [newId] vergibt die Laufzeit-IDs. Null, wenn nichts Brauchbares darin steht. */
internal fun decodeFaces(raw: String, newId: () -> Long): List<FaceConfig>? = raw.split(";").mapNotNull { entry ->
    val p = entry.split("|")
    val kind = FaceKind.entries.firstOrNull { it.name == p.getOrNull(0) } ?: return@mapNotNull null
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
        devices = p.getOrNull(5)?.takeUnless { it.startsWith("cameras=") }?.split(",")?.filter { it.isNotBlank() }.orEmpty(),
        cameras = decodeFaceCameras(p.drop(5)),
    )
}.takeIf { it.isNotEmpty() }
