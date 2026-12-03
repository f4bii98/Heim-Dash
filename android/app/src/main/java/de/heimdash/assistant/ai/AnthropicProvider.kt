package de.heimdash.assistant.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.core.jsonMapper
import com.anthropic.core.http.StreamResponse
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.RawMessageStreamEvent
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import com.anthropic.models.messages.UserMessageParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.time.Duration
import org.json.JSONObject

/**
 * Claude über das offizielle Java-SDK, gestreamt. Der Schlüssel kommt vom Nutzer (BYOK) und wird nie geloggt.
 * Das SDK liest blockierend; der Strom läuft deshalb auf [Dispatchers.IO] und wird beim Abbruch geschlossen.
 */
class AnthropicProvider(apiKey: String, private val model: String) : AiProvider {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        // timeout(Duration) wäre die Gesamtdauer des Aufrufs und schnitte lange gestreamte Antworten nach 30 s ab.
        // Stattdessen: Lesen/Schreiben 30 s Leerlauf, insgesamt großzügig.
        .timeout(
            com.anthropic.core.Timeout.builder()
                .connect(Duration.ofSeconds(10))
                .read(Duration.ofSeconds(30))
                .write(Duration.ofSeconds(30))
                .request(Duration.ofMinutes(5))
                .build(),
        )
        .maxRetries(1)
        .build()

    /** Gibt Verbindungen und Threads des SDK frei; danach ist der Anbieter nicht mehr zu benutzen. */
    fun close() = client.close()

    override fun turn(request: AiRequest): Flow<AiEvent> = callbackFlow {
        var response: StreamResponse<RawMessageStreamEvent>? = null
        val reader = launch(Dispatchers.IO) {
            try {
                client.messages().createStreaming(params(request)).use { stream ->
                    response = stream
                    if (!isActive) return@use
                    var usage = AiUsage()
                    var stop = AiStop.Other
                    // Sammelt die vollständige Antwort mit Denk- und Tool-Blöcken für den Verlauf.
                    val accumulator = MessageAccumulator.create()
                    stream.stream().forEach { event ->
                        accumulator.accumulate(event)
                        trySendBlocking(AiEvent.Progress)
                        event.messageStart().ifPresent { start ->
                            val u = start.message().usage()
                            usage = usage.copy(
                                input = u.inputTokens(),
                                cacheRead = u.cacheReadInputTokens().orElse(0),
                                cacheWrite = u.cacheCreationInputTokens().orElse(0),
                            )
                        }
                        event.contentBlockDelta().flatMap { it.delta().text() }.ifPresent {
                            trySendBlocking(AiEvent.Text(it.text()))
                        }
                        event.messageDelta().ifPresent { delta ->
                            usage = usage.copy(output = delta.usage().outputTokens())
                            delta.delta().stopReason().ifPresent { stop = it.toStop() }
                        }
                    }
                    val message = accumulator.message()
                    for (block in message.content()) {
                        block.toolUse().ifPresent { call ->
                            val input = runCatching { JSONObject(jsonMapper().writeValueAsString(call._input())) }.getOrElse { JSONObject() }
                            trySendBlocking(AiEvent.ToolCall(call.id(), call.name(), input))
                        }
                    }
                    val raw = JSONObject(jsonMapper().writeValueAsString(message))
                    anthropicSources(raw).forEach { trySendBlocking(AiEvent.Source(it)) }
                    trySendBlocking(AiEvent.Finished(stop, usage, message))
                }
                close()
            } catch (e: Exception) {
                close(if (isActive) e.toAiException() else null)
            }
        }
        awaitClose {
            response?.close()
            reader.cancel()
        }
    }

    /**
     * Reihenfolge wie im Prompt: Tools, System, Katalog (Cache-Grenze), dann der Verlauf. Alles bis zum Katalog
     * bleibt zwischen Anfragen byte-gleich und wird aus dem Cache gelesen.
     */
    private fun params(request: AiRequest): MessageCreateParams {
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(MaxTokens)
            // Explizit gesetzt: Haiku 5.5 hätte sonst „medium“; ein wechselnder Wert würde den Cache verwerfen.
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
        request.tools.forEach { builder.addTool(it.toSdk()) }
        if (request.webSearch) builder.addTool(com.anthropic.models.messages.WebSearchTool20250305.builder().maxUses(3).build())
        // Automatische Cache-Grenze am Ende des Verlaufs: Folgerunden im Tool-Loop lesen das Bisherige aus dem Cache.
        builder.cacheControl(CacheControlEphemeral.builder().build())
        val system = listOfNotNull(request.system, request.catalog)
        builder.systemOfTextBlockParams(
            system.mapIndexed { i, text ->
                TextBlockParam.builder().text(text)
                    .apply { if (i == system.lastIndex) cacheControl(CacheControlEphemeral.builder().build()) }
                    .build()
            },
        )
        for (turn in request.history) {
            when (turn) {
                is AiTurn.User -> builder.addUserMessage(turn.text)
                is AiTurn.Reply -> builder.addMessage(turn.raw as Message)
                is AiTurn.ToolResults -> builder.addMessage(
                    UserMessageParam.builder()
                        .contentOfContentBlockParams(
                            turn.results.map {
                                ContentBlockParam.ofToolResult(
                                    ToolResultBlockParam.builder().toolUseId(it.id).content(it.content).isError(it.isError).build(),
                                )
                            },
                        )
                        .build(),
                )
            }
        }
        return builder.build()
    }

    private fun AiTool.toSdk(): Tool = Tool.builder()
        .name(name)
        .description(description)
        .inputSchema(
            Tool.InputSchema.builder()
                .properties(
                    Tool.InputSchema.Properties.builder()
                        .apply { properties.forEach { (key, schema) -> putAdditionalProperty(key, JsonValue.from(schema)) } }
                        .build(),
                )
                .required(required)
                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                .build(),
        )
        .build()

    private fun StopReason.toStop() = when (this) {
        StopReason.PAUSE_TURN -> AiStop.Continue
        StopReason.END_TURN, StopReason.STOP_SEQUENCE -> AiStop.Done
        StopReason.TOOL_USE -> AiStop.ToolUse
        StopReason.MAX_TOKENS -> AiStop.Truncated
        StopReason.REFUSAL -> AiStop.Refused
        else -> AiStop.Other
    }

    private fun Exception.toAiException(): AiException = when (this) {
        is UnauthorizedException, is PermissionDeniedException -> AiException(AiException.Kind.BadKey, this)
        is RateLimitException -> AiException(AiException.Kind.RateLimit, this)
        is AnthropicServiceException -> when (statusCode()) {
            402 -> AiException(AiException.Kind.Billing, this)
            529 -> AiException(AiException.Kind.RateLimit, this)
            else -> AiException(AiException.Kind.Other, this)
        }
        is AnthropicIoException -> when (generateSequence(cause) { it.cause }.firstOrNull { it is UnknownHostException || it is InterruptedIOException }) {
            is UnknownHostException -> AiException(AiException.Kind.Offline, this)
            is InterruptedIOException -> AiException(AiException.Kind.Timeout, this)
            else -> AiException(AiException.Kind.Offline, this)
        }
        else -> AiException(AiException.Kind.Other, this)
    }

    companion object {
        /**
         * Gesprochene Antworten sind kurz; ein vollständiges Rezept als Werkzeug-Eingabe braucht aber gut 2000 Tokens.
         * Abgerechnet wird nur, was tatsächlich erzeugt wird.
         */
        private const val MaxTokens = 4096L
    }
}

internal fun anthropicSources(message: JSONObject): List<AiSource> = buildList {
    val blocks = message.optJSONArray("content") ?: return@buildList
    for (i in 0 until blocks.length()) {
        val citations = blocks.optJSONObject(i)?.optJSONArray("citations") ?: continue
        for (j in 0 until citations.length()) {
            val citation = citations.getJSONObject(j)
            if (citation.optString("type") == "web_search_result_location")
                aiSource(citation.optString("title"), citation.optString("url"))?.let { add(it) }
        }
    }
}.distinctBy { it.url }
