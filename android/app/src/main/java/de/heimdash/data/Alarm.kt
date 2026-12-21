package de.heimdash.data

import androidx.annotation.StringRes
import de.heimdash.tr
import de.heimdash.R

/**
 * Scharfschalt-Modi einer Alarmanlage (`alarm_control_panel` in Home Assistant). [feature] ist das Bit in
 * `supported_features`, [state] der Zustand, den Home Assistant danach meldet, [service] der Dienst dafür.
 */
enum class AlarmMode(val state: String, val service: String, @StringRes val labelRes: Int, val feature: Int) {
    Home("armed_home", "alarm_arm_home", R.string.alm_home, 1),
    Away("armed_away", "alarm_arm_away", R.string.alm_away, 2),
    Night("armed_night", "alarm_arm_night", R.string.alm_night, 4),
    Vacation("armed_vacation", "alarm_arm_vacation", R.string.alm_vacation, 32),
    Custom("armed_custom_bypass", "alarm_arm_custom_bypass", R.string.alm_custom, 16),
    ;

    val label: String get() = tr(labelRes)
}

/** Grobe Lage für die Farbe des Vollbilds: aus, scharf, im Übergang, ausgelöst. */
enum class AlarmTone { Off, Armed, Busy, Triggered, Unknown }

/**
 * Zustand einer Alarmanlage. [modes] sind die Modi, die sie kann; [codeFormat] ist `number`, `text` oder null
 * (kein Code). [codeArmRequired]: Auch Scharfschalten braucht den Code, nicht nur Ausschalten.
 */
data class AlarmInfo(
    val state: String,
    val modes: List<AlarmMode>,
    val codeFormat: String? = null,
    val codeArmRequired: Boolean = false,
) {
    /** Aktiver Modus, wenn scharf (auch während „ausgelöst“ ist der zuletzt gewählte Modus nicht bekannt). */
    val mode: AlarmMode? get() = AlarmMode.entries.firstOrNull { it.state == state }

    val tone: AlarmTone get() = when {
        state == "disarmed" -> AlarmTone.Off
        mode != null -> AlarmTone.Armed
        state == "triggered" -> AlarmTone.Triggered
        state in setOf("arming", "pending", "disarming") -> AlarmTone.Busy
        else -> AlarmTone.Unknown
    }

    /** Zustand in einem Wort, groß im Vollbild und als Status auf der Kachel. */
    val label: String get() = mode?.label ?: when (state) {
        "disarmed" -> tr(R.string.alm_off)
        "arming" -> tr(R.string.alm_arming)
        "pending" -> tr(R.string.alm_pending)
        "disarming" -> tr(R.string.alm_disarming)
        "triggered" -> tr(R.string.alm_triggered)
        else -> tr(R.string.alm_unreachable)
    }

    val armed: Boolean get() = tone == AlarmTone.Armed || tone == AlarmTone.Triggered

    /** Ob dieser Wechsel (null = ausschalten) einen Code braucht, so wie Home Assistant es prüft. */
    fun needsCode(target: AlarmMode?): Boolean = codeFormat != null && (target == null || codeArmRequired)

    companion object {
        fun of(state: String, supportedFeatures: Int, codeFormat: String?, codeArmRequired: Boolean) = AlarmInfo(
            state = state,
            modes = AlarmMode.entries.filter { supportedFeatures and it.feature != 0 },
            codeFormat = codeFormat?.takeIf { it == "number" || it == "text" },
            codeArmRequired = codeArmRequired,
        )
    }
}
