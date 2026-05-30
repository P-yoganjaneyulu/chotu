package com.chotu.mcp

import android.content.Context
import android.util.Log
import com.chotu.mcp.tools.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local MCP Server implementation with full on-device Android tools.
 * 
 * This server provides local tools that can be accessed by external MCP clients
 * through JSON-RPC 2.0. It uses Android's accessibility and other
 * local services to provide tools.
 * 
 * Implements the MCP protocol specification:
 * - Tool discovery via list_tools
 * - Tool invocation via tools/call
 * - Tool schema following MCP conventions
 * 
 * Refactored from God Class to delegate tool management to LocalToolRegistry.
 */
@Singleton
class LocalMCPServer @Inject constructor(
    private val context: Context
) : MCPServer {
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    // Tool registry - delegates tool management
    private val toolRegistry = LocalToolRegistry(context)
    
    override val name: String = "chotu-local"
    override val version: String = "1.0.0"
    override val description: String = "Local Android tools via MCP"
    
    @Volatile
    private var _isConnected = false
    override val isConnected: Boolean get() = _isConnected
    
    private val _status = MutableStateFlow(ServerStatus.DISCONNECTED)
    override val statusChanges: Flow<ServerStatus> = _status.asStateFlow()
    
    private var _config: MCPConfig? = null

    init {
        registerLocalTools()
    }

    override suspend fun initialize(config: MCPConfig): InitializationResult {
        _config = config
        _status.value = ServerStatus.CONNECTING
        
        _isConnected = true
        _status.value = ServerStatus.INITIALIZED
        
        return InitializationResult.Success(
            serverInfo = ServerInfo(
                name = name,
                version = version,
                vendor = "Chotu"
            ),
            protocolVersion = "2024-11-05",
            capabilities = ServerCapabilities(
                supportsResources = true,
                supportsTools = true,
                supportsPrompts = true
            )
        )
    }

    override suspend fun listTools(): List<ToolDefinition> {
        return toolRegistry.listTools()
    }

    override suspend fun executeTool(tool: ToolCall): ToolResult {
        val localTool = toolRegistry.getTool(tool.toolName)
            ?: return ToolResult(
                success = false,
                error = "Tool '${tool.toolName}' not found"
            )
        
        return try {
            withContext(Dispatchers.IO) {
                localTool.execute(tool.arguments)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Tool execution failed: ${tool.toolName}", e)
            ToolResult(
                success = false,
                error = e.message ?: "Tool execution failed"
            )
        }
    }

    override suspend fun shutdown() {
        _status.value = ServerStatus.SHUTTING_DOWN
        toolRegistry.clear()
        _isConnected = false
        _status.value = ServerStatus.DISCONNECTED
    }

    /**
     * Register a local tool.
     */
    fun registerTool(tool: LocalTool) {
        toolRegistry.registerTool(tool)
    }

    /**
     * Unregister a local tool.
     */
    fun unregisterTool(toolName: String) {
        toolRegistry.unregisterTool(toolName)
    }

    /**
     * Get the tool registry for direct access.
     */
    fun getToolRegistry(): LocalToolRegistry = toolRegistry

    private fun registerLocalTools() {
        // ===== System Tools =====
        toolRegistry.registerTool(ScreenshotTool(context))
        toolRegistry.registerTool(GetScreenTextTool(context))
        toolRegistry.registerTool(AccessibilityTreeTool(context))
        toolRegistry.registerTool(PerformGestureTool(context))
        toolRegistry.registerTool(OpenAppTool(context))
        toolRegistry.registerTool(GetBatteryLevelTool(context))
        toolRegistry.registerTool(GetDeviceInfoTool(context))
        toolRegistry.registerTool(GetDeviceLocationTool(context))
        toolRegistry.registerTool(SetAlarmTool(context))
        toolRegistry.registerTool(VibrateTool(context))
        
        // ===== Contacts Tools =====
        toolRegistry.registerTool(SearchContactsTool(context))
        toolRegistry.registerTool(GetContactDetailsTool(context))
        toolRegistry.registerTool(GetRecentContactsTool(context))
        toolRegistry.registerTool(DialContactTool(context))
        toolRegistry.registerTool(SendSmsTool(context))
        
        // ===== Calendar Tools =====
        toolRegistry.registerTool(GetCalendarEventsTool(context))
        toolRegistry.registerTool(CreateCalendarEventTool(context))
        toolRegistry.registerTool(SetReminderTool(context))
        
        // ===== Settings Tools =====
        toolRegistry.registerTool(ToggleWifiTool(context))
        toolRegistry.registerTool(ToggleBluetoothTool(context))
        toolRegistry.registerTool(ToggleAirplaneModeTool(context))
        toolRegistry.registerTool(GetWifiNetworksTool(context))
        toolRegistry.registerTool(OpenSettingsTool(context))
        
        // ===== App Management Tools =====
        toolRegistry.registerTool(GetInstalledAppsTool(context))
        toolRegistry.registerTool(GetAppInfoTool(context))
        toolRegistry.registerTool(UninstallAppTool(context))
        
        // ===== Network Tools =====
        toolRegistry.registerTool(GetNetworkInfoTool(context))
        toolRegistry.registerTool(IsConnectedTool(context))
        
        Log.d(TAG, "Registered ${toolRegistry.getToolCount()} local tools")
    }
    
    companion object {
        private const val TAG = "LocalMCPServer"
    }
}

// Add missing BluetoothAdapter import at top if needed
typealias BluetoothAdapter = android.bluetooth.BluetoothAdapter
