package com.chotu.contracts

import android.graphics.Bitmap
import com.chotu.ui.tree.model.ParsedScreen
import com.chotu.ui.tree.model.ParsedUIElement

/**
 * Interface abstractions for cross-module dependencies.
 * Per research §4: Clean separation enables testability and multiple implementations.
 * These contracts define the boundaries between major system components.
 */

// ============================================================================
// EXECUTION CONTRACTS
// ============================================================================

/**
 * Observer for screen state changes.
 * Used by execution layer to track UI updates.
 */
interface ScreenObserver {
    /**
     * Called when screen content changes
     */
    suspend fun onScreenChanged(screen: ParsedScreen)

    /**
     * Called when specific element is detected
     */
    suspend fun onElementDetected(element: ParsedUIElement)

    /**
     * Called when screen capture is available
     */
    suspend fun onScreenCaptured(bitmap: Bitmap)

    /**
     * Check if observer is still active
     */
    fun isActive(): Boolean
}

/**
 * Result of screen observation
 */
sealed class ScreenObservationResult {
    data class Success(
        val screen: ParsedScreen,
        val elements: List<ParsedUIElement>
    ) : ScreenObservationResult()

    data class Partial(
        val message: String,
        val partialScreen: ParsedScreen?
    ) : ScreenObservationResult()

    data class Failure(
        val error: String,
        val recoverable: Boolean = true
    ) : ScreenObservationResult()
}

/**
 * Executor for performing actions on UI elements.
 * Provides abstraction for element interaction.
 */
interface InputExecutor {
    /**
     * Perform click action on element
     */
    suspend fun click(element: ParsedUIElement): ExecutionResult

    /**
     * Perform long click action
     */
    suspend fun longClick(element: ParsedUIElement): ExecutionResult

    /**
     * Perform text input
     */
    suspend fun inputText(element: ParsedUIElement, text: String): ExecutionResult

    /**
     * Perform swipe gesture
     */
    suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int): ExecutionResult

    /**
     * Perform scroll action
     */
    suspend fun scroll(direction: ScrollDirection, amount: Int = 1): ExecutionResult

    /**
     * Press back button
     */
    suspend fun pressBack(): ExecutionResult

    /**
     * Press home button
     */
    suspend fun pressHome(): ExecutionResult

    enum class ScrollDirection { UP, DOWN, LEFT, RIGHT }
}

/**
 * Result of action execution
 */
sealed class ExecutionResult {
    data class Success(
        val action: String,
        val durationMs: Long,
        val screenChanged: Boolean
    ) : ExecutionResult()

    data class PartialSuccess(
        val action: String,
        val message: String,
        val nextSteps: List<String>
    ) : ExecutionResult()

    data class Failure(
        val action: String,
        val error: String,
        val errorCode: ErrorCode,
        val recoverable: Boolean = true
    ) : ExecutionResult()

    enum class ErrorCode {
        ELEMENT_NOT_FOUND,
        ACTION_NOT_SUPPORTED,
        PERMISSION_DENIED,
        TIMEOUT,
        SECURITY_RESTRICTED,
        UNKNOWN
    }

    companion object {
        fun success(action: String, durationMs: Long = 0, screenChanged: Boolean = false): Success =
            Success(action, durationMs, screenChanged)

        fun failure(action: String, error: String, code: ErrorCode): Failure =
            Failure(action, error, code)
    }
}

// ============================================================================
// VLM CLIENT CONTRACT
// ============================================================================

/**
 * Contract for Vision Language Model client.
 * Abstracts VLM provider for testability.
 */
interface VLMClient {
    /**
     * Analyze screen content and return action
     */
    suspend fun analyzeScreen(
        tree: String,
        screenshot: Bitmap?,
        context: ExecutionContext
    ): VLMAnalysisResult

    /**
     * Warm up connections (pre-warming)
     */
    suspend fun warmup()

    /**
     * Check if VLM is available
     */
    suspend fun isAvailable(): Boolean

    /**
     * Get current circuit breaker status
     */
    fun getCircuitStatus(): CircuitStatus
}

/**
 * Context passed to VLM for analysis
 */
data class ExecutionContext(
    val transcript: String,
    val intent: IntentClassification,
    val conversationHistory: List<ConversationTurn>,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Intent classification result
 */
data class IntentClassification(
    val category: IntentCategory,
    val confidence: Float,
    val entities: Map<String, String> = emptyMap()
)

enum class IntentCategory {
    NAVIGATION,
    SYSTEM_CONTROL,
    MEDIA_CONTROL,
    DATA_ENTRY,
    QUERY,
    SOCIAL,
    PRODUCTIVITY,
    UNKNOWN
}

/**
 * Single turn in conversation
 */
data class ConversationTurn(
    val role: String,
    val content: String,
    val timestamp: Long
)

/**
 * Result of VLM analysis
 */
sealed class VLMAnalysisResult {
    data class Success(
        val action: String,
        val spokenResponse: String,
        val displayResponse: String,
        val confidence: Float,
        val requiresConfirmation: Boolean = false
    ) : VLMAnalysisResult()

    data class Offline(
        val message: String,
        val queuedForLater: Boolean = true
    ) : VLMAnalysisResult()

    data class Failure(
        val error: String,
        val recoverable: Boolean = true,
        val fallbackAction: String? = null
    ) : VLMAnalysisResult()
}

/**
 * Circuit breaker status for VLM
 */
data class CircuitStatus(
    val isHealthy: Boolean,
    val currentModel: String?,
    val fallbackAvailable: Boolean,
    val waitTimeMs: Long?
)

// ============================================================================
// PERMISSION MANAGER CONTRACT
// ============================================================================

/**
 * Contract for permission management.
 * Abstracts Android permissions for testability.
 */
interface PermissionManager {
    /**
     * Check if permission is granted
     */
    fun hasPermission(permission: Permission): Boolean

    /**
     * Request permission
     */
    suspend fun requestPermission(permission: Permission): PermissionResult

    /**
     * Check if permission can be requested
     */
    fun canRequestPermission(permission: Permission): Boolean

    /**
     * Open app settings for manual permission grant
     */
    fun openSettings()

    /**
     * Get all required permissions status
     */
    fun getPermissionStatuses(): Map<Permission, PermissionStatus>
}

/**
 * Permission types used by Chotu
 */
enum class Permission {
    ACCESSIBILITY_SERVICE,
    OVERLAY_PERMISSION,
    CAMERA,
    RECORD_AUDIO,
    READ_PHONE_STATE,
    INTERNET,
    NOTIFICATIONS,
    BOOT_COMPLETED
}

/**
 * Permission status
 */
enum class PermissionStatus {
    GRANTED,
    DENIED,
    DENIED_FOREVER,
    NOT_REQUESTED,
    UNKNOWN
}

/**
 * Result of permission request
 */
sealed class PermissionResult {
    data object Granted : PermissionResult()
    data object Denied : PermissionResult()
    data object DeniedForever : PermissionResult()
    data class Error(val message: String) : PermissionResult()
}
