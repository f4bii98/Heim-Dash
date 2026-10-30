package de.heimdash.assistant.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.http.StreamResponse
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.RawMessageStreamEvent
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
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

/**
 * Claude über das offizielle Java-SDK, gestreamt. Der Schlüssel kommt vom Nutzer (BYOK) und wird nie geloggt.
 * Das SDK liest blockierend; der Strom läuft deshalb auf [Dispatchers.IO] und wird beim Abbruch geschlossen.
 */
class AnthropicProvider(apiKey: String, private val model: String) : AiProvider {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        .timeout(Duration.ofSeconds(30))
        .maxRetries(1)
        .build()

    override fun turn(request: AiRequest): Flow<AiEvent> = callbackFlow {
        var response: StreamResponse<RawMessageStreamEvent>? = null
        val reader = launch(Dispatchers.IO) {
            try {
                client.messages().createStreaming(params(request)).use { stream ->
                    response = stream
                    if (!isActive) return@use
                    var usage = AiUsage()
                    var stop = AiStop.Other
                    stream.stream().forEach { event ->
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
                    trySendBlocking(AiEvent.Finished(stop, usage))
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

    /** Fester Teil zuerst (System), Wechselndes im letzten User-Turn, damit der Präfix zwischenspeicherbar bleibt. */
    private fun params(request: AiRequest): MessageCreateParams {
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(MaxTokens)
            // Explizit gesetzt: Haiku 5.5 hätte sonst „medium“; ein wechselnder Wert würde den Cache verwerfen.
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .systemOfTextBlockParams(
                listOf(TextBlockParam.builder().text(request.system).cacheControl(CacheControlEphemeral.builder().build()).build()),
            )
        for (message in request.history) {
            if (message.fromUser) builder.addUserMessage(message.text) else builder.addAssistantMessage(message.text)
        }
        builder.addUserMessage("${request.context}\n\n${request.text}")
        return builder.build()
    }

    private fun StopReason.toStop() = when (this) {
        StopReason.END_TURN, StopReason.STOP_SEQUENCE -> AiStop.Done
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
        /** Gesprochene Antworten sind kurz; das Limit fängt nur Ausreißer ab. */
        private const val MaxTokens = 1024L
    }
}
