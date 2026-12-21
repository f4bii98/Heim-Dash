package de.heimdash.data

import de.heimdash.tr
import de.heimdash.AppLanguage
import de.heimdash.R
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Einstellungen der Live-Aktivitäten (Einstellungen → Anzeige).
 * [enabled]: generell an oder aus. [waste]/[wasteCalendar]: Müllabfuhr aus einem Kalender von Home Assistant.
 * [preview]: zeigt eine Pendel- und eine Müll-Aktivität ohne Home Assistant, zum Ausprobieren der Darstellung.
 */
data class LiveActivitySettings(
    val enabled: Boolean = true,
    val waste: Boolean = true,
    val wasteCalendar: String = DefaultWasteCalendar,
    val preview: Boolean = false,
) {
    companion object {
        const val DefaultWasteCalendar = "calendar.mull"
    }
}

/**
 * Sammelt alle Live-Aktivitäten: Entitäten mit `heimdash_live: true` aus Home Assistant (über die normale
 * Zustands-Abo, übersteht also Verbindungsabbrüche), die Müllabfuhr aus einem Kalender und die Vorschau.
 * Alle Methoden auf dem Hauptthread aufrufen.
 */
object LiveActivities {
    private const val TAG = "LiveActivities"
    private const val Prefs = "live_activities"

    var settings by mutableStateOf(LiveActivitySettings())
        private set

    /** Aktivitäten aus Home Assistant, ungefiltert; Sichtbarkeit prüft [current]. */
    var fromHomeAssistant by mutableStateOf<List<LiveActivity>>(emptyList())
        private set

    /** Abholungen aus dem Müllkalender der nächsten Wochen. */
    var wastePickups by mutableStateOf<List<WastePickup>>(emptyList())
        private set

    /** Lesbarer Fehler beim Laden des Müllkalenders, für die Einstellungen. */
    var wasteError by mutableStateOf<String?>(null)
        private set

    /**
     * Aktivitäten aus Events `heimdash_live_activity`, je `id` das letzte Event. Als Rohdaten mit Empfangszeit
     * gespeichert, damit sie einen Neustart innerhalb ihrer Gültigkeit überstehen.
     */
    var fromEvents by mutableStateOf<List<LiveActivity>>(emptyList())
        private set

    /**
     * Aktivitäten aus HeimDash selbst, etwa der laufende Kochschritt; gelesen bei jedem [current], damit sie ohne
     * eigenes Speichern immer stimmen. Unabhängig von den Einstellungen für Home Assistant, Müll und Vorschau.
     */
    var local: (Instant) -> List<LiveActivity> = { emptyList() }

    /** Lesbarer Hinweis, wenn Home Assistant das Event-Abo ablehnt (etwa ohne Administratorrechte). */
    var eventChannelError by mutableStateOf<String?>(null)
        internal set

    private val events = LinkedHashMap<String, StoredEvent>()
    private var prefs: android.content.SharedPreferences? = null
    private var loaded = false

    private data class StoredEvent(val data: JSONObject, val received: Instant)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        prefs = p
        LiveSnoozes.load(context)
        loadEvents(p.getString("events", null))
        val d = LiveActivitySettings()
        settings = LiveActivitySettings(
            enabled = p.getBoolean("enabled", d.enabled),
            waste = p.getBoolean("waste", d.waste),
            wasteCalendar = p.getString("waste_calendar", null) ?: d.wasteCalendar,
            preview = p.getBoolean("preview", d.preview),
        )
    }

    fun update(context: Context, settings: LiveActivitySettings) {
        if (settings.wasteCalendar != this.settings.wasteCalendar) wastePickups = emptyList()
        this.settings = settings
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit {
            putBoolean("enabled", settings.enabled)
            putBoolean("waste", settings.waste)
            putString("waste_calendar", settings.wasteCalendar)
            putBoolean("preview", settings.preview)
        }
    }

    /** Alle sichtbaren Aktivitäten zum Zeitpunkt [now], sortiert; leer, wenn ausgeschaltet. */
    fun current(now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<LiveActivity> {
        val s = settings
        if (!s.enabled) return emptyList()
        val local = LocalDateTime.ofInstant(now, zone)
        val all = buildList {
            addAll(fromHomeAssistant)
            addAll(fromEvents)
            addAll(local(now))
            // Ohne Müllkalender aus Home Assistant zählen die Kalender des Widgets „Abholung“. Nach „Erledigt“ ist die
            // Tonne draußen, dann bleibt die Aktivität für diesen Abholtag weg.
            if (s.waste) {
                val pickups = wasteSource(local.toLocalDate())
                if (WasteSchedule.activeDay(pickups, local) != WasteReminders.doneFor) WasteSchedule.activity(pickups, local, zone)?.let(::add)
            }
            if (s.preview) addAll(preview(now, zone))
        }
        // „In 30 Min.“ / „In 1 Std.“: bis dahin ausgeblendet.
        return LiveActivityContract.visible(all, now).filterNot { LiveSnoozes.isHidden(it.id, now) }
    }

    private fun wasteSource(today: LocalDate): List<WastePickup> = wastePickups.ifEmpty { WasteReminders.devicePickups(today) }

    /** Abholtag der Müll-Aktivität, die zu [now] sichtbar wäre (für „Erledigt“), sonst null. */
    fun wasteDay(now: Instant, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val local = LocalDateTime.ofInstant(now, zone)
        return WasteSchedule.activeDay(wasteSource(local.toLocalDate()), local)
    }

    /** Was die Müll-Aktivität zu [now] zeigt, als [WasteDue] für die Erinnerung mit Animation und Stimme. */
    fun wasteDueNow(now: Instant, zone: ZoneId = ZoneId.systemDefault()): WasteDue? {
        val local = LocalDateTime.ofInstant(now, zone)
        val pickups = wasteSource(local.toLocalDate())
        val day = WasteSchedule.activeDay(pickups, local) ?: return null
        val kinds = pickups.filter { it.date == day }.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct()
        return if (kinds.isEmpty()) null else WasteDue(kinds, day)
    }

    /** Von [HomeAssistant] für jedes Event `heimdash_live_activity`. */
    internal fun onEvent(data: JSONObject, received: Instant = Instant.now()) {
        when (val result = LiveActivityContract.parseEvent(data, received)) {
            null -> {
                Log.w(TAG, "Event ohne id ignoriert: $data")
                return
            }
            is LiveActivityContract.EventResult.Remove -> events.remove(result.id)
            is LiveActivityContract.EventResult.Upsert -> {
                events.remove(result.activity.id)
                events[result.activity.id] = StoredEvent(data, received)
            }
        }
        publishEvents(received)
    }

    /** Abgelaufene Events vergessen und die Liste neu aufbauen; speichert, wenn sich etwas geändert hat. */
    private fun publishEvents(now: Instant) {
        val parsed = events.values.mapNotNull { e ->
            (LiveActivityContract.parseEvent(e.data, e.received) as? LiveActivityContract.EventResult.Upsert)?.activity
        }
        val expired = parsed.filter { !it.isVisible(now) }.map { it.id }.toSet()
        expired.forEach(events::remove)
        val list = parsed.filter { it.id !in expired }
        if (list != fromEvents) fromEvents = list
        saveEvents()
    }

    private fun saveEvents() {
        val array = org.json.JSONArray(events.values.map { JSONObject().put("data", it.data).put("received", it.received.toEpochMilli()) })
        prefs?.edit { putString("events", array.toString()) }
    }

    private fun loadEvents(raw: String?) {
        runCatching {
            val array = org.json.JSONArray(raw ?: return)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val data = o.getJSONObject("data")
                val id = data.optString("id").takeIf { it.isNotBlank() } ?: continue
                events[id] = StoredEvent(data, Instant.ofEpochMilli(o.getLong("received")))
            }
        }.onFailure { Log.w(TAG, "Gespeicherte Live-Aktivitäten unlesbar", it) }
        publishEvents(Instant.now())
    }

    /** Abgelaufene Event-Aktivitäten aufräumen; aus dem Takt der Anzeige. */
    fun prune(now: Instant) {
        if (fromEvents.any { !it.isVisible(now) }) publishEvents(now)
    }

    /** Von [HomeAssistant] mit allen bekannten Zuständen, nach dem Laden und bei Änderungen an Live-Entitäten. */
    internal fun onHomeAssistant(states: Collection<JSONObject>) {
        val routes = states.filter { it.optString("entity_id").startsWith(LiveActivityContract.RoutePrefix) }
            .associate { it.optString("entity_id").removePrefix(LiveActivityContract.RoutePrefix) to LiveActivityContract.parseRoute(it) }
        val list = states.mapNotNull { runCatching { LiveActivityContract.fromState(it) }.getOrNull() }.map { a ->
            // Eine Route ersetzt die namenlosen Punkte (`steps: 5`) bzw. fehlende Schritte.
            val route = routes[a.id]
            if (route != null && (a.steps.isEmpty() || a.stepIcons)) {
                a.copy(steps = route.first, stepIconNames = route.second, stepIcons = false)
            } else a
        }
        if (list != fromHomeAssistant) fromHomeAssistant = list
    }

    /** Ob [entityId] gerade als Live-Aktivität bekannt ist, damit auch das Abschalten des Markers ankommt. */
    internal fun knows(entityId: String) = fromHomeAssistant.any { it.id == entityId }

    internal fun clearHomeAssistant() {
        fromHomeAssistant = emptyList()
        wastePickups = emptyList()
        WasherLive.reset()
    }

    /**
     * Lädt den Müllkalender, solange Home Assistant verbunden ist, alle 30 Minuten neu. Aus einem LaunchedEffect,
     * der bei Statuswechseln und geänderten Einstellungen neu startet.
     */
    suspend fun refreshWasteLoop() {
        while (true) {
            val s = settings
            val calendar = s.wasteCalendar
            if (!s.enabled || !s.waste || HomeAssistant.status != HaStatus.Connected) return
            if (HomeAssistant.calendarEntities.none { it.first == calendar }) {
                wasteError = tr(R.string.live_cal_not_found, calendar)
                wastePickups = emptyList()
                return
            }
            try {
                val zone = ZoneId.systemDefault()
                val from = LocalDate.now(zone).atStartOfDay(zone).toOffsetDateTime()
                val rows = HomeAssistant.calendarEvents(listOf(calendar), from, from.plusDays(35))[calendar]
                wastePickups = rows?.let { WasteSchedule.fromCalendar(it, zone) }.orEmpty()
                wasteError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Müllkalender nicht geladen", e)
                wasteError = tr(R.string.live_cal_load_failed)
            }
            delay(30 * 60_000L)
        }
    }

    /**
     * Vorschau ohne Home Assistant: eine Heimfahrt, die in 30 Minuten einmal durchläuft und wieder von vorn beginnt,
     * und die Müllabfuhr für morgen.
     */
    fun preview(now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<LiveActivity> {
        val cycle = Duration.ofMinutes(30).seconds
        val elapsed = Math.floorMod(now.epochSecond, cycle)
        val start = now.minusSeconds(elapsed)
        val progress = elapsed.toFloat() / cycle
        val eta = start.plusSeconds(cycle)
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        val km = 24.0 * (1 - progress)
        val commute = LiveActivity(
            id = "preview.commute",
            title = tr(R.string.live_demo_title),
            subtitle = if (progress < 0.95f) tr(R.string.live_demo_clear) else tr(R.string.live_demo_almost),
            icon = "mdi:car",
            accent = 0xFF30D158,
            progress = progress,
            steps = listOf(tr(R.string.live_work), "¼", "½", "¾", tr(R.string.launcher_home)),
            eta = eta,
            priority = 10,
            details = listOf(
                tr(R.string.live_demo_left_at, clock.format(start)),
                tr(R.string.live_demo_km_left).format(AppLanguage.locale, km),
                tr(R.string.live_demo_traffic),
            ),
            updated = start,
        )
        val tomorrow = now.atZone(zone).toLocalDate().plusDays(1)
        val waste = WasteSchedule.activity(
            listOf(
                WastePickup(tr(R.string.live_waste_yellow), tomorrow),
                WastePickup(tr(R.string.live_waste_paper), tomorrow),
                WastePickup(tr(R.string.live_waste_general), tomorrow.plusDays(7)),
                WastePickup(tr(R.string.live_waste_organic), tomorrow.plusDays(14)),
            ),
            // Die Vorschau zeigt die Müll-Karte immer, wie am Vorabend.
            tomorrow.minusDays(1).atTime(18, 0),
            zone,
        )?.copy(id = "preview.waste", expires = null)
        return listOfNotNull(commute, waste)
    }
}

/**
 * Live-Aktivitäten, die beim Antippen eine App öffnen statt aufzuklappen, etwa „Paket kommt“ die Pakete-App. Die App
 * setzt [opener]; [open] sagt, ob die Kennung behandelt wurde.
 */
object LiveLinks {
    var opener: ((String) -> Boolean)? = null

    fun open(id: String): Boolean = opener?.invoke(id) == true
}
