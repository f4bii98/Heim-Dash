package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** A null price interrupts the step chart while the station has no quote. */
data class FuelSample(val time: Long, val price: Double?)

fun fuelSamples(rows: JSONArray, start: Long, end: Long): List<FuelSample> = buildList {
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val at = row.optDouble("lc", row.optDouble("lu", Double.NaN))
        if (!at.isFinite() || at > end) continue
        val price = row.optString("s").toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
        val point = FuelSample(maxOf(start, at.toLong()), price)
        if (lastOrNull()?.time == point.time) removeAt(lastIndex)
        if (isEmpty() || last().price != price) add(point)
    }
}

suspend fun fuelHistory(sensor: String, start: Long, end: Long): List<FuelSample> {
    require(HomeAssistant.entityState(sensor)?.let(::isFuelSensor) == true)
    val response = HomeAssistant.musicRequest(JSONObject()
        .put("type", "history/history_during_period")
        .put("entity_ids", JSONArray().put(sensor))
        .put("start_time", Instant.ofEpochSecond(start).toString())
        .put("end_time", Instant.ofEpochSecond(end).toString())
        .put("include_start_time_state", true)
        .put("significant_changes_only", false)
        .put("minimal_response", true)
        .put("no_attributes", true))
    return fuelSamples(response.getJSONObject("result").optJSONArray(sensor) ?: JSONArray(), start, end)
}
