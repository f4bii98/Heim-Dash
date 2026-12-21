package de.heimdash.data

import de.heimdash.AppLanguage

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import java.util.Locale
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class WeatherSource(@StringRes val labelRes: Int) {
    Auto(R.string.wsrc_auto),
    HomeAssistant(R.string.wsrc_ha),
    OpenMeteo(R.string.wsrc_om),;

    val label: String get() = tr(labelRes)

}

/**
 * Werte, die die Quelle nicht geliefert hat. [WeatherReport] kennt nur Zahlen, fehlende stehen dort als 0;
 * die Wetter-App blendet diese Kacheln bzw. Zeilen aus oder zeigt „–“ statt einer falschen 0.
 */
enum class WeatherGap { AirQuality, WindGust, Visibility, UvIndex, Humidity, DewPoint, Pressure }

/** Ein Ort für Open-Meteo, aus der Ortssuche oder dem Standort von Home Assistant. */
data class WeatherPlace(val name: String, val detail: String, val latitude: Double, val longitude: Double)

/**
 * Echtes Wetter für Face, Widget und Wetter-App. Quelle ist eine `weather.*`-Entität aus Home Assistant
 * oder Open-Meteo (kostenlos, ohne Schlüssel, Daten unter CC BY 4.0). Ohne Ort und Verbindung bleibt [demoWeather].
 * Abgerufen wird alle 20 Minuten; die letzte Open-Meteo-Antwort liegt im Speicher, damit nach dem Start sofort Werte da sind.
 */
object WeatherService {
    private const val TAG = "WeatherService"
    private const val REFRESH_MS = 20 * 60 * 1000L
    private const val CACHE_MAX_AGE_MS = 3 * 60 * 60 * 1000L

    var source by mutableStateOf(WeatherSource.Auto)
        private set

    /** Gewählte `weather.*`-Entität; null nimmt die erste vorhandene. */
    var haEntity by mutableStateOf<String?>(null)
        private set

    /** Gewählter Ort für Open-Meteo; null nimmt den Standort aus Home Assistant. */
    var place by mutableStateOf<WeatherPlace?>(null)
        private set

    var report by mutableStateOf<WeatherReport?>(null)
        private set

    /**
     * Wetter eines anderen Orts, nach dem gerade per Sprache gefragt wurde. Die Wetter-App zeigt es statt des eigenen,
     * bis sie geschlossen wird ([endVisit]); der eingestellte Ort bleibt unverändert.
     */
    var visit by mutableStateOf<WeatherReport?>(null)
        private set

    /** Fehlende Werte in [report] bzw. [visit]. */
    var reportGaps by mutableStateOf<Set<WeatherGap>>(emptySet())
        private set
    var visitGaps by mutableStateOf<Set<WeatherGap>>(emptySet())
        private set

    /** Fehlende Werte des Berichts, den die Wetter-App gerade zeigt (Demo: keine). */
    val shownGaps: Set<WeatherGap> get() = when {
        visit != null -> visitGaps
        report == null -> emptySet()
        else -> reportGaps
    }

    /** Woher [report] stammt, für die Quellenangabe. */
    var provider by mutableStateOf<WeatherSource?>(null)
        private set

    var lastUpdate by mutableStateOf<LocalDateTime?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        appContext = context.applicationContext
        prefs = context.applicationContext.getSharedPreferences("weather", Context.MODE_PRIVATE)
        source = runCatching { WeatherSource.valueOf(prefs.getString("source", null) ?: "") }.getOrDefault(WeatherSource.Auto)
        haEntity = prefs.getString("ha_entity", null)
        place = prefs.getString("place", null)?.let { runCatching { placeFrom(JSONObject(it)) }.getOrNull() }
        restoreCache()
        scope.launch {
            // Neu laden, sobald sich Quelle, Ort oder die Home-Assistant-Verbindung ändern, sonst alle 20 Minuten.
            snapshotFlow { listOf(source, haEntity, place, HomeAssistant.status, HomeAssistant.coordinates, HomeAssistant.weatherEntities.isNotEmpty()) }
                .collectLatest {
                    while (true) {
                        refresh()
                        delay(REFRESH_MS)
                    }
                }
        }
    }

    /** Wetter für jetzt: echte Werte, solange vorhanden, sonst die Demo. */
    fun current(now: LocalDateTime): WeatherReport = report?.at(now) ?: demoWeather(now)

    val isDemo get() = report == null

    fun selectSource(value: WeatherSource) {
        source = value
        prefs.edit().putString("source", value.name).apply()
    }

    fun selectEntity(entityId: String?) {
        haEntity = entityId
        prefs.edit().putString("ha_entity", entityId).apply()
    }

    fun selectPlace(value: WeatherPlace?) {
        place = value
        prefs.edit().putString("place", value?.let { placeJson(it).toString() }).apply()
    }

    /** Wetter für den Ort [query] über Open-Meteo, gemerkt als [visit]; `null`, wenn es den Ort nicht gibt. */
    suspend fun lookup(query: String): WeatherReport? {
        val target = searchPlaces(query).firstOrNull() ?: return null
        val (value, gaps) = parseOpenMeteo(loadOpenMeteo(target), name = target.name)
        visitGaps = gaps
        visit = value
        return value
    }

    fun endVisit() {
        visit = null
        visitGaps = emptySet()
    }

    /** Ortssuche über die Geocoding-API von Open-Meteo. */
    suspend fun searchPlaces(query: String): List<WeatherPlace> {
        if (query.isBlank()) return emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "8")
            .addQueryParameter("language", AppLanguage.current())
            .build()
        val results = getJson(url.toString()).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { results.getJSONObject(it) }.map {
            WeatherPlace(
                name = it.getString("name"),
                detail = listOfNotNull(it.optString("admin1").takeIf(String::isNotBlank), it.optString("country").takeIf(String::isNotBlank)).joinToString(", "),
                latitude = it.getDouble("latitude"),
                longitude = it.getDouble("longitude"),
            )
        }
    }

    /** Die Quelle, die gerade tatsächlich gilt. */
    val effectiveSource: WeatherSource
        get() = when (source) {
            WeatherSource.Auto -> if (haWeatherEntity() != null) WeatherSource.HomeAssistant else WeatherSource.OpenMeteo
            else -> source
        }

    private fun haWeatherEntity(): String? {
        if (HomeAssistant.status != HaStatus.Connected) return null
        val ids = HomeAssistant.weatherEntities.map { it.first }
        return haEntity?.takeIf { it in ids } ?: ids.firstOrNull()
    }

    fun refresh() {
        scope.launch {
            runCatching {
                when (effectiveSource) {
                    WeatherSource.HomeAssistant -> {
                        // Ohne Verbindung (noch) nichts tun; die alten Werte bleiben stehen.
                        val id = haWeatherEntity() ?: return@runCatching
                        // Kennt Home Assistant keine Koordinaten, hilft der Standort des Tablets für den Ortsnamen.
                        (HomeAssistant.coordinates ?: deviceLocation()?.let { it.latitude to it.longitude })?.let { (lat, lon) -> resolveCity(lat, lon) }
                        val (value, gaps) = loadHomeAssistant(id)
                        publish(value, gaps, WeatherSource.HomeAssistant)
                    }
                    else -> {
                        val target = place ?: HomeAssistant.coordinates?.let { (lat, lon) ->
                            WeatherPlace(GenericHome, "", lat, lon)
                        } ?: deviceLocation() ?: return@runCatching
                        if (place == null) resolveCity(target.latitude, target.longitude)
                        val raw = loadOpenMeteo(target)
                        prefs.edit().putString("cache", raw.toString()).putLong("cache_time", System.currentTimeMillis()).apply()
                        val (value, gaps) = parseOpenMeteo(raw)
                        publish(value, gaps, WeatherSource.OpenMeteo)
                    }
                }
            }.onFailure {
                Log.w(TAG, "Wetter laden fehlgeschlagen", it)
                error = tr(R.string.ws_load_failed)
            }
        }
    }

    /**
     * Stadt des eigenen Standorts; der Name aus Home Assistant nur, wenn er mehr sagt als „Home“ oder „Zuhause“.
     * Die zuletzt ermittelte Stadt liegt in den Prefs und gilt schon ab dem Start ([init]). Sonst neutral „Wetter“.
     */
    private val homeLabel get() = city ?: HomeAssistant.locationName?.trim()?.takeUnless { it.isBlank() || it.lowercase(Locale.ROOT) in GenericNames } ?: tr(R.string.app_weather)
    private var city: String? = null
    private const val GenericHome = "Zuhause"
    private val GenericNames = setOf("home", "zuhause", "zu hause", "daheim", "haus", "house")

    /** Ermittelt die Stadt zu den Koordinaten über den Geocoder des Systems; gemerkt, bis sich der Ort ändert. */
    private suspend fun resolveCity(lat: Double, lon: Double) {
        val key = "%.2f,%.2f".format(Locale.ROOT, lat, lon)
        if (prefs.getString("city_key", null) == key) {
            city = prefs.getString("city", null)
            return
        }
        val found = withContext(Dispatchers.IO) {
            runCatching {
                if (!Geocoder.isPresent()) return@runCatching null
                @Suppress("DEPRECATION")
                Geocoder(appContext, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea }
            }.getOrNull()
        } ?: osmCity(lat, lon) ?: return
        city = found
        prefs.edit().putString("city_key", key).putString("city", found).apply()
    }

    /** Ohne Google-Dienste (z. B. Honor) fehlt der Geocoder des Systems; dann fragt HeimDash OpenStreetMap. */
    private suspend fun osmCity(lat: Double, lon: Double): String? = runCatching {
        val url = "https://nominatim.openstreetmap.org/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("lat", "%.3f".format(Locale.ROOT, lat))
            .addQueryParameter("lon", "%.3f".format(Locale.ROOT, lon))
            .addQueryParameter("zoom", "10")
            .addQueryParameter("accept-language", Locale.getDefault().language)
            .build().toString()
        val address = getJson(url).getJSONObject("address")
        listOf("city", "town", "village", "municipality", "county").firstNotNullOfOrNull { key -> address.optString(key).takeIf(String::isNotBlank) }
    }.onFailure { Log.w(TAG, "Ort nicht ermittelt", it) }.getOrNull()

    /** Ungefährer Standort des Tablets, falls freigegeben. */
    @SuppressLint("MissingPermission")
    private suspend fun deviceLocation(): WeatherPlace? {
        val granted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val manager = appContext.getSystemService(LocationManager::class.java) ?: return null
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        val location = last ?: providers.firstOrNull()?.let { provider ->
            withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    manager.getCurrentLocation(provider, signal, appContext.mainExecutor) { cont.resume(it) }
                }
            }
        } ?: return null
        return WeatherPlace(GenericHome, "", location.latitude, location.longitude)
    }

    private fun publish(value: WeatherReport, gaps: Set<WeatherGap>, from: WeatherSource) {
        reportGaps = gaps
        report = value
        provider = from
        lastUpdate = LocalDateTime.now()
        error = null
    }

    private fun restoreCache() {
        city = prefs.getString("city", null)
        // Ist ausdrücklich Home Assistant gewählt, keine Open-Meteo-Werte vom letzten Mal zeigen: Sonst stünden
        // bis zur Verbindung andere Werte da als danach.
        if (source == WeatherSource.HomeAssistant) return
        val raw = prefs.getString("cache", null) ?: return
        if (System.currentTimeMillis() - prefs.getLong("cache_time", 0) > CACHE_MAX_AGE_MS) return
        runCatching { parseOpenMeteo(JSONObject(raw)) }.onSuccess { (value, gaps) ->
            reportGaps = gaps
            report = value
            provider = WeatherSource.OpenMeteo
        }
    }

    // region Open-Meteo

    private suspend fun loadOpenMeteo(target: WeatherPlace): JSONObject {
        val forecast = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", target.latitude.toString())
            .addQueryParameter("longitude", target.longitude.toString())
            .addQueryParameter("current", "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m")
            .addQueryParameter("hourly", "temperature_2m,weather_code,precipitation_probability,precipitation,is_day,uv_index,visibility,dew_point_2m,pressure_msl,wind_gusts_10m")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset")
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("past_days", "1")
            .addQueryParameter("forecast_days", "10")
            .build()
        val air = "https://air-quality-api.open-meteo.com/v1/air-quality".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", target.latitude.toString())
            .addQueryParameter("longitude", target.longitude.toString())
            .addQueryParameter("current", "european_aqi")
            .build()
        val result = getJson(forecast.toString())
        val aqi = runCatching { getJson(air.toString()).optJSONObject("current")?.optDouble("european_aqi") }.getOrNull()
        return result.put("heimdash_place", placeJson(target)).put("heimdash_aqi", aqi ?: JSONObject.NULL)
    }

    private fun parseOpenMeteo(json: JSONObject, name: String? = null): Pair<WeatherReport, Set<WeatherGap>> {
        val current = json.getJSONObject("current")
        val hourly = json.getJSONObject("hourly")
        val daily = json.getJSONObject("daily")
        val hourTimes = hourly.getJSONArray("time").map { LocalDateTime.parse(it as String) }
        val now = LocalDateTime.parse(current.getString("time"))
        val nowIndex = hourTimes.indexOfLast { !it.isAfter(now) }.coerceAtLeast(0)
        fun h(name: String, i: Int) = hourly.getJSONArray(name).optDouble(i)

        val hours = hourTimes.indices.map { i ->
            HourEntry.Hour(
                time = hourTimes[i],
                condition = wmoCondition(hourly.getJSONArray("weather_code").optInt(i)),
                temp = h("temperature_2m", i).roundToInt(),
                precipChance = hourly.getJSONArray("precipitation_probability").optInt(i),
                night = hourly.getJSONArray("is_day").optInt(i, 1) == 0,
            )
        }
        val days = (0 until daily.getJSONArray("time").length()).map { i ->
            DayForecast(
                date = LocalDate.parse(daily.getJSONArray("time").getString(i)),
                condition = wmoCondition(daily.getJSONArray("weather_code").optInt(i)),
                low = daily.getJSONArray("temperature_2m_min").optDouble(i).roundToInt(),
                high = daily.getJSONArray("temperature_2m_max").optDouble(i).roundToInt(),
                precipChance = daily.getJSONArray("precipitation_probability_max").optInt(i),
            )
        }
        val sunEvents = (0 until daily.getJSONArray("time").length()).flatMap { i ->
            listOf(
                HourEntry.Sun(LocalDateTime.parse(daily.getJSONArray("sunrise").getString(i)), rise = true),
                HourEntry.Sun(LocalDateTime.parse(daily.getJSONArray("sunset").getString(i)), rise = false),
            )
        }
        val today = days.firstOrNull { it.date == now.toLocalDate() } ?: days.first()
        val todayIndex = days.indexOf(today)
        fun precipSum(from: Int, to: Int) = (from.coerceAtLeast(0) until to.coerceAtMost(hourTimes.size))
            .sumOf { h("precipitation", it).takeUnless(Double::isNaN) ?: 0.0 }
        val pressureNow = h("pressure_msl", nowIndex)
        val pressureBefore = h("pressure_msl", (nowIndex - 3).coerceAtLeast(0))
        val gust = current.optDouble("wind_gusts_10m").finite()
        val uv = h("uv_index", nowIndex).finite()
        val visibility = h("visibility", nowIndex).finite()
        val aqi = json.optDouble("heimdash_aqi").finite()
        val dew = h("dew_point_2m", nowIndex).finite()
        val humidity = current.optDouble("relative_humidity_2m").finite()
        val gaps = buildSet {
            if (aqi == null) add(WeatherGap.AirQuality)
            if (gust == null) add(WeatherGap.WindGust)
            if (uv == null) add(WeatherGap.UvIndex)
            if (visibility == null) add(WeatherGap.Visibility)
            if (dew == null) add(WeatherGap.DewPoint)
            if (humidity == null) add(WeatherGap.Humidity)
            if (pressureNow.finite() == null) add(WeatherGap.Pressure)
        }
        return WeatherReport(
            // Nur ein selbst gewählter Ort behält seinen Namen; sonst die ermittelte Stadt statt „Home“ aus Home Assistant.
            location = name ?: place?.name ?: homeLabel,
            temp = current.getDouble("temperature_2m").roundToInt(),
            condition = wmoCondition(current.getInt("weather_code")),
            night = current.optInt("is_day", 1) == 0,
            high = today.high,
            low = today.low,
            summary = summary(hours.drop(nowIndex + 1).take(24), (nowIndex until nowIndex + 12).maxOfOrNull { h("wind_gusts_10m", it).takeUnless(Double::isNaN) ?: 0.0 }?.roundToInt() ?: 0),
            hourly = (hours + sunEvents).sortedBy { it.time },
            daily = days.drop(todayIndex),
            feelsLike = current.getDouble("apparent_temperature").roundToInt(),
            humidity = humidity?.roundToInt() ?: 0,
            dewPoint = dew?.roundToInt() ?: 0,
            windSpeed = current.getDouble("wind_speed_10m").roundToInt(),
            windGust = gust?.roundToInt() ?: 0,
            windDegrees = current.getDouble("wind_direction_10m").roundToInt(),
            uvIndex = uv?.roundToInt() ?: 0,
            visibilityKm = visibility?.div(1000)?.roundToInt() ?: 0,
            pressure = pressureNow.finite()?.roundToInt() ?: 0,
            pressureRising = pressureNow >= pressureBefore,
            precipLast24 = precipSum(nowIndex - 24, nowIndex + 1).roundToInt(),
            precipNext24 = precipSum(nowIndex + 1, nowIndex + 25).roundToInt(),
            sunrise = sunEvents.firstOrNull { it.rise && it.time.toLocalDate() == now.toLocalDate() }?.time?.toLocalTime() ?: LocalTime.of(7, 0),
            sunset = sunEvents.firstOrNull { !it.rise && it.time.toLocalDate() == now.toLocalDate() }?.time?.toLocalTime() ?: LocalTime.of(19, 0),
            airQuality = aqi?.roundToInt() ?: 0,
        ) to gaps
    }

    private fun Double.finite(): Double? = takeIf { it.isFinite() }

    /** WMO-Wettercodes, wie Open-Meteo sie liefert. */
    private fun wmoCondition(code: Int) = when (code) {
        0 -> Condition.Clear
        1, 2 -> Condition.PartlyCloudy
        3 -> Condition.Cloudy
        45, 48 -> Condition.Fog
        in 51..57 -> Condition.Drizzle
        65, 67, 82 -> Condition.HeavyRain
        in 61..67, 80, 81 -> Condition.Rain
        in 71..77, 85, 86 -> Condition.Snow
        in 95..99 -> Condition.Thunder
        else -> Condition.Cloudy
    }

    // endregion

    // region Home Assistant

    private suspend fun loadHomeAssistant(entityId: String): Pair<WeatherReport, Set<WeatherGap>> {
        val state = HomeAssistant.entityState(entityId) ?: error("$entityId fehlt")
        val attrs = state.optJSONObject("attributes") ?: JSONObject()
        val zone = ZoneId.systemDefault()
        fun time(value: String) = OffsetDateTime.parse(value).atZoneSameInstant(zone).toLocalDateTime()
        val sun = HomeAssistant.entityState("sun.sun")?.optJSONObject("attributes")
        val sunrise = sun?.optString("next_rising")?.takeIf(String::isNotBlank)?.let(::time)?.toLocalTime() ?: LocalTime.of(7, 0)
        val sunset = sun?.optString("next_setting")?.takeIf(String::isNotBlank)?.let(::time)?.toLocalTime() ?: LocalTime.of(19, 0)
        fun isNight(t: LocalDateTime) = t.toLocalTime() !in sunrise..sunset

        val hourlyRaw = runCatching { HomeAssistant.weatherForecast(entityId, "hourly") }.getOrDefault(JSONArray())
        val dailyRaw = runCatching { HomeAssistant.weatherForecast(entityId, "daily") }.getOrDefault(JSONArray())
        val hours = (0 until hourlyRaw.length()).map { hourlyRaw.getJSONObject(it) }.map {
            val t = time(it.getString("datetime"))
            HourEntry.Hour(t, haCondition(it.optString("condition")), it.optDouble("temperature").roundToInt(), it.optInt("precipitation_probability"), isNight(t))
        }
        val days = (0 until dailyRaw.length()).map { dailyRaw.getJSONObject(it) }.map {
            val high = it.optDouble("temperature").roundToInt()
            DayForecast(
                time(it.getString("datetime")).toLocalDate(),
                haCondition(it.optString("condition")),
                it.optDouble("templow").takeUnless(Double::isNaN)?.roundToInt() ?: high,
                high,
                it.optInt("precipitation_probability"),
            )
        }
        val now = LocalDateTime.now()
        val sunEvents = (0..1).flatMap { d ->
            val day = now.toLocalDate().plusDays(d.toLong())
            listOf(HourEntry.Sun(day.atTime(sunrise), rise = true), HourEntry.Sun(day.atTime(sunset), rise = false))
        }
        val temp = attrs.optDouble("temperature").roundToInt()
        val today = days.firstOrNull { it.date == now.toLocalDate() }
        val next24 = hourlyRaw.let { arr -> (0 until minOf(24, arr.length())).sumOf { arr.getJSONObject(it).optDouble("precipitation").takeUnless(Double::isNaN) ?: 0.0 } }
        fun attr(name: String) = attrs.optDouble(name).takeIf { it.isFinite() }
        val gustValue = attr("wind_gust_speed")
        val gust = gustValue?.roundToInt() ?: 0
        // Luftqualität kennt die `weather`-Domäne nicht; alles andere nur, wenn die Integration es liefert.
        val gaps = buildSet {
            add(WeatherGap.AirQuality)
            if (gustValue == null) add(WeatherGap.WindGust)
            if (attr("uv_index") == null) add(WeatherGap.UvIndex)
            if (attr("visibility") == null) add(WeatherGap.Visibility)
            if (attr("humidity") == null) add(WeatherGap.Humidity)
            if (attr("dew_point") == null) add(WeatherGap.DewPoint)
            if (attr("pressure") == null) add(WeatherGap.Pressure)
        }
        return WeatherReport(
            location = homeLabel,
            temp = temp,
            condition = haCondition(state.optString("state")),
            night = isNight(now),
            high = today?.high ?: hours.take(24).maxOfOrNull { it.temp } ?: temp,
            low = today?.low ?: hours.take(24).minOfOrNull { it.temp } ?: temp,
            summary = summary(hours.take(24), gust),
            hourly = (hours + sunEvents).sortedBy { it.time },
            daily = days,
            feelsLike = attrs.optDouble("apparent_temperature").takeUnless(Double::isNaN)?.roundToInt() ?: temp,
            humidity = attrs.optDouble("humidity").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            dewPoint = attrs.optDouble("dew_point").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            windSpeed = attrs.optDouble("wind_speed").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            windGust = gust,
            windDegrees = attrs.optDouble("wind_bearing").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            uvIndex = attrs.optDouble("uv_index").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            visibilityKm = attrs.optDouble("visibility").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            pressure = attrs.optDouble("pressure").takeUnless(Double::isNaN)?.roundToInt() ?: 0,
            pressureRising = true,
            precipLast24 = 0,
            precipNext24 = next24.roundToInt(),
            sunrise = sunrise,
            sunset = sunset,
            airQuality = 0,
        ) to gaps
    }

    /** Zustände der `weather`-Domäne in Home Assistant. */
    private fun haCondition(state: String) = when (state) {
        "sunny", "clear-night" -> Condition.Clear
        "partlycloudy" -> Condition.PartlyCloudy
        "fog" -> Condition.Fog
        "rainy" -> Condition.Rain
        "pouring" -> Condition.HeavyRain
        "lightning", "lightning-rainy" -> Condition.Thunder
        "snowy", "snowy-rainy", "hail" -> Condition.Snow
        else -> Condition.Cloudy
    }

    // endregion

    /** Kurzer Satz wie „Regen ab etwa 17 Uhr. Windböen bis 34 km/h.“ */
    private fun summary(next: List<HourEntry.Hour>, gust: Int): String {
        val wet = setOf(Condition.Drizzle, Condition.Rain, Condition.HeavyRain, Condition.Thunder, Condition.Snow)
        val first = next.firstOrNull { it.condition in wet && it.precipChance >= 40 }
        val parts = mutableListOf(
            first?.let { tr(R.string.ws_from_about, it.condition.label, it.time.hour) } ?: tr(R.string.ws_dry),
        )
        if (gust >= 30) parts += tr(R.string.ws_gusts, gust)
        return parts.joinToString(" ")
    }

    private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", "HeimDash").build()).execute().use {
            check(it.isSuccessful) { "HTTP ${it.code}" }
            JSONObject(it.body.string())
        }
    }

    private fun placeJson(p: WeatherPlace) = JSONObject().put("name", p.name).put("detail", p.detail).put("lat", p.latitude).put("lon", p.longitude)
    private fun placeFrom(o: JSONObject) = WeatherPlace(o.getString("name"), o.optString("detail"), o.getDouble("lat"), o.getDouble("lon"))
    private fun JSONArray.map(transform: (Any) -> LocalDateTime) = (0 until length()).map { transform(get(it)) }
}

/** Der Bericht ab der aktuellen Stunde, damit zwischen zwei Abrufen keine vergangenen Stunden vorne stehen. */
fun WeatherReport.at(now: LocalDateTime): WeatherReport {
    val start = now.truncatedTo(ChronoUnit.HOURS)
    val hours = hourly.filter { if (it is HourEntry.Sun) it.time > now else !it.time.isBefore(start) }
    val end = hours.filterIsInstance<HourEntry.Hour>().take(25).lastOrNull()?.time ?: return this
    return copy(
        hourly = hours.filter { !it.time.isAfter(end) },
        daily = daily.filter { !it.date.isBefore(now.toLocalDate()) }.ifEmpty { daily },
    )
}
