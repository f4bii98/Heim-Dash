package de.heimdash.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Das Auto aus Home Assistant. Quelle ist die BMW-CarData-Integration (BavarianData): Jede Fahrzeug-Entität heißt
 * `<domain>.<fahrgestellnummer>_…`, der Standort ist ein `device_tracker.<fahrgestellnummer>`. HeimDash fragt BMW nicht
 * selbst ab; wie oft Daten kommen, bestimmt die Integration. Elektro- und Hybridwerte (Ladestand, elektrische
 * Reichweite, Ladestatus) werden über das Attribut `descriptor` der Sensoren erkannt.
 */
data class CarTyre(val position: String, val kPa: Int?, val targetKPa: Int?) {
    /** Zu wenig Druck: mehr als 15 % unter dem Soll. */
    val low: Boolean get() = kPa != null && targetKPa != null && kPa < targetKPa * 0.85
}

/** Eine Meldung, die auf etwas hinweist, das nicht stimmt; [severe] für Warnungen des Fahrzeugs und leere Tanks. */
data class CarWarning(val title: String, val detail: String? = null, val severe: Boolean = false)

/** Ein Wartungsposten („Motoröl“) mit Fälligkeit; [due] als „11/2027“. */
data class CarService(val title: String, val due: String?, val remainingKm: Int?, val ok: Boolean)

data class CarSnapshot(
    val vin: String,
    val name: String,
    val model: String? = null,
    val color: String? = null,
    val fuelPercent: Int? = null,
    val chargePercent: Int? = null,
    val rangeKm: Int? = null,
    val electricRangeKm: Int? = null,
    val odometerKm: Int? = null,
    /** Null, wenn das Auto den Schlossstatus nicht meldet. */
    val locked: Boolean? = null,
    val lockText: String? = null,
    val driving: Boolean = false,
    val atHome: Boolean = false,
    val location: String? = null,
    val charging: Boolean = false,
    val chargeText: String? = null,
    /** Offene Türen, Fenster, Klappen und das Schiebedach, auf Deutsch. */
    val open: List<String> = emptyList(),
    val tyres: List<CarTyre> = emptyList(),
    val warnings: List<CarWarning> = emptyList(),
    val services: List<CarService> = emptyList(),
    /** Pfad des Fahrzeugbilds auf Home Assistant (`/api/image_proxy/…`). */
    val imagePath: String? = null,
    val updated: Instant? = null,
    /** Standort des Autos, wenn der Tracker ihn meldet. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Motorcode wie „B58D“; sagt, ob Benzin oder Diesel. */
    val engine: String? = null,
) {
    /** Ein reines Elektroauto zeigt nur den Ladestand, ein Hybrid beide Anzeigen. */
    val electric: Boolean get() = chargePercent != null && fuelPercent == null
    val allClear: Boolean get() = warnings.isEmpty()

    /** Hauptwert für die Kachel: Tank, sonst Ladestand. */
    val level: Int? get() = fuelPercent ?: chargePercent

    /** Kurze Zeile für Kachel und Übersicht: „Verriegelt · Zuhause“. */
    val statusLine: String
        get() = listOfNotNull(
            if (driving) "Unterwegs" else lockText,
            location.takeIf { !driving },
        ).joinToString(" · ")
}

private val VinTracker = Regex("^device_tracker\\.([a-z0-9]{17})$")

private fun JSONObject.entityId(): String = optString("entity_id")
private fun JSONObject.attrs(): JSONObject = optJSONObject("attributes") ?: JSONObject()
private fun JSONObject.value(): String? = optString("state").takeIf { it.isNotEmpty() && it != "unknown" && it != "unavailable" }
private fun JSONObject.number(): Double? = value()?.toDoubleOrNull()
private fun JSONObject.text(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() && it != "-" }

/** Fahrgestellnummern (kleingeschrieben), für die es einen Standort-Tracker gibt. */
fun carVins(states: Collection<JSONObject>): List<String> =
    states.mapNotNull { VinTracker.matchEntire(it.entityId())?.groupValues?.get(1) }.sorted()

/** Alle Entitäten des Fahrzeugs [vin] unabhängig von der Freigabe, etwa um fehlende Freigaben zu finden. */
fun carEntityIds(states: Collection<JSONObject>, vin: String): List<String> =
    states.map { it.entityId() }.filter { it.substringAfter('.').startsWith(vin) }.sorted()

/**
 * Liest das Auto aus den Zuständen; null, wenn kein Fahrzeug da ist. Erkennt das erste mit Standort-Tracker und
 * mindestens einem weiteren Sensor.
 */
fun parseCar(states: Collection<JSONObject>, now: Instant = Instant.now()): CarSnapshot? {
    val vin = carVins(states).firstOrNull { v -> states.any { it.entityId().startsWith("sensor.${v}_") } } ?: return null
    val mine = states.filter { it.entityId().substringAfter('.').startsWith(vin) }
    val tracker = mine.first { it.entityId() == "device_tracker.$vin" }
    val name = tracker.attrs().text("friendly_name") ?: "Auto"
    val byDescriptor = HashMap<String, JSONObject>()
    mine.forEach { s -> s.attrs().text("descriptor")?.let { byDescriptor.putIfAbsent(it, s) } }

    fun suffix(vararg ends: String): JSONObject? = mine.firstOrNull { s -> ends.any { s.entityId().endsWith(it) } }
    fun descriptorContaining(part: String): JSONObject? = byDescriptor.entries.firstOrNull { it.key.contains(part, ignoreCase = true) }?.value

    val fuel = (byDescriptor["vehicle.drivetrain.fuelSystem.level"] ?: suffix("_tankfullstand_in"))?.number()?.toInt()
    val charge = descriptorContaining("batteryManagement.header")?.number()?.toInt()
    val electricRange = descriptorContaining("remainingElectricRange")?.number()?.toInt()
    val range = (byDescriptor["vehicle.drivetrain.lastRemainingRange"] ?: descriptorContaining("totalRemainingRange") ?: suffix("_restreichweite"))
        ?.number()?.toInt()
    val odometer = (byDescriptor["vehicle.vehicle.travelledDistance"] ?: suffix("_kilometerstand"))?.number()?.toInt()
    val driving = suffix("_fahrt_aktiv")?.value() == "on"

    val chargeSensor = mine.firstOrNull { s ->
        val d = s.attrs().optString("descriptor").lowercase(Locale.ROOT)
        d.contains("charging") && d.contains("status") && !d.contains("preconditioning")
    }
    val chargeRaw = chargeSensor?.value()?.lowercase(Locale.ROOT)
    val charging = chargeRaw != null && chargeRaw.contains("charging") &&
        listOf("not", "no_", "nocharging", "end", "error", "fail", "interrupt").none { chargeRaw.contains(it) }

    val lockRaw = suffix("_status_der_turen")?.value()
    val (locked, lockText) = when (lockRaw) {
        "secured" -> true to "Verriegelt"
        "locked" -> true to "Verschlossen"
        "selective-locked" -> false to "Teilweise verriegelt"
        "unlocked" -> false to "Nicht abgeschlossen"
        else -> null to null
    }

    val trackerState = tracker.value()
    val atHome = trackerState == "home"
    val location = when (trackerState) {
        null -> null
        "home" -> "Zuhause"
        "not_home" -> "Unterwegs"
        else -> trackerState.replaceFirstChar { it.uppercase(Locale.GERMAN) }
    }

    val open = openParts(mine, name)
    val tyres = tyres(mine)
    val services = services(suffix("_condition_based_service"))
    val warnings = buildList {
        checkControl(suffix("_check_control_meldungen")).forEach { add(it) }
        if (open.isNotEmpty() && !driving) add(CarWarning(open.joinToString(", ") + " offen"))
        if (locked == false && !driving) add(CarWarning(lockText ?: "Nicht abgeschlossen"))
        tyres.filter { it.low }.forEach { t ->
            add(CarWarning("Reifendruck ${t.position} niedrig", "${bar(t.kPa)} bar, Soll ${bar(t.targetKPa)} bar", severe = true))
        }
        services.filterNot { it.ok }.forEach { s -> add(CarWarning("Service fällig: ${s.title}", s.due?.let { "bis $it" })) }
        if (fuel != null && fuel <= 15) add(CarWarning("Tank fast leer", "$fuel %" + (range?.let { " · $it km" } ?: ""), severe = true))
        if (charge != null && charge <= 15 && !charging) add(CarWarning("Akku fast leer", "$charge %", severe = true))
        if ((suffix("_notwendigkeit_einer_batterienachladung")?.number() ?: 0.0) > 0) add(CarWarning("Batterie nachladen", "Das Auto bräuchte eine längere Fahrt oder ein Ladegerät"))
    }
    val info = byDescriptor["vehicle_image"] ?: mine.firstOrNull { it.entityId() == "image.$vin" }
    val basic = info?.attrs()?.optJSONObject("vehicle_basic_data")
    val updated = listOfNotNull(
        byDescriptor["vehicle.drivetrain.fuelSystem.level"], byDescriptor["vehicle.drivetrain.lastRemainingRange"],
        suffix("_status_der_turen"), suffix("_tankfullstand_in"),
    ).mapNotNull { runCatching { Instant.parse(it.attrs().optString("timestamp")) }.getOrNull() }.maxOrNull()

    return CarSnapshot(
        vin = vin.uppercase(Locale.ROOT), name = name,
        model = basic?.text("model_name") ?: name,
        color = basic?.text("color")?.let(::carColorName),
        fuelPercent = fuel, chargePercent = charge, rangeKm = range ?: electricRange, electricRangeKm = electricRange, odometerKm = odometer,
        locked = locked, lockText = lockText, driving = driving, atHome = atHome, location = location,
        charging = charging, chargeText = chargeSensor?.value(), open = open, tyres = tyres, warnings = warnings, services = services,
        imagePath = info?.attrs()?.text("entity_picture"), updated = updated?.takeIf { !it.isAfter(now.plusSeconds(3600)) },
        latitude = tracker.attrs().let { a -> if (a.has("latitude") && !a.isNull("latitude")) a.optDouble("latitude", Double.NaN).takeUnless { it.isNaN() } else null },
        longitude = tracker.attrs().let { a -> if (a.has("longitude") && !a.isNull("longitude")) a.optDouble("longitude", Double.NaN).takeUnless { it.isNaN() } else null },
        engine = basic?.text("engine_code"),
    )
}

/** „BROOKLYN GRAU METALLIC“ → „Brooklyn Grau Metallic“. */
private fun carColorName(raw: String): String =
    raw.lowercase(Locale.GERMAN).split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase(Locale.GERMAN) } }

private fun bar(kPa: Int?): String = if (kPa == null) "–" else "%.1f".format(Locale.GERMAN, kPa / 100.0)

/** Türen, Fenster, Klappen und Schiebedach, die nicht zu sind; Namen wie bei BMW („Status der Tür Fahrerseite vorn“). */
private fun openParts(mine: List<JSONObject>, deviceName: String): List<String> {
    val out = LinkedHashSet<String>()
    for (s in mine) {
        val id = s.entityId()
        if (id.endsWith("_status_der_turen")) continue
        val label = s.attrs().text("friendly_name")?.removePrefix(deviceName)?.trim() ?: continue
        val core = when {
            label.startsWith("Status der ") -> label.removePrefix("Status der ")
            label.startsWith("Status des ") -> label.removePrefix("Status des ")
            else -> continue
        }.removePrefix("geöffneten ").trim()
        val state = s.value() ?: continue
        val isOpen = if (id.startsWith("binary_sensor.")) state == "on" else state != "closed" && state != "off"
        if (isOpen) out += openLabel(core)
    }
    return out.toList()
}

private val SidePart = Regex("^(Tür|Fenster) (Fahrerseite|Beifahrerseite) (vorn|hinten)$")

private fun openLabel(core: String): String {
    SidePart.matchEntire(core)?.let { m ->
        val (kind, side, row) = m.destructured
        val who = if (side == "Fahrerseite") "Fahrer" else "Beifahrer"
        val base = if (kind == "Tür") "${who}tür" else "${who}fenster"
        return if (row == "hinten") "$base hinten" else base
    }
    return when {
        core.startsWith("Kofferraum") -> "Kofferraum"
        core == "Schiebedachs" || core.startsWith("Schiebedach") -> "Schiebedach"
        else -> core
    }
}

private val TyrePositions = listOf("vorne links", "vorne rechts", "hinten links", "hinten rechts")

private fun tyres(mine: List<JSONObject>): List<CarTyre> {
    fun read(marker: String, position: String): Int? =
        mine.firstOrNull { it.entityId().endsWith("_" + marker + "_" + position.replace(' ', '_')) }?.number()?.toInt()
    return TyrePositions.mapNotNull { pos ->
        val kPa = read("gemessener_reifendruck", pos)
        val target = read("reifensolldruck", pos)
        if (kPa == null && target == null) null else CarTyre(pos, kPa, target)
    }
}

private val ServiceNames = mapOf(
    "brake fluid" to "Bremsflüssigkeit",
    "statutory vehicle inspection" to "Hauptuntersuchung",
    "engine oil" to "Motoröl",
    "vehicle check" to "Fahrzeugcheck",
    "brake pads front" to "Bremsbeläge vorn",
    "brake pads rear" to "Bremsbeläge hinten",
    "front brake pad" to "Bremsbeläge vorn",
    "rear brake pad" to "Bremsbeläge hinten",
    "emission test" to "Abgasuntersuchung",
    "tire inspection" to "Reifenprüfung",
    "microfilter" to "Innenraumfilter",
    "coolant" to "Kühlmittel",
)

private fun services(sensor: JSONObject?): List<CarService> {
    val items = sensor?.attrs()?.optJSONArray("items") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val o = items.optJSONObject(i) ?: return@mapNotNull null
        val raw = o.text("title") ?: return@mapNotNull null
        CarService(
            title = ServiceNames[raw.lowercase(Locale.ROOT)] ?: raw,
            due = o.text("date")?.let { d -> d.split('-').takeIf { it.size >= 2 }?.let { "${it[1]}/${it[0]}" } ?: d },
            remainingKm = o.text("unitOfLengthRemaining")?.toIntOrNull(),
            ok = o.optString("status").equals("OK", ignoreCase = true),
        )
    }.sortedBy { it.due?.let { d -> d.substringAfter('/') + d.substringBefore('/') } ?: "9999" }
}

/** Fahrzeugmeldungen (Check Control): jede Meldung einzeln, sonst nur die Zahl. */
private fun checkControl(sensor: JSONObject?): List<CarWarning> {
    sensor ?: return emptyList()
    val items = sensor.attrs().optJSONArray("items")
    val list = (0 until (items?.length() ?: 0)).mapNotNull { i ->
        val o = items?.optJSONObject(i)
        val title = o?.text("title") ?: o?.text("name") ?: o?.text("message") ?: o?.text("text") ?: o?.text("description") ?: items?.optString(i)?.takeIf { it.isNotBlank() }
        title?.let { CarWarning(it, o?.text("text")?.takeIf { t -> t != title } ?: o?.text("description")?.takeIf { d -> d != title }, severe = true) }
    }
    if (list.isNotEmpty()) return list
    val count = sensor.number()?.toInt() ?: 0
    return if (count > 0) listOf(CarWarning(if (count == 1) "Eine Fahrzeugmeldung" else "$count Fahrzeugmeldungen", "Details im Auto", severe = true)) else emptyList()
}

/** „vor 12 Min“, „vor 3 Std“, „vor 2 Tagen“. */
fun carAge(updated: Instant?, now: Instant): String? {
    updated ?: return null
    val d = Duration.between(updated, now).coerceAtLeast(Duration.ZERO)
    return when {
        d.toMinutes() < 1 -> "gerade eben"
        d.toMinutes() < 60 -> "vor ${d.toMinutes()} Min"
        d.toHours() < 24 -> "vor ${d.toHours()} Std"
        d.toDays() == 1L -> "vor 1 Tag"
        else -> "vor ${d.toDays()} Tagen"
    }
}

const val CarLiveId = "heimdash.car.fuel"

/** Ab diesem Stand in Prozent meldet das Auto, dass getankt bzw. geladen werden sollte. */
const val LowLevel = 20

/** Rein, damit testbar: [offers] sind die günstigsten Tankstellen (leer ohne Preise). */
fun carLiveActivity(car: CarSnapshot?, offers: List<FuelOffer>, now: Instant): LiveActivity? {
    car ?: return null
    val fuel = car.fuelPercent
    val charge = car.chargePercent
    val low = when {
        fuel != null && fuel <= LowLevel -> true
        fuel == null && charge != null && charge <= LowLevel && !car.charging -> true
        else -> false
    }
    if (!low) return null
    val percent = fuel ?: charge ?: return null
    val title = if (fuel != null) "Bald tanken" else "Bald laden"
    val subtitle = listOfNotNull("${car.name.substringBefore(' ')} bei $percent %", car.rangeKm?.let { "$it km Reichweite" }).joinToString(" · ")
    return LiveActivity(
        id = CarLiveId,
        title = title,
        subtitle = subtitle,
        icon = if (fuel != null) "mdi:gas-station" else "mdi:ev-station",
        accent = if (percent <= 10) 0xFFFF453AL else 0xFFFF9F0AL,
        progress = percent / 100f,
        priority = 5,
        details = offers.map { o -> listOfNotNull(o.fuel.label, fuelPrice(o.price) + " €", o.station.title, fuelDistance(o.distanceKm)).joinToString(" · ") },
        updated = now,
    )
}

/** Das Auto und seine Daten aus Home Assistant für Kachel und App. */
object Car {
    private var real by mutableStateOf<CarSnapshot?>(null)

    /** Das Auto aus Home Assistant; ohne Zugang ein erfundenes Beispiel, damit die Demo die App zeigen kann. */
    val snapshot: CarSnapshot? get() = real ?: if (HaConfigured.value) null else demoCar()

    /** Entitäten des Autos, die Home Assistant kennt, HeimDash aber nicht sehen darf (Freigabe fehlt). */
    var hiddenSources by mutableStateOf<List<String>>(emptyList())
        private set

    private var haImage by mutableStateOf<ImageBitmap?>(null)
    private var customImage by mutableStateOf<ImageBitmap?>(null)
    private var customFile: File? = null

    /** Fahrzeugbild für Kachel, Face und App: ein eigenes Bild hat Vorrang, sonst das aus Home Assistant. */
    val image: ImageBitmap? get() = customImage ?: haImage ?: if (HaConfigured.value) null else demoImage

    /** Ob ein eigenes Bild gewählt ist. */
    val hasCustomImage: Boolean get() = customImage != null

    /** Lädt ein früher gewähltes eigenes Bild. */
    fun init(context: Context) {
        if (customFile != null) return
        val f = File(context.applicationContext.filesDir, "car_image.png").also { customFile = it }
        if (f.exists()) customImage = runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull()
    }

    /** Übernimmt ein Bild aus der Auswahl (verkleinert auf höchstens 1600 px, bleibt auf dem Tablet). Nicht auf dem Hauptthread. */
    fun setCustomImage(context: Context, uri: Uri): Boolean {
        val file = customFile ?: return false
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull() ?: return false
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        customImage = bitmap.asImageBitmap()
        return true
    }

    fun clearCustomImage() {
        customFile?.delete()
        customImage = null
    }

    private var lastKey = ""
    private var imageKey: String? = null

    /** Aus [HomeAssistant] bei jeder Veröffentlichung; gelesen wird nur, wenn sich eine Fahrzeug-Entität geändert hat. */
    internal fun onHomeAssistant(allowed: Collection<JSONObject>, all: Collection<JSONObject>) {
        val vins = carVins(all)
        if (vins.isEmpty()) {
            if (real != null) real = null
            if (hiddenSources.isNotEmpty()) hiddenSources = emptyList()
            lastKey = ""
            return
        }
        val shownIds = HashSet<String>()
        val key = StringBuilder()
        for (s in allowed) {
            val id = s.entityId()
            if (vins.any { id.substringAfter('.').startsWith(it) }) {
                shownIds += id
                key.append(id).append('@').append(s.optString("last_updated")).append('|')
            }
        }
        val hidden = vins.flatMap { carEntityIds(all, it) }.filterNot { it in shownIds }
        if (hidden != hiddenSources) hiddenSources = hidden
        if (key.toString() == lastKey) return
        lastKey = key.toString()
        val next = parseCar(allowed)
        if (next != real) real = next
    }

    /**
     * Live-Aktivität „Bald tanken“ bzw. „Bald laden“, solange Tank oder Akku unter [LowLevel] Prozent liegen und das Auto
     * nicht lädt. Beim Tanken stehen die günstigsten Tankstellen in der Nähe dabei, wenn Preise da sind.
     */
    fun liveActivity(now: Instant): LiveActivity? = carLiveActivity(real, FuelPrices.offers(3), now)

    /** Hinweis, solange kein Auto da ist: Verbindung fehlt, Sensoren gesperrt oder keine Integration. */
    fun missingText(locked: String): String = when {
        HomeAssistant.status != HaStatus.Connected -> "Warte auf Home Assistant …"
        hiddenSources.isNotEmpty() -> locked
        else -> "In Home Assistant die BMW-CarData-Integration einrichten"
    }

    /** Lädt das Fahrzeugbild, wenn es sich geändert hat (der Pfad trägt einen wechselnden Zugriffsschlüssel, das Bild bleibt). */
    suspend fun loadImage() {
        val path = real?.imagePath ?: return
        val key = path.substringBefore('?')
        if (key == imageKey && haImage != null) return
        HomeAssistant.vehicleImage(path)?.let {
            haImage = it
            imageKey = key
        }
    }
}

/** Erfundenes Auto für die Demo ohne Home Assistant: ein Plug-in-Hybrid, zu Hause, alles in Ordnung. Ohne Standort und Bild. */
private fun demoCar() = CarSnapshot(
    vin = "DEMO0000000000000",
    name = "Familienauto",
    model = "3er Touring",
    color = "Grau",
    fuelPercent = 68,
    chargePercent = 85,
    rangeKm = 640,
    electricRangeKm = 52,
    odometerKm = 23480,
    locked = true,
    lockText = "Verriegelt",
    atHome = true,
    location = "Zuhause",
    tyres = TyrePositions.map { CarTyre(it, 240, 250) },
    services = listOf(
        CarService("Motoröl", "11/2027", 18200, true),
        CarService("Bremsflüssigkeit", "03/2028", 31000, true),
        CarService("Hauptuntersuchung", "04/2028", null, true),
    ),
    updated = Instant.now(),
    engine = "B48",
)

/** Gezeichnetes Auto (Kombi von der Seite) für die Demo ohne Home Assistant; einmal gemalt, dann gemerkt. */
private val demoImage: ImageBitmap by lazy {
    val bmp = Bitmap.createBitmap(1600, 640, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    fun paint(color: Long, style: android.graphics.Paint.Style = android.graphics.Paint.Style.FILL, width: Float = 0f) =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt(); this.style = style; strokeWidth = width }
    // Schatten auf dem Boden
    c.drawOval(android.graphics.RectF(150f, 500f, 1480f, 575f), paint(0x66000000))
    // Karosserie
    val body = android.graphics.Path().apply {
        moveTo(130f, 460f); lineTo(130f, 335f); quadTo(135f, 300f, 175f, 290f); lineTo(300f, 190f)
        quadTo(320f, 168f, 355f, 168f); lineTo(985f, 168f); quadTo(1035f, 170f, 1075f, 195f); lineTo(1185f, 292f)
        lineTo(1415f, 335f); quadTo(1480f, 350f, 1488f, 410f); lineTo(1488f, 460f); close()
    }
    val bodyPaint = paint(0xFF8C97A6).apply {
        shader = android.graphics.LinearGradient(0f, 168f, 0f, 460f, intArrayOf(0xFFB4BDC9.toInt(), 0xFF8C97A6.toInt(), 0xFF5F6978.toInt()), floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
    }
    c.drawPath(body, bodyPaint)
    // Schweller
    c.drawRect(android.graphics.RectF(170f, 440f, 1450f, 462f), paint(0xFF3B424D))
    // Fenster mit Säulen
    val glass = android.graphics.Path().apply {
        moveTo(330f, 206f); lineTo(985f, 206f); quadTo(1022f, 208f, 1048f, 228f); lineTo(1130f, 292f); lineTo(262f, 292f); lineTo(318f, 222f); close()
    }
    c.drawPath(glass, paint(0xFF1E2733))
    for (x in listOf(560f, 840f)) c.drawRect(android.graphics.RectF(x, 200f, x + 22f, 296f), paint(0xFF7E8998))
    // Türfugen und Griffe
    val seam = paint(0x553B424D, android.graphics.Paint.Style.STROKE, 3f)
    for (x in listOf(571f, 851f, 1131f)) c.drawLine(x, 296f, x, 438f, seam)
    for (x in listOf(520f, 800f)) c.drawRoundRect(android.graphics.RectF(x, 318f, x + 70f, 332f), 7f, 7f, paint(0xFF3B424D))
    // Lichter
    c.drawRoundRect(android.graphics.RectF(1405f, 345f, 1480f, 372f), 12f, 12f, paint(0xFFEFF4FA))
    c.drawRoundRect(android.graphics.RectF(128f, 318f, 165f, 392f), 10f, 10f, paint(0xFFC0392B))
    // Räder
    for (cx in listOf(400f, 1190f)) {
        c.drawCircle(cx, 448f, 108f, paint(0xFF0E1218))
        c.drawCircle(cx, 448f, 90f, paint(0xFF1A1F27))
        c.drawCircle(cx, 448f, 58f, paint(0xFFC9D1DC))
        for (i in 0 until 5) {
            val a = Math.toRadians(i * 72.0 - 90.0)
            c.drawLine(cx, 448f, cx + (52 * Math.cos(a)).toFloat(), 448f + (52 * Math.sin(a)).toFloat(), paint(0xFF7E8998, android.graphics.Paint.Style.STROKE, 9f))
        }
        c.drawCircle(cx, 448f, 14f, paint(0xFF5F6978))
    }
    bmp.asImageBitmap()
}
