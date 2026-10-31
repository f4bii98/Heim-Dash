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
 * Deutsche Modelle für sherpa-onnx. Beide liegen nicht in der APK, sondern werden beim Einrichten geladen
 * (Lizenzen in LEGAL.md). Die Wahl ist ein Tausch: Kroko zeigt Wörter schon beim Sprechen, FastConformer ist laut
 * Herstellerzahlen genauer, rechnet aber jeweils den ganzen bisherigen Satz neu.
 */
enum class SherpaModel(
    val label: String,
    /** Für die Fußnote in den Einstellungen. */
    val description: String,
    /** Streaming: Wörter kommen während des Sprechens. Sonst wird der Satz in Abständen neu erkannt. */
    val streaming: Boolean,
    val license: String,
    val encoder: SttFile,
    val decoder: SttFile,
    val joiner: SttFile,
    val tokens: SttFile,
    /** `model_type` für sherpa-onnx; leer heißt: aus dem Modell lesen. */
    val modelType: String = "",
) : ModelPack {
    Kroko(
        "Kroko", "Kroko zeigt Wörter schon während des Sprechens.", streaming = true, license = "Kroko ASR, CC BY-SA",
        encoder = kroko("encoder.onnx", "6e83993d6967ec7a3498b055b7e85ace85b5d64d1b1e8773cb29a43a11f5edb5", 70_091_557),
        decoder = kroko("decoder.onnx", "94a29592b403c53fa2231b478637da1ab4abcef7f5e46e432098416a4a3ed562", 617_489),
        joiner = kroko("joiner.onnx", "28356bff070aea51ab1d725a3278e81d19f9300f860d3248a7014292264df15a", 336_817),
        tokens = kroko("tokens.txt", "86e8370994ff2c01149ba8c4f8709aa93cdc18914b27a717e291e96faf39a6eb", 5_606),
    ),
    FastConformer(
        "FastConformer", "FastConformer ist laut NVIDIA genauer (5,1 % Wortfehler auf Common Voice), zeigt den Text aber in Schüben.",
        streaming = false, license = "NVIDIA NeMo, CC BY 4.0",
        encoder = nemo("encoder.int8.onnx", "10fbb959c36c461afb02ea87c109119eb001f30e91a130663bd6d5bbcba74ba9", 131_114_014),
        decoder = nemo("decoder.int8.onnx", "4633a4b0a3f21f7ace4df02e772f5b5e63d45f84a71ee1e2660998fc4beb46ad", 3_955_863),
        joiner = nemo("joiner.int8.onnx", "80f493f2885f6ccbd9cf9c20f4b6c616c2eb6dae48df6a5d4a0653354f7fe66b", 1_408_183),
        tokens = nemo("tokens.txt", "abb1136142604d6d1766ad5060bd4f4b1048d7a096cd094b2d40eec3e666be9f", 10_686),
        modelType = "nemo_transducer",
    ),
    ;

    val vad get() = SileroVad

    /** Alles, was für dieses Modell auf dem Gerät liegen muss; jedes Modell hat einen eigenen Ordner. */
    override val files get() = listOf(encoder, decoder, joiner, tokens, vad)

    override val dirName get() = name.lowercase()
}

private fun kroko(name: String, sha256: String, bytes: Long) =
    hf("csukuangfj/sherpa-onnx-streaming-zipformer-de-kroko-2025-08-06", "887db3d083240198c2d2b99fb66cfcfe6948ced8", name, sha256, bytes)

private fun nemo(name: String, sha256: String, bytes: Long) =
    hf("csukuangfj/sherpa-onnx-nemo-transducer-stt_de_fastconformer_hybrid_large_pc-int8", "df32693bc4328136c455af24035a5ee1ec708df0", name, sha256, bytes)

/** Welche lokale Erkennung zuhört. Beide bleiben auf dem Gerät; eine Cloud-Erkennung gibt es nicht. */
enum class SpeechEngine(val label: String) {
    /** Androids eingebaute Erkennung, ausdrücklich offline. */
    Android("Android"),
    /** sherpa-onnx mit einem geladenen Modell. */
    HeimDash("HeimDash (offline)"),
}

/** Wahl der Spracherkennung. Android, bis jemand umstellt. */
data class SpeechSettings(
    val engine: SpeechEngine = SpeechEngine.Android,
    val model: SherpaModel = SherpaModel.Kroko,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEngine, engine.name)
        put(KeyModel, model.name)
    }

    companion object {
        private const val KeyEngine = "stt_engine"
        private const val KeyModel = "stt_model"

        /** Unbekannte Werte, etwa ein entferntes Modell, fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): SpeechSettings {
            val default = SpeechSettings()
            return SpeechSettings(
                engine = get(KeyEngine)?.let { name -> SpeechEngine.entries.firstOrNull { it.name == name } } ?: default.engine,
                model = get(KeyModel)?.let { name -> SherpaModel.entries.firstOrNull { it.name == name } } ?: default.model,
            )
        }
    }
}
