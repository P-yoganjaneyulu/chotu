package com.chotu.agent.index

import com.chotu.agent.adapter.ToolAdapter
import com.chotu.agent.model.ToolEntry
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory tool search index for finding relevant tools by query.
 * Uses simple keyword matching for fast lookups.
 */
@Singleton
class ToolSearchIndex @Inject constructor(
    private val toolAdapter: ToolAdapter
) {
    private var tools: List<ToolEntry> = emptyList()
    private var isIndexed = false
    
    /**
     * Rebuild the tool index.
     */
    fun rebuild() {
        tools = toolAdapter.getAllTools()
        isIndexed = true
    }
    
    /**
     * Search for top N tools matching the query.
     */
    fun search(query: String, limit: Int = 5): List<ToolEntry> {
        if (!isIndexed) rebuild()
        
        val queryLower = query.lowercase()
        val queryWords = queryLower.split("\\s+".toRegex())
        
        // Score each tool by keyword matching
        return tools
            .map { tool -> 
                val score = calculateScore(tool, queryLower, queryWords)
                tool to score
            }
            .filter { (_, score) -> score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(limit)
            .map { (tool, _) -> tool }
    }
    
    private fun calculateScore(tool: ToolEntry, query: String, queryWords: List<String>): Int {
        var score = 0
        
        // Exact name match
        if (tool.name.contains(query, ignoreCase = true)) {
            score += 100
        }
        
        // Name word matches
        val nameWords = tool.name.lowercase().split("_")
        queryWords.forEach { word ->
            if (nameWords.any { it.contains(word) }) {
                score += 20
            }
        }
        
        // Description match
        if (tool.description.contains(query, ignoreCase = true)) {
            score += 50
        }
        
        // Word matches in description
        queryWords.forEach { word ->
            if (tool.description.contains(word, ignoreCase = true)) {
                score += 10
            }
        }
        
        return score
    }
}
