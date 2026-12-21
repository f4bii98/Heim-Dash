package de.heimdash.data

import de.heimdash.ui.AppText
import de.heimdash.AppLanguage

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Spritpreise aus Home Assistant. Quelle ist die Integration „Tankerkönig“: Jede Tankstelle im Umkreis des Zuhauses
 * bekommt je Sorte einen Sensor (Preis als Zustand, nicht erreichbar, wenn die Tankstelle zu hat) mit den Attributen
 * `fuel_type`, `station_name`, `brand`, `street`, `house_number`, `city`, `latitude` und `longitude`. Jede andere
 * Quelle mit denselben Attributen funktioniert genauso.
 */
enum class FuelType(val label: String) { E5("Super E5"), E10("Super E10"), Diesel("Diesel") }

data class FuelStation(
    val key: String,
    val name: String,
    val brand: String?,
    val street: String?,
    val latitude: Double?,
    val longitude: Double?,
    /** Preise je Sorte in Euro; fehlt eine Sorte, führt die Tankstelle sie nicht oder hat gerade zu. */
    val prices: Map<FuelType, Double>,
    val city: String? = null,
    val sensors: Map<FuelType, String> = emptyMap(),
) {
    /** Marke, sonst Name: „Aral“. */
    val title: String get() = brand ?: name
    val address: String? get() = listOfNotNull(street, city).joinToString(", ").ifEmpty { null }
}

data class FuelOffer(val station: FuelStation, val fuel: FuelType, val price: Double, val distanceKm: Double?)

private fun fuelTypeOf(raw: String?): FuelType? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
    "e5" -> FuelType.E5
    "e10" -> FuelType.E10
    "diesel" -> FuelType.Diesel
    else -> null
}

private fun JSONObject.text(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
private fun JSONObject.coordinate(key: String): Double? = if (!has(key) || isNull(key)) null else optDouble(key, Double.NaN).takeUnless { it.isNaN() }

/** Ob [state] ein Preis-Sensor einer Tankstelle ist. */
fun isFuelSensor(state: JSONObject): Boolean {
    if (!state.optString("entity_id").startsWith("sensor.")) return false
    val a = state.optJSONObject("attributes") ?: return false
    return fuelTypeOf(a.text("fuel_type")) != null && (a.text("station_name") != null || a.text("brand") != null)
}

/** Fasst die Preis-Sensoren zu Tankstellen zusammen. Rein, damit testbar. */
fun parseFuelStations(states: Collection<JSONObject>): List<FuelStation> {
    class Acc(val name: String, val brand: String?, val street: String?, val city: String?, val lat: Double?, val lon: Double?) {
        val sensors = mutableMapOf<FuelType, String>()
        val prices = LinkedHashMap<FuelType, Double>()
    }
    val groups = LinkedHashMap<String, Acc>()
    for (s in states) {
        if (!isFuelSensor(s)) continue
        val a = s.optJSONObject("attributes") ?: continue
        val fuel = fuelTypeOf(a.text("fuel_type")) ?: continue
        val name = a.text("station_name") ?: a.text("brand") ?: continue
        val lat = a.coordinate("latitude")
        val lon = a.coordinate("longitude")
        val key = listOf(name, a.text("street"), lat, lon).joinToString("|")
        val street = listOfNotNull(a.text("street"), a.text("house_number")).joinToString(" ").ifEmpty { null }
        val city = a.text("city")
        val acc = groups.getOrPut(key) { Acc(name, a.text("brand"), street, city, lat, lon) }
        acc.sensors[fuel] = s.getString("entity_id")
        s.optString("state").toDoubleOrNull()?.takeIf { it > 0.0 }?.let { acc.prices[fuel] = it }
    }
    return groups.map { (key, g) -> FuelStation(key, g.name, g.brand, g.street, g.lat, g.lon, g.prices, g.city, g.sensors) }
}

/** Abstand in Kilometern (Luftlinie). */
fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}

/** Die günstigsten geöffneten Tankstellen für [fuel], bei gleichem Preis die nähere zuerst; [origin] = (Breite, Länge). */
fun nearestOffers(stations: List<FuelStation>, fuel: FuelType, origin: Pair<Double, Double>?, limit: Int): List<FuelOffer> =
    stations.mapNotNull { st ->
        val price = st.prices[fuel] ?: return@mapNotNull null
        val d = if (origin != null && st.latitude != null && st.longitude != null) distanceKm(origin.first, origin.second, st.latitude, st.longitude) else null
        FuelOffer(st, fuel, price, d)
    }.sortedWith(compareBy<FuelOffer>({ it.price }, { it.distanceKm ?: Double.MAX_VALUE })).take(limit)

/** Welche Sorte zum Motor passt: Diesel-Motorcodes von BMW (B47, B57, N47, N57, B37), sonst Super E10. */
fun defaultFuel(engineCode: String?): FuelType {
    val e = engineCode?.uppercase(Locale.ROOT) ?: return FuelType.E10
    return if (listOf("B47", "B57", "N47", "N57", "B37").any { e.startsWith(it) }) FuelType.Diesel else FuelType.E10
}

/** „1,729“ */
fun fuelPrice(price: Double): String = "%.3f".format(AppLanguage.locale, price)

/** „2,1 km“, unter 1 km „650 m“. */
fun fuelDistance(km: Double?): String? = km?.let { if (it < 1.0) "${(it * 100).toInt() * 10} m" else "%.1f km".format(AppLanguage.locale, it) }

/** Spritpreise aus Home Assistant für Kachel, Auto-Face und Auto-App. */
object FuelPrices {
    private var prefs: SharedPreferences? = null

    private var realStations by mutableStateOf<List<FuelStation>>(emptyList())

    /** Tankstellen aus Home Assistant; ohne Zugang erfundene Beispiele für die Demo. */
    val stations: List<FuelStation> get() = if (HaConfigured.value) realStations else DemoStations

    /** Preis-Sensoren, die Home Assistant kennt, HeimDash aber nicht sehen darf (Freigabe fehlt). */
    var hiddenSources by mutableStateOf<List<String>>(emptyList())
        private set

    private var realSource by mutableStateOf(false)

    /** Ob Preise da sind (in der Demo immer). */
    val hasSource: Boolean get() = realSource || !HaConfigured.value

    /** Gewählte Sorte; null, solange keine gewählt ist (dann passend zum Auto). */
    var choice by mutableStateOf<FuelType?>(null)
        private set

    var home by mutableStateOf<Pair<Double, Double>?>(null)
        private set
    val carLocation get() = Car.snapshot?.let { c ->
        if (c.latitude != null && c.longitude != null) c.latitude to c.longitude else null
    }
    var favorites by mutableStateOf(emptySet<String>())
        private set
    var useCar by mutableStateOf(false)
        private set
    val fromCar get() = carLocation != null && (useCar || home == null)
    val location get() = if (fromCar) carLocation else home

    fun chooseOrigin(car: Boolean) {
        useCar = car
        prefs?.edit()?.putBoolean("useCar", car)?.apply()
    }

    fun toggleFavorite(key: String) {
        favorites = if (key in favorites) favorites - key else favorites + key
        prefs?.edit()?.putStringSet("favorites", favorites)?.apply()
    }

    var homeMap by mutableStateOf(false)
        private set

    fun toggleHomeMap() {
        homeMap = !homeMap
        prefs?.edit()?.putBoolean("homeMap", homeMap)?.apply()
    }

    fun homeResults(): List<StationResult> {
        val pinned = stations.filter { it.key in favorites }
        return findStations(pinned.ifEmpty { stations }, fuel, location, false, null, null)
    }

    private var lastKey = ""

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("fuel", Context.MODE_PRIVATE)
        prefs = p
        favorites = p.getStringSet("favorites", null).orEmpty().toSet()
        homeMap = p.getBoolean("homeMap", false)
        useCar = p.getBoolean("useCar", false)
        choice = p.getString("fuel", null)?.let { n -> FuelType.entries.firstOrNull { it.name == n } }
    }

    /** Die Sorte, die gezeigt wird: die gewählte, sonst nach dem Motor des Autos. */
    val fuel: FuelType get() = choice ?: defaultFuel(Car.snapshot?.engine)

    fun select(type: FuelType) {
        choice = type
        prefs?.edit()?.putString("fuel", type.name)?.apply()
    }

    /** Nächste Sorte in der Reihenfolge E5, E10, Diesel (langes Drücken auf der Kachel). */
    fun cycle() = select(FuelType.entries[(fuel.ordinal + 1) % FuelType.entries.size])

    /** Von wo aus die Nähe zählt: das Auto, wenn es seinen Standort meldet, sonst das Zuhause. */
    private fun origin() = carLocation ?: home

    fun offers(limit: Int): List<FuelOffer> = nearestOffers(stations, fuel, origin(), limit)

    internal fun onHomeAssistant(allowed: Collection<JSONObject>, all: Collection<JSONObject>) {
        val shown = allowed.filter(::isFuelSensor)
        val shownIds = shown.mapTo(HashSet()) { it.optString("entity_id") }
        val hidden = all.filter(::isFuelSensor).map { it.optString("entity_id") }.filterNot { it in shownIds }.sorted()
        if (hidden != hiddenSources) hiddenSources = hidden
        if (shown.isNotEmpty() != realSource) realSource = shown.isNotEmpty()
        home = all.firstOrNull { it.optString("entity_id") == "zone.home" }?.optJSONObject("attributes")?.let { a ->
            val lat = a.coordinate("latitude")
            val lon = a.coordinate("longitude")
            if (lat != null && lon != null) lat to lon else null
        }
        val key = shown.joinToString("|") { it.optString("entity_id") + "@" + it.optString("last_updated") }
        if (key == lastKey) return
        lastKey = key
        val next = parseFuelStations(shown)
        if (next != realStations) realStations = next
    }

    /** Hinweis, solange keine Preise da sind. */
    fun missingText(locked: String): String = when {
        HomeAssistant.status != HaStatus.Connected -> tr(R.string.fuel_wait_ha)
        hiddenSources.isNotEmpty() -> locked
        else -> tr(R.string.fuel_setup)
    }
}

/** Erfundene Tankstellen für die Demo ohne Home Assistant, ohne Standort. */
private val DemoStations = listOf(
    FuelStation("demo-1", AppText.get(R.string.carapp_demo_station, AppText.get(R.string.carapp_demo_dir_1)), "Beispiel", AppText.get(R.string.carapp_demo_addr_1), null, null,
        mapOf(FuelType.E5 to 1.789, FuelType.E10 to 1.729, FuelType.Diesel to 1.639)),
    FuelStation("demo-2", AppText.get(R.string.carapp_demo_station, AppText.get(R.string.carapp_demo_dir_2)), "Muster-Energie", AppText.get(R.string.carapp_demo_addr_2), null, null,
        mapOf(FuelType.E5 to 1.809, FuelType.E10 to 1.749, FuelType.Diesel to 1.659)),
    FuelStation("demo-3", AppText.get(R.string.carapp_demo_station, AppText.get(R.string.carapp_demo_dir_3)), "Demo-Oil", AppText.get(R.string.carapp_demo_addr_3), null, null,
        mapOf(FuelType.E5 to 1.819, FuelType.E10 to 1.759, FuelType.Diesel to 1.679)),
)


data class StationResult(val station: FuelStation, val price: Double?, val km: Double?)

fun findStations(
    stations: List<FuelStation>, type: FuelType, origin: Pair<Double, Double>?,
    nearest: Boolean, radius: Int?, favoritesOnly: Set<String>?,
): List<StationResult> {
    val results = stations.mapNotNull { station ->
        if (favoritesOnly != null && station.key !in favoritesOnly) return@mapNotNull null
        val km = if (origin != null && station.latitude != null && station.longitude != null)
            distanceKm(origin.first, origin.second, station.latitude, station.longitude) else null
        if (radius != null && (km == null || km > radius)) return@mapNotNull null
        StationResult(station, station.prices[type], km)
    }
    val byPrice = compareBy<StationResult> { it.price ?: Double.MAX_VALUE }
    val byDistance = compareBy<StationResult> { it.km ?: Double.MAX_VALUE }
    return results.sortedWith(if (nearest) byDistance.then(byPrice) else byPrice.then(byDistance))
}
