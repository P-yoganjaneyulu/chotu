package com.chotu.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * HTTP-based MCP Server implementation.
 * 
 * Connects to MCP servers over HTTP using JSON-RPC 2.0 protocol.
 */
@Singleton
class HttpMCPServer @Inject constructor(
    private val okHttpClient: OkHttpClient,
    override val name: String = "",
    override val description: String = ""
) : MCPServer {
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    override val version: String = "1.0"
    
    private var _config: MCPConfig? = null
    private val _status = MutableStateFlow(ServerStatus.DISCONNECTED)
    override val statusChanges: Flow<ServerStatus> = _status.asStateFlow()
    
    @Volatile
    private var _isConnected = false
    override val isConnected: Boolean get() = _isConnected
    
    private var serverInfo: ServerInfo? = null
    private var capabilities: ServerCapabilities? = null

    // Tools cache
    private val _toolsCache = MutableStateFlow<List<ToolDefinition>>(emptyList())

    constructor(
        name: String,
        description: String,
        okHttpClient: OkHttpClient
    ) : this(okHttpClient, name, description) { }

    override suspend fun initialize(config: MCPConfig): InitializationResult = withContext(Dispatchers.IO) {
        _config = config
        _status.value = ServerStatus.CONNECTING
        
        return@withContext try {
            // Send initialize request
            val request = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", UUID.randomUUID().toString())
                put("method", "initialize")
                put("params", JSONObject().apply {
                    put("protocolVersion", "2024-11-05")
                    put("capabilities", JSONObject().apply {
                        put("roots", JSONObject().apply {
                            put("listChanged", true)
                        })
                        put("sampling", JSONObject())
                    })
                    put("clientInfo", JSONObject().apply {
                        put("name", "chotu-mcp-client")
                        put("version", "1.0.0")
                    })
                })
            }
            
            val response = sendJsonRpcRequest(request)
            
            if (response.has("error")) {
                val error = response.getJSONObject("error")
                _status.value = ServerStatus.ERROR
                return@withContext InitializationResult.Error(
                    code = ErrorCode.PROTOCOL_ERROR,
                    message = error.optString("message", "Unknown error"),
                    details = error.optString("data")
                )
            }
            
            val result = response.optJSONObject("result")
            if (result == null) {
                _status.value = ServerStatus.ERROR
                return@withContext InitializationResult.Error(
                    code = ErrorCode.PROTOCOL_ERROR,
                    message = "No result in initialize response"
                )
            }
            
            // Parse server info
            val server = result.optJSONObject("serverInfo")
            this@HttpMCPServer.serverInfo = ServerInfo(
                name = server?.optString("name", name) ?: name,
                version = server?.optString("version", "1.0") ?: "1.0",
                vendor = server?.optString("vendor")
            )
            
            // Parse capabilities
            val caps = result.optJSONObject("capabilities")
            this@HttpMCPServer.capabilities = ServerCapabilities(
                supportsResources = caps?.optBoolean("resources") == true,
                supportsTools = caps?.optJSONObject("tools") != null,
                supportsPrompts = caps?.optJSONObject("prompts") != null
            )
            
            _isConnected = true
            _status.value = ServerStatus.INITIALIZED
            
            InitializationResult.Success(
                serverInfo = this@HttpMCPServer.serverInfo!!,
                protocolVersion = result.optString("protocolVersion", "2024-11-05"),
                capabilities = this@HttpMCPServer.capabilities!!
            )
            
        } catch (e: Exception) {
            _status.value = ServerStatus.ERROR
            InitializationResult.Error(
                code = ErrorCode.CONNECTION_FAILED,
                message = "Failed to connect: ${e.message}",
                details = e.stackTraceToString()
            )
        }
    }

    override suspend fun listTools(): List<ToolDefinition> = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext emptyList()
        }
        
        return@withContext try {
            // Send tools/list request
            val request = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", UUID.randomUUID().toString())
                put("method", "tools/list")
                put("params", JSONObject())
            }
            
            val response = sendJsonRpcRequest(request)
            
            if (response.has("error")) {
                return@withContext emptyList()
            }
            
            val result = response.optJSONObject("result")
            val toolsArray = result?.optJSONArray("tools") ?: JSONArray()
            
            val tools = mutableListOf<ToolDefinition>()
            for (i in 0 until toolsArray.length()) {
                val toolJson = toolsArray.getJSONObject(i)
                tools.add(parseToolDefinition(toolJson))
            }
            
            _toolsCache.value = tools
            tools
            
        } catch (e: Exception) {
            _toolsCache.value
        }
    }

    override suspend fun executeTool(tool: ToolCall): ToolResult = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext ToolResult(
                success = false,
                error = "Server not connected"
            )
        }
        
        return@withContext try {
            val request = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", tool.callId ?: UUID.randomUUID().toString())
                put("method", "tools/call")
                put("params", JSONObject().apply {
                    put("name", tool.toolName)
                    put("arguments", JSONObject(tool.arguments))
                })
            }
            
            val response = sendJsonRpcRequest(request)
            
            if (response.has("error")) {
                val error = response.getJSONObject("error")
                return@withContext ToolResult(
                    success = false,
                    error = error.optString("message", "Unknown error")
                )
            }
            
            val result = response.optJSONObject("result")
            val content = result?.optJSONArray("content")
            
            // Parse content from MCP response
            if (content != null && content.length() > 0) {
                val firstContent = content.getJSONObject(0)
                val type = firstContent.optString("type")
                
                when (type) {
                    "text" -> ToolResult(
                        success = true,
                        output = firstContent.optString("text")
                    )
                    else -> ToolResult(
                        success = true,
                        output = firstContent.toString()
                    )
                }
            } else {
                ToolResult(
                    success = true,
                    output = "{}"
                )
            }
            
        } catch (e: Exception) {
            ToolResult(
                success = false,
                error = "Tool execution failed: ${e.message}"
            )
        }
    }

    override suspend fun shutdown() = withContext(Dispatchers.IO) {
        _status.value = ServerStatus.SHUTTING_DOWN
        
        try {
            // Send shutdown notification
            val request = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", "shutdown")
            }
            
            // Fire and forget shutdown
            sendJsonRpcRequest(request)
        } catch (e: Exception) {
            // Ignore errors during shutdown
        }
        
        _isConnected = false
        _status.value = ServerStatus.DISCONNECTED
    }

    private suspend fun sendJsonRpcRequest(request: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val config = _config
            ?: throw IllegalStateException("Server not initialized")
        
        val httpRequest = Request.Builder()
            .url(config.serverUrl)
            .post(request.toString().toRequestBody("application/json".toMediaType()))
            .apply {
                config.apiKey?.let { apiKey ->
                    addHeader("Authorization", "Bearer $apiKey")
                }
                config.headers.forEach { (key, value) ->
                    addHeader(key, value)
                }
            }
            .build()
        
        okHttpClient.newCall(httpRequest).execute().use { response ->
            val body = response.body?.string()
            if (body.isNullOrEmpty()) {
                return@withContext JSONObject()
            }
            JSONObject(body)
        }
    }

    private fun parseToolDefinition(json: JSONObject): ToolDefinition {
        val inputSchema = json.optJSONObject("inputSchema")
            ?: json.optJSONObject("parameters")
            ?: JSONObject()
        
        val outputSchema = json.optJSONObject("outputSchema")
        
        return ToolDefinition(
            name = json.optString("name"),
            description = json.optString("description", ""),
            inputSchema = jsonToMap(inputSchema),
            outputSchema = outputSchema?.let { jsonToMap(it) }
        )
    }

    private fun jsonToMap(json: JSONObject): Map<String, Any> {
        val map = mutableMapOf<String, Any>()
        json.keys().forEach { key ->
            map[key] = json.get(key)
        }
        return map
    }
}

/**
 * Factory for creating HTTP MCP servers.
 */
object HttpMCPServerFactory {
    fun create(
        name: String,
        description: String,
        serverUrl: String,
        apiKey: String? = null,
        okHttpClient: OkHttpClient
    ): HttpMCPServer {
        return HttpMCPServer(name, description, okHttpClient).apply {
            // Configuration will be set during initialize
        }
    }
}
