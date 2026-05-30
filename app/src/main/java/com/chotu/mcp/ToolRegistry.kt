package com.chotu.mcp

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registry for managing MCP tools from multiple servers.
 * 
 * Provides a unified interface for discovering and executing tools
 * across all registered MCP servers.
 */
@Singleton
class ToolRegistry @Inject constructor() {
    private val mutex = Mutex()
    
    // Map of server name -> list of tools
    private val _tools = MutableStateFlow<Map<String, List<ToolDefinition>>>(emptyMap())
    val tools: StateFlow<Map<String, List<ToolDefinition>>> = _tools.asStateFlow()
    
    // Flat list of all available tools
    private val _allTools = MutableStateFlow<List<ToolDefinition>>(emptyList())
    val allTools: StateFlow<List<ToolDefinition>> = _allTools.asStateFlow()
    
    // Server registration state
    private val _registeredServers = MutableStateFlow<Set<String>>(emptySet())
    val registeredServers: StateFlow<Set<String>> = _registeredServers.asStateFlow()

    /**
     * Register an MCP server and discover its tools.
     * 
     * @param server The MCP server to register
     */
    suspend fun registerServer(server: MCPServer) = mutex.withLock {
        val serverName = server.name
        
        // Skip if already registered
        if (_registeredServers.value.contains(serverName)) {
            return
        }
        
        // Discover tools from the server
        val discoveredTools = try {
            server.listTools()
        } catch (e: Exception) {
            emptyList()
        }
        
        // Store tools
        _tools.update { it + (serverName to discoveredTools) }
        _registeredServers.update { it + serverName }
        refreshAllTools()
    }

    /**
     * Unregister an MCP server and remove its tools.
     * 
     * @param server The MCP server to unregister
     */
    suspend fun unregisterServer(server: MCPServer) = mutex.withLock {
        val serverName = server.name
        
        _tools.update { it - serverName }
        _registeredServers.update { it - serverName }
        refreshAllTools()
    }

    /**
     * Unregister a server by name.
     * 
     * @param serverName Name of the server to unregister
     */
    suspend fun unregisterServer(serverName: String) {
        mutex.withLock {
            _tools.update { it - serverName }
            _registeredServers.update { it - serverName }
            refreshAllTools()
        }
    }

    /**
     * Get all registered server names.
     * 
     * @return Set of server names
     */
    fun getRegisteredServers(): Set<String> = _registeredServers.value

    /**
     * List all tools available across all registered servers.
     * 
     * @return List of all tool definitions
     */
    fun listAllTools(): List<ToolDefinition> = _allTools.value

    /**
     * List tools from a specific server.
     * 
     * @param serverName Name of the server
     * @return List of tools from that server
     */
    fun listToolsForServer(serverName: String): List<ToolDefinition> =
        _tools.value[serverName] ?: emptyList()

    /**
     * Find a tool by name across all servers.
     * 
     * Note: Tool names should be unique, but if multiple servers have
     * tools with the same name, returns the first match.
     * 
     * @param name Tool name to search for
     * @return Tool definition if found, null otherwise
     */
    fun findTool(name: String): ToolDefinition? =
        _allTools.value.find { it.name == name }

    /**
     * Find a tool by name and server.
     * 
     * @param serverName Server that should provide the tool
     * @param toolName Name of the tool
     * @return Tool definition if found, null otherwise
     */
    fun findTool(serverName: String, toolName: String): ToolDefinition? =
        _tools.value[serverName]?.find { it.name == toolName }

    /**
     * Find which server provides a tool.
     * 
     * @param toolName Name of the tool
     * @return Server name if found, null otherwise
     */
    fun findServerForTool(toolName: String): String? =
        _tools.value.entries.find { (_, tools) -> 
            tools.any { it.name == toolName } 
        }?.key

    /**
     * Execute a tool on a specific server.
     * 
     * @param serverName Server to execute on
     * @param toolName Name of the tool to execute
     * @param input Input arguments for the tool
     * @return Result of tool execution
     */
    suspend fun executeTool(
        serverName: String,
        toolName: String,
        input: Map<String, Any>
    ): ToolResult {
        // Find the server
        val server = findServerByName(serverName)
            ?: return ToolResult(
                success = false,
                error = "Server '$serverName' not found or not connected"
            )
        
        // Find the tool definition
        val toolDef = findTool(serverName, toolName)
            ?: return ToolResult(
                success = false,
                error = "Tool '$toolName' not found on server '$serverName'"
            )
        
        // Validate input against schema
        val validationError = validateInput(toolDef.inputSchema, input)
        if (validationError != null) {
            return ToolResult(
                success = false,
                error = "Invalid input: $validationError"
            )
        }
        
        // Execute the tool
        return try {
            val call = ToolCall(toolName = toolName, arguments = input)
            server.executeTool(call)
        } catch (e: Exception) {
            ToolResult(
                success = false,
                error = "Tool execution failed: ${e.message}"
            )
        }
    }

    /**
     * Execute a tool by name, auto-discovering the server.
     * 
     * @param toolName Name of the tool to execute
     * @param input Input arguments for the tool
     * @return Result of tool execution
     */
    suspend fun executeToolByName(
        toolName: String,
        input: Map<String, Any>
    ): ToolResult {
        val serverName = findServerForTool(toolName)
            ?: return ToolResult(
                success = false,
                error = "No server provides tool '$toolName'"
            )
        
        return executeTool(serverName, toolName, input)
    }

    /**
     * Search for tools matching a query.
     * 
     * @param query Search query (matches against name and description)
     * @return List of matching tools
     */
    fun searchTools(query: String): List<ToolDefinition> {
        val lowerQuery = query.lowercase()
        return _allTools.value.filter { tool ->
            tool.name.lowercase().contains(lowerQuery) ||
            tool.description.lowercase().contains(lowerQuery)
        }
    }

    /**
     * Get tool count by server.
     * 
     * @return Map of server name to tool count
     */
    fun getToolCountByServer(): Map<String, Int> =
        _tools.value.mapValues { it.value.size }

    /**
     * Observe all tool changes as a flow.
     */
    fun observeAllTools(): Flow<List<ToolDefinition>> = allTools

    /**
     * Refresh all tools from all registered servers.
     */
    suspend fun refreshAllTools() {
        val allToolsList = _tools.value.values.flatten()
        _allTools.value = allToolsList
    }

    /**
     * Refresh tools from a specific server.
     * 
     * @param server The server to refresh tools from
     */
    suspend fun refreshToolsForServer(server: MCPServer) {
        val serverName = server.name
        val refreshedTools = try {
            server.listTools()
        } catch (e: Exception) {
            _tools.value[serverName] ?: emptyList()
        }
        
        _tools.update { it + (serverName to refreshedTools) }
        refreshAllTools()
    }

    /**
     * Clear all registered servers and tools.
     */
    suspend fun clear() = mutex.withLock {
        _tools.value = emptyMap()
        _allTools.value = emptyList()
        _registeredServers.value = emptySet()
    }

    // Internal helpers
    
    private var serverLookup: Map<String, MCPServer> = emptyMap()
    
    /**
     * Internal method to track server instances for execution.
     */
    fun trackServer(server: MCPServer) {
        serverLookup = serverLookup + (server.name to server)
    }
    
    private fun findServerByName(name: String): MCPServer? = serverLookup[name]

    /**
     * Validate input against JSON Schema.
     */
    private fun validateInput(
        schema: Map<String, Any>,
        input: Map<String, Any>
    ): String? {
        // Basic validation - check required properties
        val required = schema["required"] as? List<String> ?: emptyList()
        
        for (field in required) {
            if (!input.containsKey(field)) {
                return "Missing required field: $field"
            }
        }
        
        // Check types
        val properties = schema["properties"] as? Map<String, Map<String, Any>> ?: emptyMap()
        
        for ((key, value) in input) {
            val propSchema = properties[key]
            if (propSchema != null) {
                val expectedType = propSchema["type"] as? String
                if (expectedType != null) {
                    val actualType = getJsonType(value)
                    if (!isTypeCompatible(actualType, expectedType)) {
                        return "Field '$key' should be of type $expectedType, got $actualType"
                    }
                }
            }
        }
        
        return null
    }

    private fun getJsonType(value: Any): String = when (value) {
        is String -> "string"
        is Number -> if (value.toString().contains(".")) "number" else "integer"
        is Boolean -> "boolean"
        is List<*> -> "array"
        is Map<*, *> -> "object"
        else -> "string"
    }

    private fun isTypeCompatible(actual: String, expected: String): Boolean {
        if (actual == expected) return true
        // Allow integer for number
        if (actual == "integer" && expected == "number") return true
        return false
    }
}
