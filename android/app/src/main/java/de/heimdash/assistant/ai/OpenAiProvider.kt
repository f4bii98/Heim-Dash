package de.heimdash.assistant.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** OpenAI Responses API; dieselben geprüften Aktionen wie Claude, keine automatischen Schreib-Retries. */
class OpenAiProvider(private val key: String, private val model: String) : AiProvider {
    override fun turn(request: AiRequest): Flow<AiEvent> = callbackFlow {
        val call = client.newCall(Request.Builder().url("https://api.openai.com/v1/responses")
            .header("Authorization", "Bearer $key")
            .post(openAiRequest(model, request).toString().toRequestBody("application/json".toMediaType())).build())
        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw AiException(when (response.code) {
                        401, 403 -> AiException.Kind.BadKey
                        402 -> AiException.Kind.Billing
                        // OpenAI meldet leeres Guthaben ebenfalls als 429, nur der Fehlercode unterscheidet es.
                        429 -> if (response.body.string().contains("insufficient_quota")) AiException.Kind.Billing else AiException.Kind.RateLimit
                        else -> AiException.Kind.Other
                    })
                    val source = response.body.source()
                    var completed = false
                    while (isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val event = JSONObject(data)
                        when (event.optString("type")) {
                            "response.created", "response.web_search_call.in_progress", "response.web_search_call.searching" -> trySendBlocking(AiEvent.Progress)
                            "response.output_text.delta" -> trySendBlocking(AiEvent.Text(event.optString("delta")))
                            "response.completed", "response.incomplete" -> {
                                val result = event.getJSONObject("response")
                                openAiResultEvents(result).forEach { trySendBlocking(it) }
                                completed = true
                            }
                            "response.failed", "error" -> throw AiException(AiException.Kind.Other)
                        }
                    }
                    if (!completed && isActive) throw AiException(AiException.Kind.Other)
                }
                close()
            } catch (e: Exception) {
                close(if (!isActive) null else e as? AiException ?: AiException(
                    if (e is java.io.InterruptedIOException) AiException.Kind.Timeout else if (e is java.io.IOException) AiException.Kind.Offline else AiException.Kind.Other, e))
            }
        }
        awaitClose { call.cancel(); reader.cancel() }
    }

    companion object {
        private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build()
    }
}

internal fun openAiRequest(model: String, request: AiRequest): JSONObject {
    val input = JSONArray()
    for (turn in request.history) when (turn) {
        is AiTurn.User -> input.put(JSONObject().put("role", "user").put("content", turn.text))
        is AiTurn.Reply -> {
            val output = turn.raw as JSONArray
            for (i in 0 until output.length()) input.put(output.getJSONObject(i))
        }
        is AiTurn.ToolResults -> turn.results.forEach {
            input.put(JSONObject().put("type", "function_call_output").put("call_id", it.id)
                .put("output", if (it.isError) "Fehler: ${it.content}" else it.content))
        }
    }
    val tools = JSONArray()
    request.tools.forEach { tool ->
        tools.put(JSONObject().put("type", "function").put("name", tool.name).put("description", tool.description)
            .put("strict", false).put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject(tool.properties)).put("required", JSONArray(tool.required)).put("additionalProperties", false)))
    }
    if (request.webSearch) tools.put(JSONObject().put("type", "web_search"))
    return JSONObject().put("model", model).put("instructions", listOfNotNull(request.system, request.catalog).joinToString("\n\n"))
        .put("input", input).put("tools", tools).put("stream", true).put("store", false).put("prompt_cache_key", "heimdash").put("max_output_tokens", 3000).put("reasoning", JSONObject().put("effort", "low"))
}

internal fun openAiResultEvents(response: JSONObject): List<AiEvent> = buildList {
    val output = response.optJSONArray("output") ?: JSONArray()
    var toolUse = false
    var refused = false
    for (i in 0 until output.length()) {
        val item = output.getJSONObject(i)
        if (item.optString("type") == "function_call") {
            toolUse = true
            add(AiEvent.ToolCall(item.getString("call_id"), item.getString("name"), JSONObject(item.getString("arguments"))))
        }
        val content = item.optJSONArray("content") ?: continue
        for (j in 0 until content.length()) {
            val part = content.getJSONObject(j)
            if (part.optString("type") == "refusal") refused = true
            val annotations = part.optJSONArray("annotations") ?: continue
            for (k in 0 until annotations.length()) {
                val a = annotations.getJSONObject(k)
                if (a.optString("type") == "url_citation") aiSource(a.optString("title"), a.optString("url"))?.let { add(AiEvent.Source(it)) }
            }
        }
    }
    val usage = response.optJSONObject("usage") ?: JSONObject()
    val cached = usage.optJSONObject("input_tokens_details")?.optLong("cached_tokens") ?: 0
    add(AiEvent.Finished(when {
        response.optString("status") == "incomplete" -> AiStop.Truncated
        refused -> AiStop.Refused
        toolUse -> AiStop.ToolUse
        else -> AiStop.Done
    }, AiUsage(input = (usage.optLong("input_tokens") - cached).coerceAtLeast(0), cacheRead = cached, output = usage.optLong("output_tokens")), output))
}
