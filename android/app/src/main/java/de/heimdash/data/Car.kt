package de.heimdash.data

import de.heimdash.ui.AppText
import de.heimdash.AppLanguage

import de.heimdash.tr
import de.heimdash.R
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
            if (driving) tr(R.string.car_driving) else lockText,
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
    val name = tracker.attrs().text("friendly_name") ?: AppText.get(R.string.carapp_default_name)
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
        "secured" -> true to tr(R.string.car_locked_secured)
        "locked" -> true to tr(R.string.car_locked)
        "selective-locked" -> false to tr(R.string.car_partly_locked)
        "unlocked" -> false to tr(R.string.car_unlocked)
        else -> null to null
    }

    val trackerState = tracker.value()
    val atHome = trackerState == "home"
    val location = when (trackerState) {
        null -> null
        "home" -> tr(R.string.cmn_home)
        "not_home" -> tr(R.string.car_away)
        else -> trackerState.replaceFirstChar { it.uppercase(Locale.GERMAN) }
    }

    val open = openParts(mine, name)
    val tyres = tyres(mine)
    val services = services(suffix("_condition_based_service"))
    val warnings = buildList {
        checkControl(suffix("_check_control_meldungen")).forEach { add(it) }
        if (open.isNotEmpty() && !driving) add(CarWarning(tr(R.string.car_open_suffix, open.joinToString(", "))))
        if (locked == false && !driving) add(CarWarning(lockText ?: tr(R.string.car_unlocked)))
        tyres.filter { it.low }.forEach { t ->
            add(CarWarning(tr(R.string.car_tyre_low, tyreLabel(t.position)), tr(R.string.car_tyre_detail, bar(t.kPa), bar(t.targetKPa)), severe = true))
        }
        services.filterNot { it.ok }.forEach { s -> add(CarWarning(tr(R.string.car_service_due, s.title), s.due?.let { tr(R.string.car_until, it) })) }
        if (fuel != null && fuel <= 15) add(CarWarning(tr(R.string.car_fuel_low), "$fuel %" + (range?.let { tr(R.string.car_range_km, it) } ?: ""), severe = true))
        if (charge != null && charge <= 15 && !charging) add(CarWarning(tr(R.string.car_battery_low), "$charge %", severe = true))
        if ((suffix("_notwendigkeit_einer_batterienachladung")?.number() ?: 0.0) > 0) add(CarWarning(tr(R.string.car_charge_battery), tr(R.string.car_charge_hint)))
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

private fun bar(kPa: Int?): String = if (kPa == null) "–" else "%.1f".format(AppLanguage.locale, kPa / 100.0)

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
        val driver = side == "Fahrerseite"
        val base = AppText.get(when {
            kind == "Tür" -> if (driver) R.string.carapp_part_driver_door else R.string.carapp_part_passenger_door
            else -> if (driver) R.string.carapp_part_driver_window else R.string.carapp_part_passenger_window
        })
        return if (row == "hinten") AppText.get(R.string.carapp_part_rear_suffix, base) else base
    }
    return when {
        core.startsWith("Kofferraum") -> AppText.get(R.string.carapp_part_trunk)
        core == "Schiebedachs" || core.startsWith("Schiebedach") -> AppText.get(R.string.carapp_part_sunroof)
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

private val ServiceNames: Map<String, Int> = mapOf(
    "brake fluid" to R.string.carapp_svc_brake_fluid,
    "statutory vehicle inspection" to R.string.carapp_svc_inspection,
    "engine oil" to R.string.carapp_svc_oil,
    "vehicle check" to R.string.carapp_svc_check,
    "brake pads front" to R.string.carapp_svc_pads_front,
    "brake pads rear" to R.string.carapp_svc_pads_rear,
    "front brake pad" to R.string.carapp_svc_pads_front,
    "rear brake pad" to R.string.carapp_svc_pads_rear,
    "emission test" to R.string.carapp_svc_emission,
    "tire inspection" to R.string.carapp_svc_tires,
    "microfilter" to R.string.carapp_svc_microfilter,
    "coolant" to R.string.carapp_svc_coolant,
)

private fun services(sensor: JSONObject?): List<CarService> {
    val items = sensor?.attrs()?.optJSONArray("items") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val o = items.optJSONObject(i) ?: return@mapNotNull null
        val raw = o.text("title") ?: return@mapNotNull null
        CarService(
            title = ServiceNames[raw.lowercase(Locale.ROOT)]?.let { AppText.get(it) } ?: raw,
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
    return if (count > 0) listOf(CarWarning(if (count == 1) tr(R.string.car_one_message) else tr(R.string.car_messages, count), tr(R.string.car_details_in_car), severe = true)) else emptyList()
}

/** „vor 12 Min“, „vor 3 Std“, „vor 2 Tagen“. */
fun carAge(updated: Instant?, now: Instant): String? {
    updated ?: return null
    val d = Duration.between(updated, now).coerceAtLeast(Duration.ZERO)
    return when {
        d.toMinutes() < 1 -> tr(R.string.cmn_just_now)
        d.toMinutes() < 60 -> tr(R.string.cmn_min_ago, d.toMinutes())
        d.toHours() < 24 -> tr(R.string.cmn_h_ago, d.toHours())
        d.toDays() == 1L -> tr(R.string.cmn_one_day_ago)
        else -> tr(R.string.cmn_days_ago, d.toDays())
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
    val title = if (fuel != null) tr(R.string.car_refuel_soon) else tr(R.string.car_charge_soon)
    val subtitle = listOfNotNull(tr(R.string.car_at_percent, car.name.substringBefore(' '), percent), car.rangeKm?.let { tr(R.string.car_km_range, it) }).joinToString(" · ")
    return LiveActivity(
        id = CarLiveId,
        title = title,
        subtitle = subtitle,
        icon = if (fuel != null) "mdi:gas-station" else "mdi:ev-station",
        accent = if (percent <= 10) 0xFFFF453AL else 0xFFFF9F0AL,
        progress = percent / 100f,
        priority = 5,
        details = offers.map { o -> listOfNotNull(o.fuel.label, fuelPrice(o.price) + " €", o.station.title, o.station.city, fuelDistance(o.distanceKm)).joinToString(" · ") },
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

    /** Beispielfoto für die Demo ohne Home Assistant (Wikimedia Commons, CC0, freigestellt); wird in [init] geladen. */
    private var demoImage by mutableStateOf<ImageBitmap?>(null)

    /** Fahrzeugbild für Kachel, Face und App: ein eigenes Bild hat Vorrang, sonst das aus Home Assistant. */
    val image: ImageBitmap? get() = customImage ?: haImage ?: if (HaConfigured.value) null else demoImage

    /** Ob ein eigenes Bild gewählt ist. */
    val hasCustomImage: Boolean get() = customImage != null

    /** Lädt ein früher gewähltes eigenes Bild. */
    fun init(context: Context) {
        if (customFile != null) return
        val f = File(context.applicationContext.filesDir, "car_image.png").also { customFile = it }
        if (demoImage == null) demoImage = runCatching { BitmapFactory.decodeResource(context.resources, de.heimdash.R.drawable.demo_car)?.asImageBitmap() }.getOrNull()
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
        HomeAssistant.status != HaStatus.Connected -> tr(R.string.fuel_wait_ha)
        hiddenSources.isNotEmpty() -> locked
        else -> tr(R.string.car_setup)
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

/** Erfundenes Auto für die Demo ohne Home Assistant: zu Hause, alles in Ordnung, ohne Standort. */
private fun demoCar() = CarSnapshot(
    vin = "DEMO0000000000000",
    name = AppText.get(R.string.carapp_demo_name),
    model = "iX5 Hydrogen",
    color = AppText.get(R.string.carapp_demo_color),
    fuelPercent = 68,
    chargePercent = 85,
    rangeKm = 640,
    electricRangeKm = 52,
    odometerKm = 23480,
    locked = true,
    lockText = AppText.get(R.string.carapp_demo_locked),
    atHome = true,
    location = AppText.get(R.string.carapp_demo_home),
    tyres = TyrePositions.map { CarTyre(it, 240, 250) },
    services = listOf(
        CarService(AppText.get(R.string.carapp_svc_oil), "11/2027", 18200, true),
        CarService(AppText.get(R.string.carapp_svc_brake_fluid), "03/2028", 31000, true),
        CarService(AppText.get(R.string.carapp_svc_inspection), "04/2028", null, true),
    ),
    updated = Instant.now(),
)


/** Anzeigename einer Reifenposition; der Schlüssel (`vorne links` …) bleibt unverändert. */
fun tyreLabel(position: String): String = AppText.get(when (position) {
    "vorne links" -> R.string.carapp_tyre_fl
    "vorne rechts" -> R.string.carapp_tyre_fr
    "hinten links" -> R.string.carapp_tyre_rl
    else -> R.string.carapp_tyre_rr
})
