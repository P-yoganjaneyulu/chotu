package com.chotu.tools

import com.chotu.core.response.ChotuResponse

/**
 * Interface for tools available in the Chotu system.
 * 
 * Provides abstraction for tool implementations enabling:
 * - Dynamic tool registration and discovery
 * - Easy testing via mock implementations
 * - Loose coupling between tool consumers and implementations
 */
interface ChotuTool {
    /** Unique name identifying this tool */
    val name: String
    
    /** Execute the tool with given input */
    suspend fun execute(input: ToolInput): ChotuResponse
}

data class ToolInput(
    val text: String? = null,
    val images: List<ByteArray> = emptyList(),
    val context: Map<String, Any> = emptyMap()
)
