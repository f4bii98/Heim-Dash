package de.heimdash.ui.settings

import de.heimdash.R
import de.heimdash.assistant.stt.SpeechEngine
import de.heimdash.assistant.tts.VoiceEngine

/** Symbole der Einstellungszeilen an einer Stelle, damit dieselbe Sache überall gleich aussieht. */
internal object Sym {
    // Sprache
    val Mic = RowIcon(R.drawable.ic_mic, Tint.Red)
    val Room = RowIcon(R.drawable.ic_home, Tint.Orange)
    val WakeOn = RowIcon(R.drawable.ic_hearing, Tint.Purple)
    val WakeWord = RowIcon(R.drawable.ic_record_voice_over, Tint.Purple)
    val Sensitivity = RowIcon(R.drawable.ic_tune, Tint.Gray)
    val Test = RowIcon(R.drawable.ic_graphic_eq, Tint.Green)
    val Download = RowIcon(R.drawable.ic_download, Tint.Blue)
    val StartTone = RowIcon(R.drawable.ic_notifications_active, Tint.Red)
    val Feedback = RowIcon(R.drawable.ic_forum, Tint.Green)
    val Speaker = RowIcon(R.drawable.ic_interpreter_mode, Tint.Indigo)
    val Tempo = RowIcon(R.drawable.ic_speed, Tint.Orange)
    val Preview = RowIcon(R.drawable.ic_volume_up, Tint.Blue)
    val Lab = RowIcon(R.drawable.ic_science, Tint.Teal)
    val Key = RowIcon(R.drawable.ic_key, Tint.Gray)

    // Anzeige und Bildschirm
    val Dim = RowIcon(R.drawable.ic_dark_mode, Tint.Indigo)
    val Motion = RowIcon(R.drawable.ic_motion_sensor_active, Tint.Green)
    val Sleep = RowIcon(R.drawable.ic_bedtime, Tint.Indigo)
    val Room2 = RowIcon(R.drawable.ic_sensor_occupied, Tint.Teal)
    val Near = RowIcon(R.drawable.ic_waving_hand, Tint.Orange)
    val Night = RowIcon(R.drawable.ic_nightlight, Tint.Indigo)
    val From = RowIcon(R.drawable.ic_schedule, Tint.Gray)
    val Brightness = RowIcon(R.drawable.ic_brightness_auto, Tint.Yellow)
    val Live = RowIcon(R.drawable.ic_notifications_active, Tint.Green)
    val Waste = RowIcon(R.drawable.ic_delete, Tint.Yellow)
    val LivePreview = RowIcon(R.drawable.ic_directions_car, Tint.Teal)
    val Kiosk = RowIcon(R.drawable.ic_screen_lock_portrait, Tint.Gray)
    val Lock = RowIcon(R.drawable.ic_lock, Tint.Red)
    val Photos = RowIcon(R.drawable.ic_photo_library, Tint.Pink)
    val Wallpaper = RowIcon(R.drawable.ic_photo_library, Tint.Teal)

    // KI
    val Ai = RowIcon(R.drawable.ic_sparkle, Tint.Orange)
    val Check = RowIcon(R.drawable.ic_network_check, Tint.Green)
    val Web = RowIcon(R.drawable.ic_travel_explore, Tint.Blue)
    val Requests = RowIcon(R.drawable.ic_forum, Tint.Teal)
    val Cost = RowIcon(R.drawable.ic_payments, Tint.Green)
    val Model = RowIcon(R.drawable.ic_psychology, Tint.Purple)

    // Dienste und System
    val Weather = RowIcon(R.drawable.ic_partly_cloudy_day, Tint.Blue)
    val Place = RowIcon(R.drawable.ic_location_on, Tint.Red)
    val Updated = RowIcon(R.drawable.ic_sync, Tint.Green)
    val Calendar = RowIcon(R.drawable.ic_calendar_month, Tint.Red)
    val Add = RowIcon(R.drawable.ic_add, Tint.Blue)
    val Sync = RowIcon(R.drawable.ic_sync, Tint.Green)
    val Link = RowIcon(R.drawable.ic_link, Tint.Gray)
    val Apps = RowIcon(R.drawable.ic_apps, Tint.Blue)
    val Store = RowIcon(R.drawable.ic_shop, Tint.Green)
    val Widgets = RowIcon(R.drawable.ic_widgets, Tint.Purple)
    val Window = RowIcon(R.drawable.ic_tv_options_edit_channels, Tint.Indigo)
    val Update = RowIcon(R.drawable.ic_system_update, Tint.Gray)
    val ExitToAndroid = RowIcon(R.drawable.ic_exit_to_app, Tint.Green)
    val AndroidSettings = RowIcon(R.drawable.ic_settings, Tint.Gray)
    val Home = RowIcon(R.drawable.ic_home, Tint.Blue)
    val Logs = RowIcon(R.drawable.ic_bug_report, Tint.Orange)
    val Storage = RowIcon(R.drawable.ic_history, Tint.Gray)
    val Restart = RowIcon(R.drawable.ic_restart_alt, Tint.Blue)
    val Devices = RowIcon(R.drawable.ic_devices, Tint.HomeAssistant)
    val Music = RowIcon(R.drawable.ic_music_note, Tint.Pink)
    val Spotify = RowIcon(R.drawable.ic_logo_spotify, Tint.Green)

    // Dienst-Logos
    val HomeAssistant = RowIcon(R.drawable.ic_logo_homeassistant, Tint.HomeAssistant)
    val OpenAi = RowIcon(R.drawable.ic_logo_openai, Tint.OpenAi)
    val Claude = RowIcon(R.drawable.ic_logo_claude, Tint.Claude)
    val Ollama = RowIcon(R.drawable.ic_logo_ollama, Tint.Ollama)
    val Google = RowIcon(R.drawable.ic_logo_google, Tint.Google)
    val Apple = RowIcon(R.drawable.ic_logo_apple, Tint.Gray)
    val Android = RowIcon(R.drawable.ic_logo_android, Tint.Green)
    val Tablet = RowIcon(R.drawable.ic_hearing, Tint.Purple)
    val OnDevice = RowIcon(R.drawable.ic_graphic_eq, Tint.Purple)
    val OpenMeteo = RowIcon(R.drawable.ic_wb_sunny, Tint.Orange)
    val Auto = RowIcon(R.drawable.ic_sync, Tint.Gray)

    fun of(engine: SpeechEngine) = when (engine) {
        SpeechEngine.HeimDash -> OnDevice
        SpeechEngine.HomeAssistant -> HomeAssistant
        SpeechEngine.OpenAi -> OpenAi
        SpeechEngine.Android -> Android
    }

    fun of(engine: VoiceEngine) = when (engine) {
        VoiceEngine.HeimDash -> OnDevice
        VoiceEngine.OpenAi -> OpenAi
        VoiceEngine.Android -> Android
    }
}
