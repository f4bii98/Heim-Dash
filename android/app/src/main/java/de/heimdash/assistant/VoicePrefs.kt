package de.heimdash.assistant

import android.content.Context
import androidx.annotation.StringRes
import de.heimdash.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.heimdash.satellite.SatellitePrefs
import de.heimdash.assistant.stt.SpeechSettings
import de.heimdash.assistant.tts.TtsSettings
import de.heimdash.assistant.wake.WakeSettings

/** Wie das Tablet zuhört; die eine Grundentscheidung der Sprachsteuerung. */
enum class VoiceMode(@StringRes private val labelRes: Int) {
    /** Keine Sprachsteuerung: Das Mikrofon bleibt zu, Herunterziehen öffnet das Kontrollzentrum. */
    Off(R.string.assistant_mode_off),
    /** ESPHome-Sprachsatellit: Das Tablet hört und spricht, Home Assistant versteht und antwortet. */
    Satellite(R.string.assistant_mode_satellite),
    /** Alles auf dem Tablet: microWakeWord, Kroko, eigene Befehle mit KI als Rückfall, Piper-Stimme. */
    Local(R.string.assistant_mode_local),
    ;

    val label: String get() = tx(labelRes)

    companion object {
        /**
         * Ohne gespeicherten Modus (vor dieser Einstellung): War der Satellit an, bleibt er es; sonst lief der eigene
         * Assistent über das Herunterziehen, also „Lokal“.
         */
        fun migrate(stored: String?, satelliteOn: Boolean): VoiceMode =
            stored?.let { name -> entries.firstOrNull { it.name == name } } ?: if (satelliteOn) Satellite else Local
    }
}

/** Einstellungen der Sprachsteuerung. */
object VoicePrefs {
    private const val KEY_ROOM = "here_room"
    private const val KEY_MODE = "mode"
    private fun prefs(context: Context) = context.getSharedPreferences("voice", Context.MODE_PRIVATE)

    /** Zwischengespeichert und beobachtbar: Oberfläche und Wakeword reagieren sofort auf einen Wechsel. */
    private var cachedMode by mutableStateOf<VoiceMode?>(null)

    fun mode(context: Context): VoiceMode = cachedMode
        ?: VoiceMode.migrate(prefs(context).getString(KEY_MODE, null), SatellitePrefs.enabled(context)).also { cachedMode = it }

    /** Speichert nur; Satellit, Wakeword und Modelle schaltet der Aufrufer um. */
    fun setMode(context: Context, mode: VoiceMode) {
        prefs(context).edit { putString(KEY_MODE, mode.name) }
        cachedMode = mode
    }

    /** Raum, in dem dieses Tablet hängt; Ziel von „Licht an“ ohne Ortsangabe. */
    fun hereRoom(context: Context): String? = prefs(context).getString(KEY_ROOM, null)
    fun setHereRoom(context: Context, roomId: String?) = prefs(context).edit { putString(KEY_ROOM, roomId) }

    fun feedback(context: Context): FeedbackMode =
        prefs(context).getString(KEY_FEEDBACK, null)?.let { name -> FeedbackMode.entries.firstOrNull { it.name == name } } ?: FeedbackMode.Auto
    fun setFeedback(context: Context, mode: FeedbackMode) = prefs(context).edit { putString(KEY_FEEDBACK, mode.name) }

    /** Kurzer Ton, sobald das Mikrofon offen ist. */
    fun startTone(context: Context): Boolean = prefs(context).getBoolean(KEY_START_TONE, true)
    fun setStartTone(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KEY_START_TONE, on) }

    /** Gewählte Stimme von Androids Sprachausgabe. */
    fun voice(context: Context): String? = prefs(context).getString(KEY_VOICE, null)
    fun setVoice(context: Context, name: String?) = prefs(context).edit { putString(KEY_VOICE, name) }

    fun wake(context: Context): WakeSettings = prefs(context).let { p -> WakeSettings.load { p.getString(it, null) } }
    fun setWake(context: Context, settings: WakeSettings) = prefs(context).edit { settings.save { key, value -> putString(key, value) } }

    /** Das Modell passt zur App-Sprache: Wer Englisch wählt, bekommt automatisch das englische Kroko-Modell. */
    fun speech(context: Context): SpeechSettings = prefs(context).let { p -> SpeechSettings.load { p.getString(it, null) } }
        .let { it.copy(model = it.model.forLanguage(AssistantLanguage.current())) }
    fun setSpeech(context: Context, settings: SpeechSettings) = prefs(context).edit { settings.save { key, value -> putString(key, value) } }

    /** Piper-Stimme und Tempo. */
    fun tts(context: Context): TtsSettings = prefs(context).let { p -> TtsSettings.load({ p.getString(it, null) }) }
    fun setTts(context: Context, settings: TtsSettings) = prefs(context).edit { settings.save { key, value -> putString(key, value) } }

    private const val KEY_FEEDBACK = "feedback"
    private const val KEY_VOICE = "voice"
    private const val KEY_START_TONE = "start_tone"
}
