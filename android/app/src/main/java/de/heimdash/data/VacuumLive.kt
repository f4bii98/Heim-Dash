package de.heimdash.data

import de.heimdash.tr
import de.heimdash.R

/**
 * Live-Aktivität für den Saugroboter: Solange er reinigt, pausiert oder zur Station fährt, steht oben eine Lasche mit
 * Raum, Fortschritt bzw. Dauer und Akku. Aufgeklappt zeigt sie Pause/Fortsetzen und „Zur Station“
 * (siehe `ui/island/DynamicIsland.kt`), die über [command] laufen.
 */
object VacuumLive {
    const val Prefix = "heimdash.vacuum."

    /** Ausgeführt vom Hauptbildschirm: Befehl an den Sauger mit dieser Entity-ID. */
    var command: (entityId: String, command: VacuumCommand) -> Unit = { _, _ -> }

    fun isVacuum(activityId: String) = activityId.startsWith(Prefix)

    fun entityId(activityId: String) = activityId.removePrefix(Prefix)

    /** Zustände der Aktivität im Feld `state`, damit die aufgeklappte Lasche die passenden Knöpfe zeigt. */
    const val Cleaning = "cleaning"
    const val Paused = "paused"
    const val Returning = "returning"

    /** Aktivitäten aller Sauger in [devices], die gerade beschäftigt sind. */
    fun activities(devices: List<Device>): List<LiveActivity> = devices.mapNotNull(::activity)

    /** Die Aktivität zu einem Sauger, null, wenn er nichts tut. Rein, damit testbar. */
    fun activity(device: Device): LiveActivity? {
        val info = device.vacuum ?: return null
        val state = when (info.activity) {
            VacuumActivity.Cleaning -> Cleaning
            VacuumActivity.Paused -> Paused
            VacuumActivity.Returning -> Returning
            else -> return null
        }
        val name = vacuumDisplayName(device.name)
        val mop = info.mopping
        val active = info.activeRooms.mapNotNull(info::roomName)
        val current = info.currentRoom
        val title = when (state) {
            Paused -> tr(R.string.vac_paused, name)
            Returning -> tr(R.string.vac_returning, name)
            else -> if (mop) tr(R.string.vac_mopping, name) else tr(R.string.vac_vacuuming, name)
        }
        val subtitle = when {
            state == Returning -> tr(R.string.vac_to_dock)
            active.size == 1 -> active.single()
            active.size > 1 && current != null && current in active -> tr(R.string.vac_n_of_m, current, active.indexOf(current) + 1, active.size)
            active.size > 1 -> roomList(active)
            current != null -> current
            else -> tr(R.string.vac_whole_home)
        }
        // Mehrere Räume ergeben eine Timeline mit dem aktuellen Raum als erreichtem Schritt.
        val steps = if (active.size >= 2 && state != Returning) active else emptyList()
        val step = current?.let { steps.indexOf(it) }?.takeIf { it >= 0 }
        val progress = info.progress?.takeIf { it in 0..100 }?.let { it / 100f }
        val details = listOfNotNull(
            info.cleaningMinutes?.takeIf { it > 0 && state != Returning }?.let { tr(R.string.vac_since_min, it) },
            info.cleanedArea?.takeIf { it > 0 && state != Returning }?.let { "$it m²" },
            info.battery?.let { tr(R.string.vac_battery, it) },
            if (mop && state != Returning) tr(R.string.vac_mop) else null,
        )
        return LiveActivity(
            id = Prefix + device.id,
            title = title,
            subtitle = subtitle,
            icon = "mdi:robot-vacuum",
            accent = if (mop) MopAccent else VacuumAccent,
            progress = progress,
            steps = steps,
            step = step,
            priority = 40,
            details = details,
            state = state,
        )
    }

    /**
     * Wert rechts in der kompakten Lasche: echter Fortschritt, wenn der Sauger ihn meldet, sonst die Dauer („12 Min“).
     * Der Fortschritt aus der Raum-Timeline zählt hier nicht, er wäre zu ungenau.
     */
    fun trailing(activity: LiveActivity): String? =
        activity.progress?.let { "${(it * 100).toInt()} %" }
            ?: activity.details.firstOrNull { it.startsWith(tr(R.string.vac_since_prefix)) }?.removePrefix(tr(R.string.vac_since_prefix))

    /** Türkis wie die Saugroboter-Kachel; Wischen in Blau. */
    const val VacuumAccent = 0xFF30C8B4L
    const val MopAccent = 0xFF0A84FFL
}
