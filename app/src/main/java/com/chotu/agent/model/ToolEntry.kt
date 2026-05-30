package com.chotu.agent.model

import kotlinx.serialization.Serializable

/**
 * Represents a tool/function that can be called by the LLM.
 * Compatible with OpenAI function calling format.
 */
@Serializable
data class ToolEntry(
    val id: String,
    val name: String,
    val description: String,
    val parameters: ToolParameters
)

@Serializable
data class ToolParameters(
    val type: String = "object",
    val properties: Map<String, ToolProperty> = emptyMap(),
    val required: List<String> = emptyList()
)

@Serializable  
data class ToolProperty(
    val type: String,
    val description: String,
    val enum: List<String>? = null
)
