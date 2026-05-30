package com.chotu.mcp

import kotlinx.coroutines.flow.Flow

/**
 * Core interface for MCP (Model Context Protocol) servers.
 * 
 * MCP is a protocol for connecting AI models to external tools and data sources.
 * This interface defines the contract that all MCP server implementations must follow.
 * 
 * The MCP protocol enables:
 * - Tool discovery and listing
 * - Tool execution with typed inputs/outputs
 * - Server lifecycle management (initialize, shutdown)
 * - Connection state management
 */
interface MCPServer {
    /** Unique identifier for this server */
    val name: String
    
    /** Server version following semantic versioning */
    val version: String
    
    /** Human-readable description of server capabilities */
    val description: String
    
    /** Whether this server is currently connected and ready */
    val isConnected: Boolean
    
    /** Flow of server status changes for reactive monitoring */
    val statusChanges: Flow<ServerStatus>

    /**
     * Initialize the MCP server with configuration.
     * 
     * @param config Server configuration including connection details
     * @return Result containing initialization status and server capabilities
     */
    suspend fun initialize(config: MCPConfig): InitializationResult
    
    /**
     * List all tools available from this server.
     * 
     * @return List of tool definitions with schemas
     */
    suspend fun listTools(): List<ToolDefinition>
    
    /**
     * Execute a tool on this server.
     * 
     * @param tool The tool call request
     * @return Result of tool execution
     */
    suspend fun executeTool(tool: ToolCall): ToolResult
    
    /**
     * Gracefully shutdown the server connection.
     * Should be called when server is no longer needed.
     */
    suspend fun shutdown()
}

/**
 * Server connection configuration.
 */
data class MCPConfig(
    /** URL of the MCP server (for HTTP-based servers) */
    val serverUrl: String,
    
    /** Optional API key for authentication */
    val apiKey: String? = null,
    
    /** Connection timeout in milliseconds */
    val timeout: Long = 30_000L,
    
    /** Enable debug logging */
    val debug: Boolean = false,
    
    /** Custom headers for HTTP requests */
    val headers: Map<String, String> = emptyMap()
)

/**
 * Result of server initialization.
 */
sealed class InitializationResult {
    data class Success(
        val serverInfo: ServerInfo,
        val protocolVersion: String,
        val capabilities: ServerCapabilities
    ) : InitializationResult()
    
    data class Error(
        val code: ErrorCode,
        val message: String,
        val details: String? = null
    ) : InitializationResult()
}

/**
 * Server information returned after successful initialization.
 */
data class ServerInfo(
    val name: String,
    val version: String,
    val vendor: String? = null
)

/**
 * Capabilities advertised by the server.
 */
data class ServerCapabilities(
    val supportsResources: Boolean = false,
    val supportsTools: Boolean = true,
    val supportsPrompts: Boolean = false,
    val customCapabilities: Map<String, Any> = emptyMap()
)

/**
 * Error codes for initialization failures.
 */
enum class ErrorCode {
    CONNECTION_FAILED,
    AUTHENTICATION_FAILED,
    TIMEOUT,
    INVALID_CONFIG,
    PROTOCOL_ERROR,
    UNKNOWN
}

/**
 * Tool definition describing a callable function.
 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val inputSchema: Map<String, Any>,
    val outputSchema: Map<String, Any>? = null,
    val metadata: Map<String, Any> = emptyMap()
)

/**
 * Request to execute a tool.
 */
data class ToolCall(
    val toolName: String,
    val arguments: Map<String, Any> = emptyMap(),
    val callId: String? = null
)

/**
 * Result of tool execution.
 */
data class ToolResult(
    val success: Boolean,
    val output: String? = null,
    val error: String? = null,
    val metadata: Map<String, Any> = emptyMap()
)

/**
 * Server connection status.
 */
enum class ServerStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    INITIALIZED,
    ERROR,
    SHUTTING_DOWN
}

/**
 * MCP message types for protocol communication.
 */
sealed class MCPMessage {
    abstract val jsonrpc: String
    
    data class Request(
        override val jsonrpc: String = "2.0",
        val id: String,
        val method: String,
        val params: Map<String, Any>? = null
    ) : MCPMessage()
    
    data class Response(
        override val jsonrpc: String = "2.0",
        val id: String,
        val result: Any? = null,
        val error: ErrorResponse? = null
    ) : MCPMessage()
    
    data class Notification(
        override val jsonrpc: String = "2.0",
        val method: String,
        val params: Map<String, Any>? = null
    ) : MCPMessage()
    
    data class ErrorResponse(
        val code: Int,
        val message: String,
        val data: Any? = null
    )
}

/**
 * MCP response wrapper.
 */
sealed class MCPResponse {
    data class Success(
        val id: String,
        val result: Any?
    ) : MCPResponse()
    
    data class Error(
        val id: String,
        val code: Int,
        val message: String,
        val data: Any? = null
    ) : MCPResponse()
}

/**
 * Connection result for ConnectionManager operations.
 */
sealed class ConnectionResult {
    data class Connected(val server: MCPServer) : ConnectionResult()
    
    data class AlreadyConnected(val server: MCPServer) : ConnectionResult()
    
    data class Failed(
        val errorCode: ErrorCode,
        val message: String,
        val throwable: Throwable? = null
    ) : ConnectionResult()
}
