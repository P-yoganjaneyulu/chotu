package com.chotu.macro.playback

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.macro.domain.model.ActionType
import com.chotu.macro.domain.model.MacroStep
import com.chotu.platform.AccessibilityController
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles gesture execution for macro playback.
 * Wraps accessibility gesture dispatching with retry logic and error handling.
 */
@Singleton
class GestureExecutor @Inject constructor(
    private val accessibilityController: AccessibilityController
) {
    private var accessibilityService: AccessibilityService? = null
    
    companion object {
        private const val TAG = "GestureExecutor"
        
        // Gesture timing constants
        private const val DEFAULT_SWIPE_DURATION_MS = 300
        private const val DEFAULT_LONG_PRESS_DURATION_MS = 1000
        private const val TAP_DURATION_MS = 50
        
        // Retry constants
        private const val MAX_RETRIES = 3
        private const val RETRY_DELAY_MS = 200L
        
        // Timeout for node finding
        private const val NODE_FIND_TIMEOUT_MS = 5000L
    }

    /**
     * Attaches the accessibility service.
     */
    fun attach(service: AccessibilityService) {
        accessibilityService = service
    }

    /**
     * Detaches the accessibility service.
     */
    fun detach() {
        accessibilityService = null
    }

    /**
     * Executes a macro step.
     * @param step The step to execute
     * @param options Playback options
     * @return Result of the execution
     */
    suspend fun executeStep(
        step: MacroStep,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): StepExecutionResult {
        if (accessibilityService == null) {
            return StepExecutionResult.Error(PlaybackError.ServiceNotAvailable)
        }
        
        // Apply speed adjustment to duration
        val adjustedDelay = if (!options.skipWaits) {
            (step.delayBeforeMs / options.speed).toLong()
        } else {
            0L
        }
        
        // Wait before executing (delay between steps)
        if (adjustedDelay > 0) {
            delay(adjustedDelay)
        }
        
        return when (step.actionType) {
            ActionType.TAP -> executeTap(step)
            ActionType.LONG_PRESS -> executeLongPress(step)
            ActionType.SWIPE -> executeSwipe(step, options)
            ActionType.TYPE -> executeType(step)
            ActionType.LAUNCH -> executeLaunch(step)
            ActionType.BACK -> executeBack()
            ActionType.HOME -> executeHome()
            ActionType.SCROLL -> executeScroll(step)
            ActionType.WAIT -> executeWait(step, options)
        }
    }

    /**
     * Executes a tap at the specified coordinates.
     */
    private suspend fun executeTap(step: MacroStep): StepExecutionResult {
        val x = step.x?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Tap step missing coordinates")
        )
        val y = step.y?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Tap step missing coordinates")
        )
        
        // Try node-based click first
        val nodeResult = tryNodeClick(step.targetDescription)
        if (nodeResult is StepExecutionResult.Success) {
            return nodeResult
        }
        
        // Fall back to coordinate-based gesture
        return performTapWithRetry(x, y)
    }

    /**
     * Executes a long press at the specified coordinates.
     */
    private suspend fun executeLongPress(step: MacroStep): StepExecutionResult {
        val x = step.x?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Long press step missing coordinates")
        )
        val y = step.y?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Long press step missing coordinates")
        )
        
        return performLongPressWithRetry(x, y, (step.duration ?: DEFAULT_LONG_PRESS_DURATION_MS).toLong())
    }

    /**
     * Executes a swipe gesture.
     */
    private suspend fun executeSwipe(step: MacroStep, options: PlaybackOptions): StepExecutionResult {
        val x1 = step.x?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Swipe step missing start coordinates")
        )
        val y1 = step.y?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Swipe step missing start coordinates")
        )
        val x2 = step.endX?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Swipe step missing end coordinates")
        )
        val y2 = step.endY?.toFloat() ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Swipe step missing end coordinates")
        )
        
        val duration = ((step.duration ?: DEFAULT_SWIPE_DURATION_MS).toFloat() / options.speed).toInt()
        
        return performSwipeWithRetry(x1, y1, x2, y2, duration)
    }

    /**
     * Executes text input.
     */
    private suspend fun executeType(step: MacroStep): StepExecutionResult {
        val text = step.text ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Type step missing text")
        )
        
        // Find the target node
        val node = findNode(step.targetDescription)
        if (node == null) {
            Log.w(TAG, "Could not find node for type: ${step.targetDescription}")
            // Try to input to focused field
            return if (accessibilityController.inputText(text)) {
                StepExecutionResult.Success
            } else {
                StepExecutionResult.Error(PlaybackError.ElementNotFound)
            }
        }
        
        return try {
            val success = accessibilityController.performType(node, text)
            node.recycle()
            
            if (success) {
                StepExecutionResult.Success
            } else {
                StepExecutionResult.Error(PlaybackError.ElementNotFound)
            }
        } catch (e: Exception) {
            node.recycle()
            StepExecutionResult.Error(PlaybackError.Unexpected(e.message ?: "Type failed"))
        }
    }

    /**
     * Launches an application.
     */
    private suspend fun executeLaunch(step: MacroStep): StepExecutionResult {
        val packageName = step.targetPackage ?: return StepExecutionResult.Error(
            PlaybackError.Unexpected("Launch step missing package name")
        )
        
        return try {
            val context = accessibilityService ?: return StepExecutionResult.Error(
                PlaybackError.ServiceNotAvailable
            )
            
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                StepExecutionResult.Success
            } else {
                StepExecutionResult.Error(PlaybackError.AppNotFound(packageName))
            }
        } catch (e: Exception) {
            StepExecutionResult.Error(PlaybackError.AppNotFound(packageName))
        }
    }

    /**
     * Performs system back action.
     */
    private fun executeBack(): StepExecutionResult {
        return if (accessibilityController.goBack()) {
            StepExecutionResult.Success
        } else {
            StepExecutionResult.Error(PlaybackError.Unexpected("Back action failed"))
        }
    }

    /**
     * Performs system home action.
     */
    private fun executeHome(): StepExecutionResult {
        return if (accessibilityController.goHome()) {
            StepExecutionResult.Success
        } else {
            StepExecutionResult.Error(PlaybackError.Unexpected("Home action failed"))
        }
    }

    /**
     * Executes a scroll action.
     */
    private fun executeScroll(step: MacroStep): StepExecutionResult {
        return if (accessibilityController.performScrollForward(null)) {
            StepExecutionResult.Success
        } else {
            StepExecutionResult.Error(PlaybackError.ElementNotFound)
        }
    }

    /**
     * Executes a wait/delay.
     */
    private suspend fun executeWait(step: MacroStep, options: PlaybackOptions): StepExecutionResult {
        val duration = ((step.duration ?: 0) / options.speed).toLong()
        if (duration > 0 && !options.skipWaits) {
            delay(duration)
        }
        return StepExecutionResult.Success
    }

    // ==========================================================================
    // Gesture Helpers with Retry
    // ==========================================================================

    private suspend fun performTapWithRetry(x: Float, y: Float): StepExecutionResult {
        repeat(MAX_RETRIES) { attempt ->
            try {
                if (accessibilityController.performClick(x, y)) {
                    return StepExecutionResult.Success
                }
            } finally {
                // Release held AccessibilityNodeInfo objects
                accessibilityController.releaseHeldNodes()
            }
            if (attempt < MAX_RETRIES - 1) {
                delay(RETRY_DELAY_MS)
            }
        }
        return StepExecutionResult.Error(PlaybackError.Unexpected("Tap failed after $MAX_RETRIES attempts"))
    }

    private suspend fun performLongPressWithRetry(x: Float, y: Float, duration: Long): StepExecutionResult {
        repeat(MAX_RETRIES) { attempt ->
            try {
                if (accessibilityController.performLongClick(x, y)) {
                    return StepExecutionResult.Success
                }
            } finally {
                // Release held AccessibilityNodeInfo objects
                accessibilityController.releaseHeldNodes()
            }
            if (attempt < MAX_RETRIES - 1) {
                delay(RETRY_DELAY_MS)
            }
        }
        return StepExecutionResult.Error(PlaybackError.Unexpected("Long press failed after $MAX_RETRIES attempts"))
    }

    private suspend fun performSwipeWithRetry(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        duration: Int
    ): StepExecutionResult {
        repeat(MAX_RETRIES) { attempt ->
            try {
                if (accessibilityController.performSwipe(x1, y1, x2, y2, duration)) {
                    return StepExecutionResult.Success
                }
            } finally {
                // Release held AccessibilityNodeInfo objects
                accessibilityController.releaseHeldNodes()
            }
            if (attempt < MAX_RETRIES - 1) {
                delay(RETRY_DELAY_MS)
            }
        }
        return StepExecutionResult.Error(PlaybackError.Unexpected("Swipe failed after $MAX_RETRIES attempts"))
    }

    // ==========================================================================
    // Node Finding Helpers
    // ==========================================================================

    /**
     * Tries to find and click a node by its description.
     */
    private fun tryNodeClick(description: String): StepExecutionResult {
        val node = findNode(description) ?: return StepExecutionResult.NotFound
        
        return try {
            if (accessibilityController.performTap(node)) {
                StepExecutionResult.Success
            } else {
                StepExecutionResult.Error(PlaybackError.ElementNotFound)
            }
        } finally {
            node.recycle()
        }
    }

    /**
     * Finds an accessibility node by description.
     */
    private fun findNode(description: String): AccessibilityNodeInfo? {
        val root = accessibilityController.getCurrentScreen() ?: return null
        
        try {
            // Try finding by text first
            var node = root.findAccessibilityNodeInfosByText(description)
                .firstOrNull()
            
            // Try finding by content description
            if (node == null && description.isNotEmpty()) {
                node = root.findAccessibilityNodeInfosByText(description)
                    .firstOrNull { 
                        it.contentDescription?.toString() == description 
                    }
            }
            
            return node
        } finally {
            root.recycle()
        }
    }

    /**
     * Result of a single step execution.
     */
    sealed class StepExecutionResult {
        data object Success : StepExecutionResult()
        data object NotFound : StepExecutionResult()
        data class Error(val error: PlaybackError) : StepExecutionResult()
    }
}
