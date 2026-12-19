package de.heimdash.data

/** Größe einer Kachel im Raster des Home-Faces, in Zellen. */
data class GridSize(val w: Int, val h: Int) {
    val label get() = "$w×$h"
}

private val S1 = GridSize(1, 1)
private val Wide = GridSize(2, 1)
private val Big = GridSize(2, 2)

/** Welche Größen eine Kachel annehmen kann; die erste ist die kleinste, [default] die übliche. */
enum class SlotType(val sizes: List<GridSize>, val default: GridSize = sizes.first()) {
    Clock(listOf(S1, Wide)),
    Weather(listOf(S1, Wide, Big), default = Wide),
    Date(listOf(S1, Wide)),
    Thermostat(listOf(S1, Big), default = Big),
    Device(listOf(S1, Wide)),
    Room(listOf(S1, Wide)),
    Scene(listOf(S1, Wide)),
    Climate(listOf(S1, Wide)),
    Calendar(listOf(S1, Wide), default = Wide),
    Parcels(listOf(S1, Wide), default = Wide),
    Car(listOf(S1, Wide), default = Wide),
    Fuel(listOf(Wide, Big), default = Wide),
    Camera(listOf(S1, Wide, Big, GridSize(3, 2))),
    ;

    /** Nächste Größe zum Durchschalten per Tippen. */
    fun next(size: GridSize): GridSize = sizes[(sizes.indexOf(size) + 1) % sizes.size]
}

/** Schlüssel der festen Kacheln und der Kameras im Raster; Geräte, Räume und Szenen behalten ihren Auswahl-Eintrag. */
object SlotKeys {
    const val Clock = "@clock"
    const val Weather = "@weather"
    const val Date = "@date"
    const val Calendar = "@calendar"
    const val Parcels = "@parcels"
    const val Car = "@car"
    const val Fuel = "@fuel"
    const val CameraPrefix = "cam:"

    fun camera(id: String) = CameraPrefix + id

    fun of(tile: FaceTile): String? = when (tile) {
        FaceTile.Clock -> Clock
        FaceTile.Weather -> Weather
        FaceTile.Date -> Date
        FaceTile.Calendar -> Calendar
        FaceTile.Parcels -> Parcels
        FaceTile.Car -> Car
        FaceTile.Fuel -> Fuel
        else -> null
    }

    fun tile(key: String): FaceTile? = when (key) {
        Clock -> FaceTile.Clock
        Weather -> FaceTile.Weather
        Date -> FaceTile.Date
        Calendar -> FaceTile.Calendar
        Parcels -> FaceTile.Parcels
        Car -> FaceTile.Car
        Fuel -> FaceTile.Fuel
        else -> null
    }
}

/** Was auf das Face soll: Schlüssel, Art und Größe, wenn es noch keine gespeicherte gibt. */
data class SlotSpec(val key: String, val type: SlotType, val defaultSize: GridSize = type.default)

/** Eine Kachel im Raster; ohne Position ([x] oder [y] < 0) rückt sie in die erste freie Lücke. */
data class GridSlot(val key: String, val x: Int = -1, val y: Int = -1, val w: Int = 1, val h: Int = 1) {
    val positioned get() = x >= 0 && y >= 0
    val size get() = GridSize(w, h)

    fun covers(cx: Int, cy: Int) = positioned && cx in x until x + w && cy in y until y + h
    fun overlaps(o: GridSlot) = positioned && o.positioned && x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
}

/** Ergebnis von [placeGrid]: alle Kacheln mit Position und die, die nicht mehr passen. */
data class GridPlacement(val placed: List<GridSlot>, val overflow: List<GridSlot>)

/** Zeilen des Home-Faces. */
const val FaceRows = 3

/**
 * Setzt die Kacheln ins Raster: Erst bekommen Kacheln mit gültiger, freier Position genau diese, dann rücken alle
 * übrigen in Reihenfolge in die erste freie Lücke (zeilenweise); passt eine große dort nicht mehr, nimmt sie eine einzelne
 * Zelle (jede Kachelart kann 1×1). Was nirgends passt, landet in [GridPlacement.overflow];
 * es fällt nie still weg. Kollisionen gibt es so nicht: jede Zelle gehört höchstens einer Kachel.
 */
fun placeGrid(slots: List<GridSlot>, columns: Int, rows: Int = FaceRows): GridPlacement {
    val occupied = Array(rows) { BooleanArray(columns) }
    fun fits(x: Int, y: Int, w: Int, h: Int): Boolean {
        if (x < 0 || y < 0 || x + w > columns || y + h > rows) return false
        for (yy in y until y + h) for (xx in x until x + w) if (occupied[yy][xx]) return false
        return true
    }
    fun take(x: Int, y: Int, w: Int, h: Int) {
        for (yy in y until y + h) for (xx in x until x + w) occupied[yy][xx] = true
    }
    val result = arrayOfNulls<GridSlot>(slots.size)
    slots.forEachIndexed { i, s ->
        if (s.positioned && fits(s.x, s.y, s.w, s.h)) {
            take(s.x, s.y, s.w, s.h)
            result[i] = s
        }
    }
    val overflow = mutableListOf<GridSlot>()
    slots.forEachIndexed { i, s ->
        if (result[i] != null) return@forEachIndexed
        var spot: GridSlot? = null
        loop@ for (y in 0 until rows) for (x in 0 until columns) if (fits(x, y, s.w, s.h)) {
            spot = s.copy(x = x, y = y)
            break@loop
        }
        if (spot == null && (s.w > 1 || s.h > 1)) {
            loop@ for (y in 0 until rows) for (x in 0 until columns) if (fits(x, y, 1, 1)) {
                spot = s.copy(x = x, y = y, w = 1, h = 1)
                break@loop
            }
        }
        if (spot == null) overflow += s.copy(x = -1, y = -1) else {
            take(spot.x, spot.y, spot.w, spot.h)
            result[i] = spot
        }
    }
    return GridPlacement(result.filterNotNull(), overflow)
}

/** Alle Kacheln mit ihrer tatsächlichen Position, damit eine Bearbeitung von dem ausgeht, was man sieht. */
private fun materialize(slots: List<GridSlot>, columns: Int, rows: Int): List<GridSlot> {
    val placement = placeGrid(slots, columns, rows)
    val byKey = placement.placed.associateBy { it.key }
    return slots.map { byKey[it.key] ?: it.copy(x = -1, y = -1) }
}

/**
 * Setzt [slot] an seine (schon begrenzte) Position; Kacheln, die dort liegen, weichen in die nächste freie Lücke aus,
 * alle anderen bleiben, wo sie sind.
 */
private fun settle(slots: List<GridSlot>, slot: GridSlot, columns: Int, rows: Int): List<GridSlot> {
    val current = materialize(slots, columns, rows)
    val moved = current.map { s ->
        when {
            s.key == slot.key -> slot
            s.overlaps(slot) -> s.copy(x = -1, y = -1)
            else -> s
        }
    }
    // Die bewegte Kachel zuerst, damit sie ihre Position sicher bekommt; danach die Reihenfolge wie vorher.
    val ordered = listOf(slot) + moved.filter { it.key != slot.key }
    val placed = materialize(ordered, columns, rows).associateBy { it.key }
    return slots.map { placed[it.key] ?: it }
}

/** Verschiebt die Kachel [key] nach ([x], [y]), begrenzt aufs Raster. */
fun moveSlot(slots: List<GridSlot>, key: String, x: Int, y: Int, columns: Int, rows: Int = FaceRows): List<GridSlot> {
    val s = slots.firstOrNull { it.key == key } ?: return slots
    val target = s.copy(x = x.coerceIn(0, (columns - s.w).coerceAtLeast(0)), y = y.coerceIn(0, (rows - s.h).coerceAtLeast(0)))
    return settle(slots, target, columns, rows)
}

/** Ändert die Größe von [key]; ragt die Kachel dann übers Raster, rückt sie nach links bzw. oben. */
fun resizeSlot(slots: List<GridSlot>, key: String, size: GridSize, columns: Int, rows: Int = FaceRows): List<GridSlot> {
    val current = materialize(slots, columns, rows)
    val s = current.firstOrNull { it.key == key } ?: return slots
    val w = size.w.coerceAtMost(columns)
    val h = size.h.coerceAtMost(rows)
    val x = if (s.positioned) s.x.coerceAtMost(columns - w) else 0
    val y = if (s.positioned) s.y.coerceAtMost(rows - h) else 0
    return settle(slots, s.copy(x = x, y = y, w = w, h = h), columns, rows)
}

/** Alle Kacheln auf ihre kleinste Größe, damit möglichst alles aufs Face passt. */
fun shrinkAll(slots: List<GridSlot>, types: Map<String, SlotType>, columns: Int, rows: Int = FaceRows): List<GridSlot> =
    materialize(slots.map { s -> types[s.key]?.sizes?.first()?.let { s.copy(w = it.w, h = it.h) } ?: s }, columns, rows)

/**
 * Gespeicherte Anordnung auf den aktuellen Inhalt anwenden: Bekannte Kacheln behalten Position und Größe
 * (unzulässige Größen fallen auf die übliche zurück), neue kommen ohne Position hinten dazu, entfernte fallen weg.
 */
fun arrangedSlots(content: List<SlotSpec>, arrangement: List<GridSlot>): List<GridSlot> {
    val byKey = content.associateBy { it.key }
    val kept = arrangement.mapNotNull { s ->
        val spec = byKey[s.key] ?: return@mapNotNull null
        if (s.size in spec.type.sizes) s else s.copy(w = spec.defaultSize.w, h = spec.defaultSize.h)
    }.distinctBy { it.key }
    val keys = kept.mapTo(HashSet()) { it.key }
    return kept + content.filter { it.key !in keys }.map { GridSlot(it.key, w = it.defaultSize.w, h = it.defaultSize.h) }
}

/**
 * Die bisherige automatische Anordnung: Thermostat groß links oben, rechts daneben Uhr und darunter die erste Kamera,
 * Wetter oben (ab fünf Spalten breit), Datum ab sechs Spalten oben rechts, weitere Kameras vor den übrigen Kacheln
 * (ab der zweiten Reihe nach unten, dann oben). Ohne gespeicherte Anordnung sieht das Face also aus wie bisher, und eine
 * erste Bearbeitung startet genau von hier.
 */
fun automaticSlots(content: List<SlotSpec>, columns: Int, rows: Int = FaceRows): List<GridSlot> {
    val occupied = Array(rows) { BooleanArray(columns) }
    fun take(x: Int, y: Int, w: Int = 1, h: Int = 1): Boolean {
        if (x < 0 || x + w > columns || y + h > rows) return false
        for (yy in y until y + h) for (xx in x until x + w) if (occupied[yy][xx]) return false
        for (yy in y until y + h) for (xx in x until x + w) occupied[yy][xx] = true
        return true
    }
    val out = LinkedHashMap<String, GridSlot>()
    fun put(spec: SlotSpec, x: Int, y: Int, size: GridSize) {
        out[spec.key] = if (take(x, y, size.w, size.h)) GridSlot(spec.key, x, y, size.w, size.h) else GridSlot(spec.key, w = size.w, h = size.h)
    }
    val thermostat = content.firstOrNull { it.type == SlotType.Thermostat && it.defaultSize == Big }
    val cameras = content.filter { it.type == SlotType.Camera }
    thermostat?.let { put(it, 0, 0, Big) }
    content.firstOrNull { it.key == SlotKeys.Clock }?.let { put(it, 2, 0, S1) }
    cameras.firstOrNull()?.let { put(it, 2, 1, S1) }
    content.firstOrNull { it.key == SlotKeys.Weather }?.let { if (columns >= 5) put(it, 3, 0, Wide) else put(it, columns - 1, 0, S1) }
    // Das Datum gab es automatisch nur ab sechs Spalten; schmaler bleibt es weg wie bisher.
    content.firstOrNull { it.key == SlotKeys.Date }?.let { if (columns >= 6) put(it, 5, 0, S1) }
    val free = buildList { for (yy in (1 until rows) + 0) for (xx in 0 until columns) if (!occupied[yy][xx]) add(xx to yy) }
    cameras.drop(1).forEachIndexed { i, cam -> free.getOrNull(i)?.let { (x, y) -> put(cam, x, y, S1) } ?: run { out[cam.key] = GridSlot(cam.key) } }
    content.filter { it.key !in out && it.key != SlotKeys.Date }.forEach { spec ->
        // Wie bisher: alles Übrige klein, zeilenweise in die freien Zellen.
        val size = S1
        val cell = (0 until rows).firstNotNullOfOrNull { yy -> (0 until columns).firstOrNull { xx -> !occupied[yy][xx] }?.let { it to yy } }
        if (cell != null) put(spec, cell.first, cell.second, size) else out[spec.key] = GridSlot(spec.key, w = size.w, h = size.h)
    }
    return out.values.toList()
}

/**
 * Inhalt des Home-Faces in Anzeigereihenfolge: Thermostat, Uhr, Wetter, Datum, Kalender, Kameras, dann Räume, Geräte und
 * Szenen. [climates] sagt, welche Geräte Thermostate sind (sie dürfen 2×2 groß werden).
 */
fun faceSlotSpecs(layout: FaceLayout, cameraIds: List<String>, hidden: Set<FaceTile>, climates: Set<String>): List<SlotSpec> = buildList {
    layout.thermostat?.let { add(SlotSpec(it, SlotType.Thermostat, Big)) }
    if (FaceTile.Clock !in hidden) add(SlotSpec(SlotKeys.Clock, SlotType.Clock))
    if (FaceTile.Weather !in hidden) add(SlotSpec(SlotKeys.Weather, SlotType.Weather))
    if (FaceTile.Date !in hidden) add(SlotSpec(SlotKeys.Date, SlotType.Date))
    if (FaceTile.Calendar !in hidden) add(SlotSpec(SlotKeys.Calendar, SlotType.Calendar))
    if (FaceTile.Parcels !in hidden) add(SlotSpec(SlotKeys.Parcels, SlotType.Parcels))
    if (FaceTile.Car !in hidden) add(SlotSpec(SlotKeys.Car, SlotType.Car))
    if (FaceTile.Fuel !in hidden) add(SlotSpec(SlotKeys.Fuel, SlotType.Fuel))
    cameraIds.forEach { add(SlotSpec(SlotKeys.camera(it), SlotType.Camera, S1)) }
    layout.items.forEach { item ->
        add(
            when (item) {
                is FaceItem.RoomLights -> SlotSpec(item.key, SlotType.Room)
                is FaceItem.SceneItem -> SlotSpec(item.key, SlotType.Scene)
                is FaceItem.Climate -> SlotSpec(item.key, SlotType.Climate)
                is FaceItem.Single -> SlotSpec(item.key, if (item.id in climates) SlotType.Thermostat else SlotType.Device, S1)
            },
        )
    }
}

/** Anordnung als Zusatzfeld „grid=key@x.y.w.h~…“; fehlt es, gilt die automatische Anordnung. */
internal fun encodeFaceGrid(slots: List<GridSlot>?): String? =
    slots?.let { list -> "grid=" + list.joinToString("~") { "${it.key}@${it.x}.${it.y}.${it.w}.${it.h}" } }

internal fun decodeFaceGrid(fields: List<String>): List<GridSlot>? {
    val raw = fields.firstOrNull { it.startsWith("grid=") }?.removePrefix("grid=") ?: return null
    return raw.split("~").filter { it.isNotBlank() }.mapNotNull { part ->
        val at = part.lastIndexOf('@')
        if (at <= 0) return@mapNotNull null
        val n = part.substring(at + 1).split(".").map { it.toIntOrNull() ?: return@mapNotNull null }
        if (n.size != 4 || n[2] !in 1..6 || n[3] !in 1..FaceRows) return@mapNotNull null
        GridSlot(part.substring(0, at), n[0], n[1], n[2], n[3])
    }
}
