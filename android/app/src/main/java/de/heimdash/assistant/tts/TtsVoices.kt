package de.heimdash.assistant.tts

import androidx.annotation.StringRes
import de.heimdash.R
import de.heimdash.assistant.AssistantLanguage
import de.heimdash.assistant.Lang
import de.heimdash.assistant.tx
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

/** Wie [espeak] für amerikanisches Englisch („lang/gmw/en-US“, `en_dict`). */
private fun espeakEn(repo: String, commit: String) = listOf(
    hf(repo, commit, "espeak-ng-data/phontab", "886f3fa402cb0ba73d483aa8ad000af47a6b7cc06293c75a97913fba68a530f6", 55_796),
    hf(repo, commit, "espeak-ng-data/phondata", "4e0288957874029a8c3c9f41a8f517ad4bf18127046decbdd4b9d1d6807ce3a3", 550_424),
    hf(repo, commit, "espeak-ng-data/phonindex", "3ca7b8fa3b42624e4b0f152707e7a39245fce569aa99ea47c055d9e622fcf0c4", 39_074),
    hf(repo, commit, "espeak-ng-data/intonations", "3f8af65fd3eda9759a10f021d61361c120871f463515229c925995c7f90918cc", 2_040),
    hf(repo, commit, "espeak-ng-data/en_dict", "71bd330ba8a2e3e8076e631508208ef49449d6147c17b7bd2b4b1e1468292e35", 166_944),
    hf(repo, commit, "espeak-ng-data/lang/gmw/en-US", "41534c2a22df5dd4f1052ff9e1a33a3ea7bff5a26b5c02bdad5ba8ddb7524704", 257),
)

private const val LjspeechRepo = "csukuangfj/vits-piper-en_US-ljspeech-medium"
private const val LjspeechCommit = "34f390d13b9edbaa30c339127de0f9c4c5948c90"

/**
 * Piper-Stimmen (VITS) für sherpa-onnx. Die deutschen spricht Thorsten Müller (Thorsten-Voice, CC0), die englische
 * stammt aus dem LJ-Speech-Datensatz (gemeinfrei). Sie liegen
 (VITS) für sherpa-onnx, gesprochen von Thorsten Müller (Thorsten-Voice, CC0). Sie liegen
 * nicht in der APK, sondern werden in den Einstellungen geladen. „Hoch“ klingt am natürlichsten, rechnet aber etwa
 * viermal so lange wie „Mittel“. [forLanguage] wählt die Stimme zur App-Sprache.
 */
enum class PiperVoice(
    @StringRes private val labelRes: Int,
    @StringRes private val descriptionRes: Int,
    val model: SttFile,
    val tokens: SttFile,
    private val commit: String,
    val language: Lang = Lang.De,
) : ModelPack {
    ThorstenHigh(
        R.string.assistant_voice_thorsten_high, R.string.assistant_voice_thorsten_high_desc,
        model = thorsten("high", "d0d70c92994440adabb10804fdbe9f075f066c7b", "de_DE-thorsten-high.onnx", "d3d0f8fc180fd28b64a286452572e4ea0716e45ac068ee6ee678f89777034e39", 113_895_328),
        tokens = thorsten("high", "d0d70c92994440adabb10804fdbe9f075f066c7b", "tokens.txt", "87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9", 921),
        commit = "d0d70c92994440adabb10804fdbe9f075f066c7b",
    ),
    ThorstenMedium(
        R.string.assistant_voice_thorsten_medium, R.string.assistant_voice_thorsten_medium_desc,
        model = thorsten("medium", "da8bed7888b27d17e1aa8fbd53e6703ab939583a", "de_DE-thorsten-medium.onnx", "1c305abe13dda2f50a9783da3e7645396833cdf2d09f24fa9a823c91293d65a6", 63_201_421),
        tokens = thorsten("medium", "da8bed7888b27d17e1aa8fbd53e6703ab939583a", "tokens.txt", "2619c1a9de1bcf928162f40c583caf39368cfd6b2340c7bcad51dc634411ec36", 907),
        commit = "da8bed7888b27d17e1aa8fbd53e6703ab939583a",
    ),
    LjspeechMedium(
        R.string.assistant_voice_lj_medium, R.string.assistant_voice_lj_medium_desc,
        model = hf(LjspeechRepo, LjspeechCommit, "en_US-ljspeech-medium.onnx", "8ceba58a4b540d4e7e7e24ad079cf0d92762a4fd334e059f12940787c6c37b3d", 63_531_507),
        tokens = hf(LjspeechRepo, LjspeechCommit, "tokens.txt", "ef3a7e4a8d1af0c9d4dc45aaae1a6242ebe24a7ed6f3d025a49eb29682784c6d", 940),
        commit = LjspeechCommit,
        language = Lang.En,
    ),
    ;

    val label: String get() = tx(labelRes)
    val description: String get() = tx(descriptionRes)

    val license get() = if (language == Lang.En) "LJ Speech, public domain" else "Thorsten-Voice, CC0"

    override val files get() = listOf(model, tokens) + when (language) {
        Lang.De -> espeak(repo(quality), commit)
        Lang.En -> espeakEn(LjspeechRepo, commit)
    }

    override val dirName get() = name.lowercase()

    private val quality get() = if (this == ThorstenHigh) "high" else "medium"

    /** Die Stimme zu [lang]: diese, wenn sie die Sprache schon spricht, sonst die Standardstimme der Sprache. */
    fun forLanguage(lang: Lang): PiperVoice = if (language == lang) this else defaultFor(lang)

    companion object {
        fun defaultFor(lang: Lang): PiperVoice = if (lang == Lang.En) LjspeechMedium else ThorstenMedium

        /** Stimmen, die [lang] sprechen; für die Auswahl in den Einstellungen. */
        fun forChoice(lang: Lang): List<PiperVoice> = entries.filter { it.language == lang }
    }
}

private fun repo(quality: String) = "csukuangfj/vits-piper-de_DE-thorsten-$quality"

private fun thorsten(quality: String, commit: String, name: String, sha256: String, bytes: Long) = hf(repo(quality), commit, name, sha256, bytes)

/** Sprechtempo der Stimme; [charsPerSecond] schätzt, wie schnell der Text dabei vorankommt. */
enum class SpeechTempo(@StringRes private val labelRes: Int, val factor: Float) {
    Calm(R.string.assistant_tempo_calm, 1.0f),
    Normal(R.string.assistant_tempo_normal, 1.15f),
    Brisk(R.string.assistant_tempo_brisk, 1.3f),
    Fast(R.string.assistant_tempo_fast, 1.5f),
    /** Darüber beginnt Piper zu nuscheln. */
    VeryFast(R.string.assistant_tempo_very_fast, 1.75f),
    ;

    val label: String get() = tx(labelRes)

    /** Gemessen: Piper spricht bei 1,0 etwa 13,5 Zeichen pro Sekunde. */
    val charsPerSecond get() = 13.5 * factor
}

/** Wahl der Stimme: Piper auf dem Gerät, Thorsten bis jemand umstellt. Fehlt die Stimme noch, spricht Android. */
data class TtsSettings(
    val piper: PiperVoice = PiperVoice.ThorstenMedium,
    val tempo: SpeechTempo = SpeechTempo.Brisk,
) {
    /** Schreibt als Text-Paare; so bleibt das unabhängig von SharedPreferences testbar. */
    fun save(put: (key: String, value: String) -> Unit) {
        // Stimme je Sprache getrennt; der alte Schlüssel bleibt unberührt und gilt weiter für Deutsch.
        put("${KeyPiper}_${piper.language.code}", piper.name)
        put(KeyTempo, tempo.name)
    }

    companion object {
        private const val KeyPiper = "tts_piper"
        private const val KeyTempo = "tts_tempo"

        /** Unbekannte Werte fallen auf den Standard zurück. */
        fun load(get: (key: String) -> String?, lang: Lang = AssistantLanguage.current()): TtsSettings {
            val default = TtsSettings()
            fun voice(key: String) = get(key)?.let { name -> PiperVoice.entries.firstOrNull { it.name == name } }?.takeIf { it.language == lang }
            return TtsSettings(
                piper = voice("${KeyPiper}_${lang.code}") ?: voice(KeyPiper) ?: PiperVoice.defaultFor(lang),
                tempo = get(KeyTempo)?.let { name -> SpeechTempo.entries.firstOrNull { it.name == name } } ?: default.tempo,
            )
        }
    }
}
