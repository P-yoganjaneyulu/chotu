package com.chotu.macro

/**
 * Extended events for the macro system.
 * These are emitted in addition to standard ChotuEvent types.
 * 
 * Note: Macro-related events (MacroRecordingStarted, MacroPlaybackStarted, etc.)
 * are defined in com.chotu.core.eventbus.ChotuEvent.
 */

/**
 * Wrapper class for macro recording state.
 * Provides structured access to recording information.
 */
data class MacroRecordingState(
    val macroId: String,
    val name: String?,
    val stepCount: Int = 0,
    val isActive: Boolean = false
)

/**
 * Wrapper class for macro playback state.
 * Provides structured access to playback information.
 */
data class MacroPlaybackState(
    val macroId: String,
    val name: String,
    val speed: Float,
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    val isActive: Boolean = false
)

/**
 * Result of a macro operation.
 */
sealed class MacroOperationResult {
    data class Success(val message: String) : MacroOperationResult()
    data class Error(val reason: String) : MacroOperationResult()
}
