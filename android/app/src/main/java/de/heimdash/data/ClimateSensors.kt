package de.heimdash.data

import de.heimdash.AppLanguage

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Ein Temperatursensor in einem Raum, für die Raumklima-Kachel des Home-Faces. [id] ist die Entity-ID des
 * Temperatursensors; [humidity] kommt vom Luftfeuchtigkeitssensor desselben Geräts oder, wenn das Gerät keinen
 * hat, vom einzigen im selben Raum. [paired] heißt: beides kommt vom selben Gerät, also ein echter Raumklimasensor
 * (etwa Aqara) und nicht die Düse eines 3D-Druckers. Nur solche zeigt „Automatisch“.
 */
data class ClimateSensor(
    val id: String,
    val name: String,
    val roomId: String,
    val temperature: Float?,
    val humidity: Float?,
    val paired: Boolean = humidity != null,
)

/** „Automatisch“: je Raum der erste Raumklimasensor mit Luftfeuchtigkeit am selben Gerät. */
fun automaticClimate(sensors: List<ClimateSensor>, allowed: (String) -> Boolean): List<String> =
    sensors.filter { it.paired && allowed(it.id) && it.roomId != HomeAssistant.NO_ROOM }.distinctBy { it.roomId }.map { it.id }

/** Temperatur wie im Apple-Widget: eine Nachkommastelle, Komma, Gradzeichen; „–“ ohne Messwert. */
fun formatRoomTemp(value: Float?): String = when (value) {
    null -> "–"
    else -> "%.1f°".format(AppLanguage.locale, value)
}

/** Luftfeuchtigkeit ganzzahlig, z. B. „52 %“. */
fun formatHumidity(value: Float): String = "${value.roundToInt()} %"

/** Rohdaten eines Sensors aus Home Assistant, unabhängig von JSON, damit [climateSensors] testbar bleibt. */
data class SensorReading(
    val id: String,
    val name: String,
    val deviceClass: String?,
    val value: Float?,
    val deviceId: String?,
    val roomId: String?,
)

/**
 * Temperatursensoren mit Raum und passender Luftfeuchtigkeit. Sensoren ohne Raum bleiben draußen: Die Kachel heißt
 * wie der Raum. Reihenfolge nach Raum, dann Name.
 */
fun climateSensors(readings: List<SensorReading>, roomOrder: List<String>): List<ClimateSensor> {
    val humidities = readings.filter { it.deviceClass == "humidity" && it.roomId != null }
    val byDevice = humidities.filter { it.deviceId != null }.groupBy { it.deviceId }
    val byRoom = humidities.groupBy { it.roomId }
    val order = roomOrder.withIndex().associate { it.value to it.index }
    return readings
        .filter { it.deviceClass == "temperature" && it.roomId != null }
        .map { t ->
            val sameDevice = t.deviceId?.let { byDevice[it]?.firstOrNull() }
            val humidity = sameDevice ?: byRoom[t.roomId]?.singleOrNull()
            // Gerundet wie angezeigt: Sensoren melden oft Hundertstel, die Kachel soll nur bei sichtbarer Änderung neu zeichnen.
            ClimateSensor(
                t.id, t.name, t.roomId!!,
                t.value?.let { (it * 10f).roundToInt() / 10f },
                humidity?.value?.let { it.roundToInt().toFloat() },
                paired = sameDevice != null,
            )
        }
        .sortedWith(compareBy({ order[it.roomId] ?: Int.MAX_VALUE }, { it.name }))
}

/** Plausible Raumluft: Kühlschrank, Gefriertruhe, Backofen und Druckerdüse fallen heraus. */
private val IndoorRange = 10f..35f

/**
 * Temperatur eines Raums für die Raum-Kachel, oder null. Zuerst ein echter Raumklimasensor ([ClimateSensor.paired]),
 * dann die gemessene Temperatur eines Thermostats im Raum ([Device.current]), zuletzt ein anderer Temperatursensor
 * mit Raum. Nur freigegebene Entitäten und nur Werte im Bereich der Raumluft.
 */
fun roomTemperature(roomId: String, sensors: List<ClimateSensor>, devices: List<Device>, allowed: (String) -> Boolean): Float? {
    if (roomId == HomeAssistant.NO_ROOM) return null
    val inRoom = sensors.filter { it.roomId == roomId && allowed(it.id) && it.temperature != null && it.temperature in IndoorRange }
    inRoom.firstOrNull { it.paired }?.let { return it.temperature }
    devices.firstOrNull { it.roomId == roomId && it.kind == DeviceKind.Climate && allowed(it.id) && it.current != null && it.current in IndoorRange }
        ?.let { return it.current }
    return inRoom.firstOrNull()?.temperature
}
