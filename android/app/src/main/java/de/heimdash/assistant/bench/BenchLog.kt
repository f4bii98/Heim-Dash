package de.heimdash.assistant.bench

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Jeder Durchlauf des Testlabors als eine JSON-Zeile. Die Datei liegt im externen App-Speicher, damit sie sich
 * auch beim Release-Build per `adb pull` holen lässt (scripts/assistant-bench.py); zusätzlich steht jede Zeile im
 * Logcat unter [Tag]. Es steht nur Text darin, kein Audio.
 */
class BenchLog(val file: File) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun append(run: BenchResult) {
        val line = json(run).toString()
        Log.i(Tag, line)
        scope.launch {
            runCatching {
                file.parentFile?.mkdirs()
                file.appendText(line + "\n")
            }.onFailure { Log.w(Tag, "Log nicht geschrieben", it) }
        }
    }

    companion object {
        const val Tag = "AssistantBench"

        /** `/sdcard/Android/data/de.heimdash/files/assistant-bench/runs.jsonl` */
        fun of(context: Context) = BenchLog(File(context.getExternalFilesDir(null) ?: context.filesDir, "assistant-bench/runs.jsonl"))

        internal fun json(run: BenchResult): JSONObject = JSONObject().apply {
            put("session", run.session)
            put("at", run.at)
            put("stt", run.config.stt)
            put("ai", run.config.ai?.id ?: JSONObject.NULL)
            put("tts", run.config.tts)
            put("mode", run.config.mode.name)
            put("live", run.config.live)
            put("speak", run.config.speak)
            put("via_wake", run.viaWake)
            put("sentence", run.sentence?.id ?: JSONObject.NULL)
            put("expected", run.sentence?.text ?: JSONObject.NULL)
            put("expected_tools", JSONArray(run.sentence?.tools.orEmpty().sorted()))
            put("heard", run.heard)
            run.score?.let {
                put("word_errors", it.errors)
                put("reference_words", it.referenceWords)
            }
            if (run.corrected != run.heard) put("corrected", run.corrected)
            run.correctedScore?.let { put("word_errors_corrected", it.errors) }
            put("route", run.route.name)
            put("tools", JSONArray(run.tools.map { t ->
                JSONObject().put("name", t.name).put("input", t.input).put("result", t.result).put("simulated", t.simulated).put("error", t.error)
            }))
            run.actionOk?.let { put("action_ok", it) }
            put("answer", run.answer)
            put("error", run.error ?: JSONObject.NULL)
            fun ms(key: String, value: Long?) = put(key, value ?: JSONObject.NULL)
            ms("ready_ms", run.readyMs)
            ms("stt_ms", run.sttMs)
            ms("first_ms", run.firstMs)
            ms("first_text_ms", run.firstTextMs)
            ms("tts_ms", run.ttsMs)
            ms("total_ms", run.totalMs)
            run.usage?.let { u ->
                put("tokens_in", u.input + u.cacheRead + u.cacheWrite)
                put("tokens_out", u.output)
            }
            run.cost?.let { put("cost_usd", it) }
        }
    }
}
