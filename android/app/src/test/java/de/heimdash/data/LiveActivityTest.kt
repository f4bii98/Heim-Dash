package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class LiveActivityTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun state(id: String, state: String = "on", vararg attrs: Pair<String, Any?>) = JSONObject()
        .put("entity_id", id)
        .put("state", state)
        .put("attributes", JSONObject().apply { attrs.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } })

    private fun parse(json: JSONObject) = LiveActivityContract.parse(json, zone)

    @Test
    fun onlyMarkedEntitiesAreActivities() {
        assertNull(parse(state("sensor.a", "on", "title" to "x")))
        assertNull(parse(state("sensor.a", "on", "heimdash_live" to false)))
        assertEquals("sensor.a", parse(state("sensor.a", "on", "heimdash_live" to true))?.id)
        assertEquals("sensor.a", parse(state("sensor.a", "on", "heimdash_live" to "true"))?.id)
    }

    @Test
    fun parsesFullContract() {
        val a = parse(
            state(
                "sensor.pendeln", "driving",
                "heimdash_live" to true,
                "title" to "Heimweg",
                "subtitle" to "A3",
                "icon" to "mdi:car",
                "accent" to "#30D158",
                "progress" to 0.4,
                "steps" to JSONArray(listOf("Arbeit", "¼", "½", "¾", "Zuhause")),
                "step" to 1,
                "eta" to "2026-11-06T17:24:00+01:00",
                "priority" to 7,
                "details" to JSONArray(listOf("Noch 12 km")),
                "expires" to "2026-11-06 18:00:00+01:00",
            ),
        )!!
        assertEquals("Heimweg", a.title)
        assertEquals("A3", a.subtitle)
        assertEquals("mdi:car", a.icon)
        assertEquals(0xFF30D158, a.accent)
        assertEquals(0.4f, a.fraction!!, 1e-4f)
        assertEquals(5, a.steps.size)
        assertEquals(1, a.currentStep)
        assertEquals(Instant.parse("2026-11-06T16:24:00Z"), a.eta)
        assertEquals(7, a.priority)
        assertEquals(listOf("Noch 12 km"), a.details)
        assertEquals(Instant.parse("2026-11-06T17:00:00Z"), a.expires)
    }

    @Test
    fun titleFallsBackToFriendlyName() {
        assertEquals("Pendeln", parse(state("sensor.p", "on", "heimdash_live" to true, "friendly_name" to "Pendeln"))!!.title)
        assertEquals("p", parse(state("sensor.p", "on", "heimdash_live" to true))!!.title)
    }

    @Test
    fun hiddenStatesAndExpiry() {
        val now = Instant.parse("2026-11-06T16:00:00Z")
        for (s in listOf("off", "idle", "inactive", "unknown", "unavailable", "OFF")) {
            assertFalse(s, parse(state("sensor.a", s, "heimdash_live" to true))!!.isVisible(now))
        }
        assertTrue(parse(state("sensor.a", "driving", "heimdash_live" to true))!!.isVisible(now))
        val expired = parse(state("sensor.a", "on", "heimdash_live" to true, "expires" to "2026-11-06T15:59:00Z"))!!
        assertFalse(expired.isVisible(now))
        val future = parse(state("sensor.a", "on", "heimdash_live" to true, "expires" to "2026-11-06T17:30:00"))!!
        assertTrue(future.isVisible(now))
    }

    @Test
    fun sortsByPriorityThenRecency() {
        val now = Instant.parse("2026-11-06T16:00:00Z")
        val list = listOf(
            LiveActivity("a", "A", priority = 1, updated = Instant.parse("2026-11-06T15:00:00Z")),
            LiveActivity("b", "B", priority = 5),
            LiveActivity("c", "C", priority = 1, updated = Instant.parse("2026-11-06T15:30:00Z")),
            LiveActivity("d", "D", priority = 9, state = "off"),
        )
        assertEquals(listOf("b", "c", "a"), LiveActivityContract.visible(list, now).map { it.id })
    }

    @Test
    fun progressFromStepsAndPercent() {
        assertEquals(0.5f, LiveActivity("a", "A", steps = listOf("1", "2", "3"), step = 1).fraction!!, 1e-4f)
        assertNull(LiveActivity("a", "A").fraction)
        assertEquals(0.62f, parse(state("s.a", "on", "heimdash_live" to true, "progress" to 62))!!.fraction!!, 1e-4f)
        assertEquals(2, LiveActivity("a", "A", steps = listOf("1", "2", "3", "4", "5"), progress = 0.5f).currentStep)
    }

    @Test
    fun colors() {
        assertEquals(0xFFFF9F0A, LiveActivityContract.parseColor("orange"))
        assertEquals(0xFFFF0000, LiveActivityContract.parseColor("#f00"))
        assertEquals(0x80112233, LiveActivityContract.parseColor("80112233"))
        assertNull(LiveActivityContract.parseColor("nope"))
    }

    // Müll

    private val thu = LocalDate.of(2026, 11, 12)
    private val pickups = listOf(
        WastePickup("Gelber Sack", thu),
        WastePickup("Papier", thu),
        WastePickup("Gelber Sack", thu),
        WastePickup("Restmüll", thu.plusDays(7)),
    )

    @Test
    fun wasteWindowStartsAt15TheDayBefore() {
        assertNull(WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 11, 14, 59), zone))
        val evening = WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 11, 15, 0), zone)!!
        assertEquals("Morgen: Gelber Sack und Papier", evening.title)
        assertEquals(thu.atTime(10, 0).atZone(zone).toInstant(), evening.expires)
        assertTrue(evening.details.any { "Restmüll" in it })
    }

    @Test
    fun wasteWindowEndsAt10OnPickupDay() {
        val morning = WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 12, 9, 59), zone)!!
        assertTrue(morning.title.startsWith("Heute: "))
        assertNull(WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 12, 10, 0), zone))
        assertNull(WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 10, 18, 0), zone))
        assertNull(WasteSchedule.activity(pickups, LocalDateTime.of(2026, 11, 11, 12, 0), zone))
    }

    @Test
    fun wasteFromCalendarRows() {
        val rows = JSONArray()
            .put(JSONObject().put("summary", "Bio").put("start", "2026-11-12").put("end", "2026-11-13"))
            .put(JSONObject().put("summary", "Papier").put("start", "2026-11-13T06:00:00+01:00").put("end", "2026-11-13T07:00:00+01:00"))
        assertEquals(
            listOf(WastePickup("Bio", thu), WastePickup("Papier", thu.plusDays(1))),
            WasteSchedule.fromCalendar(rows, zone),
        )
    }

    // Events heimdash_live_activity

    private val received = Instant.parse("2026-11-06T16:00:00Z")

    private fun event(vararg fields: Pair<String, Any?>) =
        JSONObject().apply { fields.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } }

    @Test
    fun eventWithStringNumbersAndJsonList() {
        val result = LiveActivityContract.parseEvent(
            event(
                "id" to "heimweg", "state" to "driving", "title" to "Heimweg", "icon" to "mdi:car",
                "steps" to JSONArray(listOf("Arbeit", "¼", "½", "¾", "Zuhause")),
                "step" to "2", "progress" to "0.55", "priority" to "10",
                "details" to JSONArray(listOf("Noch 9 km")),
            ),
            received, zone,
        ) as LiveActivityContract.EventResult.Upsert
        val a = result.activity
        assertEquals("heimweg", a.id)
        assertEquals(2, a.step)
        assertEquals(0.55f, a.fraction!!, 1e-4f)
        assertEquals(10, a.priority)
        assertEquals(5, a.steps.size)
        assertEquals(listOf("Noch 9 km"), a.details)
    }

    @Test
    fun eventListsAsTemplateStrings() {
        val a = (LiveActivityContract.parseEvent(
            event("id" to "x", "steps" to "['Arbeit', 'Zuhause']", "details" to "[\"a\", \"b\"]"), received, zone,
        ) as LiveActivityContract.EventResult.Upsert).activity
        assertEquals(listOf("Arbeit", "Zuhause"), a.steps)
        assertEquals(listOf("a", "b"), a.details)
    }

    @Test
    fun eventDefaultTtlAndExplicitExpiry() {
        val ttl = (LiveActivityContract.parseEvent(event("id" to "x"), received, zone) as LiveActivityContract.EventResult.Upsert).activity
        assertEquals(received.plusSeconds(15 * 60), ttl.expires)
        assertTrue(ttl.isVisible(received.plusSeconds(14 * 60)))
        assertFalse(ttl.isVisible(received.plusSeconds(15 * 60)))
        val explicit = (LiveActivityContract.parseEvent(event("id" to "x", "expires" to "2026-11-06T18:00:00Z"), received, zone)
            as LiveActivityContract.EventResult.Upsert).activity
        assertEquals(Instant.parse("2026-11-06T18:00:00Z"), explicit.expires)
    }

    @Test
    fun eventEndsOrIsIgnored() {
        for (s in listOf("off", "idle", "inactive", "ended", "ENDED")) {
            assertEquals(LiveActivityContract.EventResult.Remove("heimweg"), LiveActivityContract.parseEvent(event("id" to "heimweg", "state" to s), received, zone))
        }
        assertNull(LiveActivityContract.parseEvent(event("title" to "ohne id"), received, zone))
    }

    // input_text.heimdash_live_<id>

    private fun inputText(value: String, id: String = "input_text.heimdash_live_heimweg") =
        JSONObject().put("entity_id", id).put("state", value).put("attributes", JSONObject())

    @Test
    fun inputTextWithJson() {
        val a = LiveActivityContract.fromState(
            inputText("""{"title":"Heimweg","icon":"mdi:car","progress":"0.5","step":2,"steps":["Arbeit","Zuhause"],"eta":"2026-11-06T17:24:00+01:00"}"""),
            zone,
        )!!
        assertEquals("heimweg", a.id)
        assertEquals("Heimweg", a.title)
        assertEquals(0.5f, a.fraction!!, 1e-4f)
        assertEquals(listOf("Arbeit", "Zuhause"), a.steps)
        assertFalse(a.stepIcons)
        assertEquals(Instant.parse("2026-11-06T16:24:00Z"), a.eta)
        assertTrue(a.isVisible(received))
    }

    @Test
    fun inputTextEmptyOrBroken() {
        for (v in listOf("", "off", "unknown", "unavailable", "{\"title\": ", "kein json", "[1,2]")) {
            assertNull(v, LiveActivityContract.fromState(inputText(v), zone))
        }
        assertNull(LiveActivityContract.fromState(inputText("{\"title\":\"x\"}", id = "input_text.heimdash_live_"), zone))
        assertNull(LiveActivityContract.fromState(inputText("{\"title\":\"x\"}", id = "input_text.anderes"), zone))
    }

    @Test
    fun inputTextExpiresAndState() {
        val expired = LiveActivityContract.fromState(inputText("{\"title\":\"x\",\"expires\":\"2026-11-06T15:00:00Z\"}"), zone)!!
        assertFalse(expired.isVisible(received))
        val ended = LiveActivityContract.fromState(inputText("{\"title\":\"x\",\"state\":\"off\"}"), zone)!!
        assertFalse(ended.isVisible(received))
    }

    @Test
    fun stepsAsNumber() {
        val a = LiveActivityContract.fromState(inputText("{\"title\":\"x\",\"steps\":5,\"step\":\"2\"}"), zone)!!
        assertEquals(5, a.steps.size)
        assertTrue(a.stepIcons)
        assertEquals(0.5f, a.fraction!!, 1e-4f)
        assertEquals(2, a.currentStep)
        val text = LiveActivityContract.fromState(inputText("{\"title\":\"x\",\"steps\":\"4\"}"), zone)!!
        assertEquals(4, text.steps.size)
        assertTrue(text.stepIcons)
    }

    @Test
    fun compactOffsetFromStrftime() {
        assertEquals(Instant.parse("2026-11-06T16:24:00Z"), LiveActivityContract.parseTime("2026-11-06T17:24+0100", zone))
        assertEquals(Instant.parse("2026-11-06T16:24:30Z"), LiveActivityContract.parseTime("2026-11-06T17:24:30+0100", zone))
    }

    @Test
    fun stepsWithSymbols() {
        val (labels, icons) = LiveActivityContract.steps(JSONObject("""{"steps":["work:Arbeit","Altstadt","mdi:road:B10","2. Kreisel"],"step_icons":["","town"]}"""))
        assertEquals(listOf("Arbeit", "Altstadt", "B10", "2. Kreisel"), labels)
        assertEquals(listOf("work", "town", "mdi:road", null), icons)
    }

    @Test
    fun plainStepsHaveNoSymbols() {
        val (labels, icons) = LiveActivityContract.steps(JSONObject("""{"steps":["Arbeit","Zuhause"]}"""))
        assertEquals(listOf("Arbeit", "Zuhause"), labels)
        assertTrue(icons.isEmpty())
    }

    @Test
    fun routeEntityReplacesNumberedSteps() {
        val route = LiveActivityContract.parseRoute(JSONObject().put("entity_id", "input_text.heimdash_route_heimweg").put("state", """["work:Arbeit","town:Altstadt","home:Zuhause"]"""))!!
        assertEquals(listOf("Arbeit", "Altstadt", "Zuhause"), route.first)
        assertEquals(listOf("work", "town", "home"), route.second)
        assertNull(LiveActivityContract.parseRoute(JSONObject().put("state", "")))
    }
}
