package com.chotu.platform

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles gesture execution with retry logic and coordinate validation.
 * Provides tap, long-click, and swipe gesture capabilities.
 */
@Singleton
class AccessibilityGestureController @Inject constructor() {
    companion object {
        private const val TAG = "GestureController"
        private const val MAX_RETRIES = 3
        private const val RETRY_DELAY_MS = 100L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var accessibilityService: AccessibilityServiceWrapper? = null

    /**
     * Attaches the service wrapper to enable gesture execution.
     */
    fun attach(serviceWrapper: AccessibilityServiceWrapper) {
        this.accessibilityService = serviceWrapper
    }

    /**
     * Detaches the service wrapper.
     */
    fun detach() {
        accessibilityService = null
    }

    /**
     * Checks if the service is attached.
     */
    fun isAttached(): Boolean = accessibilityService != null

    /**
     * Validates that coordinates are within display bounds.
     */
    fun isValidCoordinates(x: Float, y: Float, displaySize: Pair<Int, Int>?): Boolean {
        if (x < 0 || y < 0) {
            Log.w(TAG, "Invalid coordinates: negative values ($x, $y)")
            return false
        }
        val (width, height) = displaySize ?: return true // Allow if we can't get display size
        if (x > width || y > height) {
            Log.w(TAG, "Invalid coordinates: ($x, $y) exceeds display bounds ($width x $height)")
            return false
        }
        return true
    }

    /**
     * Validates coordinates for swipe gestures (start and end points).
     */
    fun isValidSwipeCoordinates(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        displaySize: Pair<Int, Int>?
    ): Boolean {
        return isValidCoordinates(x1, y1, displaySize) && isValidCoordinates(x2, y2, displaySize)
    }

    /**
     * Executes an action with retry logic on failure.
     */
    suspend fun <T> executeWithRetry(action: () -> T): T? {
        var lastException: Exception? = null
        repeat(MAX_RETRIES) { attempt ->
            try {
                return action()
            } catch (e: Exception) {
                lastException = e
                Log.w(TAG, "Action failed (attempt ${attempt + 1}/$MAX_RETRIES): ${e.message}")
                if (attempt < MAX_RETRIES - 1) {
                    delay(RETRY_DELAY_MS * (attempt + 1))
                }
            }
        }
        Log.w(TAG, "Action failed after $MAX_RETRIES attempts", lastException)
        return null
    }

    /**
     * Performs a tap gesture at the specified coordinates.
     * @param x X coordinate
     * @param y Y coordinate
     * @param callback Optional callback with result
     * @return true if gesture was dispatched successfully
     */
    fun performClick(x: Float, y: Float, callback: ((Boolean) -> Unit)? = null): Boolean {
        if (!isAttached()) {
            Log.w(TAG, "performClick failed: service not attached")
            callback?.invoke(false)
            return false
        }

        val displaySize = getDisplaySize()
        if (!isValidCoordinates(x, y, displaySize)) {
            Log.w(TAG, "performClick failed: invalid coordinates ($x, $y)")
            callback?.invoke(false)
            return false
        }

        scope.launch {
            executeWithRetry {
                try {
                    val result = dispatchTapGesture(x, y, 100)
                    callback?.invoke(result)
                    result
                } catch (e: Exception) {
                    Log.w(TAG, "performClick failed: ${e.message}", e)
                    callback?.invoke(false)
                    throw e
                }
            }
        }
        return true
    }

    /**
     * Performs a long-press gesture at the specified coordinates.
     * @param x X coordinate
     * @param y Y coordinate
     * @param callback Optional callback with result
     * @return true if gesture was dispatched successfully
     */
    fun performLongClick(x: Float, y: Float, callback: ((Boolean) -> Unit)? = null): Boolean {
        if (!isAttached()) {
            Log.w(TAG, "performLongClick failed: service not attached")
            callback?.invoke(false)
            return false
        }

        val displaySize = getDisplaySize()
        if (!isValidCoordinates(x, y, displaySize)) {
            Log.w(TAG, "performLongClick failed: invalid coordinates ($x, $y)")
            callback?.invoke(false)
            return false
        }

        scope.launch {
            executeWithRetry {
                try {
                    val result = dispatchTapGesture(x, y, 500)
                    callback?.invoke(result)
                    result
                } catch (e: Exception) {
                    Log.w(TAG, "performLongClick failed: ${e.message}", e)
                    callback?.invoke(false)
                    throw e
                }
            }
        }
        return true
    }

    /**
     * Performs a swipe gesture between two points.
     * @param x1 Start X coordinate
     * @param y1 Start Y coordinate
     * @param x2 End X coordinate
     * @param y2 End Y coordinate
     * @param durationMs Duration of the swipe in milliseconds
     * @param callback Optional callback with result
     * @return true if gesture was dispatched successfully
     */
    fun performSwipe(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        durationMs: Int,
        callback: ((Boolean) -> Unit)? = null
    ): Boolean {
        if (!isAttached()) {
            Log.w(TAG, "performSwipe failed: service not attached")
            callback?.invoke(false)
            return false
        }

        val displaySize = getDisplaySize()
        if (!isValidSwipeCoordinates(x1, y1, x2, y2, displaySize)) {
            Log.w(TAG, "performSwipe failed: invalid coordinates ($x1, $y1) to ($x2, $y2)")
            callback?.invoke(false)
            return false
        }

        scope.launch {
            executeWithRetry {
                try {
                    val path = android.graphics.Path()
                    path.moveTo(x1, y1)
                    path.lineTo(x2, y2)

                    val strokeDesc = android.accessibilityservice.GestureDescription.StrokeDescription(
                        path, 0, durationMs.toLong()
                    )
                    val builder = android.accessibilityservice.GestureDescription.Builder()
                    builder.addStroke(strokeDesc)

                    val result = accessibilityService?.dispatchGesture(builder.build()) ?: false
                    callback?.invoke(result)
                    result
                } catch (e: Exception) {
                    Log.w(TAG, "performSwipe failed: ${e.message}", e)
                    callback?.invoke(false)
                    throw e
                }
            }
        }
        return true
    }

    /**
     * Creates and dispatches a tap gesture with the specified duration.
     */
    private fun dispatchTapGesture(x: Float, y: Float, durationMs: Long): Boolean {
        val path = android.graphics.Path()
        path.moveTo(x, y)
        path.lineTo(x + 1, y + 1) // Small movement to ensure valid path

        val strokeDesc = android.accessibilityservice.GestureDescription.StrokeDescription(
            path, 0, durationMs
        )
        val builder = android.accessibilityservice.GestureDescription.Builder()
        builder.addStroke(strokeDesc)

        return accessibilityService?.dispatchGesture(builder.build()) ?: false
    }

    /**
     * Gets the display size for coordinate validation.
     */
    private fun getDisplaySize(): Pair<Int, Int>? {
        val service = accessibilityService ?: return null
        val display = service.display ?: return null
        val size = android.graphics.Point()
        display.getRealSize(size)
        return Pair(size.x, size.y)
    }
}
