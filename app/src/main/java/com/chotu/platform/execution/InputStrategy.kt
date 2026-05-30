package com.chotu.platform.execution

/**
 * Common interface for all input strategies.
 * Implements the Strategy pattern for different input methods (Shizuku, Accessibility, etc.).
 * 
 * Consolidates duplicate method signatures across input strategy implementations.
 */
interface InputStrategy {
    
    /**
     * Check if this input strategy is available on the current device.
     */
    fun isAvailable(): Boolean
    
    /**
     * Execute tap at coordinates.
     */
    suspend fun executeTap(x: Int, y: Int): ExecutionResult
    
    /**
     * Execute long press at coordinates.
     */
    suspend fun executeLongPress(x: Int, y: Int): ExecutionResult
    
    /**
     * Execute swipe from one point to another.
     */
    suspend fun executeSwipe(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        durationMs: Int = 300
    ): ExecutionResult
    
    /**
     * Execute text input.
     */
    suspend fun executeTextInput(text: String): ExecutionResult
    
    /**
     * Execute key event.
     */
    suspend fun executeKeyEvent(keyCode: Int): ExecutionResult
    
    /**
     * Release resources when strategy is no longer needed.
     */
    fun destroy() {
        // Default no-op implementation
    }
}

/**
 * Extension to check and return PrerequisiteMissing result.
 * Consolidates duplicate permission check pattern across strategies.
 * 
 * Note: Made inline to allow non-local returns in the action lambda.
 */
inline suspend fun InputStrategy.checkPermissionAndExecute(
    crossinline action: suspend () -> ExecutionResult
): ExecutionResult {
    return if (isAvailable()) {
        action()
    } else {
        ExecutionResult.PrerequisiteMissing(
            Prerequisite.SHIZUKU_NOT_RUNNING,
            "Input strategy not available"
        )
    }
}
