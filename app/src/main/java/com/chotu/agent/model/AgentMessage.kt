package com.chotu.agent.model

import kotlinx.serialization.Serializable

/**
 * Chat message wrapper for LLM conversation.
 */
@Serializable
data class AgentMessage(
    val role: MessageRole,
    val content: String? = null,
    val toolCallId: String? = null,
    val toolCalls: List<ToolCall>? = null,
    val name: String? = null
)

@Serializable
enum class MessageRole {
    system, user, assistant, tool
}
