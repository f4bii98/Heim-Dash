package de.heimdash.data

import de.heimdash.tr
import de.heimdash.AppLanguage
import de.heimdash.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Eine Live-Aktivität wie auf dem iPhone: etwas, das gerade läuft und eine Weile sichtbar bleibt, etwa die Heimfahrt
 * oder die Müllabfuhr morgen. Den Vertrag mit Home Assistant beschreibt `docs/live-activities.md`.
 *
 * [icon]: Symbol aus Home Assistant (`mdi:car`), [accent]: Farbe als ARGB oder null für die Standardfarbe.
 * [progress] 0..1 und [steps]/[step] ergänzen sich: Fehlt eins, wird es aus dem anderen abgeleitet ([fraction]).
 * [updated] dient nur dazu, bei gleicher [priority] die zuletzt geänderte Aktivität nach vorn zu holen.
 */
data class LiveActivity(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String? = null,
    val accent: Long? = null,
    val progress: Float? = null,
    val steps: List<String> = emptyList(),
    val step: Int? = null,
    val eta: Instant? = null,
    val priority: Int = 0,
    val details: List<String> = emptyList(),
    val expires: Instant? = null,
    val state: String = "on",
    val updated: Instant? = null,
    /** `steps` kam als Zahl: Punkte ohne Beschriftung, am Anfang ein Arbeits-, am Ende ein Haus-Symbol. */
    val stepIcons: Boolean = false,
    /**
     * Symbol je Schritt (`mdi:…` oder kurzer Name wie `roundabout`), gleich lang wie [steps], null ohne Symbol. Aus
     * `steps`-Einträgen der Form `symbol:Beschriftung` oder aus `step_icons`.
     */
    val stepIconNames: List<String?> = emptyList(),
    /** Beschriftung über der Uhrzeit rechts statt „Ankunft“, etwa „Fertig um“. */
    val etaLabel: String? = null,
) {
    /** Ob die Timeline unter den Punkten Symbole zeigt. */
    val hasStepSymbols: Boolean get() = stepIconNames.any { it != null }

    /** Fortschritt 0..1 für Timeline und Ring; null, wenn die Aktivität keinen hat. */
    val fraction: Float?
        get() {
            progress?.let { return it.coerceIn(0f, 1f) }
            val s = step ?: return null
            if (steps.size < 2) return null
            return (s.toFloat() / (steps.size - 1)).coerceIn(0f, 1f)
        }

    /** Index des erreichten Schritts; ohne [step] aus [progress] abgeleitet. */
    val currentStep: Int?
        get() {
            if (steps.isEmpty()) return null
            step?.let { return it.coerceIn(0, steps.lastIndex) }
            val p = progress ?: return null
            return (p.coerceIn(0f, 1f) * steps.lastIndex + 1e-4f).toInt().coerceIn(0, steps.lastIndex)
        }

    fun isVisible(now: Instant): Boolean =
        state.trim().lowercase(Locale.ROOT) !in LiveActivityContract.HiddenStates && (expires == null || now < expires)
}

/** Liest Live-Aktivitäten aus Zuständen von Home Assistant (`heimdash_live: true`). Rein, damit testbar. */
object LiveActivityContract {
    const val Marker = "heimdash_live"

    /** Event, über das Automationen Aktivitäten ohne Template-Sensor senden. */
    const val EventType = "heimdash_live_activity"

    /** In diesen Zuständen ist eine Aktivität ausgeblendet. */
    val HiddenStates = setOf("off", "idle", "inactive", "unknown", "unavailable", "")

    /** Ob [state] (ein Zustand aus `get_states` oder `state_changed`) eine Live-Aktivität beschreibt. */
    fun isLive(state: JSONObject?): Boolean {
        val attrs = state?.optJSONObject("attributes") ?: return false
        return when (val v = attrs.opt(Marker)) {
            is Boolean -> v
            is String -> v.trim().lowercase(Locale.ROOT) in setOf("true", "on", "yes", "1")
            is Number -> v.toInt() != 0
            else -> false
        }
    }

    /** Wandelt einen Zustand in eine Aktivität; null, wenn er keine ist. [zone] gilt für Zeiten ohne Zeitzone. */
    fun parse(state: JSONObject, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? {
        if (!isLive(state)) return null
        val id = state.optString("entity_id").takeIf { it.isNotBlank() } ?: return null
        return fromFields(
            id = id,
            a = state.getJSONObject("attributes"),
            state = state.optString("state", "on"),
            updated = state.optStringOrNull("last_updated")?.let { parseTime(it, zone) },
            zone = zone,
        )
    }

    /** Präfix der Entitäten, deren Zustand ein JSON-Objekt mit den Feldern des Vertrags ist. */
    const val InputTextPrefix = "input_text.heimdash_live_"

    fun isInputText(entityId: String) = entityId.startsWith(InputTextPrefix) && entityId.length > InputTextPrefix.length

    /**
     * `input_text.heimdash_live_<id>`: Der Zustand ist ein JSON-Objekt mit denselben Feldern wie die Attribute.
     * Leer, `off`, `unknown`, `unavailable` oder kein gültiges JSON-Objekt heißt: keine Aktivität (null).
     * Ein `state` im JSON blendet wie bei den Attributen aus, `expires` gilt wie gehabt.
     */
    fun parseInputText(state: JSONObject, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? {
        val entityId = state.optString("entity_id")
        if (!isInputText(entityId)) return null
        val raw = state.optString("state").trim()
        if (raw.lowercase(Locale.ROOT) in HiddenStates || !raw.startsWith("{")) return null
        val data = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return fromFields(
            id = entityId.removePrefix(InputTextPrefix),
            a = data,
            state = data.optStringOrNull("state") ?: "on",
            updated = state.optStringOrNull("last_updated")?.let { parseTime(it, zone) },
            zone = zone,
        )
    }

    /** Aktivität aus einem beliebigen Zustand: `input_text.heimdash_live_*` oder Attribut `heimdash_live`. */
    fun fromState(state: JSONObject, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? =
        parseInputText(state, zone) ?: parse(state, zone)

    /** In diesen Zuständen beendet ein Event seine Aktivität. */
    val EndingEventStates = HiddenStates + "ended"

    /** Ohne `expires` verschwindet eine Aktivität aus einem Event nach dieser Zeit, damit nichts hängen bleibt. */
    val EventTtl: Duration = Duration.ofMinutes(15)

    /** Ergebnis eines Events `heimdash_live_activity`. */
    sealed interface EventResult {
        data class Upsert(val activity: LiveActivity) : EventResult
        data class Remove(val id: String) : EventResult
    }

    /**
     * Liest `event.data` eines Events `heimdash_live_activity`: dieselben Felder wie die Attribute, dazu `id`
     * (Pflicht) und `state`. Ohne `expires` gilt [EventTtl] ab [received]. Null ohne `id`.
     */
    fun parseEvent(data: JSONObject, received: Instant, zone: ZoneId = ZoneId.systemDefault()): EventResult? {
        val id = data.optStringOrNull("id") ?: return null
        val state = data.optStringOrNull("state") ?: "on"
        if (state.lowercase(Locale.ROOT) in EndingEventStates) return EventResult.Remove(id)
        val activity = fromFields(id, data, state, received, zone)
        return EventResult.Upsert(if (activity.expires == null) activity.copy(expires = received.plus(EventTtl)) else activity)
    }

    private fun fromFields(id: String, a: JSONObject, state: String, updated: Instant?, zone: ZoneId): LiveActivity {
        val (labels, icons) = steps(a)
        return LiveActivity(
        id = id,
        title = a.optStringOrNull("title") ?: a.optStringOrNull("friendly_name") ?: id.substringAfter('.'),
        subtitle = a.optStringOrNull("subtitle"),
        icon = a.optStringOrNull("icon"),
        accent = a.optStringOrNull("accent")?.let(::parseColor),
        progress = a.number("progress")?.let { if (it > 1.0 && it <= 100.0) it / 100.0 else it }?.toFloat()?.coerceIn(0f, 1f),
        steps = labels,
        stepIcons = a.stepCount() != null,
        stepIconNames = icons,
        step = a.number("step")?.roundToInt(),
        eta = a.optStringOrNull("eta")?.let { parseTime(it, zone) },
        priority = a.number("priority")?.roundToInt() ?: 0,
        details = a.list("details", split = false),
        expires = a.optStringOrNull("expires")?.let { parseTime(it, zone) },
        state = state,
        updated = updated,
    )
    }

    /** `symbol:Beschriftung`, wobei das Symbol `mdi:…` oder ein kurzer Name aus Kleinbuchstaben ist. */
    private val SymbolStep = Regex("^((?:mdi:)?[a-z0-9-]+):(.*)$")

    /**
     * Beschriftungen und Symbole der Timeline: `steps` als Zahl, als Liste von Beschriftungen oder als Liste von
     * `symbol:Beschriftung`; `step_icons` ergänzt Symbole für Einträge ohne eigenes.
     */
    internal fun steps(a: JSONObject): Pair<List<String>, List<String?>> {
        a.stepCount()?.let { n -> return List(n) { "" } to emptyList() }
        val raw = a.list("steps", split = true)
        // Positionen bleiben erhalten, auch leere Einträge („kein Symbol“).
        val extra = a.optJSONArray("step_icons")?.let { arr -> List(arr.length()) { arr.optString(it) } } ?: a.list("step_icons", split = true)
        val labels = ArrayList<String>(raw.size)
        val icons = ArrayList<String?>(raw.size)
        raw.forEachIndexed { i, entry ->
            val m = SymbolStep.matchEntire(entry.trim())
            labels += m?.groupValues?.get(2)?.trim() ?: entry
            icons += m?.groupValues?.get(1) ?: extra.getOrNull(i)?.takeIf { it.isNotBlank() }
        }
        return labels to if (icons.any { it != null }) icons else emptyList()
    }

    /** Präfix der Routen zu `input_text.heimdash_live_<id>`: `input_text.heimdash_route_<id>`. */
    const val RoutePrefix = "input_text.heimdash_route_"

    /**
     * Route einer Aktivität aus `input_text.heimdash_route_<id>`: ein JSON-Array wie `steps` oder ein Objekt mit
     * `steps` (und `step_icons`). So passen viele benannte Stationen mit Symbolen neben die Aktivität, obwohl ein
     * `input_text` höchstens 255 Zeichen fasst. Null, wenn leer oder unlesbar.
     */
    fun parseRoute(state: JSONObject): Pair<List<String>, List<String?>>? {
        val raw = state.optString("state").trim()
        val obj = when {
            raw.startsWith("[") -> JSONObject().put("steps", raw)
            raw.startsWith("{") -> runCatching { JSONObject(raw) }.getOrNull()
            else -> null
        } ?: return null
        return steps(obj).takeIf { it.first.size >= 2 }
    }

    /**
     * Liste als JSON-Array oder als Text: `["a","b"]` (so liefern Templates sie oft), sonst bei [split] getrennt an
     * `|` oder `,`, ohne als einzelne Zeile.
     */
    /** `steps` als Zahl (auch als Text „5“): so viele Punkte, 2 bis 12. */
    private fun JSONObject.stepCount(): Int? =
        (opt("steps") as? Number ?: (opt("steps") as? String)?.trim()?.toIntOrNull())?.toInt()?.coerceIn(2, 12)

    private fun JSONObject.list(key: String, split: Boolean): List<String> {
        optJSONArray(key)?.let { return it.strings() }
        val text = optStringOrNull(key) ?: return emptyList()
        if (text.startsWith("[")) {
            runCatching { return JSONArray(text).strings() }
            // Python-Schreibweise mit einfachen Anführungszeichen
            runCatching { return JSONArray(text.replace('\'', '"')).strings() }
        }
        return if (split) text.split('|', ',').map { it.trim() }.filter { it.isNotEmpty() } else listOf(text)
    }

    /** Sichtbare Aktivitäten, höchste [LiveActivity.priority] zuerst, bei Gleichstand die zuletzt geänderte. */
    fun visible(activities: List<LiveActivity>, now: Instant): List<LiveActivity> =
        activities.filter { it.isVisible(now) }.sortedWith(Order)

    val Order: Comparator<LiveActivity> = compareByDescending<LiveActivity> { it.priority }
        .thenByDescending { it.updated ?: Instant.EPOCH }
        .thenBy { it.id }

    /**
     * ISO-Zeitpunkt mit oder ohne Zeitzone, auch mit Leerzeichen statt „T“ (so gibt Home Assistant `now()` als Text
     * aus), oder Unix-Sekunden. Null, wenn nichts davon passt.
     */
    fun parseTime(text: String, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        val t = text.trim().takeIf { it.isNotEmpty() && it != "None" && it != "null" } ?: return null
        t.toDoubleOrNull()?.let { return Instant.ofEpochMilli((it * 1000).toLong()) }
        val iso = if (t.length > 10 && t[10] == ' ') t.substring(0, 10) + "T" + t.substring(11) else t
        runCatching { return OffsetDateTime.parse(iso).toInstant() }
        runCatching { return Instant.parse(iso) }
        // Kurzform aus strftime('%Y-%m-%dT%H:%M%z'): Zeitzone ohne Doppelpunkt, Sekunden optional.
        runCatching { return OffsetDateTime.parse(iso, CompactOffset).toInstant() }
        runCatching { return LocalDateTime.parse(iso).atZone(zone).toInstant() }
        runCatching { return LocalDate.parse(iso).atStartOfDay(zone).toInstant() }
        return null
    }

    private val CompactOffset = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm[:ss]XX")

    /** Farbe als `#RGB`, `#RRGGBB`, `#AARRGGBB` (auch ohne #) oder Name wie „orange“; null, wenn unbekannt. */
    fun parseColor(text: String): Long? {
        val t = text.trim().lowercase(Locale.ROOT)
        NamedColors[t.replace(" ", "").replace("-", "").replace("_", "")]?.let { return it }
        val hex = t.removePrefix("#")
        if (hex.isEmpty() || hex.any { it !in "0123456789abcdef" }) return null
        return when (hex.length) {
            3 -> 0xFF000000 or hex.map { "$it$it" }.joinToString("").toLong(16)
            6 -> 0xFF000000 or hex.toLong(16)
            8 -> hex.toLong(16)
            else -> null
        }
    }

    /** Systemfarben im Stil von iOS (dunkle Variante), dazu ein paar deutsche Namen. */
    private val NamedColors: Map<String, Long> = mapOf(
        "red" to 0xFFFF453A, "rot" to 0xFFFF453A,
        "orange" to 0xFFFF9F0A,
        "yellow" to 0xFFFFD60A, "gelb" to 0xFFFFD60A,
        "green" to 0xFF30D158, "grün" to 0xFF30D158, "gruen" to 0xFF30D158,
        "mint" to 0xFF66D4CF,
        "teal" to 0xFF40C8E0,
        "cyan" to 0xFF64D2FF,
        "blue" to 0xFF0A84FF, "blau" to 0xFF0A84FF,
        "indigo" to 0xFF5E5CE6,
        "purple" to 0xFFBF5AF2, "lila" to 0xFFBF5AF2, "violett" to 0xFFBF5AF2,
        "pink" to 0xFFFF375F,
        "brown" to 0xFFAC8E68, "braun" to 0xFFAC8E68,
        "gray" to 0xFF8E8E93, "grey" to 0xFF8E8E93, "grau" to 0xFF8E8E93,
        "white" to 0xFFFFFFFF, "weiß" to 0xFFFFFFFF, "weiss" to 0xFFFFFFFF,
    )

    private fun JSONObject.number(key: String): Double? = when (val v = opt(key)) {
        is Number -> v.toDouble()
        is String -> v.trim().replace(',', '.').toDoubleOrNull()
        else -> null
    }?.takeIf { !it.isNaN() && !it.isInfinite() }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() && it != "None" }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { i -> opt(i)?.takeIf { it != JSONObject.NULL }?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
}

/** Eine Abholung aus dem Müllkalender. */
data class WastePickup(val title: String, val date: LocalDate)

/**
 * Müllabfuhr als Live-Aktivität: sichtbar von [showFrom] am Vortag bis [showUntil] am Abholtag. Mehrere Abfuhren am
 * selben Tag werden zu einer Aktivität zusammengefasst. Rein, damit testbar.
 */
object WasteSchedule {
    const val Id = "heimdash.waste"
    val showFrom: LocalTime = LocalTime.of(15, 0)
    val showUntil: LocalTime = LocalTime.of(10, 0)

    private val dayFormat get() = AppLanguage.formatter("EEE d. MMM", "EEE, MMM d")

    /** Der Abholtag, dessen Fenster [now] enthält, oder null. */
    fun activeDay(pickups: List<WastePickup>, now: LocalDateTime): LocalDate? {
        val days = pickups.map { it.date }.toSet()
        val today = now.toLocalDate()
        return when {
            now.toLocalTime() < showUntil && today in days -> today
            now.toLocalTime() >= showFrom && today.plusDays(1) in days -> today.plusDays(1)
            else -> null
        }
    }

    fun activity(pickups: List<WastePickup>, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? {
        val day = activeDay(pickups, now) ?: return null
        val kinds = pickups.filter { it.date == day }.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct()
        if (kinds.isEmpty()) return null
        val today = day == now.toLocalDate()
        fun dayLabel(date: LocalDate) = dayFormat.format(date).replace("..", ".")
        val upcoming = pickups.filter { it.date > day }
            .groupBy { it.date }.toSortedMap().entries.take(4)
            .map { (date, list) ->
                dayLabel(date) + " · " + list.map { it.title.trim() }.distinct().joinToString(", ") + " · " + inDays(now.toLocalDate(), date)
            }
        return LiveActivity(
            id = Id,
            title = (if (today) tr(R.string.wl_today) else tr(R.string.wl_tomorrow)) + joinGerman(kinds),
            subtitle = if (today) tr(R.string.wl_picked_up_today, dayLabel(day)) else tr(R.string.wl_put_out_tonight, dayLabel(day)),
            icon = "mdi:trash-can",
            accent = accentFor(kinds),
            priority = 5,
            details = if (upcoming.isEmpty()) listOf(tr(R.string.wl_no_more)) else listOf(tr(R.string.wl_next_pickups)) + upcoming,
            expires = day.atTime(showUntil).atZone(zone).toInstant(),
            updated = day.minusDays(1).atTime(showFrom).atZone(zone).toInstant(),
        )
    }

    /** Aus den Zeilen von `calendar.get_events`: Startdatum und Titel jedes Termins. */
    fun fromCalendar(rows: JSONArray, zone: ZoneId = ZoneId.systemDefault()): List<WastePickup> =
        (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val start = row.optString("start").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val date = if (start.length == 10) runCatching { LocalDate.parse(start) }.getOrNull()
            else LiveActivityContract.parseTime(start, zone)?.atZone(zone)?.toLocalDate()
            date?.let { WastePickup(row.optString("summary", tr(R.string.wl_waste)).ifBlank { tr(R.string.wl_waste) }, it) }
        }

    /** „morgen“, „übermorgen“, „in 5 Tagen“. */
    fun inDays(today: LocalDate, date: LocalDate): String = when (val d = java.time.temporal.ChronoUnit.DAYS.between(today, date)) {
        0L -> tr(R.string.day_today_lc)
        1L -> tr(R.string.day_tomorrow_lc)
        2L -> tr(R.string.wl_day_after)
        else -> tr(R.string.wl_in_days, d)
    }

    private fun joinGerman(items: List<String>): String =
        if (items.size <= 1) items.joinToString() else items.dropLast(1).joinToString(", ") + tr(R.string.cmn_and) + items.last()

    /** Farbe nach der Tonne; bei mehreren Abfuhren die erste erkannte. */
    fun accentFor(kinds: List<String>): Long {
        for (k in kinds.map { it.lowercase(Locale.GERMAN) }) {
            when {
                "gelb" in k || "wertstoff" in k || "verpackung" in k -> return 0xFFFFD60A
                "papier" in k || "blau" in k || "pappe" in k -> return 0xFF0A84FF
                "bio" in k || "grün" in k || "garten" in k -> return 0xFF8FB339
                "rest" in k || "schwarz" in k || "grau" in k -> return 0xFF8E8E93
                "glas" in k -> return 0xFF30D158
                "sperr" in k -> return 0xFFAC8E68
            }
        }
        return 0xFF30D158
    }
}
