package com.chotu.mcp.tools

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.chotu.mcp.ToolDefinition
import com.chotu.mcp.ToolResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Base interface for local tools in the MCP server.
 */
interface LocalTool {
    val definition: ToolDefinition
    suspend fun execute(input: Map<String, Any>): ToolResult
}

/**
 * Registry for local tools - manages registration and lookup.
 * 
 * Part of LocalMCPServer refactoring to separate tool management
 * from server lifecycle management.
 */
@Singleton
class LocalToolRegistry @Inject constructor(
    private val context: Context
) {
    private val tools = mutableMapOf<String, LocalTool>()
    
    private val _toolCount = MutableStateFlow(0)
    val toolCount: Flow<Int> = _toolCount.asStateFlow()

    /**
     * Register a tool.
     */
    fun registerTool(tool: LocalTool) {
        tools[tool.definition.name] = tool
        _toolCount.value = tools.size
        Log.d(TAG, "Registered tool: ${tool.definition.name}")
    }

    /**
     * Unregister a tool.
     */
    fun unregisterTool(toolName: String) {
        tools.remove(toolName)
        _toolCount.value = tools.size
    }

    /**
     * Get a tool by name.
     */
    fun getTool(name: String): LocalTool? = tools[name]

    /**
     * List all registered tool definitions.
     */
    fun listTools(): List<ToolDefinition> = tools.values.map { it.definition }

    /**
     * Check if a tool exists.
     */
    fun hasTool(name: String): Boolean = tools.containsKey(name)

    /**
     * Get total number of registered tools.
     */
    fun getToolCount(): Int = tools.size

    /**
     * Clear all tools.
     */
    fun clear() {
        tools.clear()
        _toolCount.value = 0
    }

    companion object {
        private const val TAG = "LocalToolRegistry"
    }
}
