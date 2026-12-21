package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R
import java.util.Locale

/** Was der Saugroboter gerade tut, nach dem Zustand von `vacuum.*` in Home Assistant. */
enum class VacuumActivity(@StringRes val labelRes: Int) {
    Cleaning(R.string.vc_cleaning),
    Paused(R.string.vc_paused),
    Returning(R.string.vc_returning),
    Docked(R.string.vc_docked),
    Idle(R.string.vc_idle),
    Error(R.string.vc_error),
    Unavailable(R.string.vc_unavailable);
    val label: String get() = tr(labelRes)

    companion object {
        fun of(state: String): VacuumActivity = when (state) {
            "cleaning" -> Cleaning
            "paused" -> Paused
            "returning" -> Returning
            "docked" -> Docked
            "idle" -> Idle
            "error" -> Error
            else -> Unavailable
        }
    }
}

/** Wie der Sauger einzelne Räume reinigt: über eigene Kartensegmente oder über Bereiche aus Home Assistant. */
enum class VacuumRoomMode { None, Segments, Areas }

/** Ein Raum, den der Sauger reinigen kann. [id] ist die Segment-ID des Saugers oder die Bereichs-ID aus Home Assistant. */
data class VacuumRoom(val id: String, val name: String)

/**
 * Zustand eines Saugroboters. [features] sind die `supported_features` aus Home Assistant ([VacuumFeature]).
 * [rooms] kommen bei [VacuumRoomMode.Segments] vom Sauger selbst (etwa Dreame), bei [VacuumRoomMode.Areas]
 * aus den Bereichen von Home Assistant (`vacuum.clean_area`).
 */
data class VacuumInfo(
    val activity: VacuumActivity,
    val battery: Int? = null,
    val charging: Boolean = false,
    val error: String? = null,
    val features: Int = 0,
    val fanSpeed: String? = null,
    val fanSpeeds: List<String> = emptyList(),
    val roomMode: VacuumRoomMode = VacuumRoomMode.None,
    val rooms: List<VacuumRoom> = emptyList(),
    val currentRoom: String? = null,
    /** Reinigungsmodus laut Sauger, z. B. `sweeping` oder `sweeping_and_mopping` (Dreame); null, wenn er keinen meldet. */
    val cleaningMode: String? = null,
    /** Mögliche Reinigungsmodi in der Schreibweise des Selects ([modeSelect]). */
    val cleaningModes: List<String> = emptyList(),
    /** `select.*` desselben Geräts, das den Reinigungsmodus setzt; ohne es kann HeimDash nur so reinigen, wie eingestellt. */
    val modeSelect: String? = null,
    /** Kamera-Entität mit der Karte des Saugers (Dreame: `camera.*_map`), null ohne Karte. */
    val mapCamera: String? = null,
    /** Laufende bzw. letzte Reinigung: Minuten und Quadratmeter, soweit der Sauger sie meldet. */
    val cleaningMinutes: Int? = null,
    val cleanedArea: Int? = null,
    /** Fortschritt 0..100, falls der Sauger ihn meldet. */
    val progress: Int? = null,
    /** IDs der Räume ([rooms]) im laufenden Auftrag, in Reihenfolge. */
    val activeRooms: List<String> = emptyList(),
) {
    /** Wischt er gerade bzw. ist Wischen eingestellt? */
    val mopping: Boolean get() = cleaningMode?.let(::isMopMode) == true

    /** Kann HeimDash zwischen Saugen und Wischen wählen? */
    val canChooseMode: Boolean get() = modeSelect != null && cleaningModeFor(mop = true, cleaningModes) != null

    /** Name des Raums mit dieser ID. */
    fun roomName(id: String): String? = rooms.firstOrNull { it.id == id }?.name

    fun supports(feature: Int) = features and feature != 0

    val busy get() = activity == VacuumActivity.Cleaning || activity == VacuumActivity.Returning

    /** Start bzw. Fortsetzen ist sinnvoll, solange er nicht schon reinigt. */
    val canStart get() = supports(VacuumFeature.Start) && activity != VacuumActivity.Cleaning && activity != VacuumActivity.Unavailable
    val canPause get() = supports(VacuumFeature.Pause) && busy
    val canReturn get() = supports(VacuumFeature.ReturnHome) && activity != VacuumActivity.Docked && activity != VacuumActivity.Returning &&
        activity != VacuumActivity.Unavailable
    val canLocate get() = supports(VacuumFeature.Locate) && activity != VacuumActivity.Unavailable

    /** „Reinigt · Küche“, „An der Ladestation · 100 %“, „Störung: Bürste blockiert“. */
    val summary: String
        get() = when {
            activity == VacuumActivity.Error && error != null -> tr(R.string.vc_error_detail, error)
            activity == VacuumActivity.Cleaning && currentRoom != null -> tr(R.string.vc_cleaning_room, currentRoom)
            battery != null && activity != VacuumActivity.Unavailable -> "${activity.label} · $battery %"
            else -> activity.label
        }
}

/** Bits aus `VacuumEntityFeature` in Home Assistant. */
object VacuumFeature {
    const val Pause = 4
    const val Stop = 8
    const val ReturnHome = 16
    const val FanSpeed = 32
    const val Battery = 64
    const val Locate = 512
    const val Start = 8192
    const val CleanArea = 16384
}

/** „Sweeping and mopping“ → `sweeping_and_mopping`, wie die Selects von Dreame ihre Optionen schreiben. */
fun cleaningModeKey(label: String): String = label.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')

/** Ob ein Reinigungsmodus wischt. */
fun isMopMode(mode: String): Boolean = "mop" in cleaningModeKey(mode)

/**
 * Welcher Modus für Saugen bzw. Wischen gesetzt wird. Saugen: reines Saugen (`sweeping`). Wischen: lieber „Saugen und
 * Wischen“ als nur Wischen, damit kein Staub verschmiert wird. Null, wenn es keinen passenden Modus gibt.
 */
fun cleaningModeFor(mop: Boolean, modes: List<String>): String? {
    val keys = modes.associateBy(::cleaningModeKey)
    return if (!mop) {
        keys["sweeping"] ?: keys.entries.firstOrNull { "sweep" in it.key && "mop" !in it.key }?.value
            ?: keys.entries.firstOrNull { "vacuum" in it.key && "mop" !in it.key }?.value
    } else {
        keys["sweeping_and_mopping"] ?: keys.entries.firstOrNull { "mop" in it.key && ("sweep" in it.key || "vacuum" in it.key) && "after" !in it.key }?.value
            ?: keys.entries.firstOrNull { "mop" in it.key }?.value
    }
}

/** Gerätename ohne doppelte Wörter: „Robertus   Robertus“ → „Robertus“. */
fun vacuumDisplayName(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }.joinToString(" ").ifEmpty { name }

/** Räume als Text: „Küche“, „Küche und Flur“, „Bad, Küche und Flur“. */
fun roomList(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names.single()
    else -> names.dropLast(1).joinToString(", ") + tr(R.string.cmn_and) + names.last()
}

/** Befehle aus Kachel und Steuerung. */
enum class VacuumCommand { Start, Pause, Return, Locate }

/** Saugstufen lesbar: „silent“ → „Leise“, „turbo“ → „Turbo“; Unbekanntes mit großem Anfangsbuchstaben. */
fun fanSpeedLabel(speed: String): String = when (speed.lowercase(Locale.ROOT)) {
    "silent", "quiet", "gentle", "low" -> tr(R.string.vc_quiet)
    "standard", "balanced", "normal", "medium" -> tr(R.string.vc_standard)
    "strong", "high" -> tr(R.string.vc_strong)
    "turbo" -> tr(R.string.vc_turbo)
    "max", "max+", "maximum" -> tr(R.string.vc_max)
    "off" -> tr(R.string.dh_off)
    "auto" -> tr(R.string.set_language_auto)
    "mop", "mopping" -> tr(R.string.vac_mop)
    else -> speed.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.GERMAN) }
}

/**
 * Räume, die der Sauger selbst kennt, aus dem Attribut `rooms` (Dreame und ähnliche): eine Karte → Liste von
 * `{id, name}`. Gilt die gewählte Karte ([selectedMap]), nur ihre; sonst die erste. Leere Namen fallen heraus.
 */
fun vacuumSegments(rooms: Map<String, List<Pair<String, String>>>, selectedMap: String?): List<VacuumRoom> {
    val list = selectedMap?.let(rooms::get) ?: rooms.values.firstOrNull() ?: return emptyList()
    return list.filter { it.second.isNotBlank() }.map { VacuumRoom(it.first, it.second.trim()) }.distinctBy { it.id }
}
