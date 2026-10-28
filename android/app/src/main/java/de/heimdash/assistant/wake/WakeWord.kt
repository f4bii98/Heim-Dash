package de.heimdash.assistant.wake

/**
 * Eine Modelldatei aus den offiziellen openWakeWord-Releases. [sha256] und [bytes] stammen aus Release v0.5.1;
 * eine geladene Datei gilt nur, wenn beides stimmt.
 */
data class ModelFile(val name: String, val sha256: String, val bytes: Long) {
    val url get() = "$ReleaseUrl/$name"

    companion object {
        const val ReleaseUrl = "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1"
    }
}

/** Gemeinsame Vorstufen für alle Wörter: Audio → Melspektrogramm → Sprach-Embedding. */
object BaseModels {
    val Melspectrogram = ModelFile("melspectrogram.onnx", "ba2b0e0f8b7b875369a2c89cb13360ff53bac436f2895cced9f479fa65eb176f", 1_087_958)
    val Embedding = ModelFile("embedding_model.onnx", "70d164290c1d095d1d4ee149bc5e00543250a7316b59f31d056cff7bd3075c1f", 1_326_578)
    val all = listOf(Melspectrogram, Embedding)
}

/**
 * Die vortrainierten Wakewords von openWakeWord. „Timer“ und „Wetter“ aus demselben Release sind Befehlsmodelle,
 * keine Aktivierungswörter, und fehlen deshalb. Ein eigenes Wort kommt als weiterer Eintrag mit eigener Datei dazu;
 * alles dahinter liest Ein- und Ausgaben aus dem Modell selbst.
 */
enum class WakeWord(val label: String, val model: ModelFile) {
    HeyJarvis("Hey Jarvis", ModelFile("hey_jarvis_v0.1.onnx", "94a13cfe60075b132f6a472e7e462e8123ee70861bc3fb58434a73712ee0d2cb", 1_271_370)),
    Alexa("Alexa", ModelFile("alexa_v0.1.onnx", "6ff566a01d12670e8d9e3c59da32651db1575d17272a601b7f8a39283dfbae3e", 854_246)),
    HeyMycroft("Hey Mycroft", ModelFile("hey_mycroft_v0.1.onnx", "c2a311e8fa1338de89c31b3b46dc4dffd4af2f9a8d6ddead48893c2d301b1f18", 857_691)),
    HeyRhasspy("Hey Rhasspy", ModelFile("hey_rhasspy_v0.1.onnx", "5a9b3ed3be2910e35780e097905aa9f35a9c10038df47914cf2b3ec4d670f6ea", 204_081)),
    ;

    /** Alles, was für dieses Wort auf dem Gerät liegen muss. */
    val files get() = BaseModels.all + model
}

/** Ab welcher Modellsicherheit das Wort zählt. openWakeWord empfiehlt 0,5 als Startwert. */
enum class WakeSensitivity(val label: String, val threshold: Float) {
    Reserved("Zurückhaltend", 0.7f),
    Normal("Normal", 0.5f),
    Sensitive("Empfindlich", 0.3f),
}

/** Wakeword-Einstellungen. Aus, bis es jemand einschaltet; das Mikrofon muss dafür erlaubt sein. */
data class WakeSettings(
    val enabled: Boolean = false,
    val word: WakeWord = WakeWord.HeyJarvis,
    val sensitivity: WakeSensitivity = WakeSensitivity.Normal,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEnabled, enabled.toString())
        put(KeyWord, word.name)
        put(KeySensitivity, sensitivity.name)
    }

    companion object {
        private const val KeyEnabled = "wake_enabled"
        private const val KeyWord = "wake_word"
        private const val KeySensitivity = "wake_sensitivity"

        /** Unbekannte Werte, etwa ein entferntes Wort, fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): WakeSettings {
            val default = WakeSettings()
            return WakeSettings(
                enabled = get(KeyEnabled)?.toBooleanStrictOrNull() ?: default.enabled,
                word = get(KeyWord)?.let { name -> WakeWord.entries.firstOrNull { it.name == name } } ?: default.word,
                sensitivity = get(KeySensitivity)?.let { name -> WakeSensitivity.entries.firstOrNull { it.name == name } } ?: default.sensitivity,
            )
        }
    }
}
