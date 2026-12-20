package com.amr.companion.ai

import kotlinx.coroutines.flow.Flow

/**
 * Model-independent contract. The app talks only to this interface, so a
 * backend proxy, OpenAI or a local model can replace Claude later without
 * touching the UI, the database or the prompts.
 */
interface AiProvider {
    val id: String
    /** Streams one assistant reply. Cancelling the collecting coroutine stops the request. */
    fun streamReply(request: ChatRequest): Flow<AiEvent>
}

data class ChatTurn(val role: Role, val text: String) {
    enum class Role { USER, ASSISTANT }
}

data class ChatRequest(
    val system: String,
    val turns: List<ChatTurn>,
    val model: String,
    val effort: String = "low",
    val maxTokens: Long = 16_000,
    /** When set, the reply is constrained to JSON matching this JSON Schema (structured output). */
    val jsonSchema: Map<String, Any?>? = null,
)

data class Usage(val inputTokens: Long, val outputTokens: Long)

sealed interface AiEvent {
    data class TextDelta(val text: String) : AiEvent
    data class Completed(val stopReason: String?, val usage: Usage?, val model: String?) : AiEvent
    /** The model declined (stop_reason = refusal). Never shown as a normal answer. */
    data class Refused(val category: String?, val explanation: String?) : AiEvent
    data class Failed(val error: AiError) : AiEvent
}

data class AiError(val kind: Kind, val detail: String) {
    enum class Kind { NO_API_KEY, INVALID_KEY, PERMISSION, RATE_LIMIT, OVERLOADED, NETWORK, BAD_REQUEST, SERVER, UNKNOWN }
}
