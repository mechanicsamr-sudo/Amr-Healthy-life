package com.amr.companion.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.BadRequestException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import java.time.Duration

/**
 * Claude through the official Anthropic Java SDK, using the user's own key.
 * Streams the reply; server-side refusal fallback is enabled so a declined
 * request can be re-routed by the API instead of simply stopping.
 */
class ClaudeProvider(private val apiKey: () -> String?) : AiProvider {
    override val id = "anthropic"

    @Volatile private var cached: Pair<String, AnthropicClient>? = null

    private fun client(key: String): AnthropicClient {
        cached?.let { if (it.first == key) return it.second }
        val c = AnthropicOkHttpClient.builder()
            .apiKey(key)
            .timeout(Duration.ofMinutes(5))
            .build()
        cached = key to c
        return c
    }

    override fun streamReply(request: ChatRequest): Flow<AiEvent> = callbackFlow {
        val key = apiKey()
        if (key.isNullOrBlank()) {
            trySend(AiEvent.Failed(AiError(AiError.Kind.NO_API_KEY, "No API key")))
            close(); return@callbackFlow
        }
        val b = MessageCreateParams.builder()
            .model(request.model)
            .maxTokens(request.maxTokens)
            .system(request.system)
            .outputConfig(BetaOutputConfig.builder().effort(effortOf(request.effort)).apply {
                request.jsonSchema?.let { schema ->
                    format(BetaJsonOutputFormat.of(BetaJsonOutputFormat.Schema.builder()
                        .putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) }).build()))
                }
            }.build())
        // Server-side refusal fallback exists for Opus/Sonnet; Haiku has none.
        if (!request.model.startsWith("claude-haiku")) {
            b.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        }
        for (t in request.turns) {
            if (t.role == ChatTurn.Role.USER) b.addUserMessage(t.text) else b.addAssistantMessage(t.text)
        }
        val params = b.build()

        val stream = try { client(key).beta().messages().createStreaming(params) } catch (e: Exception) {
            trySend(AiEvent.Failed(mapError(e))); close(); return@callbackFlow
        }
        // "Stop" cancels the collector: close the HTTP stream right away so the
        // blocking read below ends instead of waiting for the next event.
        coroutineContext.job.invokeOnCompletion { try { stream.close() } catch (_: Exception) {} }
        val acc = BetaMessageAccumulator.create()
        try {
            stream.stream().use { events ->
                val it = events.iterator()
                while (isActive && it.hasNext()) {
                    val ev = it.next()
                    acc.accumulate(ev)
                    ev.contentBlockDelta().flatMap { d -> d.delta().text() }.ifPresent { t ->
                        trySend(AiEvent.TextDelta(t.text()))
                    }
                }
            }
            if (isActive) {
                val msg = acc.message()
                val stop = msg.stopReason().orElse(null)
                if (stop == BetaStopReason.REFUSAL) {
                    val d = msg.stopDetails().orElse(null)
                    trySend(AiEvent.Refused(d?.category()?.orElse(null)?.toString(), d?.explanation()?.orElse(null)))
                } else {
                    val u = msg.usage()
                    trySend(AiEvent.Completed(stop?.toString(), Usage(u.inputTokens(), u.outputTokens()), msg.model().toString()))
                }
            }
        } catch (e: Exception) {
            if (isActive) trySend(AiEvent.Failed(mapError(e)))
        } finally {
            try { stream.close() } catch (_: Exception) {}
        }
        close()
        awaitClose { }
    }.flowOn(Dispatchers.IO)

    private fun effortOf(e: String) = when (e) {
        "medium" -> BetaOutputConfig.Effort.MEDIUM
        "high" -> BetaOutputConfig.Effort.HIGH
        else -> BetaOutputConfig.Effort.LOW
    }

    private fun mapError(e: Throwable): AiError = when (e) {
        is UnauthorizedException -> AiError(AiError.Kind.INVALID_KEY, e.message ?: "401")
        is PermissionDeniedException -> AiError(AiError.Kind.PERMISSION, e.message ?: "403")
        is RateLimitException -> AiError(AiError.Kind.RATE_LIMIT, e.message ?: "429")
        is BadRequestException -> AiError(AiError.Kind.BAD_REQUEST, e.message ?: "400")
        is InternalServerException -> AiError(if (e.statusCode() == 529) AiError.Kind.OVERLOADED else AiError.Kind.SERVER, e.message ?: "5xx")
        is AnthropicServiceException -> AiError(AiError.Kind.SERVER, "${e.statusCode()}: ${e.message}")
        is AnthropicIoException -> AiError(AiError.Kind.NETWORK, e.message ?: "network")
        is java.io.IOException -> AiError(AiError.Kind.NETWORK, e.message ?: "network")
        else -> AiError(AiError.Kind.UNKNOWN, "${e.javaClass.simpleName}: ${e.message}")
    }
}
