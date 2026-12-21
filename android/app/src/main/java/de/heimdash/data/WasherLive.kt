package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Live-Aktivität für die Waschmaschine: Solange sie läuft, zeigt die Lasche Programm, Fortschritt und Restzeit.
 * Ist sie fertig, bleibt „Fertig · Bitte ausräumen“ stehen, bis die Tür aufgeht oder man sie aufgeklappt zum Erledigen schiebt.
 *
 * Gelesen werden die Entitäten der Haier/Hisense-Integration des Geräts „Waschmaschine“ direkt aus dem Zustands-Abo,
 * ohne Helfer oder YAML in Home Assistant.
 */
object WasherLive {
    const val Id = "heimdash.washer"

    const val Running = "running"
    const val Paused = "paused"
    const val Alarm = "alarm"
    const val Done = "done"

    const val StatusEntity = "sensor.waschmaschine_machine_status"
    const val ProgramEntity = "sensor.waschmaschine_selected_program"
    const val RemainingEntity = "sensor.waschmaschine_remaining_time_of_selected_program"
    const val TotalEntity = "sensor.waschmaschine_selected_program_total_time"
    const val DoorEntity = "sensor.waschmaschine_door_status"

    private val Entities = setOf(StatusEntity, ProgramEntity, RemainingEntity, TotalEntity, DoorEntity)

    /** Aktueller Zustand der Maschine in Minuten; rein, damit testbar. */
    data class Snapshot(
        val status: String,
        val program: String? = null,
        val remainingMinutes: Int? = null,
        val totalMinutes: Int? = null,
        val doorOpen: Boolean = false,
    ) {
        val active: Boolean get() = status == Running || status == Paused
    }

    var snapshot by mutableStateOf<Snapshot?>(null)
        private set

    /** Wann der letzte Lauf zu Ende ging; null, solange nichts auszuräumen ist. */
    var finishedAt by mutableStateOf<Instant?>(null)
        private set

    fun watches(entityId: String) = entityId in Entities

    /** Von [HomeAssistant] mit allen bekannten Zuständen und bei Änderungen der Waschmaschinen-Entitäten. */
    internal fun onHomeAssistant(states: Collection<JSONObject>, now: Instant = Instant.now()) {
        val byId = HashMap<String, String>()
        for (s in states) {
            val id = s.optString("entity_id")
            if (id in Entities) byId[id] = s.optString("state")
        }
        val status = byId[StatusEntity]?.lowercase()?.takeIf { it.isNotEmpty() && it != "unknown" && it != "unavailable" }
        if (status == null) {
            snapshot = null
            return
        }
        apply(
            Snapshot(
                status = status,
                program = byId[ProgramEntity]?.takeIf { it.isNotEmpty() && it != "unknown" && it != "unavailable" },
                remainingMinutes = byId[RemainingEntity]?.toDoubleOrNull()?.toInt(),
                totalMinutes = byId[TotalEntity]?.toDoubleOrNull()?.toInt(),
                doorOpen = byId[DoorEntity] == "open",
            ),
            now,
        )
    }

    /** Übernimmt einen neuen Zustand und erkennt dabei Ende und Ausräumen. */
    internal fun apply(new: Snapshot, now: Instant) {
        val old = snapshot
        snapshot = new
        when {
            // Ein neuer Lauf beginnt, oder die Tür geht auf: nichts mehr auszuräumen.
            new.active || new.doorOpen -> finishedAt = null
            // Gerade noch gelaufen, jetzt nicht mehr: fertig.
            old != null && old.active -> finishedAt = now
        }
    }

    /** „Zum Erledigen schieben“: die Meldung „fertig“ verschwindet bis zum nächsten Lauf. */
    fun dismiss() {
        finishedAt = null
    }

    /** Beim Trennen von Home Assistant vergessen, damit nichts Altes stehen bleibt. */
    internal fun reset() {
        snapshot = null
        finishedAt = null
    }

    /** Die Aktivität zu [now], null, wenn die Maschine nichts zu melden hat. */
    fun activity(now: Instant, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? {
        val s = snapshot ?: return null
        return activity(s, finishedAt, now, zone)
    }

    /** Rein, damit testbar. */
    fun activity(s: Snapshot, finishedAt: Instant?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): LiveActivity? {
        val program = s.program?.let(::programName)
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        return when {
            s.status == Alarm -> LiveActivity(
                id = Id, title = tr(R.string.wash_error), subtitle = program, icon = "mdi:washing-machine-alert",
                accent = AlarmAccent, priority = 45, state = Alarm,
            )
            s.active -> {
                val remaining = s.remainingMinutes?.coerceAtLeast(0)
                val total = s.totalMinutes?.takeIf { it > 0 }
                val progress = if (remaining != null && total != null) (1f - remaining.toFloat() / total).coerceIn(0f, 1f) else null
                val paused = s.status == Paused
                val eta = if (!paused && remaining != null && remaining > 0) now.plus(Duration.ofMinutes(remaining.toLong())) else null
                LiveActivity(
                    id = Id,
                    title = if (paused) tr(R.string.wash_paused) else tr(R.string.wash_running),
                    subtitle = when {
                        remaining == 0 && !paused -> tr(R.string.wash_almost)
                        else -> program
                    },
                    icon = "mdi:washing-machine",
                    accent = WasherAccent,
                    progress = progress,
                    eta = eta,
                    etaLabel = tr(R.string.wash_done_at),
                    priority = 35,
                    details = listOfNotNull(
                        program?.takeIf { remaining == 0 && !paused },
                        remaining?.takeIf { it > 0 && !paused }?.let { tr(R.string.wash_done_around, clock.format(now.plus(Duration.ofMinutes(it.toLong())))) },
                        remaining?.takeIf { it > 0 }?.let { tr(R.string.wash_remaining, duration(it)) },
                    ),
                    state = if (paused) Paused else Running,
                )
            }
            finishedAt != null && !s.doorOpen -> LiveActivity(
                id = Id,
                title = tr(R.string.wash_finished),
                subtitle = tr(R.string.wash_unload),
                icon = "mdi:washing-machine",
                accent = DoneAccent,
                priority = 35,
                details = listOfNotNull(program, tr(R.string.wash_done_since, clock.format(finishedAt))),
                state = Done,
            )
            else -> null
        }
    }

    /** „1 Std. 5 Min“, „21 Min“. */
    internal fun duration(minutes: Int): String =
        if (minutes >= 60) tr(R.string.wash_h, minutes / 60) + (minutes % 60).let { if (it > 0) tr(R.string.wash_min_part, it) else "" } else tr(R.string.wash_min, minutes)

    internal fun programName(raw: String): String = when (raw) {
        "cotton" -> tr(R.string.wash_cotton)
        "cotton_dry" -> tr(R.string.wash_cotton_dry)
        "synthetic" -> tr(R.string.wash_easy)
        "synthetic_dry" -> tr(R.string.wash_easy_dry)
        "eco_40_60" -> tr(R.string.wash_eco)
        "wool" -> tr(R.string.wash_wool)
        "refresh" -> tr(R.string.wash_refresh)
        "quick_15" -> tr(R.string.wash_quick)
        "power_49" -> tr(R.string.wash_power)
        "daily_wash" -> tr(R.string.wash_daily)
        else -> raw.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    /** Blau wie Wasser; fertig in Grün, Fehler in Rot. */
    const val WasherAccent = 0xFF0A84FFL
    const val DoneAccent = 0xFF30D158L
    const val AlarmAccent = 0xFFFF453AL
}
