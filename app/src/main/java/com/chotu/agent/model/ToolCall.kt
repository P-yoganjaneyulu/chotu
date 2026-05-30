package com.chotu.agent.model

import kotlinx.serialization.Serializable

/**
 * Represents a parsed tool call from the LLM response.
 */
@Serializable
data class ToolCall(
    val id: String,
    val function: ToolCallFunction
)

@Serializable
data class ToolCallFunction(
    val name: String,
    val arguments: String // JSON string to be parsed by executor
)
