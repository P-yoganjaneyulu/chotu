package com.chotu.ui.tree.model

/**
 * Represents the normalized bounds of a UI element on the screen.
 * All values are normalized to 0.0-1.0 range representing percentage of screen dimensions.
 */
data class NormalizedBounds(
    val left: Float,   // 0.0-1.0 percentage of screen width
    val top: Float,    // 0.0-1.0 percentage of screen height
    val right: Float,  // 0.0-1.0 percentage of screen width
    val bottom: Float  // 0.0-1.0 percentage of screen height
) {
    /** Center X coordinate as normalized value (0.0-1.0) */
    val centerX: Float get() = (left + right) / 2f

    /** Center Y coordinate as normalized value (0.0-1.0) */
    val centerY: Float get() = (top + bottom) / 2f

    /** Width as normalized value (0.0-1.0) */
    val width: Float get() = right - left

    /** Height as normalized value (0.0-1.0) */
    val height: Float get() = bottom - top

    /** Area as normalized value */
    val area: Float get() = width * height

    companion object {
        /** Creates normalized bounds from absolute pixel coordinates */
        fun fromAbsolute(
            left: Int, top: Int, right: Int, bottom: Int,
            screenWidth: Int, screenHeight: Int
        ): NormalizedBounds = NormalizedBounds(
            left = left.toFloat() / screenWidth,
            top = top.toFloat() / screenHeight,
            right = right.toFloat() / screenWidth,
            bottom = bottom.toFloat() / screenHeight
        )

        /** Empty bounds representing no position */
        val EMPTY = NormalizedBounds(0f, 0f, 0f, 0f)
    }
}
