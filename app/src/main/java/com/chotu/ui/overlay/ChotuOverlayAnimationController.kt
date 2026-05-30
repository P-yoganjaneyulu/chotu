package com.chotu.ui.overlay

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable

/**
 * Handles liquid animation logic for the overlay background.
 * Provides gradient color transitions based on the current mode.
 */
class ChotuOverlayAnimationController(
    private var backgroundDrawable: GradientDrawable? = null
) {
    private var animator: ValueAnimator? = null
    private val argbEvaluator = ArgbEvaluator()
    private var currentMode: Mode = Mode.NORMAL

    enum class Mode { NORMAL, TAKEOVER, CONFIRM }

    /**
     * Sets the background drawable for animation updates.
     */
    fun setBackgroundDrawable(drawable: GradientDrawable?) {
        backgroundDrawable = drawable
    }

    /**
     * Sets the current animation mode.
     */
    fun setMode(mode: Mode) {
        currentMode = mode
    }

    /**
     * Gets the current mode.
     */
    fun getMode(): Mode = currentMode

    /**
     * Starts the liquid animation with infinite looping.
     */
    fun startAnimation() {
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4000
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { animation ->
                val fraction = animation.animatedValue as Float
                updateGradientColors(fraction)
            }
            start()
        }
    }

    /**
     * Stops the animation and clears resources.
     */
    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    /**
     * Pauses the animation to save memory during memory pressure.
     */
    fun pauseAnimation() {
        animator?.pause()
    }

    /**
     * Resumes the animation after memory pressure has eased.
     */
    fun resumeAnimation() {
        animator?.resume()
    }

    /**
     * Updates the gradient colors based on animation fraction and current mode.
     */
    private fun updateGradientColors(fraction: Float) {
        val colors = getModeColors(currentMode)
        val c1 = argbEvaluator.evaluate(fraction, colors[0], colors[1]) as Int
        val c2 = argbEvaluator.evaluate(fraction, colors[1], colors[2]) as Int
        backgroundDrawable?.colors = intArrayOf(c1, c2, colors[2])
    }

    /**
     * Gets the color palette for each mode.
     */
    private fun getModeColors(mode: Mode): IntArray {
        return when (mode) {
            Mode.NORMAL -> intArrayOf(
                android.graphics.Color.parseColor("#667EEA"),
                android.graphics.Color.parseColor("#764BA2"),
                android.graphics.Color.parseColor("#F093FB")
            )
            Mode.TAKEOVER -> intArrayOf(
                android.graphics.Color.parseColor("#F6D365"),
                android.graphics.Color.parseColor("#FDA085"),
                android.graphics.Color.parseColor("#FF9A9E")
            )
            Mode.CONFIRM -> intArrayOf(
                android.graphics.Color.parseColor("#FA709A"),
                android.graphics.Color.parseColor("#FEE140"),
                android.graphics.Color.parseColor("#FA709A")
            )
        }
    }
}
