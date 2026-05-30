package com.chotu.platform.execution

import android.graphics.Point
import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.platform.AccessibilityServiceWrapper
import com.chotu.platform.execution.shizuku.ShizukuSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Service for executing input actions with priority fallback.
 * 
 * CORRECT Execution Priority:
 * 1. Shizuku Binder IPC IInputManager.injectInputEvent() — hardware level, nothing blocks it
 * 2. Shizuku shell "input tap x y" — fallback for shell-only Shizuku
 * 3. AccessibilityService.performAction() — last resort
 *
 * Why this order:
 * - IInputManager.injectInputEvent() goes below the app's touch pipeline
 * - Works on games, Flutter, React Native, custom input handling
 * - Shell input also works where AccessibilityService fails
 * - AccessibilityService is slowest and most limited
 *
 * Refactored to use strategy classes for each input method,
 * improving maintainability and testability.
 *
 * @param accessibilityService The accessibility service wrapper
 */
class InputExecutionService(
    private val accessibilityService: AccessibilityServiceWrapper
) {
    
    companion object {
        private const val TAG = "InputExecutionService"
        
        // Timing constants
        private const val TAP_DURATION_MS = 100L
        private const val SWIPE_DURATION_MS = 300L
        private const val ACTION_DELAY_MS = 50L
        private const val SCREEN_CHANGE_WAIT_MS = 500L
        
        // Android key codes
        private const val KEYCODE_BACK = 4
        private const val KEYCODE_HOME = 3
        private const val KEYCODE_ENTER = 66
        private const val KEYCODE_TAB = 61
    }
    
    // Strategy implementations
    private val binderStrategy = BinderInputStrategy()
    private val shizukuStrategy = ShizukuInputStrategy()
    private val accessibilityStrategy = AccessibilityInputStrategy(accessibilityService)
    
    private var isDestroyed = false
    
    /**
     * Executes a tap action at the specified coordinates.
     * 
     * Priority: IInputManager (hardware) → Shell → Accessibility
     */
    suspend fun tap(x: Int, y: Int): ExecutionResult {
        if (isDestroyed) {
            return ExecutionResult.PrerequisiteMissing(
                Prerequisite.SHIZUKU_NOT_RUNNING,
                "Service has been destroyed"
            )
        }
        
        val startTime = System.currentTimeMillis()
        
        // Priority 1: Try IInputManager.injectInputEvent() via Shizuku Binder IPC
        val binderResult = binderStrategy.executeTap(x, y)
        if (binderResult != null && binderResult) {
            return ExecutionResult.Success(
                method = ExecutionMethod.SHIZUKU_BINDER,
                executionTimeMs = System.currentTimeMillis() - startTime,
                description = "Tapped at ($x, $y) via IInputManager"
            )
        }
        
        // Priority 2: Try Shizuku shell "input tap x y"
        val shellResult = shizukuStrategy.executeTap(x, y)
        if (shellResult is ExecutionResult.Success) {
            return shellResult
        }
        
        // Priority 3: Fallback to AccessibilityService
        return accessibilityStrategy.executeTap(x, y)
    }
    
    /**
     * Executes a tap action on a semantic element.
     * Uses element bounds to calculate center point.
     */
    suspend fun tapElement(element: SemanticElement): ExecutionResult {
        return tap(element.centerX, element.centerY)
    }
    
    /**
     * Executes a tap action on an AccessibilityNodeInfo.
     */
    suspend fun tapNode(node: AccessibilityNodeInfo): ExecutionResult {
        if (!node.isClickable && !node.isFocusable) {
            return ExecutionResult.Failure(
                attemptedMethods = listOf(ExecutionMethod.SHIZUKU_BINDER),
                errors = listOf("Node is not clickable or focusable"),
                reason = FailureReason.ELEMENT_NOT_INTERACTIVE
            )
        }
        
        val startTime = System.currentTimeMillis()
        
        // Try ACTION_CLICK first
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return ExecutionResult.Success(
                method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                executionTimeMs = System.currentTimeMillis() - startTime,
                description = "Clicked via accessibility"
            )
        }
        
        // Fall back to coordinate tap
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        return tap(bounds.centerX(), bounds.centerY())
    }
    
    /**
     * Executes a long press at the specified coordinates.
     */
    suspend fun longPress(x: Int, y: Int): ExecutionResult {
        val startTime = System.currentTimeMillis()
        
        // Priority 1: Try IInputManager via Shizuku
        val binderResult = binderStrategy.executeLongPress(x, y)
        if (binderResult != null && binderResult) {
            return ExecutionResult.Success(
                method = ExecutionMethod.SHIZUKU_BINDER,
                executionTimeMs = System.currentTimeMillis() - startTime,
                description = "Long pressed at ($x, $y) via IInputManager"
            )
        }
        
        // Priority 2: Try Shizuku shell
        val shellResult = shizukuStrategy.executeLongPress(x, y)
        if (shellResult is ExecutionResult.Success) {
            return shellResult
        }
        
        // Priority 3: Fallback to AccessibilityService
        return accessibilityStrategy.executeTap(x, y)
    }
    
    /**
     * Executes a swipe gesture.
     */
    suspend fun swipe(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        durationMs: Int = SWIPE_DURATION_MS.toInt()
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        
        // Priority 1: Try IInputManager via Shizuku
        val binderResult = binderStrategy.executeSwipe(x1, y1, x2, y2, durationMs)
        if (binderResult != null && binderResult) {
            return ExecutionResult.Success(
                method = ExecutionMethod.SHIZUKU_BINDER,
                executionTimeMs = System.currentTimeMillis() - startTime,
                description = "Swiped from ($x1, $y1) to ($x2, $y2)"
            )
        }
        
        // Priority 2: Try Shizuku shell
        val shellResult = shizukuStrategy.executeSwipe(x1, y1, x2, y2, durationMs)
        if (shellResult is ExecutionResult.Success) {
            return shellResult
        }
        
        // Priority 3: Fallback
        return accessibilityStrategy.executeTap(x1, y1)
    }
    
    /**
     * Scrolls forward (down) in a scrollable container.
     */
    suspend fun scrollForward(node: AccessibilityNodeInfo? = null): ExecutionResult {
        val startTime = System.currentTimeMillis()
        
        val targetNode = node ?: accessibilityService.rootInActiveWindow ?: run {
            return ExecutionResult.Failure(
                attemptedMethods = listOf(ExecutionMethod.SHIZUKU_BINDER),
                errors = listOf("No root window available"),
                reason = FailureReason.SERVICE_UNAVAILABLE
            )
        }
        
        return try {
            val result = targetNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            if (result) {
                ExecutionResult.Success(
                    method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                    executionTimeMs = System.currentTimeMillis() - startTime,
                    description = "Scrolled forward"
                )
            } else {
                // Fallback: swipe down
                val screenHeight = accessibilityService.display?.let { 
                    val size = Point()
                    it.getRealSize(size)
                    size.y
                } ?: 1920
                
                swipe(540, screenHeight / 3, 540, screenHeight * 2 / 3, 300)
            }
        } finally {
            if (node == null) {
                targetNode.recycle()
            }
        }
    }
    
    /**
     * Scrolls backward (up) in a scrollable container.
     */
    suspend fun scrollBackward(node: AccessibilityNodeInfo? = null): ExecutionResult {
        val startTime = System.currentTimeMillis()
        
        val targetNode = node ?: accessibilityService.rootInActiveWindow ?: run {
            return ExecutionResult.Failure(
                attemptedMethods = listOf(ExecutionMethod.SHIZUKU_BINDER),
                errors = listOf("No root window available"),
                reason = FailureReason.SERVICE_UNAVAILABLE
            )
        }
        
        return try {
            val result = targetNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            if (result) {
                ExecutionResult.Success(
                    method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                    executionTimeMs = System.currentTimeMillis() - startTime,
                    description = "Scrolled backward"
                )
            } else {
                // Fallback: swipe up
                val screenHeight = accessibilityService.display?.let { 
                    val size = Point()
                    it.getRealSize(size)
                    size.y
                } ?: 1920
                
                swipe(540, screenHeight * 2 / 3, 540, screenHeight / 3, 300)
            }
        } finally {
            if (node == null) {
                targetNode.recycle()
            }
        }
    }
    
    /**
     * Destroys the service, releasing resources.
     */
    fun destroy() {
        isDestroyed = true
        shizukuStrategy.destroy()
    }
}

/**
 * Global actions that can be performed via AccessibilityService or shell.
 */
enum class GlobalAction {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    POWER_DIALOG,
    LOCK_SCREEN,
    SCREENSHOT
}
