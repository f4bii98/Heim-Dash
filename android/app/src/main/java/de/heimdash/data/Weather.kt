package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

enum class Condition(@StringRes val labelRes: Int) {
    Clear(R.string.wc_clear),
    PartlyCloudy(R.string.wc_partly),
    Cloudy(R.string.wc_cloudy),
    Fog(R.string.wc_fog),
    Drizzle(R.string.wc_drizzle),
    Rain(R.string.wc_rain),
    HeavyRain(R.string.wc_heavy_rain),
    Thunder(R.string.wc_thunder),
    Snow(R.string.wc_snow),;

    val label: String get() = tr(labelRes)

}

/** Ein Eintrag der stündlichen Vorhersage. Sonnenauf- und -untergang stehen als eigene Einträge dazwischen. */
sealed interface HourEntry {
    val time: LocalDateTime

    data class Hour(
        override val time: LocalDateTime,
        val condition: Condition,
        val temp: Int,
        val precipChance: Int,
        val night: Boolean,
    ) : HourEntry

    data class Sun(override val time: LocalDateTime, val rise: Boolean) : HourEntry
}

data class DayForecast(val date: LocalDate, val condition: Condition, val low: Int, val high: Int, val precipChance: Int)

data class WeatherReport(
    val location: String,
    val temp: Int,
    val condition: Condition,
    val night: Boolean,
    val high: Int,
    val low: Int,
    val summary: String,
    val hourly: List<HourEntry>,
    val daily: List<DayForecast>,
    val feelsLike: Int,
    val humidity: Int,
    val dewPoint: Int,
    val windSpeed: Int,
    val windGust: Int,
    val windDegrees: Int,
    val uvIndex: Int,
    val visibilityKm: Int,
    val pressure: Int,
    val pressureRising: Boolean,
    val precipLast24: Int,
    val precipNext24: Int,
    val sunrise: LocalTime,
    val sunset: LocalTime,
    val airQuality: Int,
)

fun windDirection(degrees: Int): String =
    listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")[((degrees % 360 + 22) / 45) % 8]

fun uvLabel(index: Int) = when {
    index <= 2 -> tr(R.string.uv_low)
    index <= 5 -> tr(R.string.uv_moderate)
    index <= 7 -> tr(R.string.uv_high)
    index <= 10 -> tr(R.string.uv_very_high)
    else -> tr(R.string.uv_extreme)
}

fun airQualityLabel(index: Int) = when {
    index <= 20 -> tr(R.string.aq_very_good)
    index <= 40 -> tr(R.string.aq_good)
    index <= 60 -> tr(R.string.uv_moderate)
    index <= 80 -> tr(R.string.aq_poor)
    else -> tr(R.string.aq_very_poor)
}

/**
 * Demo-Wetter, solange [WeatherService] noch keine echten Werte hat (kein Ort, keine Verbindung).
 * Die Werte hängen nur von der Uhrzeit ab, damit Face, Widget und App dasselbe zeigen.
 */
fun demoWeather(now: LocalDateTime = LocalDateTime.now()): WeatherReport {
    val sunrise = LocalTime.of(7, 45)
    val sunset = LocalTime.of(18, 12)
    fun isNight(t: LocalDateTime) = t.toLocalTime() !in sunrise..sunset
    // Tagesgang: Tiefpunkt kurz vor Sonnenaufgang, Höchstwert um 15 Uhr.
    fun tempAt(t: LocalDateTime): Int {
        val h = t.hour + t.minute / 60f
        return (12.5f - 3.5f * cos((h - 4f) / 24f * 2f * PI.toFloat())).roundToInt().coerceIn(9, 16)
    }
    fun weatherAt(t: LocalDateTime): Pair<Condition, Int> = when (t.hour) {
        in 0..5 -> Condition.Cloudy to 10
        in 6..9 -> Condition.Fog to 0
        in 10..14 -> Condition.PartlyCloudy to 0
        in 15..16 -> Condition.Cloudy to 20
        in 17..19 -> Condition.Rain to 70
        20 -> Condition.Drizzle to 40
        else -> Condition.Cloudy to 20
    }

    val start = now.withMinute(0).withSecond(0).withNano(0)
    val hours = (0 until 25).map { i ->
        val t = start.plusHours(i.toLong())
        val (condition, chance) = weatherAt(t)
        HourEntry.Hour(t, condition, tempAt(t), chance, isNight(t))
    }
    val sunEvents = (0..1).flatMap { d ->
        val day = now.toLocalDate().plusDays(d.toLong())
        listOf(HourEntry.Sun(day.atTime(sunrise), rise = true), HourEntry.Sun(day.atTime(sunset), rise = false))
    }.filter { it.time > now && it.time < hours.last().time }
    val hourly = (hours + sunEvents).sortedBy { it.time }

    val today = now.toLocalDate()
    val days = listOf(
        Triple(Condition.Rain, 9 to 16, 70),
        Triple(Condition.Cloudy, 8 to 14, 30),
        Triple(Condition.HeavyRain, 7 to 12, 90),
        Triple(Condition.Rain, 6 to 11, 60),
        Triple(Condition.PartlyCloudy, 4 to 12, 10),
        Triple(Condition.Clear, 2 to 13, 0),
        Triple(Condition.Clear, 3 to 14, 0),
        Triple(Condition.Fog, 5 to 13, 10),
        Triple(Condition.Cloudy, 7 to 15, 20),
        Triple(Condition.Thunder, 9 to 17, 50),
    )
    val daily = days.mapIndexed { i, (condition, range, chance) ->
        DayForecast(today.plusDays(i.toLong()), condition, range.first, range.second, chance)
    }

    val (condition, _) = weatherAt(now)
    return WeatherReport(
        location = tr(R.string.dh_home),
        temp = tempAt(now),
        condition = condition,
        night = isNight(now),
        high = 16,
        low = 9,
        summary = tr(R.string.wd_summary),
        hourly = hourly,
        daily = daily,
        feelsLike = tempAt(now) - 2,
        humidity = 76,
        dewPoint = 10,
        windSpeed = 12,
        windGust = 34,
        windDegrees = 230,
        uvIndex = if (isNight(now)) 0 else 2,
        visibilityKm = 24,
        pressure = 1016,
        pressureRising = false,
        precipLast24 = 0,
        precipNext24 = 6,
        sunrise = sunrise,
        sunset = sunset,
        airQuality = 21,
    )
}
