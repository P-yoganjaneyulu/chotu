package com.chotu.hotword.vad

import android.util.Log
import com.chotu.hotword.audio.AudioCaptureConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Wrapper for WebRTC Voice Activity Detection.
 * Provides a Kotlin-friendly API for voice activity detection.
 * 
 * Uses WebRTC VAD for accurate voice activity detection with
 * configurable aggressiveness levels.
 */
class VadWrapper(
    private val aggressiveness: Int = VadConfig.AGGRESSIVENESS,
    private val sampleRate: Int = AudioCaptureConfig.SAMPLE_RATE
) {
    
    private var vadInstance: Any? = null
    private var isInitialized = false
    
    /** Consecutive speech frames counter */
    private var speechFrameCount = 0
    
    /** Consecutive silence frames counter */
    private var silenceFrameCount = 0
    
    /** Current VAD state */
    private val _state = MutableStateFlow(VoiceActivity.UNKNOWN)
    val state: StateFlow<VoiceActivity> = _state.asStateFlow()
    
    /** Total frames processed */
    private var totalFramesProcessed = 0
    
    /** Speech frames detected */
    private var speechFramesDetected = 0
    
    /**
     * Voice activity detection result.
     */
    enum class VoiceActivity {
        /** No voice detected */
        SILENCE,
        
        /** Possible voice activity (low confidence) */
        POSSIBLE_SPEECH,
        
        /** Clear voice activity */
        SPEECH,
        
        /** Initial state or unknown */
        UNKNOWN
    }
    
    /**
     * VAD state machine result.
     */
    data class VadResult(
        val activity: VoiceActivity,
        val isSpeechStart: Boolean,
        val isSpeechEnd: Boolean,
        val confidence: Float
    )
    
    /**
     * Initialize the VAD engine.
     */
    fun init(): Boolean {
        return try {
            // For WebRTC VAD, we would normally create an instance here
            // Since we're using a placeholder implementation, we simulate initialization
            
            // Attempt to load the WebRTC VAD library
            isInitialized = tryLoadVadLibrary()
            
            if (isInitialized) {
                Log.d(TAG, "VAD initialized with aggressiveness=$aggressiveness")
            } else {
                Log.w(TAG, "VAD library not available, using energy-based fallback")
            }
            
            reset()
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize VAD", e)
            isInitialized = false
            false
        }
    }
    
    /**
     * Try to load the WebRTC VAD native library.
     */
    private fun tryLoadVadLibrary(): Boolean {
        return try {
            // Check if WebRTC VAD library is available
            // This would normally use System.loadLibrary("webrtc_vad")
            // For now, return false to use energy-based fallback
            false
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "WebRTC VAD library not available: ${e.message}")
            false
        }
    }
    
    /**
     * Process an audio frame and return VAD result.
     * 
     * @param audioFrame Audio samples (16-bit PCM, mono)
     * @return VAD result with activity classification
     */
    fun process(audioFrame: ShortArray): VoiceActivity {
        if (audioFrame.isEmpty()) return VoiceActivity.UNKNOWN
        
        val result = if (isInitialized) {
            processWithWebRtcVad(audioFrame)
        } else {
            processWithEnergyFallback(audioFrame)
        }
        
        totalFramesProcessed++
        if (result != VoiceActivity.SILENCE) {
            speechFramesDetected++
        }
        
        _state.value = result
        return result
    }
    
    /**
     * Process using WebRTC VAD (when available).
     */
    private fun processWithWebRtcVad(audioFrame: ShortArray): VoiceActivity {
        // This would call native WebRTC VAD functions
        // For now, fall back to energy-based detection
        return processWithEnergyFallback(audioFrame)
    }
    
    /**
     * Energy-based VAD fallback when WebRTC VAD is not available.
     * Calculates RMS energy of the frame and compares to threshold.
     */
    private fun processWithEnergyFallback(audioFrame: ShortArray): VoiceActivity {
        // Calculate RMS energy
        var sumSquares = 0.0
        for (sample in audioFrame) {
            sumSquares += (sample * sample).toDouble()
        }
        val rms = kotlin.math.sqrt(sumSquares / audioFrame.size)
        
        // Normalize to 0-1 range (max PCM is 32767)
        val normalizedEnergy = (rms / Short.MAX_VALUE).toFloat()
        
        // Compare to threshold
        return when {
            normalizedEnergy > VadConfig.ENERGY_THRESHOLD * 2 -> VoiceActivity.SPEECH
            normalizedEnergy > VadConfig.ENERGY_THRESHOLD -> VoiceActivity.POSSIBLE_SPEECH
            else -> VoiceActivity.SILENCE
        }
    }
    
    /**
     * Process frame with state machine to detect speech segments.
     * 
     * @param audioFrame Audio samples (16-bit PCM, mono)
     * @return VadResult with full state information
     */
    fun processWithState(audioFrame: ShortArray): VadResult {
        val activity = process(audioFrame)
        
        val previousState = _state.value
        val isSpeechStart: Boolean
        val isSpeechEnd: Boolean
        
        when (activity) {
            VoiceActivity.SPEECH, VoiceActivity.POSSIBLE_SPEECH -> {
                speechFrameCount++
                silenceFrameCount = 0
                
                isSpeechStart = speechFrameCount == VadConfig.SPEECH_FRAMES_REQUIRED &&
                        (previousState == VoiceActivity.SILENCE || previousState == VoiceActivity.UNKNOWN)
                isSpeechEnd = false
            }
            VoiceActivity.SILENCE -> {
                silenceFrameCount++
                
                if (speechFrameCount >= VadConfig.MIN_UTTERANCE_FRAMES) {
                    isSpeechEnd = silenceFrameCount == VadConfig.SILENCE_FRAMES_REQUIRED
                } else {
                    isSpeechEnd = false
                }
                
                if (silenceFrameCount >= VadConfig.SILENCE_FRAMES_REQUIRED) {
                    speechFrameCount = 0
                }
                
                isSpeechStart = false
            }
            VoiceActivity.UNKNOWN -> {
                isSpeechStart = false
                isSpeechEnd = false
            }
        }
        
        // Calculate confidence based on energy
        val confidence = calculateConfidence(audioFrame)
        
        return VadResult(
            activity = activity,
            isSpeechStart = isSpeechStart,
            isSpeechEnd = isSpeechEnd,
            confidence = confidence
        )
    }
    
    /**
     * Calculate confidence score for current frame.
     */
    private fun calculateConfidence(audioFrame: ShortArray): Float {
        var sumSquares = 0.0
        for (sample in audioFrame) {
            sumSquares += (sample * sample).toDouble()
        }
        val rms = kotlin.math.sqrt(sumSquares / audioFrame.size)
        return minOf(1f, (rms / Short.MAX_VALUE).toFloat() / VadConfig.ENERGY_THRESHOLD)
    }
    
    /**
     * Reset the VAD state machine.
     */
    fun reset() {
        speechFrameCount = 0
        silenceFrameCount = 0
        _state.value = VoiceActivity.UNKNOWN
    }
    
    /**
     * Release VAD resources.
     */
    fun release() {
        vadInstance = null
        isInitialized = false
        reset()
        Log.d(TAG, "VAD released")
    }
    
    /**
     * Get VAD statistics.
     */
    fun getStats(): VadStats {
        return VadStats(
            totalFrames = totalFramesProcessed,
            speechFrames = speechFramesDetected,
            speechRatio = if (totalFramesProcessed > 0) 
                speechFramesDetected.toFloat() / totalFramesProcessed else 0f
        )
    }
    
    /**
     * VAD statistics data class.
     */
    data class VadStats(
        val totalFrames: Int,
        val speechFrames: Int,
        val speechRatio: Float
    )
    
    companion object {
        private const val TAG = "VadWrapper"
    }
}
