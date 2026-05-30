package com.chotu.macro.domain.model

/**
 * Domain model representing a complete macro.
 * Contains metadata and all steps that make up the macro.
 *
 * @property id Unique identifier (UUID)
 * @property name User-friendly name
 * @property description Optional description of the macro's purpose
 * @property createdAt Timestamp when created
 * @property updatedAt Timestamp when last modified
 * @property steps Ordered list of steps to execute
 */
data class Macro(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val steps: List<MacroStep> = emptyList()
) {
    /**
     * Number of steps in this macro.
     */
    val stepCount: Int get() = steps.size

    /**
     * Estimated duration of playing this macro (in milliseconds).
     * Includes both action durations and delays between steps.
     */
    val estimatedDurationMs: Long get() {
        return steps.sumOf { step ->
            (step.duration ?: 0) + step.delayBeforeMs
        }
    }

    /**
     * Creates a copy with a new step added at the end.
     */
    fun addStep(step: MacroStep): Macro {
        val newStep = step.copy(
            macroId = id,
            stepIndex = steps.size
        )
        return copy(
            steps = steps + newStep,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Creates a copy with the specified step removed.
     */
    fun removeStep(index: Int): Macro {
        if (index < 0 || index >= steps.size) return this
        
        val newSteps = steps
            .filterIndexed { i, _ -> i != index }
            .mapIndexed { i, step -> step.copy(stepIndex = i) }
        
        return copy(
            steps = newSteps,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Returns a step by its index.
     */
    fun getStep(index: Int): MacroStep? = steps.getOrNull(index)

    /**
     * Checks if this macro is empty (no steps).
     */
    fun isEmpty(): Boolean = steps.isEmpty()

    /**
     * Checks if this macro has steps.
     */
    fun isNotEmpty(): Boolean = steps.isNotEmpty()

    /**
     * Returns a summary string for display.
     */
    fun toSummaryString(): String {
        return buildString {
            append(name)
            append(" (")
            append(stepCount)
            append(" step")
            if (stepCount != 1) append("s")
            append(")")
        }
    }
}
