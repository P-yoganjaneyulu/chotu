package com.chotu.ui.tree.mapping

import android.util.DisplayMetrics
import com.chotu.ui.tree.model.ParsedScreen
import com.chotu.ui.tree.model.ParsedUIElement
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Maps between screen coordinates and normalized values.
 * Handles conversions for VLM integration and gesture execution.
 */
@Singleton
class CoordinateMapper @Inject constructor() {
    
    private var screenWidth: Int = 1080
    private var screenHeight: Int = 1920
    private var positionMapper: VisualPositionMapper? = null

    // Cache for element coordinates to avoid recalculation
    private val cachedBounds = mutableMapOf<String, Pair<Int, Int>>()

    /**
     * Updates the screen dimensions.
     * Call this when the display size changes (rotation, fold, etc.).
     *
     * @param width Screen width in pixels
     * @param height Screen height in pixels
     */
    fun updateScreenSize(width: Int, height: Int) {
        screenWidth = width
        screenHeight = height
        positionMapper = VisualPositionMapper(width, height)
        // Clear cache when screen size changes (e.g., rotation)
        clearCache()
    }

    /**
     * Handles configuration changes like rotation, fold, etc.
     * Recalculates all cached coordinates when display metrics change.
     *
     * @param displayMetrics The updated display metrics
     */
    fun onConfigurationChanged(displayMetrics: DisplayMetrics) {
        updateScreenSize(displayMetrics.widthPixels, displayMetrics.heightPixels)
    }

    /**
     * Clears all cached coordinates.
     * Called when configuration changes to ensure fresh calculations.
     */
    fun clearCache() {
        cachedBounds.clear()
    }

    /**
     * Converts normalized bounds to absolute pixel coordinates.
     *
     * @param element The element with normalized bounds
     * @param screenWidth Current screen width
     * @param screenHeight Current screen height
     * @return Pair of (centerX, centerY) in pixels
     */
    fun toAbsoluteCoords(
        element: ParsedUIElement,
        screenWidth: Int = this.screenWidth,
        screenHeight: Int = this.screenHeight
    ): Pair<Int, Int> {
        val centerX = (element.bounds.centerX * screenWidth).toInt()
        val centerY = (element.bounds.centerY * screenHeight).toInt()
        return Pair(centerX, centerY)
    }

    /**
     * Converts absolute coordinates to normalized values.
     *
     * @param x Absolute X coordinate in pixels
     * @param y Absolute Y coordinate in pixels
     * @return Pair of (normalizedX, normalizedY)
     */
    fun toNormalizedCoords(x: Int, y: Int): Pair<Float, Float> =
        Pair(x.toFloat() / screenWidth, y.toFloat() / screenHeight)

    /**
     * Parses VLM response coordinates from text.
     * Supports multiple formats:
     * - "(123, 456)" - tuple format
     * - "X: 123, Y: 456" - labeled format
     * - "123, 456" - simple format
     * - "R2C3" - grid format
     *
     * @param response The VLM response text
     * @return Pair of (x, y) in pixels, or null if not parseable
     */
    fun parseVLMCoordinates(response: String): Pair<Int, Int>? {
        // Try tuple format: (123, 456)
        parseTupleFormat(response)?.let { return it }
        
        // Try labeled format: X: 123, Y: 456
        parseLabeledFormat(response)?.let { return it }
        
        // Try simple format: 123, 456
        parseSimpleFormat(response)?.let { return it }
        
        // Try grid format: R2C3
        parseGridFormat(response)?.let { return it }
        
        return null
    }

    /**
     * Parses coordinates from an element index in VLM context.
     *
     * @param elementIndex The 0-based index from VLM element list
     * @param screen The parsed screen with elements
     * @return Pair of (x, y) in pixels, or null if index out of bounds
     */
    fun parseElementIndex(elementIndex: Int, screen: ParsedScreen): Pair<Int, Int>? {
        val element = screen.elements.getOrNull(elementIndex) ?: return null
        return toAbsoluteCoords(element)
    }

    /**
     * Validates that coordinates are within screen bounds.
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @return true if coordinates are valid
     */
    fun validateCoordinates(x: Int, y: Int): Boolean =
        x in 0..screenWidth && y in 0..screenHeight

    /**
     * Validates normalized coordinates.
     *
     * @param normalizedX Normalized X (0.0-1.0)
     * @param normalizedY Normalized Y (0.0-1.0)
     * @return true if normalized values are valid
     */
    fun validateNormalizedCoordinates(normalizedX: Float, normalizedY: Float): Boolean =
        normalizedX in 0f..1f && normalizedY in 0f..1f

    /**
     * Converts grid reference to absolute coordinates.
     *
     * @param gridRef Grid reference like "R2C3"
     * @param gridSize Size of grid (default 6x6)
     * @return Pair of (x, y) in pixels, or null if invalid format
     */
    fun gridToCoordinates(gridRef: String, gridSize: Int = 6): Pair<Int, Int>? {
        val match = Regex("R(\\d+)C(\\d+)").find(gridRef) ?: return null
        
        val row = match.groupValues[1].toIntOrNull() ?: return null
        val col = match.groupValues[2].toIntOrNull() ?: return null
        
        if (row < 0 || row >= gridSize || col < 0 || col >= gridSize) return null
        
        val cellWidth = screenWidth.toFloat() / gridSize
        val cellHeight = screenHeight.toFloat() / gridSize
        
        return Pair(
            (col * cellWidth + cellWidth / 2).toInt(),
            (row * cellHeight + cellHeight / 2).toInt()
        )
    }

    /**
     * Converts absolute coordinates to grid reference.
     *
     * @param x X coordinate in pixels
     * @param y Y coordinate in pixels
     * @param gridSize Size of grid (default 6x6)
     * @return Grid reference like "R2C3"
     */
    fun coordinatesToGrid(x: Int, y: Int, gridSize: Int = 6): String {
        val row = ((y.toFloat() / screenHeight) * gridSize).toInt().coerceIn(0, gridSize - 1)
        val col = ((x.toFloat() / screenWidth) * gridSize).toInt().coerceIn(0, gridSize - 1)
        return "R${row}C${col}"
    }

    // ========================================================================
    // Private Parsing Methods
    // ========================================================================

    private fun parseTupleFormat(response: String): Pair<Int, Int>? {
        val match = Regex("""\(?\s*(\d+)\s*,\s*(\d+)\s*\)??""").find(response)
        return match?.let {
            val x = it.groupValues[1].toIntOrNull() ?: return null
            val y = it.groupValues[2].toIntOrNull() ?: return null
            Pair(x, y)
        }
    }

    private fun parseLabeledFormat(response: String): Pair<Int, Int>? {
        val match = Regex("""X[:\s=]*(\d+)[,\s]+Y[:\s=]*(\d+)""", RegexOption.IGNORE_CASE).find(response)
        return match?.let {
            val x = it.groupValues[1].toIntOrNull() ?: return null
            val y = it.groupValues[2].toIntOrNull() ?: return null
            Pair(x, y)
        }
    }

    private fun parseSimpleFormat(response: String): Pair<Int, Int>? {
        val match = Regex("""^(\d+)\s*,\s*(\d+)$""").find(response.trim())
        return match?.let {
            val x = it.groupValues[1].toIntOrNull() ?: return null
            val y = it.groupValues[2].toIntOrNull() ?: return null
            Pair(x, y)
        }
    }

    private fun parseGridFormat(response: String): Pair<Int, Int>? {
        val match = Regex("""R(\d+)C(\d+)""", RegexOption.IGNORE_CASE).find(response)
        return match?.let { gridToCoordinates(response) }
    }

    /** Current screen width */
    val width: Int get() = screenWidth

    /** Current screen height */
    val height: Int get() = screenHeight
}
