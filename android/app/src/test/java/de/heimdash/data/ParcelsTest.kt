package de.heimdash.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ParcelsTest {
    private val zone = ZoneId.of("Europe/Berlin")

    /** Eine Sendung im Format von ha-parcel-integrations, wie sie in `parcels` steht. */
    private fun parcel(
        barcode: String,
        receiver: String = "Erika Muster",
        status: String = "in_transit",
        from: String? = "2026-12-08T00:00:00+01:00",
        to: String? = "2026-12-08T23:59:59+01:00",
        deliveredAt: String? = null,
        contents: String? = "TP-Link Archer NX200 LTE WLAN Router, 5G Router SIM-Karte | Dualband",
        carrier: String = "Amazon",
        stops: Int? = null,
    ) = JSONObject()
        .put("carrier", carrier).put("barcode", barcode).put("receiver", receiver).put("contents", contents ?: JSONObject.NULL)
        .put("status", status).put("raw_status", "Ankunft Dienstag").put("delivered", status == "delivered")
        .put("delivered_at", deliveredAt ?: JSONObject.NULL)
        .put("planned_from", from ?: JSONObject.NULL).put("planned_to", to ?: JSONObject.NULL).put("pickup", false)
        .put("raw", JSONObject().put("stops_away", stops ?: JSONObject.NULL).put("ship_to_name", receiver))

    private fun summary(id: String, vararg parcels: JSONObject, updated: String = "1") = JSONObject()
        .put("entity_id", id).put("state", "${parcels.size}").put("last_updated", updated)
        .put("attributes", JSONObject().put("parcels", JSONArray(parcels.toList())))

    @Test
    fun readsTheSharedFormat() {
        val p = parseParcel(parcel("DE1", stops = 3), zone)!!
        assertEquals(ParcelStatus.InTransit, p.status)
        assertEquals(LocalDate.of(2026, 12, 8), p.plannedDay)
        assertNull("ganzer Tag ist kein Zeitfenster", p.window)
        assertEquals(3, p.stopsAway)
        assertEquals("Erika Muster", p.receiver)
    }

    @Test
    fun showsANarrowWindow() {
        val p = parseParcel(parcel("DE1", from = "2026-12-08T10:00:00+01:00", to = "2026-12-08T14:30:00+01:00"), zone)!!
        assertEquals("10–14:30 Uhr", p.window)
    }

    @Test
    fun shortensAmazonTitles() {
        assertEquals("TP-Link Archer NX200 LTE WLAN Router", shortContents("TP-Link Archer NX200 LTE WLAN Router, 5G Router SIM-Karte | x"))
        assertEquals("Elektrischer Handwärmer 2er Set…", shortContents("Elektrischer Handwärmer 2er Set 8000mAh USB-C Wiederaufladbar，Schwarz | 3-s"))
        assertEquals("12W USB Ladegerät 4er-Pack 2,4A/5V Netzteil…", shortContents("12W USB Ladegerät 4er-Pack 2,4A/5V Netzteil Stecker auch für 1A | Lädt", max = 44))
        assertNull(shortContents("  "))
    }

    @Test
    fun mergesSummariesAndKeepsTheFurthestState() {
        val incoming = summary("sensor.amazon_eingehende_pakete", parcel("DE1"), parcel("DE2", receiver = "Max Beispiel"))
        val delivered = summary("sensor.amazon_zugestellte_pakete", parcel("DE1", status = "delivered", deliveredAt = "2026-12-08T13:00:00+01:00"))
        val other = JSONObject().put("entity_id", "sensor.temperatur").put("attributes", JSONObject())
        val all = parcelsFrom(listOf(incoming, delivered, other), zone)
        assertEquals(listOf("DE1", "DE2"), all.map { it.id })
        assertTrue(all.first { it.id == "DE1" }.delivered)
        assertFalse(isParcelSummary(other))
    }

    @Test
    fun filtersByReceiverIgnoringCase() {
        val all = parcelsFrom(listOf(summary("sensor.a", parcel("DE1"), parcel("DE2", receiver = "Max Beispiel"), parcel("DE3", receiver = "Lena Weit"))), zone)
        assertEquals(3, filterParcels(all, emptySet()).size)
        assertEquals(listOf("DE1", "DE2"), filterParcels(all, setOf("erika  muster", "Max Beispiel")).map { it.id })
        assertEquals(listOf("Erika Muster", "Lena Weit", "Max Beispiel"), parcelReceivers(all))
    }

    @Test
    fun deliveryDayIsDueUntilEveningAndShowsDeliveredOnes() {
        val all = parcelsFrom(listOf(summary("sensor.a",
            parcel("DE1"),
            parcel("DE2", status = "delivered", deliveredAt = "2026-12-08T11:00:00+01:00", from = null, to = null),
            parcel("DE3", from = "2026-12-10T00:00:00+01:00", to = "2026-12-10T23:59:59+01:00"),
        )), zone)
        val today = parcelNotice(all, LocalDateTime.of(2026, 12, 8, 7, 0))
        assertTrue(today.due)
        assertEquals(listOf("DE1"), today.open.map { it.id })
        assertEquals(listOf("DE2"), today.deliveredToday.map { it.id })
        assertEquals(LocalDate.of(2026, 12, 10), today.nextDay)
    }

    @Test
    fun outForDeliveryCountsAsTodayEvenWithoutDate() {
        val fresh = parcel("DE1", status = "out_for_delivery", from = null, to = null)
            .apply { getJSONObject("raw").put("events", JSONArray().put(JSONObject().put("timestamp", "2026-12-08T06:10:00+01:00"))) }
        val all = parcelsFrom(listOf(summary("sensor.a", fresh)), zone)
        assertTrue(parcelNotice(all, LocalDateTime.of(2026, 12, 8, 9, 0)).due)
    }

    @Test
    fun beforeTheDayShowsTheNextDelivery() {
        val all = parcelsFrom(listOf(summary("sensor.a",
            parcel("DE1", status = "registered"),
            parcel("DE2", from = "2026-12-08T00:00:00+01:00"),
            parcel("DE3", from = "2026-12-18T00:00:00+01:00", to = "2026-12-18T23:59:59+01:00"),
        )), zone)
        val notice = parcelNotice(all, LocalDateTime.of(2026, 12, 7, 18, 0))
        assertFalse(notice.due)
        assertEquals(LocalDate.of(2026, 12, 8), notice.nextDay)
        assertEquals(listOf("DE1", "DE2"), notice.next.map { it.id })
    }

    @Test
    fun liveActivityOnlyWhileOutForDelivery() {
        val now = LocalDateTime.of(2026, 12, 8, 11, 0)
        val planned = parcelsFrom(listOf(summary("sensor.a", parcel("DE1"))), zone)
        assertNull("nur angekündigt ist noch nicht live", parcelLiveActivity(planned, now, zone, showContents = true))
        val driving = parcelsFrom(listOf(summary("sensor.a", parcel("DE1", status = "out_for_delivery", stops = 4))), zone)
        val live = parcelLiveActivity(driving, now, zone, showContents = true)!!
        assertEquals("TP-Link Archer NX200 LTE…", live.title)
        assertEquals("Noch 4 Stopps · Amazon", live.subtitle)
        assertEquals(ParcelLiveId, live.id)
        assertTrue(live.isVisible(now.atZone(zone).toInstant()))
        assertEquals("Paket von Amazon", parcelLiveActivity(driving, now, zone, showContents = false)!!.title)
        val done = parcelsFrom(listOf(summary("sensor.a", parcel("DE1", status = "delivered", deliveredAt = "2026-12-08T10:30:00+01:00"))), zone)
        assertNull(parcelLiveActivity(done, now, zone, showContents = true))
    }

    @Test
    fun staleOutForDeliveryIsIgnored() {
        // Amazon lässt „in Zustellung“ nach einem gescheiterten Versuch stehen; das jüngste Ereignis ist Wochen alt.
        val old = parcel("AT1", status = "out_for_delivery", from = null, to = null, carrier = "Dpdat")
            .apply { getJSONObject("raw").put("events", JSONArray().put(JSONObject().put("timestamp", "2026-11-23T12:45:00+01:00"))) }
        val all = parcelsFrom(listOf(summary("sensor.a", old)), zone)
        assertEquals("DPD", all.single().carrier)
        val now = LocalDateTime.of(2026, 12, 6, 20, 50)
        assertFalse(parcelNotice(all, now).due)
        assertNull(parcelLiveActivity(all, now, zone, showContents = true))
    }

    @Test
    fun listPutsTodayFirstAndDeliveredLast() {
        val all = parcelsFrom(listOf(summary("sensor.a",
            parcel("LATER", from = "2026-12-18T00:00:00+01:00", to = "2026-12-18T23:59:59+01:00"),
            parcel("NODATE", status = "registered", from = null, to = null),
            parcel("DONE", status = "delivered", deliveredAt = "2026-12-08T09:00:00+01:00", from = null, to = null),
            parcel("OLD", status = "delivered", deliveredAt = "2026-12-01T09:00:00+01:00", from = null, to = null),
            parcel("TODAY"),
        )), zone)
        assertEquals(listOf("TODAY", "LATER", "NODATE", "DONE"), parcelList(all, LocalDateTime.of(2026, 12, 8, 8, 0)).map { it.id })
        assertEquals("Erika", all.first().receiverFirstName)
        assertEquals("DHL", carrierMark("DHL_CONNECT").text)
        assertEquals("a", carrierMark("Amazon").text)
    }

    @Test
    fun shortWhenAndInitials() {
        val today = LocalDate.of(2026, 12, 6)
        fun on(day: String?) = parseParcel(parcel("X", status = "registered", from = day?.let { "${it}T00:00:00+01:00" }, to = day?.let { "${it}T23:59:59+01:00" }), zone)!!
        assertEquals("Heute", parcelWhen(on("2026-12-06"), today))
        assertEquals("Morgen", parcelWhen(on("2026-12-07"), today))
        assertEquals("in 2 T", parcelWhen(on("2026-12-08"), today))
        assertEquals("verspätet", parcelWhen(on("2026-12-01"), today))
        assertEquals("Bestellt", parcelWhen(on(null), today))
        assertEquals("SM", receiverInitials("Silke  Muster"))
        assertEquals("AB", receiverInitials("Anna Maria Berg"))
        assertEquals("VI", receiverInitials("Vicky"))
    }

    @Test
    fun readsHistoryItemsAndOrder() {
        val json = parcel("DE9", carrier = "DHL").put("url", "https://www.amazon.de/progress-tracker/package?x=1")
        json.getJSONObject("raw")
            .put("events", JSONArray()
                .put(JSONObject().put("timestamp", "2026-12-04T10:08:00+01:00").put("message", "Sendung wird zugestellt.").put("location", JSONObject.NULL))
                .put(JSONObject().put("timestamp", "2026-12-04T15:22:00+01:00").put("message", "Zugestellt").put("location", "Musterstadt, DE"))
                .put(JSONObject().put("timestamp", "2026-12-03T06:02:00+01:00").put("message", "Verteilzentrum").put("location", "Pï¿½chlarn, AT")))
            .put("items", JSONArray().put("Erster Artikel").put("Zweiter Artikel"))
            .put("order_id", "304-1").put("tracking_id", "00340").put("ship_to_city_state_zip", "Musterstadt 12345").put("placed_on", "2026-11-30")
        val p = parseParcel(json, zone)!!
        assertEquals(listOf("Zugestellt", "Sendung wird zugestellt.", "Verteilzentrum"), p.events.map { it.message })
        assertEquals("Musterstadt", p.events.first().location)
        assertNull("kaputte Umlaute fallen weg", p.events.last().location)
        assertEquals(listOf("Erster Artikel", "Zweiter Artikel"), p.items)
        assertEquals("Musterstadt", p.city)
        assertEquals(LocalDate.of(2026, 11, 30), p.placedOn)
        assertEquals("00340", p.trackingId)
        assertEquals("https://www.amazon.de/progress-tracker/package?x=1", p.url)
    }

    @Test
    fun nothingOnTheWay() {
        val notice = parcelNotice(emptyList(), LocalDateTime.of(2026, 12, 7, 18, 0))
        assertFalse(notice.due)
        assertTrue(notice.next.isEmpty())
        assertNull(notice.nextDay)
    }
}
