package com.chotu.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages connections to multiple MCP servers.
 * 
 * Provides centralized connection management, message routing, and
 * server health monitoring for the MCP protocol.
 */
@Singleton
class ConnectionManager @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    
    private val _connections = MutableStateFlow<Map<String, MCPServer>>(emptyMap())
    val connections: StateFlow<Map<String, MCPServer>> = _connections.asStateFlow()
    
    private val _connectionStatus = MutableStateFlow<Map<String, ServerStatus>>(emptyMap())
    val connectionStatus: StateFlow<Map<String, ServerStatus>> = _connectionStatus.asStateFlow()

    /**
     * Connect to an MCP server.
     * 
     * @param server The server to connect to
     * @return Result of connection attempt
     */
    suspend fun connect(server: MCPServer): ConnectionResult = mutex.withLock {
        val serverName = server.name
        
        // Check if already connected
        _connections.value[serverName]?.let { existing ->
            if (existing.isConnected) {
                return ConnectionResult.AlreadyConnected(existing)
            }
        }
        
        // Update status to connecting
        _connectionStatus.update { it + (serverName to ServerStatus.CONNECTING) }
        
        return withContext(Dispatchers.IO) {
            try {
                // For HTTP-based servers, test the connection first
                val config = MCPConfig(serverUrl = "")
                
                // Initialize the server
                val initResult = server.initialize(config)
                
                when (initResult) {
                    is InitializationResult.Success -> {
                        // Store the connection
                        _connections.update { it + (serverName to server) }
                        _connectionStatus.update { it + (serverName to ServerStatus.INITIALIZED) }
                        ConnectionResult.Connected(server)
                    }
                    is InitializationResult.Error -> {
                        _connectionStatus.update { it + (serverName to ServerStatus.ERROR) }
                        ConnectionResult.Failed(
                            errorCode = initResult.code,
                            message = initResult.message
                        )
                    }
                }
            } catch (e: Exception) {
                _connectionStatus.update { it + (serverName to ServerStatus.ERROR) }
                ConnectionResult.Failed(
                    errorCode = ErrorCode.CONNECTION_FAILED,
                    message = "Failed to connect: ${e.message}",
                    throwable = e
                )
            }
        }
    }

    /**
     * Disconnect from an MCP server.
     * 
     * @param server The server to disconnect from
     */
    suspend fun disconnect(server: MCPServer) = mutex.withLock {
        val serverName = server.name
        
        if (_connections.value.containsKey(serverName)) {
            _connectionStatus.update { it + (serverName to ServerStatus.SHUTTING_DOWN) }
            
            try {
                server.shutdown()
            } catch (e: Exception) {
                // Log error but continue with cleanup
            }
            
            _connections.update { it - serverName }
            _connectionStatus.update { it + (serverName to ServerStatus.DISCONNECTED) }
        }
    }

    /**
     * Disconnect from a server by name.
     * 
     * @param serverName Name of the server to disconnect
     */
    suspend fun disconnect(serverName: String) {
        _connections.value[serverName]?.let { server ->
            disconnect(server)
        }
    }

    /**
     * Send a message to a connected MCP server.
     * 
     * @param server The target server
     * @param message The message to send
     * @return Response from the server
     */
    suspend fun sendMessage(server: MCPServer, message: MCPMessage): MCPResponse {
        require(server.isConnected) { "Server ${server.name} is not connected" }
        
        return withContext(Dispatchers.IO) {
            try {
                // For HTTP-based servers, send via HTTP
                // This is a simplified implementation
                val requestBody = JSONObject().apply {
                    put("jsonrpc", message.jsonrpc)
                    when (message) {
                        is MCPMessage.Request -> {
                            put("id", message.id)
                            put("method", message.method)
                            message.params?.let { put("params", JSONObject(it)) }
                        }
                        is MCPMessage.Notification -> {
                            put("method", message.method)
                            message.params?.let { put("params", JSONObject(it)) }
                        }
                        is MCPMessage.Response -> {
                            put("id", message.id)
                            message.result?.let { put("result", it) }
                            message.error?.let { put("error", JSONObject(it) ) }
                        }
                    }
                }.toString().toRequestBody("application/json".toMediaType())
                
                // In a real implementation, we would use the server's URL
                // For now, this is a placeholder for the HTTP transport
                val request = Request.Builder()
                    .url("http://localhost") // Placeholder
                    .post(requestBody)
                    .build()
                
                // Mock response for demonstration
                MCPResponse.Success(
                    id = (message as? MCPMessage.Request)?.id ?: "",
                    result = null
                )
            } catch (e: Exception) {
                MCPResponse.Error(
                    id = (message as? MCPMessage.Request)?.id ?: "",
                    code = -32603,
                    message = e.message ?: "Internal error"
                )
            }
        }
    }

    /**
     * Get a list of all connected servers.
     * 
     * @return List of connected MCP servers
     */
    fun getConnectedServers(): List<MCPServer> = _connections.value.values.toList()

    /**
     * Get a connected server by name.
     * 
     * @param name Server name
     * @return The server if connected, null otherwise
     */
    fun getServer(name: String): MCPServer? = _connections.value[name]

    /**
     * Get the status of a specific server.
     * 
     * @param name Server name
     * @return Server status
     */
    fun getServerStatus(name: String): ServerStatus = 
        _connectionStatus.value[name] ?: ServerStatus.DISCONNECTED

    /**
     * Check if a server is connected.
     * 
     * @param name Server name
     * @return True if connected
     */
    fun isConnected(name: String): Boolean = 
        _connections.value[name]?.isConnected == true

    /**
     * Get all server statuses as a flow.
     */
    fun observeStatusChanges(): Flow<Map<String, ServerStatus>> = connectionStatus

    /**
     * Disconnect all servers and cleanup resources.
     */
    suspend fun disconnectAll() {
        mutex.withLock {
            val servers = _connections.value.values.toList()
            _connections.value = emptyMap()
            _connectionStatus.value = emptyMap()
            
            servers.forEach { server ->
                try {
                    server.shutdown()
                } catch (e: Exception) {
                    // Ignore cleanup errors
                }
            }
        }
    }
}
