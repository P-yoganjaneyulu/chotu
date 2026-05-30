package com.chotu.macro.playback

import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep

/**
 * Configuration options for macro playback.
 *
 * @property speed Playback speed multiplier (0.5 to 3.0)
 * @property skipWaits Skip timing delays if true
 * @property continueOnError Continue playback even if a step fails
 * @property screenshotOnError Capture screenshot on step failure
 * @property useImageMatching Use visual matching for recovery
 * @property maxRetries Maximum recovery attempts per step
 */
data class PlaybackOptions(
    val speed: Float = 1.0f,
    val skipWaits: Boolean = false,
    val continueOnError: Boolean = true,
    val screenshotOnError: Boolean = true,
    val useImageMatching: Boolean = true,
    val maxRetries: Int = 2
) {
    companion object {
        /** Default playback options */
        val DEFAULT = PlaybackOptions()
        
        /** Fast playback (2x speed, skip waits) */
        val FAST = PlaybackOptions(
            speed = 2.0f,
            skipWaits = true
        )
        
        /** Slow playback (0.5x speed, capture all screenshots) */
        val SLOW = PlaybackOptions(
            speed = 0.5f,
            screenshotOnError = true
        )
        
        /** Safe playback (normal speed, don't continue on error) */
        val SAFE = PlaybackOptions(
            continueOnError = false
        )
    }
}

/**
 * Current state of the playback engine.
 */
data class PlaybackState(
    val status: Status = Status.IDLE,
    val currentMacro: Macro? = null,
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val elapsedMs: Long = 0,
    val estimatedRemainingMs: Long = 0,
    val currentStep: MacroStep? = null,
    val error: PlaybackError? = null
) {
    enum class Status {
        /** Not playing any macro */
        IDLE,
        
        /** Actively playing a macro */
        PLAYING,
        
        /** Playback is paused */
        PAUSED,
        
        /** Playback has completed successfully */
        COMPLETED,
        
        /** Playback was stopped by user */
        STOPPED,
        
        /** Playback encountered an error */
        ERROR
    }
    
    /** Progress as a percentage (0.0 to 1.0) */
    val progress: Float
        get() = if (totalSteps > 0) currentStepIndex.toFloat() / totalSteps else 0f
    
    /** Whether playback can be resumed */
    val canResume: Boolean
        get() = status == Status.PAUSED
    
    /** Whether playback is active (playing or paused) */
    val isActive: Boolean
        get() = status == Status.PLAYING || status == Status.PAUSED
}

/**
 * Errors that can occur during playback.
 */
sealed class PlaybackError {
    data object ElementNotFound : PlaybackError()
    data object ServiceNotAvailable : PlaybackError()
    data class ElementMoved(
        val description: String,
        val fromX: Int,
        val fromY: Int,
        val toX: Int,
        val toY: Int
    ) : PlaybackError()
    data class AppNotFound(val packageName: String) : PlaybackError()
    data object Timeout : PlaybackError()
    data class StepFailed(
        val step: MacroStep,
        val reason: String
    ) : PlaybackError()
    data class Unexpected(val message: String) : PlaybackError()
}

/**
 * Events emitted during macro playback.
 */
sealed class PlaybackEvent {
    data class StepStarted(val step: MacroStep, val stepIndex: Int) : PlaybackEvent()
    data class StepCompleted(val step: MacroStep, val stepIndex: Int) : PlaybackEvent()
    data class StepFailed(
        val step: MacroStep,
        val stepIndex: Int,
        val error: PlaybackError
    ) : PlaybackEvent()
    data class MacroCompleted(val macro: Macro) : PlaybackEvent()
    data class MacroStopped(val macro: Macro, val atStep: Int) : PlaybackEvent()
    data class Error(val error: PlaybackError) : PlaybackEvent()
    data object Paused : PlaybackEvent()
    data object Resumed : PlaybackEvent()
}

/**
 * Result of a playback operation.
 */
data class PlaybackResult(
    val success: Boolean,
    val macro: Macro,
    val completedSteps: Int,
    val totalSteps: Int,
    val durationMs: Long,
    val error: PlaybackError? = null
) {
    val completedPercentage: Float
        get() = if (totalSteps > 0) completedSteps.toFloat() / totalSteps else 0f
}
