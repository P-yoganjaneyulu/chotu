package com.chotu.agent.adapter

import com.chotu.agent.model.ToolEntry
import com.chotu.agent.model.ToolParameters
import com.chotu.agent.model.ToolProperty
import com.chotu.mcp.MCPManager
import com.chotu.skill.api.SkillResult
import com.chotu.skill.host.RegisteredSkill
import com.chotu.skill.host.SkillRegistry
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Converts various tool sources (MCP, Skills) to unified ToolEntry format.
 */
@Singleton
class ToolAdapter @Inject constructor(
    private val mcpManager: MCPManager,
    private val skillRegistry: SkillRegistry
) {
    
    /**
     * Get all available tools from MCP servers.
     * Format: mcp_serverName_toolName for unique identification.
     * 
     * Note: We use getAllTools() which includes both connected remote servers
     * and the local server (local_mcp). This ensures tools are available even
     * when no remote servers are connected.
     */
    fun getMcpTools(): List<ToolEntry> {
        // Get ALL tools from MCP (includes local server + connected servers)
        // This ensures we have tools even when no remote servers are connected
        val allTools = mcpManager.getAllTools()
        
        return allTools.map { tool ->
            // Determine server name from metadata or use a default
            val serverName = tool.metadata["serverName"] as? String ?: "local"
            ToolEntry(
                id = "mcp_${serverName}_${tool.name}",
                name = tool.name,
                description = tool.description,
                parameters = parseInputSchema(tool.inputSchema)
            )
        }
    }
    
    /**
     * Get all available skills that can handle intents.
     */
    fun getSkillTools(): List<ToolEntry> {
        return skillRegistry.getAllSkills()
            .filter { it.isEnabled }
            .map { it.toSkillToolEntry() }
    }
    
    /**
     * Get all available tools (MCP + Skills).
     */
    fun getAllTools(): List<ToolEntry> {
        return getMcpTools() + getSkillTools()
    }
    
    private fun parseInputSchema(schema: Map<String, Any>): ToolParameters {
        val properties = schema["properties"] as? Map<*, *>
        val required = schema["required"] as? List<*>
        
        return ToolParameters(
            properties = properties?.mapKeys { (k, _) -> k.toString() }?.mapValues { (key, value) ->
                val prop = value as? Map<*, *> ?: emptyMap<Any, Any>()
                ToolProperty(
                    type = prop["type"] as? String ?: "string",
                    description = prop["description"] as? String ?: "",
                    enum = (prop["enum"] as? List<*>)?.mapNotNull { it?.toString() }
                )
            } ?: emptyMap(),
            required = required?.mapNotNull { it as? String } ?: emptyList()
        )
    }
    
    private fun RegisteredSkill.toSkillToolEntry(): ToolEntry {
        return ToolEntry(
            id = "skill_${manifest.id}",
            name = manifest.name,
            description = manifest.description,
            parameters = ToolParameters(
                properties = mapOf(
                    "query" to ToolProperty(
                        type = "string",
                        description = "User's query or intent"
                    )
                ),
                required = listOf("query")
            )
        )
    }
}
