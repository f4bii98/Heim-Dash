package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class CameraEventsTest {
    private val since = Instant.parse("2026-11-14T00:00:00Z")
    private fun t(s: String) = Instant.parse("2026-11-15T$s Z".replace(" ", "")).epochSecond.toDouble()
    private fun row(state: String, at: Double, changed: Boolean = true) =
        JSONObject().put("s", state).put(if (changed) "lc" else "lu", at)

    @Test
    fun classifiesCameraEntities() {
        assertEquals(CameraEventKind.Person, CameraEvents.classify("binary_sensor.c110_person_detection", "motion", "C110 Person Detection"))
        assertEquals(CameraEventKind.Motion, CameraEvents.classify("binary_sensor.c110_motion_alarm", "motion", null))
        assertEquals(CameraEventKind.Doorbell, CameraEvents.classify("event.haustuer_klingel", "doorbell", "Klingel"))
        assertNull(CameraEvents.classify("binary_sensor.cam_connectivity", "connectivity", null))
        assertNull(CameraEvents.classify("switch.kamera2_ir_lampe", null, "IR-Lampe"))
    }

    @Test
    fun binarySensorOnOffBecomesEventWithDuration() {
        val history = JSONObject().put(
            "binary_sensor.motion",
            JSONArray().put(row("off", t("08:00:00"))).put(row("on", t("10:00:00"))).put(row("off", t("10:00:31"))),
        )
        val events = CameraEvents.parse(history, listOf(CameraEventSource("binary_sensor.motion", CameraEventKind.Motion)), since)
        assertEquals(1, events.size)
        assertEquals(31L, events[0].durationSeconds)
    }

    @Test
    fun overlappingSensorsMergeAndPersonWins() {
        val history = JSONObject()
            .put("binary_sensor.motion", JSONArray().put(row("on", t("10:00:00"))).put(row("off", t("10:00:40"))))
            .put("binary_sensor.person", JSONArray().put(row("on", t("10:00:05"))).put(row("off", t("10:00:20"))))
        val events = CameraEvents.parse(
            history,
            listOf(CameraEventSource("binary_sensor.motion", CameraEventKind.Motion), CameraEventSource("binary_sensor.person", CameraEventKind.Person)),
            since,
        )
        assertEquals(1, events.size)
        assertEquals(CameraEventKind.Person, events[0].kind)
        assertEquals(40L, events[0].durationSeconds)
    }

    @Test
    fun stillRunningEventHasNoEnd() {
        val history = JSONObject().put("binary_sensor.motion", JSONArray().put(row("on", t("10:00:00"))))
        val events = CameraEvents.parse(history, listOf(CameraEventSource("binary_sensor.motion", CameraEventKind.Motion)), since)
        assertNull(events.single().end)
        assertEquals("läuft", CameraEvents.durationText(events.single().durationSeconds))
    }

    @Test
    fun eventEntityCountsEachNewTimestamp() {
        val history = JSONObject().put(
            "event.klingel",
            JSONArray()
                .put(row("2026-11-10T09:00:00.000+00:00", since.epochSecond.toDouble(), changed = false))
                .put(row("2026-11-15T09:30:00.000+00:00", t("09:30:00")))
                .put(row("2026-11-15T11:00:00.000+00:00", t("11:00:00"))),
        )
        val events = CameraEvents.parse(history, listOf(CameraEventSource("event.klingel", CameraEventKind.Doorbell)), since)
        assertEquals(2, events.size)
        assertEquals(Instant.parse("2026-11-15T11:00:00Z"), events[0].start)
    }

    @Test
    fun groupsTodayAndYesterday() {
        val e1 = CameraEvent(CameraEventKind.Motion, Instant.parse("2026-11-15T10:00:00Z"), null)
        val e2 = CameraEvent(CameraEventKind.Motion, Instant.parse("2026-11-14T10:00:00Z"), null)
        val days = CameraEvents.byDay(listOf(e2, e1), LocalDate.of(2026, 11, 15), ZoneOffset.UTC)
        assertEquals(listOf("Heute", "Gestern"), days.map { it.title })
    }

    @Test
    fun durationTexts() {
        assertEquals("31 Sek.", CameraEvents.durationText(31))
        assertEquals("2 Min.", CameraEvents.durationText(150))
        assertEquals("1 Std. 5 Min.", CameraEvents.durationText(3_900))
    }

    @Test
    fun shotMatchesEventStart() {
        val start = Instant.ofEpochMilli(100_000)
        assertEquals(103_000L, CameraEventShots.match(listOf(50_000, 103_000, 140_000), start))
        assertNull(CameraEventShots.match(listOf(50_000), start))
    }
}
