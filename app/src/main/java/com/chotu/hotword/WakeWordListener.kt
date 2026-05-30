package com.chotu.hotword

import com.chotu.hotword.detection.DetectionResult

/**
 * Callback interface for wake word detection events.
 */
interface WakeWordListener {
    
    /**
     * Called when a wake word is detected with sufficient confidence.
     * @param result Detection result containing wake word, confidence, and timestamp
     */
    fun onWakeWordDetected(result: DetectionResult)
    
    /**
     * Called when an error occurs during wake word detection.
     * @param error The error that occurred
     */
    fun onError(error: WakeWordError)
    
    /**
     * Called when the detection state changes (listening started/stopped).
     * @param state The current wake word state
     */
    fun onStateChanged(state: WakeWordState)
}

/**
 * Sealed class representing wake word detection states.
 */
sealed class WakeWordState {
    /** Wake word detection is idle and not active */
    data object Idle : WakeWordState()
    
    /** Wake word detection is initializing */
    data object Initializing : WakeWordState()
    
    /** Wake word detection is actively listening */
    data object Listening : WakeWordState()
    
    /** Wake word detection is paused (e.g., during phone call) */
    data class Paused(val reason: String) : WakeWordState()
    
    /** Wake word detection encountered an error */
    data class Error(val message: String) : WakeWordState()
}

/**
 * Sealed class representing wake word detection errors.
 */
sealed class WakeWordError {
    /** Audio initialization failed */
    data object AudioInitFailed : WakeWordError()
    
    /** Microphone permission denied */
    data object PermissionDenied : WakeWordError()
    
    /** Failed to load a model */
    data class ModelLoadFailed(val modelName: String, val cause: Throwable? = null) : WakeWordError()
    
    /** Model inference failed */
    data object InferenceFailed : WakeWordError()
    
    /** Ring buffer overflow, frames were dropped */
    data class BufferOverflow(val droppedFrames: Int) : WakeWordError()
    
    /** Audio focus could not be acquired */
    data object AudioFocusFailed : WakeWordError()
    
    /** Generic error with message */
    data class Generic(val message: String, val cause: Throwable? = null) : WakeWordError()
}
