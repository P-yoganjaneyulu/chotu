package com.chotu.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Point
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Manages overlay position persistence and touch/drag handling.
 * Handles screen boundary constraints and saves/restores position.
 */
class ChotuOverlayPositionManager(
    private val context: Context,
    private val windowManager: WindowManager
) {
    companion object {
        private const val PREFS_NAME = "chotu_overlay_prefs"
        private const val KEY_POSITION_X = "overlay_x"
        private const val KEY_POSITION_Y = "overlay_y"
        private const val DEFAULT_X = 100
        private const val DEFAULT_Y = 200
        private const val DRAG_THRESHOLD = 10
    }

    private lateinit var prefs: SharedPreferences
    private var screenWidth = 0
    private var screenHeight = 0
    
    // Listener for position changes
    var onPositionChanged: ((x: Int, y: Int) -> Unit)? = null

    init {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        initializeScreenDimensions()
    }

    /**
     * Initializes screen dimensions from the window manager.
     */
    private fun initializeScreenDimensions() {
        val display = windowManager.defaultDisplay
        val size = Point()
        display.getSize(size)
        screenWidth = size.x
        screenHeight = size.y
    }

    /**
     * Creates layout params with saved position.
     */
    fun createLayoutParams(): WindowManager.LayoutParams {
        val savedX = prefs.getInt(KEY_POSITION_X, DEFAULT_X)
        val savedY = prefs.getInt(KEY_POSITION_Y, DEFAULT_Y)

        return WindowManager.LayoutParams().apply {
            type = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            format = android.graphics.PixelFormat.TRANSLUCENT
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.START
            x = savedX.coerceIn(0, screenWidth - 300)
            y = savedY.coerceIn(0, screenHeight - 200)
        }
    }

    /**
     * Creates touch listener for drag functionality.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun createDragTouchListener(
        container: LinearLayout,
        params: WindowManager.LayoutParams
    ): View.OnTouchListener {
        return View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> handleActionDown(event, params)
                MotionEvent.ACTION_MOVE -> handleActionMove(event, params, container)
                MotionEvent.ACTION_UP -> handleActionUp(params, container)
                MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    false
                }
                else -> false
            }
        }
    }

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false

    private fun handleActionDown(event: MotionEvent, params: WindowManager.LayoutParams): Boolean {
        initialX = params.x
        initialY = params.y
        initialTouchX = event.rawX
        initialTouchY = event.rawY
        isDragging = false
        return true
    }

    private fun handleActionMove(
        event: MotionEvent,
        params: WindowManager.LayoutParams,
        container: LinearLayout
    ): Boolean {
        val deltaX = event.rawX - initialTouchX
        val deltaY = event.rawY - initialTouchY

        if (!isDragging && (abs(deltaX) > DRAG_THRESHOLD || abs(deltaY) > DRAG_THRESHOLD)) {
            isDragging = true
        }

        if (isDragging) {
            val newX = (initialX + (event.rawX - initialTouchX).toInt())
                .coerceIn(0, screenWidth - (container.width.takeIf { it > 0 } ?: 300))
            val newY = (initialY + (event.rawY - initialTouchY).toInt())
                .coerceIn(0, screenHeight - (container.height.takeIf { it > 0 } ?: 100))
            
            params.x = newX
            params.y = newY
            windowManager.updateViewLayout(container, params)
        }
        return true
    }

    private fun handleActionUp(params: WindowManager.LayoutParams, container: LinearLayout): Boolean {
        if (isDragging) {
            // Wait for layout pass to complete before saving position
            container.post {
                savePosition(params.x, params.y)
                onPositionChanged?.invoke(params.x, params.y)
            }
        }
        isDragging = false
        return false
    }

    /**
     * Saves position to SharedPreferences.
     */
    fun savePosition(x: Int, y: Int) {
        prefs.edit().apply {
            putInt(KEY_POSITION_X, x)
            putInt(KEY_POSITION_Y, y)
            apply()
        }
    }

    /**
     * Gets the saved X position.
     */
    fun getSavedX(): Int = prefs.getInt(KEY_POSITION_X, DEFAULT_X)

    /**
     * Gets the saved Y position.
     */
    fun getSavedY(): Int = prefs.getInt(KEY_POSITION_Y, DEFAULT_Y)

    /**
     * Updates display metrics when configuration changes (rotation, fold, etc.).
     * Should be called when screen is rotated or display size changes.
     */
    fun updateDisplayMetrics() {
        val display = windowManager.defaultDisplay
        val size = Point()
        display.getSize(size)
        screenWidth = size.x
        screenHeight = size.y
    }
}
