package com.chotu.platform.execution

/**
 * Defines the execution strategy used by UnifiedExecutionLayer.
 * Controls whether to prefer AccessibilityService or Shizuku shell commands.
 * 
 * Converted from enum to interface for better testability and extensibility.
 * Allows different execution strategies to be injected and swapped at runtime.
 */
interface ExecutionStrategy {
    /** Human-readable name of this strategy */
    val displayName: String
    
    /** Description of when this strategy is optimal */
    val description: String
    
    /**
     * Check if this strategy should be used given current conditions.
     * @param accessibilityAvailable Whether AccessibilityService is available
     * @param lastSuccessRate Success rate of recent executions (0.0 - 1.0)
     * @return true if this strategy should be selected
     */
    fun shouldUse(accessibilityAvailable: Boolean, lastSuccessRate: Float): Boolean
}

/**
 * Shizuku shell commands are primary.
 * Used when AccessibilityService is unavailable or unreliable.
 * Commands: input tap, input swipe, input text, screencap
 */
object ShizukuPrimaryStrategy : ExecutionStrategy {
    override val displayName = "Shizuku Primary"
    override val description = "Uses shell commands when AccessibilityService is unavailable"
    
    override fun shouldUse(accessibilityAvailable: Boolean, lastSuccessRate: Float): Boolean {
        return !accessibilityAvailable || lastSuccessRate < 0.5f
    }
}

/**
 * AccessibilityService actions are primary.
 * Falls back to Shizuku only when AccessibilityService fails.
 * Best for standard apps with good accessibility support.
 */
object AccessibilityFallbackStrategy : ExecutionStrategy {
    override val displayName = "Accessibility Fallback"
    override val description = "Accessibility-based execution with Shizuku fallback"
    
    override fun shouldUse(accessibilityAvailable: Boolean, lastSuccessRate: Float): Boolean {
        return accessibilityAvailable && lastSuccessRate >= 0.7f
    }
}

/**
 * Hybrid approach - tries both in parallel.
 * Returns result from whichever completes first.
 * Highest success rate but more resource intensive.
 */
object HybridStrategy : ExecutionStrategy {
    override val displayName = "Hybrid"
    override val description = "Parallel execution with fastest result selection"
    
    override fun shouldUse(accessibilityAvailable: Boolean, lastSuccessRate: Float): Boolean {
        return accessibilityAvailable && lastSuccessRate < 0.7f
    }
}

/**
 * Factory for creating execution strategy instances.
 */
object ExecutionStrategyFactory {
    /**
     * Get all available strategies.
     */
    fun getAllStrategies(): List<ExecutionStrategy> = listOf(
        ShizukuPrimaryStrategy,
        AccessibilityFallbackStrategy,
        HybridStrategy
    )
    
    /**
     * Get strategy by name.
     */
    fun getStrategy(name: String): ExecutionStrategy = when (name.uppercase()) {
        "SHIZUKU", "SHIZUKU_PRIMARY" -> ShizukuPrimaryStrategy
        "ACCESSIBILITY", "ACCESSIBILITY_FALLBACK" -> AccessibilityFallbackStrategy
        "HYBRID" -> HybridStrategy
        else -> AccessibilityFallbackStrategy
    }
    
    /**
     * Auto-select best strategy based on conditions.
     */
    fun autoSelect(accessibilityAvailable: Boolean, lastSuccessRate: Float): ExecutionStrategy {
        return when {
            !accessibilityAvailable -> ShizukuPrimaryStrategy
            lastSuccessRate >= 0.7f -> AccessibilityFallbackStrategy
            else -> HybridStrategy
        }
    }
}
