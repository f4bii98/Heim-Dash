package de.heimdash.assistant

import android.content.Context
import androidx.core.content.edit
import de.heimdash.assistant.stt.SpeechSettings
import de.heimdash.assistant.tts.TtsSettings
import de.heimdash.assistant.wake.WakeSettings

/** Einstellungen der Sprachsteuerung. */
object VoicePrefs {
    private const val KEY_ROOM = "here_room"
    private fun prefs(context: Context) = context.getSharedPreferences("voice", Context.MODE_PRIVATE)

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

    fun speech(context: Context): SpeechSettings = prefs(context).let { p -> SpeechSettings.load { p.getString(it, null) } }
    fun setSpeech(context: Context, settings: SpeechSettings) = prefs(context).edit { settings.save { key, value -> putString(key, value) } }

    /** Welche Stimme spricht: Android, Piper auf dem Gerät oder OpenAI. */
    fun tts(context: Context): TtsSettings = prefs(context).let { p -> TtsSettings.load { p.getString(it, null) } }
    fun setTts(context: Context, settings: TtsSettings) = prefs(context).edit { settings.save { key, value -> putString(key, value) } }

    private const val KEY_FEEDBACK = "feedback"
    private const val KEY_VOICE = "voice"
    private const val KEY_START_TONE = "start_tone"
}
