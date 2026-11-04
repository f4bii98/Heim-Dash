package de.heimdash.assistant.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Ein eigenes Sprachmodell im Heimnetz über Ollama (`/api/chat`), etwa auf dem Mini-PC oder als Add-on in Home
 * Assistant. Dieselben geprüften HeimDash-Aktionen wie bei Claude und OpenAI; das Modell muss Werkzeuge aufrufen
 * können (z. B. Qwen 3, Llama 3.1, Mistral). Es bleibt alles im Heimnetz, deshalb gibt es weder Schlüssel noch Kosten.
 *
 * [baseUrl]: etwa `http://192.168.1.20:11434`, [model]: Name wie in `ollama list`, etwa `qwen3:8b`.
 */
class OllamaProvider(private val baseUrl: String, private val model: String) : AiProvider {
    override fun turn(request: AiRequest): Flow<AiEvent> = callbackFlow {
        val call = client.newCall(
            Request.Builder().url("${baseUrl.trimEnd('/')}/api/chat")
                .post(ollamaRequest(model, request).toString().toRequestBody("application/json".toMediaType())).build(),
        )
        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val body = runCatching { response.body.string() }.getOrDefault("")
                        throw AiException(if (response.code == 404 && "not found" in body) AiException.Kind.LocalModel else AiException.Kind.Other)
                    }
                    trySendBlocking(AiEvent.Progress)
                    val source = response.body.source()
                    val stream = OllamaStream()
                    while (isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (line.isBlank()) continue
                        stream.accept(JSONObject(line)).forEach { trySendBlocking(it) }
                        if (stream.done) break
                    }
                    if (!stream.done && isActive) throw AiException(AiException.Kind.Other)
                }
                close()
            } catch (e: Exception) {
                close(
                    if (!isActive) null else e as? AiException ?: AiException(
                        when (e) {
                            is java.io.InterruptedIOException -> AiException.Kind.Timeout
                            is java.io.IOException -> AiException.Kind.LocalOffline
                            else -> AiException.Kind.Other
                        },
                        e,
                    ),
                )
            }
        }
        awaitClose { call.cancel(); reader.cancel() }
    }

    companion object {
        // Ein lokales Modell lädt beim ersten Mal einige Sekunden; danach bleibt es über keep_alive im Speicher.
        private val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()

        /** Modelle, die Ollama unter [baseUrl] kennt (`/api/tags`), für die Auswahl in den Einstellungen. */
        suspend fun models(baseUrl: String): List<String> = withContext(Dispatchers.IO) {
            val request = Request.Builder().url("${baseUrl.trimEnd('/')}/api/tags").build()
            client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build().newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw AiException(AiException.Kind.LocalOffline)
                val list = JSONObject(response.body.string()).optJSONArray("models") ?: JSONArray()
                List(list.length()) { list.getJSONObject(it).optString("name") }.filter { it.isNotBlank() }.sorted()
            }
        }
    }
}

/** Chat-Anfrage für Ollama. Die Werkzeug-IDs vergibt HeimDash selbst ([OllamaStream]), Ollama kennt nur Namen. */
internal fun ollamaRequest(model: String, request: AiRequest): JSONObject {
    val messages = JSONArray()
    messages.put(JSONObject().put("role", "system").put("content", listOfNotNull(request.system, request.catalog).joinToString("\n\n")))
    for (turn in request.history) when (turn) {
        is AiTurn.User -> messages.put(JSONObject().put("role", "user").put("content", turn.text))
        is AiTurn.Reply -> messages.put(turn.raw as JSONObject)
        is AiTurn.ToolResults -> turn.results.forEach {
            messages.put(
                JSONObject().put("role", "tool").put("tool_name", toolNameOf(it.id))
                    .put("content", if (it.isError) "Fehler: ${it.content}" else it.content),
            )
        }
    }
    val tools = JSONArray()
    request.tools.forEach { tool ->
        tools.put(
            JSONObject().put("type", "function").put(
                "function",
                JSONObject().put("name", tool.name).put("description", tool.description).put(
                    "parameters",
                    JSONObject().put("type", "object").put("properties", JSONObject(tool.properties)).put("required", JSONArray(tool.required)),
                ),
            ),
        )
    }
    // Websuche gibt es lokal nicht; die Frage wird dann ohne beantwortet.
    return JSONObject().put("model", model).put("messages", messages).put("tools", tools).put("stream", true)
        .put("keep_alive", "30m").put("options", JSONObject().put("temperature", 0.3).put("num_ctx", 8192))
}

/** ID eines Werkzeugaufrufs: laufende Nummer und Name, damit das Ergebnis wieder zum Werkzeug findet. */
internal fun toolNameOf(id: String) = id.substringAfter(':')

/**
 * Wertet die Zeilen des Ollama-Stroms aus: Textstücke sofort, Werkzeugaufrufe gesammelt, am Ende [AiEvent.Finished]
 * mit der ganzen Antwort für den Verlauf. Denkblöcke (`<think>…</think>`, etwa bei Qwen 3) erscheinen nicht.
 */
internal class OllamaStream {
    var done = false
        private set
    private val text = StringBuilder()
    private val calls = JSONArray()
    private var callIndex = 0
    private var thinking = false
    private var pending = ""

    fun accept(chunk: JSONObject): List<AiEvent> = buildList {
        chunk.optString("error").takeIf { it.isNotBlank() }?.let { throw AiException(AiException.Kind.Other) }
        val message = chunk.optJSONObject("message")
        if (message != null) {
            val visible = filterThinking(message.optString("content"))
            if (visible.isNotEmpty()) {
                text.append(visible)
                add(AiEvent.Text(visible))
            }
            message.optJSONArray("tool_calls")?.let { list ->
                for (i in 0 until list.length()) {
                    val function = list.getJSONObject(i).optJSONObject("function") ?: continue
                    val name = function.optString("name")
                    val args = when (val a = function.opt("arguments")) {
                        is JSONObject -> a
                        is String -> runCatching { JSONObject(a) }.getOrDefault(JSONObject())
                        else -> JSONObject()
                    }
                    calls.put(JSONObject().put("function", JSONObject().put("name", name).put("arguments", args)))
                    add(AiEvent.ToolCall("${callIndex++}:$name", name, args))
                }
            }
        }
        if (chunk.optBoolean("done")) {
            done = true
            if (pending.isNotEmpty() && !thinking) {
                text.append(pending)
                add(AiEvent.Text(pending))
                pending = ""
            }
            val reply = JSONObject().put("role", "assistant").put("content", text.toString())
            if (calls.length() > 0) reply.put("tool_calls", calls)
            val stop = when {
                calls.length() > 0 -> AiStop.ToolUse
                chunk.optString("done_reason") == "length" -> AiStop.Truncated
                else -> AiStop.Done
            }
            add(AiEvent.Finished(stop, AiUsage(input = chunk.optLong("prompt_eval_count"), output = chunk.optLong("eval_count")), reply))
        }
    }

    /** Entfernt `<think>…</think>`, auch wenn die Marken über mehrere Stücke verteilt kommen. */
    private fun filterThinking(delta: String): String {
        var s = pending + delta
        pending = ""
        val out = StringBuilder()
        while (s.isNotEmpty()) {
            val tag = if (thinking) "</think>" else "<think>"
            val at = s.indexOf(tag)
            if (at >= 0) {
                if (!thinking) out.append(s, 0, at)
                s = s.substring(at + tag.length)
                thinking = !thinking
                continue
            }
            // Ein angefangenes Tag am Ende aufheben, bis das nächste Stück kommt.
            val keep = (1 until tag.length).lastOrNull { s.endsWith(tag.substring(0, it)) } ?: 0
            if (!thinking) out.append(s, 0, s.length - keep)
            pending = s.substring(s.length - keep)
            s = ""
        }
        // Nach dem Denkblock beginnt die Antwort oft mit Leerzeilen.
        return if (out.isNotEmpty() && text.isEmpty()) out.toString().trimStart() else out.toString()
    }
}
