package de.heimdash.assistant.tts

import de.heimdash.assistant.stt.ModelPack
import de.heimdash.assistant.stt.SttFile

/** Datei aus einem Hugging-Face-Repository, auf einen Commit festgelegt. */
private fun hf(repo: String, commit: String, name: String, sha256: String, bytes: Long) =
    SttFile(name, "https://huggingface.co/$repo/resolve/$commit/$name", sha256, bytes)

/**
 * Was espeak-ng für die deutsche Aussprache braucht; bei allen Thorsten-Stimmen gleich. Der Rest des
 * `espeak-ng-data`-Ordners (andere Sprachen, 18 MB) fehlt mit Absicht.
 */
private fun espeak(repo: String, commit: String) = listOf(
    hf(repo, commit, "espeak-ng-data/phontab", "886f3fa402cb0ba73d483aa8ad000af47a6b7cc06293c75a97913fba68a530f6", 55_796),
    hf(repo, commit, "espeak-ng-data/phondata", "4e0288957874029a8c3c9f41a8f517ad4bf18127046decbdd4b9d1d6807ce3a3", 550_424),
    hf(repo, commit, "espeak-ng-data/phonindex", "3ca7b8fa3b42624e4b0f152707e7a39245fce569aa99ea47c055d9e622fcf0c4", 39_074),
    hf(repo, commit, "espeak-ng-data/intonations", "3f8af65fd3eda9759a10f021d61361c120871f463515229c925995c7f90918cc", 2_040),
    hf(repo, commit, "espeak-ng-data/de_dict", "e9ac048df5cde03b74907d591c7b29b45ee9ec5fcd4592b0b894f0083572fcfd", 68_276),
    hf(repo, commit, "espeak-ng-data/lang/gmw/de", "f3cca92f94b70f8c25a29ee0a4c9ce4c7f1022241532e0647fa2b7f698bf104e", 42),
)

/**
 * Deutsche Piper-Stimmen (VITS) für sherpa-onnx, gesprochen von Thorsten Müller (Thorsten-Voice, CC0). Sie liegen
 * nicht in der APK, sondern werden in den Einstellungen geladen. „Hoch“ klingt am natürlichsten, rechnet aber etwa
 * viermal so lange wie „Mittel“.
 */
enum class PiperVoice(
    val label: String,
    val description: String,
    val model: SttFile,
    val tokens: SttFile,
    private val commit: String,
) : ModelPack {
    ThorstenHigh(
        "Thorsten · hoch", "Am natürlichsten, braucht etwas mehr Rechenzeit.",
        model = thorsten("high", "d0d70c92994440adabb10804fdbe9f075f066c7b", "de_DE-thorsten-high.onnx", "d3d0f8fc180fd28b64a286452572e4ea0716e45ac068ee6ee678f89777034e39", 113_895_328),
        tokens = thorsten("high", "d0d70c92994440adabb10804fdbe9f075f066c7b", "tokens.txt", "87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9", 921),
        commit = "d0d70c92994440adabb10804fdbe9f075f066c7b",
    ),
    ThorstenMedium(
        "Thorsten · mittel", "Fast so natürlich, antwortet schneller.",
        model = thorsten("medium", "da8bed7888b27d17e1aa8fbd53e6703ab939583a", "de_DE-thorsten-medium.onnx", "1c305abe13dda2f50a9783da3e7645396833cdf2d09f24fa9a823c91293d65a6", 63_201_421),
        tokens = thorsten("medium", "da8bed7888b27d17e1aa8fbd53e6703ab939583a", "tokens.txt", "2619c1a9de1bcf928162f40c583caf39368cfd6b2340c7bcad51dc634411ec36", 907),
        commit = "da8bed7888b27d17e1aa8fbd53e6703ab939583a",
    ),
    ;

    val license get() = "Thorsten-Voice, CC0"

    override val files get() = listOf(model, tokens) + espeak(repo(quality), commit)

    override val dirName get() = name.lowercase()

    private val quality get() = if (this == ThorstenHigh) "high" else "medium"
}

private fun repo(quality: String) = "csukuangfj/vits-piper-de_DE-thorsten-$quality"

private fun thorsten(quality: String, commit: String, name: String, sha256: String, bytes: Long) = hf(repo(quality), commit, name, sha256, bytes)

/** Stimmen von OpenAI (`gpt-4o-mini-tts`); alle sprechen Deutsch, die Namen sind die von OpenAI. */
enum class OpenAiVoice(val id: String, val label: String) {
    Marin("marin", "Marin · warm"),
    Cedar("cedar", "Cedar · ruhig"),
    Coral("coral", "Coral · freundlich"),
    Sage("sage", "Sage · sachlich"),
    Ash("ash", "Ash · tief"),
    Nova("nova", "Nova · hell"),
}

/** Sprechtempo für alle Stimmen; [charsPerSecond] schätzt, wie schnell der Text dabei vorankommt. */
enum class SpeechTempo(val label: String, val factor: Float) {
    Calm("Ruhig", 1.0f),
    Normal("Normal", 1.15f),
    Brisk("Flott", 1.3f),
    Fast("Schnell", 1.5f),
    ;

    /** Gemessen: OpenAI und Piper sprechen bei 1,0 etwa 13,5 Zeichen pro Sekunde. */
    val charsPerSecond get() = 13.5 * factor
}

/** Wer spricht. */
enum class VoiceEngine(val label: String) {
    /** Androids Sprachausgabe mit deutscher Offline-Stimme. */
    Android("Android"),
    /** Piper-Stimme über sherpa-onnx, auf dem Gerät. */
    HeimDash("HeimDash"),
    /** OpenAI; der Antworttext geht dafür an OpenAI. */
    OpenAi("OpenAI"),
}

/** Wahl der Stimme. HeimDash mit Thorsten, bis jemand umstellt; fehlt die Stimme noch, spricht Android. */
data class TtsSettings(
    val engine: VoiceEngine = VoiceEngine.HeimDash,
    val piper: PiperVoice = PiperVoice.ThorstenMedium,
    val openAi: OpenAiVoice = OpenAiVoice.Marin,
    val tempo: SpeechTempo = SpeechTempo.Brisk,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        put(KeyEngine, engine.name)
        put(KeyPiper, piper.name)
        put(KeyOpenAi, openAi.name)
        put(KeyTempo, tempo.name)
    }

    companion object {
        private const val KeyEngine = "tts_engine"
        private const val KeyPiper = "tts_piper"
        private const val KeyOpenAi = "tts_openai"
        private const val KeyTempo = "tts_tempo"

        /** Unbekannte Werte fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?): TtsSettings {
            val default = TtsSettings()
            return TtsSettings(
                engine = get(KeyEngine)?.let { name -> VoiceEngine.entries.firstOrNull { it.name == name } } ?: default.engine,
                piper = get(KeyPiper)?.let { name -> PiperVoice.entries.firstOrNull { it.name == name } } ?: default.piper,
                openAi = get(KeyOpenAi)?.let { name -> OpenAiVoice.entries.firstOrNull { it.name == name } } ?: default.openAi,
                tempo = get(KeyTempo)?.let { name -> SpeechTempo.entries.firstOrNull { it.name == name } } ?: default.tempo,
            )
        }
    }
}
