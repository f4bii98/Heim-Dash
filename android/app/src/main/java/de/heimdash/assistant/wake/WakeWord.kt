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

/**
 * Ab welcher Modellsicherheit das Wort zählt und wie viele 80-ms-Frames in Folge sie erreichen müssen ([patience]).
 * Ein echtes „Hey Jarvis“ liegt meist mehrere Frames über der Schwelle, Fernsehton oft nur einen Augenblick; die
 * Folge filtert deshalb viele Fehlauslösungen. openWakeWord empfiehlt 0,5 als Startwert.
 */
enum class WakeSensitivity(val label: String, val threshold: Float, val patience: Int) {
    /** Für Räume mit laufendem Fernseher. */
    Strict("Streng", 0.85f, 4),
    Reserved("Zurückhaltend", 0.7f, 3),
    Normal("Normal", 0.5f, 2),
    Sensitive("Empfindlich", 0.3f, 1),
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

/** Wo das Wakeword erkannt wird. */
enum class WakeEngine(val label: String) {
    /** microWakeWord auf dem Tablet: weniger Fehlauslösungen, Modelle in der APK. */
    Micro("microWakeWord"),
    /** openWakeWord auf dem Tablet. */
    Tablet("openWakeWord"),
    /** Assist-Pipeline von Home Assistant (etwa openWakeWord oder microWakeWord auf dem Rechner); streamt in Bereitschaft. */
    HomeAssistant("Home Assistant"),
}

/** Wakeword-Einstellungen. Aus, bis es jemand einschaltet; das Mikrofon muss dafür erlaubt sein. */
data class WakeSettings(
    val enabled: Boolean = false,
    val word: WakeWord = WakeWord.HeyJarvis,
    val sensitivity: WakeSensitivity = WakeSensitivity.Normal,
    val engine: WakeEngine = WakeEngine.Micro,
    val microWord: MicroWakeWord = MicroWakeWord.HeyJarvis,
    /** Pipeline für [WakeEngine.HomeAssistant]; `null` = die bevorzugte. Sie braucht eine Wakeword-Erkennung. */
    val haPipeline: String? = null,
) {
    /** So heißt das Wort, auf das gerade gehört wird; zum Entfernen aus dem Transkript. */
    val label get() = when (engine) {
        WakeEngine.Micro -> microWord.label
        else -> word.label
    }

    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEnabled, enabled.toString())
        put(KeyWord, word.name)
        put(KeySensitivity, sensitivity.name)
        put(KeyEngine, engine.name)
        put(KeyMicroWord, microWord.name)
        put(KeyPipeline, haPipeline.orEmpty())
    }

    companion object {
        private const val KeyEnabled = "wake_enabled"
        private const val KeyWord = "wake_word"
        private const val KeySensitivity = "wake_sensitivity"
        private const val KeyEngine = "wake_engine"
        private const val KeyMicroWord = "wake_micro_word"
        private const val KeyPipeline = "wake_ha_pipeline"

        /** Unbekannte Werte, etwa ein entferntes Wort, fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): WakeSettings {
            val default = WakeSettings()
            return WakeSettings(
                enabled = get(KeyEnabled)?.toBooleanStrictOrNull() ?: default.enabled,
                word = get(KeyWord)?.let { name -> WakeWord.entries.firstOrNull { it.name == name } } ?: default.word,
                sensitivity = get(KeySensitivity)?.let { name -> WakeSensitivity.entries.firstOrNull { it.name == name } } ?: default.sensitivity,
                engine = get(KeyEngine)?.let { name -> WakeEngine.entries.firstOrNull { it.name == name } } ?: default.engine,
                microWord = get(KeyMicroWord)?.let { name -> MicroWakeWord.entries.firstOrNull { it.name == name } } ?: default.microWord,
                haPipeline = get(KeyPipeline)?.takeIf { it.isNotEmpty() },
            )
        }
    }
}
