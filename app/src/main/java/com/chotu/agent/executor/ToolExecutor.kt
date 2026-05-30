package com.chotu.agent.executor

import android.util.Log
import com.chotu.agent.model.ToolCall
import com.chotu.agent.model.ToolResult
import com.chotu.mcp.MCPManager
import com.chotu.skill.api.SkillResult
import com.chotu.skill.host.SkillRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ToolExecutor"

@Singleton
class ToolExecutor @Inject constructor(
    private val mcpManager: MCPManager,
    private val skillRegistry: SkillRegistry
) {
    companion object {
        private const val TOOL_TIMEOUT_MS = 10_000L // 10 seconds
        private const val MAX_CONCURRENT_TOOLS = 3
    }
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val semaphore = Semaphore(MAX_CONCURRENT_TOOLS)
    
    /**
     * Execute a tool call with timeout and error handling.
     */
    suspend fun execute(toolCall: ToolCall): ToolResult {
        return withContext(Dispatchers.IO) {
            semaphore.withPermit {
                try {
                    withTimeout(TOOL_TIMEOUT_MS) {
                        executeTool(toolCall)
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Tool execution timed out: ${toolCall.function.name}")
                    ToolResult.error(toolCall.id, "Tool execution timed out after ${TOOL_TIMEOUT_MS}ms")
                } catch (e: Exception) {
                    Log.e(TAG, "Tool execution failed: ${toolCall.function.name}", e)
                    ToolResult.error(toolCall.id, e.message ?: "Unknown error")
                }
            }
        }
    }
    
    private suspend fun executeTool(toolCall: ToolCall): ToolResult {
        val functionName = toolCall.function.name
        val arguments = parseArguments(toolCall.function.arguments)
        
        return when {
            functionName.startsWith("mcp_") -> executeMcpTool(toolCall.id, functionName, arguments)
            functionName.startsWith("skill_") -> executeSkillTool(toolCall.id, functionName, arguments)
            else -> ToolResult.error(toolCall.id, "Unknown tool type: $functionName")
        }
    }
    
    private suspend fun executeMcpTool(callId: String, name: String, args: Map<String, Any>): ToolResult {
        // Parse: mcp_serverName_toolName
        val parts = name.removePrefix("mcp_").split("_", limit = 2)
        if (parts.size != 2) {
            return ToolResult.error(callId, "Invalid MCP tool name: $name")
        }
        
        val serverName = parts[0]
        val toolName = parts[1]
        
        return try {
            val result = mcpManager.executeTool(serverName, toolName, args)
            if (!result.success) {
                ToolResult.error(callId, result.error ?: "MCP tool error")
            } else {
                ToolResult.success(callId, result.output ?: "Tool executed successfully")
            }
        } catch (e: Exception) {
            ToolResult.error(callId, e.message ?: "MCP execution failed")
        }
    }
    
    private suspend fun executeSkillTool(callId: String, name: String, args: Map<String, Any>): ToolResult {
        val skillId = name.removePrefix("skill_")
        
        // Extract query from args - support multiple common parameter names
        val query = args["query"] as? String ?: 
                    args["text"] as? String ?: 
                    args["input"] as? String ?: 
                    args["command"] as? String ?: 
                    ""
        
        return try {
            val result = skillRegistry.routeIntent(query, "agent")
            ToolResult.success(callId, result.text)
        } catch (e: Exception) {
            ToolResult.error(callId, e.message ?: "Skill execution failed")
        }
    }
    
    private fun parseArguments(jsonString: String): Map<String, Any> {
        return try {
            Json.parseToJsonElement(jsonString).jsonObject
                .mapValues { it.value.toKotlinValue() }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse arguments: $jsonString", e)
            emptyMap()
        }
    }
    
    private fun JsonElement.toKotlinValue(): Any = when (this) {
        is JsonPrimitive -> {
            if (isString) content
            else content.toString()
        }
        is JsonArray -> jsonArray.map { it.toKotlinValue() }
        is JsonObject -> jsonObject.mapValues { it.value.toKotlinValue() }
        JsonNull -> ""
    }
    
    fun shutdown() {
        scope.cancel()
    }
}
