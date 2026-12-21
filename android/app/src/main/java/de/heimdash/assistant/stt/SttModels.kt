package de.heimdash.assistant.stt

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.assistant.tx
import de.heimdash.assistant.Lang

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
    @StringRes private val descriptionRes: Int,
    val license: String,
    /** Sprache, die das Modell erkennt. */
    val language: Lang,
    val encoder: SttFile,
    val decoder: SttFile,
    val joiner: SttFile,
    val tokens: SttFile,
) : ModelPack {
    Kroko(
        "Kroko", R.string.assistant_stt_kroko_desc, license = "Kroko ASR, CC BY-SA", language = Lang.De,
        encoder = kroko("encoder.onnx", "6e83993d6967ec7a3498b055b7e85ace85b5d64d1b1e8773cb29a43a11f5edb5", 70_091_557),
        decoder = kroko("decoder.onnx", "94a29592b403c53fa2231b478637da1ab4abcef7f5e46e432098416a4a3ed562", 617_489),
        joiner = kroko("joiner.onnx", "28356bff070aea51ab1d725a3278e81d19f9300f860d3248a7014292264df15a", 336_817),
        tokens = kroko("tokens.txt", "86e8370994ff2c01149ba8c4f8709aa93cdc18914b27a717e291e96faf39a6eb", 5_606),
    ),

    /** Englisches Gegenstück zu [Kroko], gleiche Bauart und Lizenz; gewählt, wenn die App-Sprache Englisch ist. */
    KrokoEn(
        "Kroko English", R.string.assistant_stt_kroko_desc, license = "Kroko ASR, CC BY-SA", language = Lang.En,
        encoder = krokoEn("encoder.onnx", "d4881c57449d581e0770fd53fa66c2fdc6cd167d92ece7c715e603defc96d9d4", 70_092_599),
        decoder = krokoEn("decoder.onnx", "455ba38466fce8d5a57e7db68a323b684079ca4d9e1dd93a740d9b2429aae3b1", 617_488),
        joiner = krokoEn("joiner.onnx", "d406f616736350e2a7df3e39398b78eb2fc1a2ca6973a19d3853fa3227e25b52", 336_817),
        tokens = krokoEn("tokens.txt", "396dbeb5f4858875690716084f54e90d339679d0ba3e6b5b584f3d7589254d2d", 6_310),
    ),
    ;

    val description: String get() = tx(descriptionRes)

    val vad get() = SileroVad

    /** Das Modell für [lang]: dieses, wenn es die Sprache schon erkennt, sonst das Standardmodell der Sprache. */
    fun forLanguage(lang: Lang): SherpaModel = if (language == lang) this else defaultFor(lang)

    /** Alles, was für dieses Modell auf dem Gerät liegen muss; jedes Modell hat einen eigenen Ordner. */
    override val files get() = listOf(encoder, decoder, joiner, tokens, vad)

    override val dirName get() = name.lowercase()

    companion object {
        fun defaultFor(lang: Lang): SherpaModel = entries.first { it.language == lang }
    }
}

private fun kroko(name: String, sha256: String, bytes: Long) =
    hf("csukuangfj/sherpa-onnx-streaming-zipformer-de-kroko-2025-08-06", "887db3d083240198c2d2b99fb66cfcfe6948ced8", name, sha256, bytes)

private fun krokoEn(name: String, sha256: String, bytes: Long) =
    hf("csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06", "572aaf4e2e0c603c3fc2a574d096e755a178faa1", name, sha256, bytes)

/** Wahl der Spracherkennung: immer sherpa-onnx auf dem Gerät, mit Kroko. */
data class SpeechSettings(
    val model: SherpaModel = SherpaModel.Kroko,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyModel, model.name)
    }

    companion object {
        private const val KeyModel = "stt_model"

        /** Unbekannte oder nicht mehr wählbare Werte (etwa FastConformer) fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): SpeechSettings {
            val default = SpeechSettings()
            return SpeechSettings(
                model = get(KeyModel)?.let { name -> SherpaModel.entries.firstOrNull { it.name == name } } ?: default.model,
            )
        }
    }
}
