package com.chotu.ui.tree.mapping

import com.chotu.ui.tree.model.NormalizedBounds
import android.graphics.Rect

/**
 * Maps between normalized (0.0-1.0) and absolute (pixel) coordinates.
 * Handles coordinate transformations for different screen densities and sizes.
 */
class VisualPositionMapper(
    private val screenWidth: Int,
    private val screenHeight: Int
) {
    init {
        require(screenWidth > 0) { "Screen width must be positive" }
        require(screenHeight > 0) { "Screen height must be positive" }
    }

    /**
     * Converts normalized bounds to absolute pixel coordinates.
     *
     * @param normalized The normalized bounds (0.0-1.0)
     * @return Absolute pixel bounds
     */
    fun toAbsoluteBounds(normalized: NormalizedBounds): Rect = Rect(
        (normalized.left * screenWidth).toInt(),
        (normalized.top * screenHeight).toInt(),
        (normalized.right * screenWidth).toInt(),
        (normalized.bottom * screenHeight).toInt()
    )

    /**
     * Converts absolute pixel bounds to normalized coordinates.
     *
     * @param left Pixel X of left edge
     * @param top Pixel Y of top edge
     * @param right Pixel X of right edge
     * @param bottom Pixel Y of bottom edge
     * @return Normalized bounds
     */
    fun toNormalizedBounds(
        left: Int, top: Int, right: Int, bottom: Int
    ): NormalizedBounds = NormalizedBounds(
        left = left.toFloat() / screenWidth,
        top = top.toFloat() / screenHeight,
        right = right.toFloat() / screenWidth,
        bottom = bottom.toFloat() / screenHeight
    )

    /**
     * Converts absolute pixel bounds to normalized coordinates.
     *
     * @param absolute The absolute pixel rect
     * @return Normalized bounds
     */
    fun toNormalizedBounds(absolute: Rect): NormalizedBounds =
        toNormalizedBounds(absolute.left, absolute.top, absolute.right, absolute.bottom)

    /**
     * Converts normalized center coordinates to absolute pixel coordinates.
     *
     * @param normalizedX Normalized X center (0.0-1.0)
     * @param normalizedY Normalized Y center (0.0-1.0)
     * @return Pair of (absoluteX, absoluteY) in pixels
     */
    fun toAbsoluteCoords(normalizedX: Float, normalizedY: Float): Pair<Int, Int> =
        Pair(
            (normalizedX * screenWidth).toInt(),
            (normalizedY * screenHeight).toInt()
        )

    /**
     * Converts normalized bounds center to absolute pixel coordinates.
     *
     * @param bounds The normalized bounds
     * @return Pair of (absoluteX, absoluteY) in pixels
     */
    fun toAbsoluteCenter(bounds: NormalizedBounds): Pair<Int, Int> =
        toAbsoluteCoords(bounds.centerX, bounds.centerY)

    /**
     * Converts absolute pixel coordinates to normalized coordinates.
     *
     * @param x Absolute X pixel coordinate
     * @param y Absolute Y pixel coordinate
     * @return Pair of (normalizedX, normalizedY)
     */
    fun toNormalizedCoords(x: Int, y: Int): Pair<Float, Float> =
        Pair(x.toFloat() / screenWidth, y.toFloat() / screenHeight)

    /**
     * Gets the grid position for an element (for VLM coordinate mapping).
     * Divides screen into a grid for easier element identification.
     *
     * @param bounds The normalized bounds of the element
     * @param gridSize Number of rows and columns (default 6x6)
     * @return Pair of (row, column) 0-indexed
     */
    fun getGridPosition(bounds: NormalizedBounds, gridSize: Int = 6): Pair<Int, Int> {
        val row = (bounds.centerY * gridSize).toInt().coerceIn(0, gridSize - 1)
        val col = (bounds.centerX * gridSize).toInt().coerceIn(0, gridSize - 1)
        return Pair(row, col)
    }

    /**
     * Gets the grid position for a point.
     *
     * @param normalizedX Normalized X coordinate
     * @param normalizedY Normalized Y coordinate
     * @param gridSize Number of rows and columns
     * @return Pair of (row, column) 0-indexed
     */
    fun getGridPosition(normalizedX: Float, normalizedY: Float, gridSize: Int = 6): Pair<Int, Int> {
        val row = (normalizedY * gridSize).toInt().coerceIn(0, gridSize - 1)
        val col = (normalizedX * gridSize).toInt().coerceIn(0, gridSize - 1)
        return Pair(row, col)
    }

    /**
     * Gets the grid cell bounds for a specific grid position.
     *
     * @param row Grid row (0-indexed)
     * @param col Grid column (0-indexed)
     * @param gridSize Number of rows and columns
     * @return Normalized bounds of the grid cell
     */
    fun getGridCellBounds(row: Int, col: Int, gridSize: Int = 6): NormalizedBounds {
        val cellWidth = 1f / gridSize
        val cellHeight = 1f / gridSize
        return NormalizedBounds(
            left = col * cellWidth,
            top = row * cellHeight,
            right = (col + 1) * cellWidth,
            bottom = (row + 1) * cellHeight
        )
    }

    /**
     * Calculates distance between two normalized points.
     *
     * @param p1 First point (normalized)
     * @param p2 Second point (normalized)
     * @return Distance as a normalized value
     */
    fun distance(p1: Pair<Float, Float>, p2: Pair<Float, Float>): Float {
        val dx = p2.first - p1.first
        val dy = p2.second - p1.second
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * Checks if a point is within bounds.
     */
    fun isPointInBounds(x: Float, y: Float, bounds: NormalizedBounds): Boolean =
        x >= bounds.left && x <= bounds.right && y >= bounds.top && y <= bounds.bottom

    /** Screen width in pixels */
    val width: Int get() = screenWidth

    /** Screen height in pixels */
    val height: Int get() = screenHeight

    /** Aspect ratio of the screen */
    val aspectRatio: Float get() = screenWidth.toFloat() / screenHeight
}
