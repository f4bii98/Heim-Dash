package de.heimdash.data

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

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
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
            if (s.waste) WasteSchedule.activity(wastePickups, local, zone)?.let(::add)
            if (s.preview) addAll(preview(now, zone))
        }
        return LiveActivityContract.visible(all, now)
    }

    /** Von [HomeAssistant] mit allen bekannten Zuständen, nach dem Laden und bei Änderungen an Live-Entitäten. */
    internal fun onHomeAssistant(states: Collection<JSONObject>) {
        val list = states.mapNotNull { runCatching { LiveActivityContract.parse(it) }.getOrNull() }
        if (list != fromHomeAssistant) fromHomeAssistant = list
    }

    /** Ob [entityId] gerade als Live-Aktivität bekannt ist, damit auch das Abschalten des Markers ankommt. */
    internal fun knows(entityId: String) = fromHomeAssistant.any { it.id == entityId }

    internal fun clearHomeAssistant() {
        fromHomeAssistant = emptyList()
        wastePickups = emptyList()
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
                wasteError = "Kalender $calendar nicht gefunden"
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
                wasteError = "Kalender konnte nicht geladen werden"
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
            title = "Auf dem Heimweg",
            subtitle = if (progress < 0.95f) "A3 · freie Fahrt" else "Gleich zuhause",
            icon = "mdi:car",
            accent = 0xFF30D158,
            progress = progress,
            steps = listOf("Arbeit", "¼", "½", "¾", "Zuhause"),
            eta = eta,
            priority = 10,
            details = listOf(
                "Losgefahren um ${clock.format(start)}",
                "Noch %.1f km".format(km).replace('.', ','),
                "Verkehr: frei",
            ),
            updated = start,
        )
        val tomorrow = now.atZone(zone).toLocalDate().plusDays(1)
        val waste = WasteSchedule.activity(
            listOf(
                WastePickup("Gelber Sack", tomorrow),
                WastePickup("Papier", tomorrow),
                WastePickup("Restmüll", tomorrow.plusDays(7)),
                WastePickup("Bio", tomorrow.plusDays(14)),
            ),
            // Die Vorschau zeigt die Müll-Karte immer, wie am Vorabend.
            tomorrow.minusDays(1).atTime(18, 0),
            zone,
        )?.copy(id = "preview.waste", expires = null)
        return listOfNotNull(commute, waste)
    }
}
