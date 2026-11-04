package de.heimdash.assistant.stt

/** Eine Modelldatei mit fester Herkunft; eine geladene Datei gilt nur, wenn Prüfsumme und Größe stimmen. */
data class SttFile(val name: String, val url: String, val sha256: String, val bytes: Long)

/** Silero VAD v4 (MIT) erkennt, wann gesprochen wird; daran hängt das Satzende bei beiden Modellen. */
private val SileroVad = SttFile(
    "silero_vad.onnx",
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6", 643_854,
)

/** Datei aus einem Hugging-Face-Repository, auf einen Commit festgelegt. */
private fun hf(repo: String, commit: String, name: String, sha256: String, bytes: Long) =
    SttFile(name, "https://huggingface.co/$repo/resolve/$commit/$name", sha256, bytes)

/**
 * Deutsches Modell für sherpa-onnx; es liegt nicht in der APK, sondern wird beim Einrichten geladen (Lizenz in
 * LEGAL.md). Kroko streamt: Wörter kommen schon beim Sprechen. Im Vergleich auf dem Tablet (November 2026) war es
 * genauer und schneller als NVIDIAs FastConformer und Androids eigene Erkennung; die beiden sind deshalb entfallen.
 */
enum class SherpaModel(
    val label: String,
    /** Für die Fußnote in den Einstellungen. */
    val description: String,
    val license: String,
    val encoder: SttFile,
    val decoder: SttFile,
    val joiner: SttFile,
    val tokens: SttFile,
) : ModelPack {
    Kroko(
        "Kroko", "Kroko zeigt Wörter schon während des Sprechens.", license = "Kroko ASR, CC BY-SA",
        encoder = kroko("encoder.onnx", "6e83993d6967ec7a3498b055b7e85ace85b5d64d1b1e8773cb29a43a11f5edb5", 70_091_557),
        decoder = kroko("decoder.onnx", "94a29592b403c53fa2231b478637da1ab4abcef7f5e46e432098416a4a3ed562", 617_489),
        joiner = kroko("joiner.onnx", "28356bff070aea51ab1d725a3278e81d19f9300f860d3248a7014292264df15a", 336_817),
        tokens = kroko("tokens.txt", "86e8370994ff2c01149ba8c4f8709aa93cdc18914b27a717e291e96faf39a6eb", 5_606),
    ),
    ;

    val vad get() = SileroVad

    /** Alles, was für dieses Modell auf dem Gerät liegen muss; jedes Modell hat einen eigenen Ordner. */
    override val files get() = listOf(encoder, decoder, joiner, tokens, vad)

    override val dirName get() = name.lowercase()
}

private fun kroko(name: String, sha256: String, bytes: Long) =
    hf("csukuangfj/sherpa-onnx-streaming-zipformer-de-kroko-2025-08-06", "887db3d083240198c2d2b99fb66cfcfe6948ced8", name, sha256, bytes)

/** Welche Erkennung zuhört; Cloud nur nach ausdrücklicher Auswahl. */
enum class SpeechEngine(val label: String) {
    /**
     * Androids eingebaute Erkennung. Nicht mehr wählbar: Sie beendete die Aufnahme im Test fast nie von selbst und
     * verlor Satzanfänge. Ein gespeichertes „Android“ wird beim Laden zu [HeimDash].
     */
    Android("Android"),
    /** sherpa-onnx mit einem geladenen Modell. */
    HeimDash("HeimDash (offline)"),
    OpenAi("OpenAI (Cloud)"),
    /** Assist-Pipeline von Home Assistant, etwa Whisper auf dem Rechner im Heimnetz. */
    HomeAssistant("Home Assistant"),
}

/** Wahl der Spracherkennung. HeimDash mit Kroko, bis jemand auf Cloud umstellt. */
data class SpeechSettings(
    val engine: SpeechEngine = SpeechEngine.HeimDash,
    val model: SherpaModel = SherpaModel.Kroko,
    /** Pipeline für [SpeechEngine.HomeAssistant]; `null` = die bevorzugte in Home Assistant. */
    val haPipeline: String? = null,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEngine, engine.name)
        put(KeyModel, model.name)
        put(KeyPipeline, haPipeline.orEmpty())
    }

    companion object {
        private const val KeyEngine = "stt_engine"
        private const val KeyModel = "stt_model"
        private const val KeyPipeline = "stt_ha_pipeline"

        /** Unbekannte oder nicht mehr wählbare Werte (FastConformer, Android) fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): SpeechSettings {
            val default = SpeechSettings()
            return SpeechSettings(
                engine = get(KeyEngine)?.let { name -> SpeechEngine.entries.firstOrNull { it.name == name && it != SpeechEngine.Android } } ?: default.engine,
                model = get(KeyModel)?.let { name -> SherpaModel.entries.firstOrNull { it.name == name } } ?: default.model,
                haPipeline = get(KeyPipeline)?.takeIf { it.isNotEmpty() },
            )
        }
    }
}
