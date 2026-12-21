package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Pakete aus Home Assistant. Quelle sind die Integrationen von ha-parcel-integrations (Amazon, DHL, …): Sie
 * veröffentlichen ein gemeinsames Format, jede Übersicht (z. B. „Eingehende Pakete“, „Zugestellte Pakete“) trägt
 * im Attribut `parcels` die Liste der Sendungen. HeimDash fragt selbst keinen Paketdienst ab; wie oft Amazon gelesen
 * wird, bestimmt die Integration.
 */
enum class ParcelStatus { Registered, InTransit, OutForDelivery, Delivered, Unknown }

data class Parcel(
    val id: String,
    val carrier: String,
    val receiver: String?,
    val contents: String?,
    val status: ParcelStatus,
    val rawStatus: String?,
    /** Erwartete Zustellung, Ortszeit; ganzer Tag, wenn Amazon kein Zeitfenster nennt. */
    val plannedFrom: LocalDateTime?,
    val plannedTo: LocalDateTime?,
    val deliveredAt: LocalDateTime?,
    val pickup: Boolean,
    /** Stopps, bis der Fahrer da ist (0 = nächster Halt); nur bei Amazons eigener Zustellung. */
    val stopsAway: Int?,
    /** Zeit des jüngsten Ereignisses im Verlauf; zeigt, ob ein Status wie „in Zustellung“ von heute ist. */
    val lastEvent: LocalDateTime? = null,
    /** Verlauf, jüngstes zuerst. */
    val events: List<ParcelEvent> = emptyList(),
    /** Alle Artikel der Sendung mit vollem Namen. */
    val items: List<String> = emptyList(),
    val orderId: String? = null,
    val trackingId: String? = null,
    /** Seite der Sendungsverfolgung, etwa bei Amazon. */
    val url: String? = null,
    val city: String? = null,
    val seller: String? = null,
    val placedOn: LocalDate? = null,
    /** Wo bestellt wurde, etwa „Amazon“; null, wenn die Quelle nur den Paketdienst kennt. */
    val shop: String? = null,
) {
    /** „Amazon · Versand mit DHL“, „Amazon“ (liefert selbst) oder nur der Paketdienst. */
    val sourceText: String get() = when {
        shop == null -> carrier
        shop == carrier -> shop
        else -> tr(R.string.par_shop_via, shop, carrier)
    }

    val delivered get() = status == ParcelStatus.Delivered
    val plannedDay: LocalDate? get() = plannedFrom?.toLocalDate()

    /** „10–14 Uhr“, wenn das Fenster enger als der ganze Tag ist und an einem Tag liegt. */
    val window: String? get() {
        val from = plannedFrom ?: return null
        val to = plannedTo ?: return null
        if (from.toLocalDate() != to.toLocalDate()) return null
        val wholeDay = from.toLocalTime() == LocalTime.MIDNIGHT && to.toLocalTime() >= LocalTime.of(23, 59)
        if (wholeDay) return null
        return tr(R.string.par_window, clock(from.toLocalTime()), clock(to.toLocalTime()))
    }
}

private fun clock(t: LocalTime) = if (t.minute == 0) "${t.hour}" else "%d:%02d".format(t.hour, t.minute)

/** Kurzer Artikelname: Amazon-Titel sind lang („TP-Link Archer NX200 LTE WLAN Router, 5G Router …“). */
fun shortContents(raw: String?, max: Int = 38): String? {
    var s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    s = s.substringBefore(" | ").substringBefore(", ").substringBefore("，").trim()
    if (s.length <= max) return s
    // Ein Zeichen mehr zeigt, ob das letzte Wort vollständig ist.
    val head = s.take(max + 1)
    val cut = (if (head.endsWith(' ')) head else head.substringBeforeLast(' ')).trimEnd(',', ';', ':', '-', ' ')
    return (if (cut.length >= max / 2) cut else s.take(max)) + "…"
}

/** Namen vergleichbar machen: Groß-/Kleinschreibung und Leerzeichen spielen keine Rolle. */
fun normalizeName(name: String): String = name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.GERMAN)

private fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

private fun parseTime(value: String?, zone: ZoneId): LocalDateTime? = value?.let {
    runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone).toLocalDateTime() }.getOrNull()
}

private fun parseStatus(value: String?) = when (value) {
    "registered" -> ParcelStatus.Registered
    "in_transit" -> ParcelStatus.InTransit
    "out_for_delivery" -> ParcelStatus.OutForDelivery
    "delivered" -> ParcelStatus.Delivered
    else -> ParcelStatus.Unknown
}

/** Eine Sendung aus dem gemeinsamen Format; null ohne Kennung. */
fun parseParcel(json: JSONObject, zone: ZoneId): Parcel? {
    val id = json.str("barcode") ?: return null
    val raw = json.optJSONObject("raw")
    val status = parseStatus(json.str("status")).let { if (it != ParcelStatus.Delivered && json.optBoolean("delivered")) ParcelStatus.Delivered else it }
    return Parcel(
        id = id,
        carrier = carrierName(json.str("carrier") ?: "Paket"),
        receiver = json.str("receiver") ?: raw?.str("ship_to_name"),
        contents = json.str("contents"),
        status = status,
        rawStatus = json.str("raw_status"),
        plannedFrom = parseTime(json.str("planned_from"), zone),
        plannedTo = parseTime(json.str("planned_to"), zone),
        deliveredAt = parseTime(json.str("delivered_at"), zone),
        pickup = json.optBoolean("pickup"),
        stopsAway = raw?.takeIf { it.has("stops_away") && !it.isNull("stops_away") }?.optInt("stops_away", -1)?.takeIf { it >= 0 },
        lastEvent = raw?.optJSONArray("events")?.let { ev -> (0 until ev.length()).mapNotNull { parseTime(ev.optJSONObject(it)?.str("timestamp"), zone) }.maxOrNull() },
        events = raw?.optJSONArray("events")?.let { ev ->
            (0 until ev.length()).mapNotNull { i ->
                val e = ev.optJSONObject(i) ?: return@mapNotNull null
                val message = e.str("message") ?: return@mapNotNull null
                ParcelEvent(parseTime(e.str("timestamp"), zone), message, e.str("location")?.let(::cleanLocation))
            }.sortedByDescending { it.time }
        }.orEmpty(),
        items = raw?.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf(String::isNotEmpty) } }.orEmpty(),
        orderId = raw?.str("order_id"),
        trackingId = raw?.str("tracking_id"),
        url = json.str("url")?.takeIf { it.startsWith("https://") },
        city = raw?.str("ship_to_city_state_zip")?.replace(Regex("\\s*\\d{4,5}$"), "")?.trim()?.takeIf { it.isNotEmpty() },
        seller = raw?.str("seller") ?: json.str("sender"),
        placedOn = raw?.str("placed_on")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        shop = raw?.str("domain")?.let { d -> if ("amazon" in d.lowercase(Locale.ROOT)) "Amazon" else null },
    )
}

/** Ein Eintrag im Verlauf einer Sendung. */
data class ParcelEvent(val time: LocalDateTime?, val message: String, val location: String?)

/** Ort aufräumen: Amazon liefert Umlaute manchmal kaputt („Pï¿½chlarn“); solche Orte und das bloße „DE“ lassen wir weg. */
private fun cleanLocation(raw: String): String? =
    raw.trim().takeIf { it.isNotEmpty() && it != "DE" && "ï¿½" !in it && '\uFFFD' !in it }?.removeSuffix(", DE")

/** Ob ein HA-Zustand eine Paket-Übersicht ist (Sensor mit Liste `parcels`). */
fun isParcelSummary(state: JSONObject): Boolean =
    state.optString("entity_id").startsWith("sensor.") && state.optJSONObject("attributes")?.optJSONArray("parcels") != null

/**
 * Alle Sendungen aus den Übersichten in [states], ohne Doppelte (dieselbe Sendung kann in mehreren Übersichten
 * stehen; die mit dem weitesten Stand gewinnt).
 */
fun parcelsFrom(states: Collection<JSONObject>, zone: ZoneId): List<Parcel> {
    val byId = LinkedHashMap<String, Parcel>()
    states.filter(::isParcelSummary).forEach { state ->
        val list: JSONArray = state.optJSONObject("attributes")?.optJSONArray("parcels") ?: return@forEach
        for (i in 0 until list.length()) {
            val p = list.optJSONObject(i)?.let { parseParcel(it, zone) } ?: continue
            val old = byId[p.id]
            if (old == null || p.status.ordinal > old.status.ordinal && p.status != ParcelStatus.Unknown) byId[p.id] = p
        }
    }
    return byId.values.toList()
}

/** Empfänger, die in den Sendungen vorkommen, für die Auswahl im Widget-Editor. */
fun parcelReceivers(parcels: List<Parcel>): List<String> =
    parcels.mapNotNull { it.receiver }.distinctBy(::normalizeName).sortedBy { normalizeName(it) }

/** Nur Sendungen an die gewählten Empfänger; ohne Auswahl alle. */
fun filterParcels(parcels: List<Parcel>, receivers: Set<String>): List<Parcel> {
    if (receivers.isEmpty()) return parcels
    val wanted = receivers.mapTo(HashSet(), ::normalizeName)
    return parcels.filter { p -> p.receiver?.let { normalizeName(it) in wanted } == true }
}

/**
 * Was das Widget zeigt. [today]: heute erwartet, unterwegs zum Kunden oder heute zugestellt; [next]: sonst die
 * nächste angekündigte Sendung; beides leer, wenn nichts unterwegs ist.
 */
data class ParcelNotice(val today: List<Parcel>, val next: List<Parcel>, val nextDay: LocalDate?) {
    val due get() = today.isNotEmpty()
    val open get() = today.filterNot { it.delivered }
    val deliveredToday get() = today.filter { it.delivered }
}

/**
 * Ob „in Zustellung“ wirklich heute gilt: Amazon lässt den Status nach einem gescheiterten Versuch oft wochenlang
 * stehen. Zählt nur, wenn das jüngste Ereignis von heute ist oder die Zustellung für heute geplant ist.
 */
fun Parcel.outForDeliveryOn(day: LocalDate): Boolean =
    status == ParcelStatus.OutForDelivery && (lastEvent?.toLocalDate() == day || lastEvent == null && plannedDay == day)

fun parcelNotice(parcels: List<Parcel>, now: LocalDateTime): ParcelNotice {
    val day = now.toLocalDate()
    val today = parcels.filter { p ->
        when {
            p.delivered -> p.deliveredAt?.toLocalDate() == day
            p.status == ParcelStatus.OutForDelivery -> p.outForDeliveryOn(day) || p.plannedDay == day
            else -> p.plannedDay == day
        }
    }.sortedWith(compareBy({ it.delivered }, { it.plannedFrom }))
    val upcoming = parcels.filter { !it.delivered && it !in today && it.plannedDay?.isAfter(day) == true }
    val nextDay = upcoming.minOfOrNull { it.plannedDay!! }
    return ParcelNotice(today, upcoming.filter { it.plannedDay == nextDay }, nextDay)
}

/** Farbe je Paketdienst für Symbolflächen, angelehnt an deren Hausfarben; sonst Kartonbraun. */
fun carrierAccent(carrier: String): Long {
    val c = carrier.lowercase(Locale.ROOT)
    return when {
        "amazon" in c -> 0xFFFF9900L
        "dhl" in c || "deutsche post" in c -> 0xFFFFCC00L
        "dpd" in c -> 0xFFDC0032L
        "hermes" in c || "evri" in c -> 0xFF0091CDL
        "gls" in c -> 0xFF061AB1L
        "ups" in c -> 0xFF8C5A2BL
        "royal" in c -> 0xFFE4002BL
        else -> 0xFFC8955AL
    }
}

/** Anzeigename des Paketdiensts: „Dpdat“ und „DHL_CONNECT“ werden zu „DPD“ und „DHL“. */
fun carrierName(carrier: String): String {
    val c = carrier.lowercase(Locale.ROOT)
    return when {
        "amazon" in c -> "Amazon"
        "dhl" in c -> "DHL"
        "dpd" in c -> "DPD"
        "hermes" in c -> "Hermes"
        "gls" in c -> "GLS"
        "ups" in c -> "UPS"
        "royal" in c -> "Royal Mail"
        else -> carrier
    }
}

/** Kennung der Live-Aktivität „Paket kommt“. */
const val ParcelLiveId = "heimdash.parcels"

/** „Noch 3 Stopps“, „Fahrer ist als Nächstes hier“ oder „In Zustellung“ für die Sendungen [open], die heute kommen. */
fun parcelProgressText(open: List<Parcel>): String? {
    val nearest = open.mapNotNull { it.stopsAway }.minOrNull()
    return when {
        nearest == 0 -> tr(R.string.par_driver_next)
        nearest != null -> tr(R.string.par_stops_left, nearest, tr(if (nearest == 1) R.string.par_stop else R.string.par_stops))
        open.any { it.status == ParcelStatus.OutForDelivery } -> tr(R.string.par_out_for_delivery)
        else -> null
    }
}

/**
 * Live-Aktivität, solange ein Paket gerade zugestellt wird (Status „in Zustellung“ oder Amazon zählt die Stopps):
 * Titel ist der Artikel bzw. die Anzahl, darunter Stopps, Zeitfenster und Paketdienst; endet mit dem Tag oder
 * sobald alles zugestellt ist. Null, wenn nichts unterwegs zum Kunden ist.
 */
fun parcelLiveActivity(parcels: List<Parcel>, now: LocalDateTime, zone: ZoneId, showContents: Boolean): LiveActivity? {
    val day = now.toLocalDate()
    val open = parcelNotice(parcels, now).open.filter { it.outForDeliveryOn(day) || it.stopsAway != null }
    if (open.isEmpty()) return null
    val single = open.singleOrNull()
    val title = when {
        single == null -> tr(R.string.par_n_coming, open.size)
        showContents -> shortContents(single.contents, max = 26) ?: tr(R.string.par_parcel_from, single.carrier)
        else -> tr(R.string.par_parcel_from, single.carrier)
    }
    val subtitle = listOfNotNull(
        parcelProgressText(open),
        open.firstNotNullOfOrNull { it.window },
        open.map { it.carrier }.distinct().joinToString(", ").takeIf { single == null || showContents },
    ).joinToString(" · ")
    return LiveActivity(
        id = ParcelLiveId,
        title = title,
        subtitle = subtitle.ifEmpty { null },
        icon = "mdi:truck-delivery",
        accent = carrierAccent(open.first().carrier),
        steps = listOf(tr(R.string.par_step_shipped), tr(R.string.par_step_vehicle), tr(R.string.par_step_you)),
        step = 1,
        priority = 6,
        details = if (single == null) open.map { p -> listOfNotNull(p.carrier, if (showContents) shortContents(p.contents) else null).joinToString(" · ") } else emptyList(),
        expires = now.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant(),
    )
}

/**
 * Alle Sendungen für die Liste der Paket-Kachel: erst was heute kommt (in Zustellung zuerst), dann nach geplantem Tag,
 * Sendungen ohne Datum dahinter, zuletzt was heute schon zugestellt wurde. Ältere Zustellungen fallen weg.
 */
fun parcelList(parcels: List<Parcel>, now: LocalDateTime): List<Parcel> {
    val day = now.toLocalDate()
    val (delivered, open) = parcels.partition { it.delivered }
    val sortedOpen = open.sortedWith(
        compareBy<Parcel>(
            { if (it.outForDeliveryOn(day)) 0 else 1 },
            { it.plannedDay ?: LocalDate.MAX },
            { it.plannedFrom },
        ),
    )
    return sortedOpen + delivered.filter { it.deliveredAt?.toLocalDate() == day }
}

/** Initialen des Empfängers für die kleine Marke: „Silke Muster“ → „SM“, nur ein Name → die ersten zwei Buchstaben. */
fun receiverInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase(Locale.GERMAN)
        else -> (words.first().take(1) + words.last().take(1)).uppercase(Locale.GERMAN)
    }
}

/** Wann es kommt, knapp: „Heute“, „Morgen“, „in 3 T“, „verspätet“; für heute Stopps bzw. „In Zustellung“, dazu das Zeitfenster. */
fun parcelWhen(p: Parcel, today: LocalDate): String {
    val day = p.plannedDay
    val head = when {
        p.delivered -> p.deliveredAt?.let { tr(R.string.par_delivered_at, "%d:%02d".format(it.hour, it.minute)) } ?: tr(R.string.par_delivered)
        p.outForDeliveryOn(today) -> parcelProgressText(listOf(p)) ?: tr(R.string.par_out_for_delivery)
        day == null -> if (p.status == ParcelStatus.Registered) tr(R.string.par_ordered) else tr(R.string.par_in_transit)
        else -> when (val n = java.time.temporal.ChronoUnit.DAYS.between(today, day)) {
            0L -> tr(R.string.cmn_today_cap)
            1L -> tr(R.string.cmn_tomorrow_cap)
            in 2L..Long.MAX_VALUE -> tr(R.string.par_in_days, n)
            else -> tr(R.string.par_late)
        }
    }
    return if (p.delivered) head else listOfNotNull(head, p.window).joinToString(" · ")
}

/** Erster Vorname des Empfängers („Silke Muster“ → „Silke“) für knappe Zeilen. */
val Parcel.receiverFirstName: String? get() = receiver?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }

/** Zeichen und Farben je Paketdienst für die runde Plakette: Kürzel, Hintergrund, Schrift (ARGB). */
data class CarrierMark(val text: String, val background: Long, val foreground: Long)

fun carrierMark(carrier: String): CarrierMark = when (carrierName(carrier)) {
    "Amazon" -> CarrierMark("a", 0xFFFFFFFFL, 0xFFFF9900L)
    "DHL" -> CarrierMark("DHL", 0xFFFFCC00L, 0xFFD40511L)
    "DPD" -> CarrierMark("DPD", 0xFFDC0032L, 0xFFFFFFFFL)
    "Hermes" -> CarrierMark("H", 0xFF0091CDL, 0xFFFFFFFFL)
    "GLS" -> CarrierMark("GLS", 0xFF061AB1L, 0xFFFFD100L)
    "UPS" -> CarrierMark("UPS", 0xFF351C15L, 0xFFFFB500L)
    "Royal Mail" -> CarrierMark("RM", 0xFFE4002BL, 0xFFFFFFFFL)
    else -> CarrierMark(carrier.take(1).uppercase(Locale.GERMAN), 0xFFC8955AL, 0xFFFFFFFFL)
}

/** Einstellung des Widgets „Pakete“; gilt für alle Faces. */
data class ParcelRule(val receivers: Set<String> = emptySet(), val showContents: Boolean = true)

/** Sendungen aus Home Assistant und die Einstellung des Widgets. */
object Parcels {
    private var prefs: SharedPreferences? = null

    var rule by mutableStateOf(ParcelRule())
        private set

    private var real by mutableStateOf<List<Parcel>>(emptyList())

    /** Alle Sendungen aus freigegebenen Paket-Übersichten; ohne Zugang erfundene Beispiele für die Demo. */
    val all: List<Parcel> get() = if (HaConfigured.value) real else demoParcels(LocalDateTime.now())

    /** Paket-Übersichten, die Home Assistant kennt, HeimDash aber nicht sehen darf (Freigabe fehlt). */
    var hiddenSources by mutableStateOf<List<String>>(emptyList())
        private set

    private var realSource by mutableStateOf(false)

    /** Ob überhaupt eine freigegebene Paket-Übersicht da ist (in der Demo immer). */
    val hasSource: Boolean get() = realSource || !HaConfigured.value

    private var lastKey = ""

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("parcels", Context.MODE_PRIVATE)
        prefs = p
        rule = ParcelRule(p.getStringSet("receivers", null).orEmpty(), p.getBoolean("show_contents", true))
    }

    fun update(next: ParcelRule) {
        rule = next
        prefs?.edit()?.putStringSet("receivers", next.receivers)?.putBoolean("show_contents", next.showContents)?.apply()
    }

    /**
     * Aus [HomeAssistant] bei jeder Veröffentlichung: [allowed] sind die freigegebenen Zustände, [all] alle. Gelesen
     * wird nur, wenn sich eine Übersicht geändert hat, damit der UI-Thread nicht bei jeder Lampe JSON parst.
     */
    internal fun onHomeAssistant(allowed: Collection<JSONObject>, all: Collection<JSONObject>) {
        val sources = allowed.filter(::isParcelSummary)
        val shown = sources.mapTo(HashSet()) { it.optString("entity_id") }
        val hidden = all.filter(::isParcelSummary).map { it.optString("entity_id") }.filterNot { it in shown }.sorted()
        val key = sources.joinToString("|") { it.optString("entity_id") + "@" + it.optString("last_updated") }
        if (hidden != hiddenSources) hiddenSources = hidden
        if (sources.isNotEmpty() != realSource) realSource = sources.isNotEmpty()
        if (key == lastKey) return
        lastKey = key
        val next = parcelsFrom(sources, ZoneId.systemDefault())
        if (next != real) real = next
    }

    /** Hinweis, solange keine Paket-Übersicht da ist: Verbindung fehlt, Sensoren gesperrt oder keine Integration. */
    fun missingSourceText(locked: String): String = when {
        de.heimdash.data.HomeAssistant.status != HaStatus.Connected -> tr(R.string.fuel_wait_ha)
        hiddenSources.isNotEmpty() -> locked
        else -> tr(R.string.par_setup)
    }

    /** Was das Widget jetzt zeigt, nach Empfängern gefiltert. */
    fun notice(now: LocalDateTime): ParcelNotice = parcelNotice(filterParcels(all, rule.receivers), now)

    /** Liste der Paket-Kachel für die gewählten Empfänger, siehe [parcelList]. */
    fun list(now: LocalDateTime): List<Parcel> = parcelList(filterParcels(all, rule.receivers), now)

    /** Live-Aktivität „Paket kommt“ für die gewählten Empfänger, siehe [parcelLiveActivity]. */
    fun liveActivity(now: java.time.Instant, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? =
        parcelLiveActivity(filterParcels(real, rule.receivers), LocalDateTime.ofInstant(now, zone), zone, rule.showContents)
}

/** Erfundene Sendungen für die Demo ohne Home Assistant; die Zeiten hängen an [now], damit sie immer frisch wirken. */
private fun demoParcels(now: LocalDateTime): List<Parcel> {
    val day = now.toLocalDate().atStartOfDay()
    fun at(days: Long, hour: Int, minute: Int = 0) = day.plusDays(days).withHour(hour).withMinute(minute)
    return listOf(
        Parcel(
            id = "demo-1", carrier = "Amazon", receiver = "Anna", contents = "Kaffeemühle mit Kegelmahlwerk",
            status = ParcelStatus.OutForDelivery, rawStatus = "Wird heute zugestellt",
            plannedFrom = at(0, 14), plannedTo = at(0, 16), deliveredAt = null, pickup = false, stopsAway = 3,
            lastEvent = now.minusHours(1),
            events = listOf(
                ParcelEvent(now.minusHours(1), "In Zustellung", "Beispielstadt"),
                ParcelEvent(at(0, 6), "Im Paketzentrum eingetroffen", "Beispielstadt"),
                ParcelEvent(at(-1, 18), "Versandt", null),
            ),
            items = listOf("Kaffeemühle mit Kegelmahlwerk"), orderId = "DEMO-0001", trackingId = "DEMO0001",
            city = "Beispielstadt", seller = "Amazon", placedOn = day.toLocalDate().minusDays(2), shop = "Amazon",
        ),
        Parcel(
            id = "demo-2", carrier = "DHL", receiver = "Ben", contents = "Laufschuhe",
            status = ParcelStatus.InTransit, rawStatus = "Unterwegs",
            plannedFrom = at(1, 9), plannedTo = at(1, 13), deliveredAt = null, pickup = false, stopsAway = null,
            lastEvent = at(0, 5),
            events = listOf(ParcelEvent(at(0, 5), "Im Zustellfahrzeug auf dem Weg", "Beispielstadt"), ParcelEvent(at(-1, 20), "Abgeholt", null)),
            items = listOf("Laufschuhe"), orderId = "DEMO-0002", trackingId = "DEMO0002",
            city = "Beispielstadt", seller = "Beispiel-Sport", placedOn = day.toLocalDate().minusDays(3), shop = "Amazon",
        ),
        Parcel(
            id = "demo-3", carrier = "DPD", receiver = "Anna", contents = "Pflanzentopf-Set",
            status = ParcelStatus.Registered, rawStatus = "Angekündigt",
            plannedFrom = at(3, 0), plannedTo = at(3, 23, 59), deliveredAt = null, pickup = false, stopsAway = null,
            items = listOf("Pflanzentopf-Set"), trackingId = "DEMO0003", city = "Beispielstadt", seller = "Beispiel-Garten",
        ),
        Parcel(
            id = "demo-4", carrier = "Hermes", receiver = "Ben", contents = "Kochbuch",
            status = ParcelStatus.Delivered, rawStatus = "Zugestellt",
            plannedFrom = at(-1, 0), plannedTo = at(-1, 23, 59), deliveredAt = at(-1, 11, 20), pickup = false, stopsAway = null,
            lastEvent = at(-1, 11, 20),
            events = listOf(ParcelEvent(at(-1, 11, 20), "Zugestellt", "Beispielstadt")),
            items = listOf("Kochbuch"), trackingId = "DEMO0004", city = "Beispielstadt", seller = "Beispiel-Verlag",
        ),
    )
}
