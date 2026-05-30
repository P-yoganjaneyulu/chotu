package com.chotu.macro.domain.model

/**
 * Domain model representing a single step within a macro.
 * This is the business logic representation, separate from the database entity.
 *
 * @property id Unique identifier for the step (database ID)
 * @property macroId ID of the parent macro this step belongs to
 * @property stepIndex Position of this step within the macro (0-indexed)
 * @property actionType The type of action to perform
 * @property targetDescription Human-readable description of what this step targets
 * @property targetPackage Package name of the target app (null for system actions)
 * @property x X coordinate for position-based actions (TAP, SWIPE start)
 * @property y Y coordinate for position-based actions
 * @property endX End X coordinate for swipe actions
 * @property endY End Y coordinate for swipe actions
 * @property text Text content for TYPE actions
 * @property duration Duration in milliseconds (for swipes, long presses, waits)
 * @property delayBeforeMs Delay before executing this step (captured during recording)
 */
data class MacroStep(
    val id: Long = 0,
    val macroId: String = "",
    val stepIndex: Int = 0,
    val actionType: ActionType,
    val targetDescription: String = "",
    val targetPackage: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val endX: Int? = null,
    val endY: Int? = null,
    val text: String? = null,
    val duration: Long? = null,
    val delayBeforeMs: Long = 0
) {
    /**
     * Creates a copy with coordinates adjusted for the specified display dimensions.
     * Useful for playback on different screen sizes.
     */
    fun scaledCoordinates(
        fromWidth: Int,
        fromHeight: Int,
        toWidth: Int,
        toHeight: Int
    ): MacroStep {
        if (fromWidth == toWidth && fromHeight == toHeight) return this
        
        val scaleX = toWidth.toFloat() / fromWidth
        val scaleY = toHeight.toFloat() / fromHeight
        
        return copy(
            x = x?.let { (it * scaleX).toInt() },
            y = y?.let { (it * scaleY).toInt() },
            endX = endX?.let { (it * scaleX).toInt() },
            endY = endY?.let { (it * scaleY).toInt() }
        )
    }

    /**
     * Returns a human-readable summary of this step for display/debugging.
     */
    fun toDisplayString(): String {
        return buildString {
            append("[${stepIndex + 1}] ")
            append(actionType.name)
            
            when (actionType) {
                ActionType.TAP, ActionType.LONG_PRESS -> {
                    x?.let { px ->
                        y?.let { py ->
                            append(" at ($px, $py)")
                        }
                    }
                }
                ActionType.SWIPE -> {
                    append(" from ($x, $y) to ($endX, $endY)")
                    duration?.let { append(" (${it}ms)") }
                }
                ActionType.TYPE -> {
                    append(" \"$text\"")
                }
                ActionType.LAUNCH -> {
                    append(" $targetPackage")
                }
                ActionType.WAIT -> {
                    append(" ${duration ?: 0}ms")
                }
                else -> {}
            }
            
            if (targetDescription.isNotEmpty() && targetDescription != toString()) {
                append(": $targetDescription")
            }
        }
    }
}
