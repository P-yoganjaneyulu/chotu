package com.chotu.agent.model

import kotlinx.serialization.Serializable

/**
 * Result of tool execution, returned to the LLM.
 */
@Serializable
data class ToolResult(
    val callId: String,
    val success: Boolean,
    val result: String? = null,
    val error: String? = null
) {
    companion object {
        fun success(callId: String, result: String) = ToolResult(
            callId = callId,
            success = true,
            result = result
        )
        
        fun error(callId: String, error: String) = ToolResult(
            callId = callId,
            success = false,
            error = error
        )
    }
}
