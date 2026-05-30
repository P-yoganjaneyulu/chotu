package com.chotu.mcp.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotu.mcp.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for MCP Server management.
 */
@HiltViewModel
class MCPViewModel @Inject constructor(
    private val mcpManager: MCPManager,
    private val toolRegistry: ToolRegistry
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(MCPUiState())
    val uiState: StateFlow<MCPUiState> = _uiState.asStateFlow()
    
    init {
        viewModelScope.launch {
            mcpManager.initialize()
            refreshState()
        }
        
        // Observe tool changes
        viewModelScope.launch {
            toolRegistry.observeAllTools().collect { tools ->
                _uiState.update { it.copy(tools = tools) }
            }
        }
        
        // Observe connection status
        viewModelScope.launch {
            mcpManager.observeConnectionStatus().collect { status ->
                _uiState.update { it.copy(connectionStatus = status) }
            }
        }
    }
    
    /**
     * Connect to a new MCP server.
     */
    fun connectServer(name: String, url: String, apiKey: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isConnecting = true) }
            
            val result = mcpManager.connectServer(name, url, apiKey)
            
            when (result) {
                is ConnectionResult.Connected -> {
                    _uiState.update { 
                        it.copy(
                            isConnecting = false,
                            lastError = null
                        )
                    }
                }
                is ConnectionResult.AlreadyConnected -> {
                    _uiState.update { it.copy(isConnecting = false) }
                }
                is ConnectionResult.Failed -> {
                    _uiState.update { 
                        it.copy(
                            isConnecting = false,
                            lastError = result.message
                        )
                    }
                }
            }
            
            refreshState()
        }
    }
    
    /**
     * Disconnect from a server.
     */
    fun disconnectServer(serverName: String) {
        viewModelScope.launch {
            mcpManager.disconnectServer(serverName)
            refreshState()
        }
    }
    
    /**
     * Execute a tool.
     */
    suspend fun executeTool(serverName: String, toolName: String, input: Map<String, Any>): ToolResult {
        return mcpManager.executeTool(serverName, toolName, input)
    }
    
    /**
     * Search for tools.
     */
    fun searchTools(query: String): List<ToolDefinition> {
        return mcpManager.searchTools(query)
    }
    
    /**
     * Refresh all tool listings.
     */
    fun refreshTools() {
        viewModelScope.launch {
            mcpManager.refreshAllTools()
            refreshState()
        }
    }
    
    /**
     * Clear the last error.
     */
    fun clearError() {
        _uiState.update { it.copy(lastError = null) }
    }
    
    private fun refreshState() {
        _uiState.update {
            it.copy(
                connectedServers = mcpManager.getConnectedServers(),
                serversWithTools = mcpManager.getToolCountByServer()
            )
        }
    }
    
    override fun onCleared() {
        super.onCleared()
        viewModelScope.launch {
            mcpManager.shutdown()
        }
    }
}

/**
 * UI State for MCP management screen.
 */
data class MCPUiState(
    val connectedServers: List<MCPServer> = emptyList(),
    val serversWithTools: Map<String, Int> = emptyMap(),
    val tools: List<ToolDefinition> = emptyList(),
    val connectionStatus: Map<String, ServerStatus> = emptyMap(),
    val isConnecting: Boolean = false,
    val lastError: String? = null
)
