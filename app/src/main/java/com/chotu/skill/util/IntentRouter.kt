package com.chotu.skill.util

/**
 * Intent routing utilities for skill system.
 */
object IntentRouter {
    
    /**
     * Calculate confidence score for skill handling an intent.
     */
    fun calculateConfidence(keywords: List<String>, input: String): Float {
        val lowerInput = input.lowercase()
        var matches = 0
        
        for (keyword in keywords) {
            if (lowerInput.contains(keyword.lowercase())) {
                matches++
            }
        }
        
        if (matches == 0) return 0f
        
        // Higher confidence for more keyword matches
        val baseConfidence = 0.5f + (0.1f * matches.coerceAtMost(4))
        return baseConfidence.coerceAtMost(0.95f)
    }
    
    /**
     * Check if input matches any keyword pattern.
     */
    fun matchesKeyword(input: String, keywords: List<String>): Boolean {
        val lowerInput = input.lowercase()
        return keywords.any { lowerInput.contains(it.lowercase()) }
    }
    
    /**
     * Extract entities from natural language input.
     */
    fun extractEntities(input: String): Map<String, String> {
        val entities = mutableMapOf<String, String>()
        
        // Extract numbers
        val numbers = Regex("\\d+").findAll(input)
        if (numbers.count() > 0) {
            entities["numbers"] = numbers.joinToString(",") { it.value }
        }
        
        // Extract time patterns
        val timePattern = Regex("\\d{1,2}:?\\d{0,2}\\s*(am|pm)?", RegexOption.IGNORE_CASE)
        val times = timePattern.findAll(input)
        if (times.count() > 0) {
            entities["times"] = times.joinToString(",") { it.value }
        }
        
        // Extract locations (simple word-based)
        val locationPattern = Regex("(?:in|at|for)\\s+([A-Za-z]+)", RegexOption.IGNORE_CASE)
        val locationMatch = locationPattern.find(input)
        if (locationMatch != null) {
            entities["location"] = locationMatch.groupValues[1]
        }
        
        return entities
    }
    
    /**
     * Normalize input for matching.
     */
    fun normalize(input: String): String {
        return input
            .lowercase()
            .trim()
            .replace(Regex("\\s+"), " ")
            .replace(Regex("[^a-z0-9\\s]"), "")
    }
}
