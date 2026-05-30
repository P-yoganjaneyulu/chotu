package com.chotu.ui.overlay

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference

/**
 * Controls the overlay view creation, mode changes, and UI updates.
 * Manages the container layout, text views, buttons, and button click listeners.
 * Owns the animation controller since it creates the background drawable.
 */
class ChotuOverlayViewController(
    private val context: android.content.Context,
    private val positionManager: ChotuOverlayPositionManager
) {
    enum class Mode { NORMAL, TAKEOVER, CONFIRM }

    // Animation controller - owned by this class since it creates the background drawable
    private val animationController = ChotuOverlayAnimationController()

    // Weak references to callbacks to avoid memory leaks
    private var stopCallbackRef: WeakReference<(() -> Unit)?>? = null
    private var continueCallbackRef: WeakReference<(() -> Unit)?>? = null
    private var confirmCallbackRef: WeakReference<((Boolean) -> Unit)?>? = null

    // Views
    private var _container: LinearLayout? = null
    val container: LinearLayout? get() = _container

    private var _textView: TextView? = null
    val textView: TextView? get() = _textView

    private var _iconView: TextView? = null
    val iconView: TextView? get() = _iconView

    private var _actionButton: TextView? = null
    val actionButton: TextView? get() = _actionButton

    private var _cancelButton: TextView? = null
    val cancelButton: TextView? get() = _cancelButton

    private var backgroundDrawable: GradientDrawable? = null
    private var currentMode = Mode.NORMAL

    companion object {
        private const val COLOR_ACTION_BUTTON = 0xFF5A67D8.toInt()
        private const val COLOR_CONFIRM_BUTTON = 0xFF48BB78.toInt()
        private const val COLOR_CANCEL_BUTTON = 0xFFE53E3E.toInt()
        private const val COLOR_GRADIENT_START = 0xFF667EEA.toInt()
        private const val COLOR_GRADIENT_END = 0xFF764BA2.toInt()
        private const val COLOR_BORDER = 0x40FFFFFF.toInt()
        
        private const val OVERLAY_CORNER_RADIUS = 60f
        private const val OVERLAY_PADDING_HORIZONTAL = 24
        private const val OVERLAY_PADDING_VERTICAL = 16
        private const val OVERLAY_ELEVATION = 12f
        private const val OVERLAY_TRANSLATION_Z = 12f
    }

    // Vibrator for haptic feedback
    private var vibrator: Vibrator? = null
    private var vibratorManager: VibratorManager? = null

    init {
        initializeVibrator()
    }

    private fun initializeVibrator() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            vibratorManager = context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        } else {
            @Suppress("DEPRECATION")
            vibrator = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    /**
     * Creates the overlay view hierarchy.
     */
    fun createOverlayView(): LinearLayout {
        _container = createContainer()
        _textView = createTextView()
        _iconView = createIconView()
        _actionButton = createActionButton()
        _cancelButton = createCancelButton()

        // Add views in order
        container!!.addView(iconView!!)
        container!!.addView(textView!!)
        container!!.addView(actionButton!!)
        container!!.addView(cancelButton!!)

        // Set up touch listener for dragging
        val params = positionManager.createLayoutParams()
        container!!.setOnTouchListener(positionManager.createDragTouchListener(container!!, params))

        // Wire animation controller to background drawable and start animation
        animationController.setBackgroundDrawable(backgroundDrawable)
        animationController.startAnimation()

        // Apply initial mode
        applyModeChanges(Mode.NORMAL, "Chotu Assistant")

        return container!!
    }

    /**
     * Creates the main container LinearLayout.
     */
    private fun createContainer(): LinearLayout {
        backgroundDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = OVERLAY_CORNER_RADIUS
            colors = intArrayOf(
                COLOR_GRADIENT_START,
                COLOR_GRADIENT_END
            )
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            backgroundDrawable?.alpha = 230
        } else {
            backgroundDrawable?.alpha = 245
        }

        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(OVERLAY_PADDING_HORIZONTAL, OVERLAY_PADDING_VERTICAL, OVERLAY_PADDING_HORIZONTAL, OVERLAY_PADDING_VERTICAL)
            elevation = OVERLAY_ELEVATION
            translationZ = OVERLAY_TRANSLATION_Z
            clipToOutline = true
            background = backgroundDrawable
            contentDescription = "Chotu Assistant overlay"
        }
    }

    /**
     * Creates the icon TextView.
     */
    private fun createIconView(): TextView {
        return TextView(context).apply {
            text = "🎯"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setPadding(12, 12, 12, 12)
            minimumWidth = 48
            minimumHeight = 48
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Status icon"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }

    /**
     * Creates the text TextView.
     */
    private fun createTextView(): TextView {
        return TextView(context).apply {
            text = "Chotu Assistant"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 0, 8, 0)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            contentDescription = "Status text"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }

    /**
     * Creates the action button.
     */
    private fun createActionButton(): TextView {
        return createChotuButton("Stop", COLOR_ACTION_BUTTON).apply {
            contentDescription = "Stop button"
        }
    }

    /**
     * Creates the cancel button.
     */
    private fun createCancelButton(): TextView {
        return createChotuButton("Cancel", COLOR_CANCEL_BUTTON).apply {
            visibility = View.GONE
            contentDescription = "Cancel button"
            val params = layoutParams as? LinearLayout.LayoutParams
            params?.setMargins(12, 0, 0, 0)
        }
    }

    /**
     * Creates a styled button with gradient background.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun createChotuButton(text: String, color: Int): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(20, 14, 20, 14)
            minimumWidth = 80
            minimumHeight = 48
            typeface = Typeface.DEFAULT_BOLD

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 40f
                setColor(color)
                setStroke(3, COLOR_BORDER)
            }

            elevation = 6f
            translationZ = 6f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES

            setOnClickListener {
                performHapticFeedback()
            }
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        animate().scaleX(0.9f).scaleY(0.9f).setDuration(100).start()
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        performClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        true
                    }
                    else -> false
                }
            }
        }
    }

    /**
     * Performs haptic feedback on button press.
     */
    private fun performHapticFeedback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            vibratorManager?.defaultVibrator?.let { vibrator ->
                vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(50)
        }
    }

    /**
     * Updates the text displayed in the overlay.
     */
    fun updateText(text: String) {
        textView?.post { textView?.text = text }
    }

    /**
     * Sets the callback for stop action.
     */
    fun setStopCallback(callback: (() -> Unit)?) {
        stopCallbackRef = WeakReference(callback)
    }

    /**
     * Sets the callback for continue action.
     */
    fun setContinueCallback(callback: (() -> Unit)?) {
        continueCallbackRef = WeakReference(callback)
    }

    /**
     * Sets the callback for confirm action.
     */
    fun setConfirmCallback(callback: ((Boolean) -> Unit)?) {
        confirmCallbackRef = WeakReference(callback)
    }

    /**
     * Gets the current mode.
     */
    fun getCurrentMode(): Mode = currentMode

    /**
     * Sets the overlay mode with animation transition.
     */
    fun setMode(mode: Mode, message: String? = null, onModeChanged: (() -> Unit)? = null) {
        currentMode = mode
        // Update animation controller's mode for color transitions
        animationController.setMode(mode.toAnimationMode())

        container?.post {
            container?.animate()?.alpha(0f)?.setDuration(150)?.withEndAction {
                applyModeChanges(mode, message)
                container?.animate()?.alpha(1f)?.setDuration(150)?.withEndAction {
                    onModeChanged?.invoke()
                }?.start()
            }?.start()
        }
    }

    /**
     * Applies visual changes for the given mode.
     */
    private fun applyModeChanges(mode: Mode, message: String?) {
        when (mode) {
            Mode.NORMAL -> {
                iconView?.text = "🎯"
                textView?.text = message ?: "Chotu Assistant"
                actionButton?.text = "Stop"
                actionButton?.let { updateButtonColor(it, COLOR_ACTION_BUTTON) }
                cancelButton?.visibility = View.GONE
                actionButton?.setOnClickListener { invokeCallback(stopCallbackRef) }
            }
            Mode.TAKEOVER -> {
                iconView?.text = "🖐"
                textView?.text = message ?: "Please complete manually"
                actionButton?.text = "Continue"
                actionButton?.let { updateButtonColor(it, COLOR_CONFIRM_BUTTON) }
                cancelButton?.visibility = View.GONE
                actionButton?.setOnClickListener { invokeCallback(continueCallbackRef) }
            }
            Mode.CONFIRM -> {
                iconView?.text = "⚠️"
                textView?.text = message ?: "Confirm action?"
                actionButton?.text = "Confirm"
                actionButton?.let { updateButtonColor(it, COLOR_CONFIRM_BUTTON) }
                cancelButton?.visibility = View.VISIBLE
                actionButton?.setOnClickListener { invokeCallback(confirmCallbackRef, true) }
                cancelButton?.setOnClickListener { invokeCallback(confirmCallbackRef, false) }
            }
        }

        container?.contentDescription = when (mode) {
            Mode.NORMAL -> "Chotu Assistant running"
            Mode.TAKEOVER -> "Takeover required"
            Mode.CONFIRM -> "Confirmation required"
        }
    }

    /**
     * Updates button background color.
     */
    private fun updateButtonColor(button: TextView, color: Int) {
        (button.background as? GradientDrawable)?.apply {
            setColor(color)
        }
    }

    private fun invokeCallback(callbackRef: WeakReference<(() -> Unit)?>?) {
        callbackRef?.get()?.invoke()
    }

    private fun invokeCallback(callbackRef: WeakReference<((Boolean) -> Unit)?>?, value: Boolean) {
        callbackRef?.get()?.invoke(value)
    }

    /**
     * Converts Mode to AnimationController.Mode.
     */
    private fun Mode.toAnimationMode(): ChotuOverlayAnimationController.Mode {
        return when (this) {
            Mode.NORMAL -> ChotuOverlayAnimationController.Mode.NORMAL
            Mode.TAKEOVER -> ChotuOverlayAnimationController.Mode.TAKEOVER
            Mode.CONFIRM -> ChotuOverlayAnimationController.Mode.CONFIRM
        }
    }

    /**
     * Cleans up resources.
     */
    fun cleanup() {
        animationController.stopAnimation()
        vibratorManager = null
        vibrator = null
        stopCallbackRef = null
        continueCallbackRef = null
        confirmCallbackRef = null
    }

    /**
     * Pauses animations to save memory during memory pressure.
     */
    fun pauseAnimations() {
        animationController.pauseAnimation()
    }

    /**
     * Resumes animations after memory pressure has eased.
     */
    fun resumeAnimations() {
        animationController.resumeAnimation()
    }
}
