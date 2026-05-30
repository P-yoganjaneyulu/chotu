package com.chotu.platform.execution

/**
 * Result of an action execution attempt.
 * Uses sealed class pattern for exhaustive when expressions.
 */
sealed class ExecutionResult {
    /**
     * Action executed successfully.
     *
     * @property method How the action was executed
     * @property executionTimeMs Time taken to execute
     * @property description Human-readable description
     */
    data class Success(
        val method: ExecutionMethod,
        val executionTimeMs: Long,
        val description: String = "Action completed successfully"
    ) : ExecutionResult()

    /**
     * Action failed and fallback was attempted.
     *
     * @property primaryMethod The method that was tried first
     * @property fallbackMethod The fallback method that was used
     * @property primaryError Error from the primary method
     * @property success Whether the fallback succeeded
     * @property fallbackResult Result from fallback (if any)
     */
    data class Fallback(
        val primaryMethod: ExecutionMethod,
        val fallbackMethod: ExecutionMethod,
        val primaryError: String,
        val success: Boolean = false,
        val fallbackResult: String? = null
    ) : ExecutionResult()

    /**
     * Action failed completely (all methods exhausted).
     *
     * @property attemptedMethods All methods that were tried
     * @property errors Errors from each method
     * @property reason High-level reason for failure
     */
    data class Failure(
        val attemptedMethods: List<ExecutionMethod>,
        val errors: List<String>,
        val reason: FailureReason
    ) : ExecutionResult()

    /**
     * Execution was blocked by safety guard.
     *
     * @property gate Which safety gate blocked execution
     * @property reason Why it was blocked
     */
    data class Blocked(
        val gate: SafetyGate,
        val reason: String
    ) : ExecutionResult()

    /**
     * Execution was not possible due to prerequisites not met.
     *
     * @property missingPrerequisite What is missing
     * @property suggestion What to do to fix
     */
    data class PrerequisiteMissing(
        val missingPrerequisite: Prerequisite,
        val suggestion: String
    ) : ExecutionResult()

    /**
     * Returns whether execution was successful.
     */
    val isSuccess: Boolean get() = this is Success || (this is Fallback && success)

    /**
     * Returns whether execution failed.
     */
    val isFailure: Boolean get() = this is Failure

    /**
     * Returns whether execution was blocked.
     */
    val isBlocked: Boolean get() = this is Blocked

    /**
     * Returns the primary method used (if any).
     */
    val primaryMethodUsed: ExecutionMethod?
        get() = when (this) {
            is Success -> method
            is Fallback -> fallbackMethod
            is Failure -> attemptedMethods.lastOrNull()
            else -> null
        }
}

/**
 * High-level reasons for execution failure.
 */
enum class FailureReason(val description: String) {
    ELEMENT_NOT_FOUND("Target element not found on screen"),
    ELEMENT_NOT_INTERACTIVE("Element exists but is not interactive"),
    ACTION_NOT_SUPPORTED("Element does not support this action type"),
    SCREEN_CHANGED("Screen state changed during execution"),
    SERVICE_UNAVAILABLE("Required service is not available"),
    TIMEOUT("Action timed out"),
    PERMISSION_DENIED("Permission denied for this operation"),
    INVALID_COORDINATES("Target coordinates are invalid or out of bounds"),
    APP_CRASHED("Target application crashed"),
    UNKNOWN("Unknown error occurred")
}

/**
 * Safety gates that can block execution.
 */
enum class SafetyGate {
    HEALTH,      // Phone resources critical
    SAFETY,      // Sensitive screen/app detected
    INTENT,      // Intent step limit exceeded
    USER_CONFIRMATION, // User confirmation required
    AUTONOMOUS   // Autonomous mode not allowed
}

/**
 * Prerequisites for execution.
 */
enum class Prerequisite(val description: String) {
    SHIZUKU_NOT_RUNNING("Shizuku is not running"),
    ACCESSIBILITY_NOT_ENABLED("Accessibility service is not enabled"),
    PERMISSION_NOT_GRANTED("Required permission not granted"),
    NO_FOREGROUND_APP("No foreground application detected"),
    ROOT_NOT_AVAILABLE("Root access not available (optional)")
}

/**
 * Extension to convert ExecutionResult to user-friendly message.
 */
fun ExecutionResult.toUserMessage(): String = when (this) {
    is ExecutionResult.Success ->
        "Done: ${description} (via ${method.name.lowercase().replace('_', ' ')})"
    
    is ExecutionResult.Fallback ->
        if (success) 
            "Completed via fallback: ${fallbackMethod.name.lowercase().replace('_', ' ')}"
        else
            "Failed: Tried ${primaryMethod.name.lowercase()} then ${fallbackMethod.name.lowercase()}, both failed"
    
    is ExecutionResult.Failure ->
        "Failed: ${reason.description}"
    
    is ExecutionResult.Blocked ->
        "Blocked: $reason"
    
    is ExecutionResult.PrerequisiteMissing ->
        "Cannot execute: ${missingPrerequisite.name.lowercase().replace('_', ' ')}. $suggestion"
}
