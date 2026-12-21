package de.heimdash.assistant.wake

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.assistant.tx

/**
 * Wie leicht das Wort auslöst. Die Werte je Stufe stehen in [MicroWakeWord.tuning]: „Normal“ ist der Wert aus dem
 * Manifest des Modells, strengere Stufen verlangen mehr Sicherheit über ein längeres Fenster.
 */
enum class WakeSensitivity(@StringRes private val labelRes: Int) {
    /** Für Räume mit laufendem Fernseher. */
    Strict(R.string.assistant_wake_strict),
    Reserved(R.string.assistant_wake_reserved),
    Normal(R.string.assistant_wake_normal),
    Sensitive(R.string.assistant_wake_sensitive),
    ;

    val label: String get() = tx(labelRes)
}

/**
 * Die Wörter von microWakeWord (ESPHome, Apache 2.0). Die Modelle liegen in der APK unter `assets/microwakeword/`;
 * [cutoff] und [window] stammen aus dem Manifest des jeweiligen Modells (Commit 40ff33f der Modellsammlung).
 */
enum class MicroWakeWord(val label: String, val asset: String, val cutoff: Float, val window: Int = 5) {
    /** Das am gründlichsten trainierte Wort, auch für die Sprachsatelliten von Home Assistant. */
    OkayNabu("Okay Nabu", "okay_nabu.tflite", 0.97f),
    HeyJarvis("Hey Jarvis", "hey_jarvis.tflite", 0.97f),
    Alexa("Alexa", "alexa.tflite", 0.9f),
    HeyMycroft("Hey Mycroft", "hey_mycroft.tflite", 0.95f),
    ;

    /** Kennung wie bei ESPHome („okay_nabu“); so heißt das Wort in der Auswahl des Satelliten in Home Assistant. */
    val satelliteId get() = asset.removeSuffix(".tflite")

    /**
     * Schwelle und Fenster nach Empfindlichkeit: „Normal“ ist der Wert aus dem Manifest, strenger verlangt eine höhere
     * Sicherheit über ein längeres Fenster.
     */
    fun tuning(sensitivity: WakeSensitivity): Pair<Float, Int> = when (sensitivity) {
        WakeSensitivity.Strict -> maxOf(cutoff, 0.99f) to window + 3
        WakeSensitivity.Reserved -> maxOf(cutoff, 0.98f) to window + 1
        WakeSensitivity.Normal -> cutoff to window
        WakeSensitivity.Sensitive -> (cutoff - 0.1f) to maxOf(3, window - 1)
    }
}

/** Wakeword-Einstellungen. Aus, bis es jemand einschaltet; das Mikrofon muss dafür erlaubt sein. */
data class WakeSettings(
    val enabled: Boolean = false,
    val sensitivity: WakeSensitivity = WakeSensitivity.Normal,
    val microWord: MicroWakeWord = MicroWakeWord.HeyJarvis,
) {
    /** So heißt das Wort, auf das gerade gehört wird; zum Entfernen aus dem Transkript. */
    val label get() = microWord.label

    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEnabled, enabled.toString())
        put(KeySensitivity, sensitivity.name)
        put(KeyMicroWord, microWord.name)
    }

    companion object {
        private const val KeyEnabled = "wake_enabled"
        private const val KeySensitivity = "wake_sensitivity"
        private const val KeyMicroWord = "wake_micro_word"
        /** Wort aus der Zeit mit openWakeWord; gilt nur noch, wenn es kein microWakeWord-Wort gibt. */
        private const val KeyLegacyWord = "wake_word"

        /** Unbekannte Werte, etwa ein entferntes Wort, fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): WakeSettings {
            val default = WakeSettings()
            val legacy = get(KeyLegacyWord)?.let { name -> MicroWakeWord.entries.firstOrNull { it.name == name } }
            return WakeSettings(
                enabled = get(KeyEnabled)?.toBooleanStrictOrNull() ?: default.enabled,
                sensitivity = get(KeySensitivity)?.let { name -> WakeSensitivity.entries.firstOrNull { it.name == name } } ?: default.sensitivity,
                microWord = get(KeyMicroWord)?.let { name -> MicroWakeWord.entries.firstOrNull { it.name == name } } ?: legacy ?: default.microWord,
            )
        }
    }
}
