package com.chotu.mcp

import android.content.Context
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-level manager for MCP (Model Context Protocol) operations.
 * 
 * Provides a unified interface for managing MCP servers, tools,
 * and executing tool calls across all connected servers.
 * 
 * Architecture: Domain/MCP Layer
 * - Receives OkHttpClient via DI (infrastructure)
 * - Does NOT create OkHttpClient instances directly (violation fix)
 */
@Singleton
class MCPManager @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val toolRegistry: ToolRegistry,
    private val localMCPServer: LocalMCPServer,
    private val okHttpClient: OkHttpClient // DI-provided network client
) {
    /**
     * Initialize the MCP subsystem.
     * Registers local tools and establishes default connections.
     */
    suspend fun initialize() {
        // Register local server tools
        toolRegistry.trackServer(localMCPServer)
        toolRegistry.registerServer(localMCPServer)
    }

    /**
     * Connect to an MCP server.
     * 
     * @param name Server display name
     * @param serverUrl URL of the MCP server
     * @param apiKey Optional API key
     * @return Connection result
     */
    suspend fun connectServer(
        name: String,
        serverUrl: String,
        apiKey: String? = null
    ): ConnectionResult {
        val config = MCPConfig(
            serverUrl = serverUrl,
            apiKey = apiKey
        )
        
        // Create HTTP server with DI-provided OkHttpClient
        val httpServer = HttpMCPServer(
            name = name,
            description = "Remote MCP server: $name",
            okHttpClient // Use DI-provided client
        )
        
        val result = connectionManager.connect(httpServer)
        
        if (result is ConnectionResult.Connected) {
            toolRegistry.trackServer(httpServer)
            toolRegistry.registerServer(httpServer)
        }
        
        return result
    }

    /**
     * Disconnect from an MCP server.
     * 
     * @param serverName Name of the server to disconnect
     */
    suspend fun disconnectServer(serverName: String) {
        connectionManager.disconnect(serverName)
        toolRegistry.unregisterServer(serverName)
    }

    /**
     * Get all connected servers.
     */
    fun getConnectedServers(): List<MCPServer> = connectionManager.getConnectedServers()

    /**
     * Get server by name.
     */
    fun getServer(name: String): MCPServer? = connectionManager.getServer(name)

    /**
     * Get all available tools.
     */
    fun getAllTools(): List<ToolDefinition> = toolRegistry.listAllTools()

    /**
     * Get tools from a specific server.
     */
    fun getToolsForServer(serverName: String): List<ToolDefinition> =
        toolRegistry.listToolsForServer(serverName)

    /**
     * Find a tool by name.
     */
    fun findTool(toolName: String): ToolDefinition? = toolRegistry.findTool(toolName)

    /**
     * Execute a tool on a specific server.
     */
    suspend fun executeTool(
        serverName: String,
        toolName: String,
        input: Map<String, Any>
    ): ToolResult = toolRegistry.executeTool(serverName, toolName, input)

    /**
     * Execute a tool by name (auto-discovers server).
     */
    suspend fun executeToolByName(
        toolName: String,
        input: Map<String, Any>
    ): ToolResult = toolRegistry.executeToolByName(toolName, input)

    /**
     * Search for tools matching a query.
     */
    fun searchTools(query: String): List<ToolDefinition> = toolRegistry.searchTools(query)

    /**
     * Get server connection status.
     */
    fun getServerStatus(serverName: String): ServerStatus =
        connectionManager.getServerStatus(serverName)

    /**
     * Observe tool changes.
     */
    fun observeTools(): Flow<List<ToolDefinition>> = toolRegistry.observeAllTools()

    /**
     * Observe server connection status.
     */
    fun observeConnectionStatus(): Flow<Map<String, ServerStatus>> =
        connectionManager.observeStatusChanges()

    /**
     * Get tool count by server.
     */
    fun getToolCountByServer(): Map<String, Int> = toolRegistry.getToolCountByServer()

    /**
     * Refresh tools from all servers.
     */
    suspend fun refreshAllTools() {
        toolRegistry.refreshAllTools()
    }

    /**
     * Shutdown all connections and cleanup.
     */
    suspend fun shutdown() {
        connectionManager.disconnectAll()
        localMCPServer.shutdown()
    }
}

/**
 * Server configuration for UI storage.
 */
data class ServerConfig(
    val id: String,
    val name: String,
    val serverUrl: String,
    val apiKey: String? = null,
    val isEnabled: Boolean = true,
    val lastConnected: Long? = null,
    val errorMessage: String? = null
) {
    fun toJson(): String {
        return org.json.JSONObject().apply {
            put("id", id)
            put("name", name)
            put("serverUrl", serverUrl)
            put("apiKey", apiKey ?: "")
            put("isEnabled", isEnabled)
            put("lastConnected", lastConnected ?: 0)
            put("errorMessage", errorMessage ?: "")
        }.toString()
    }

    companion object {
        fun fromJson(json: String): ServerConfig? {
            return try {
                val obj = org.json.JSONObject(json)
                ServerConfig(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    serverUrl = obj.getString("serverUrl"),
                    apiKey = obj.optString("apiKey").takeIf { it.isNotEmpty() },
                    isEnabled = obj.optBoolean("isEnabled", true),
                    lastConnected = obj.optLong("lastConnected").takeIf { it > 0 },
                    errorMessage = obj.optString("errorMessage").takeIf { it.isNotEmpty() }
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * MCP settings/preferences manager.
 */
class MCPPreferencesManager(
    private val context: Context
) {
    private val prefs = context.getSharedPreferences("mcp_prefs", Context.MODE_PRIVATE)

    /**
     * Save a server configuration.
     */
    fun saveServerConfig(config: ServerConfig) {
        prefs.edit()
            .putString("server_${config.id}", config.toJson())
            .putStringSet("server_ids", getServerIds() + config.id)
            .apply()
    }

    /**
     * Get a server configuration.
     */
    fun getServerConfig(id: String): ServerConfig? {
        val json = prefs.getString("server_$id", null) ?: return null
        return ServerConfig.fromJson(json)
    }

    /**
     * Get all saved server configurations.
     */
    fun getAllServerConfigs(): List<ServerConfig> {
        return getServerIds().mapNotNull { getServerConfig(it) }
    }

    /**
     * Delete a server configuration.
     */
    fun deleteServerConfig(id: String) {
        prefs.edit()
            .remove("server_$id")
            .putStringSet("server_ids", getServerIds() - id)
            .apply()
    }

    /**
     * Check if MCP is enabled.
     */
    fun isMCPEnabled(): Boolean = prefs.getBoolean("mcp_enabled", true)

    /**
     * Set MCP enabled state.
     */
    fun setMCPEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("mcp_enabled", enabled).apply()
    }

    private fun getServerIds(): Set<String> =
        prefs.getStringSet("server_ids", emptySet()) ?: emptySet()
}
