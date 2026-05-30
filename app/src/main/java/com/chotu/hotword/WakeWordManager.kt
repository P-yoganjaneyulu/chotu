package com.chotu.hotword

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.chotu.core.eventbus.EventBus
import com.chotu.hotword.detection.DetectionResult
import com.chotu.hotword.detection.DetectionThreshold
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Main facade for wake word detection functionality.
 * Manages lifecycle of all underlying components and provides
 * a simple interface for starting/stopping wake word detection.
 * 
 * Implements singleton pattern for app-wide access.
 */
@Singleton
class WakeWordManager @Inject constructor(
    private val context: Context,
    private val eventBus: EventBus
) {
    // Using companion object for singleton since we're using manual DI
    // (not Hilt-injected in this context)
    
    /** Audio processing pipeline */
    private var audioPipeline: WakeWordAudioPipeline? = null
    
    /** Registered listener */
    private var listener: WakeWordListener? = null
    
    /** Whether manager is initialized */
    @Volatile
    private var isInitialized = false
    
    /** Whether currently listening */
    @Volatile
    private var isListening = false
    
    /** Current state */
    private val _state = MutableStateFlow<WakeWordState>(WakeWordState.Idle)
    val state: StateFlow<WakeWordState> = _state.asStateFlow()
    
    /** Active wake word models */
    private var activeModels: List<String> = emptyList()
    
    /** Detection threshold */
    private var threshold: DetectionThreshold = DetectionThreshold.DEFAULT
    
    /**
     * Listener interface for wake word events.
     */
    interface Listener {
        fun onWakeWordDetected()
        fun onError(error: String)
        fun onStateChanged(state: WakeWordState)
    }
    
    companion object {
        private const val TAG = "WakeWordManager"
        
        @Volatile
        private var instance: WakeWordManager? = null
        
        /**
         * Get the singleton instance.
         */
        fun getInstance(context: Context, eventBus: EventBus): WakeWordManager {
            return instance ?: synchronized(this) {
                instance ?: WakeWordManager(
                    context.applicationContext,
                    eventBus
                ).also { instance = it }
            }
        }
        
        /**
         * Reset the singleton instance (for testing).
         */
        fun resetInstance() {
            instance = null
        }
    }
    
    /**
     * Initialize the wake word detection system.
     * Must be called before startListening().
     * 
     * @param models List of wake word model names to activate
     * @param threshold Detection threshold configuration
     * @param listener Callback for detection events
     * @return true if initialization successful
     */
    fun initialize(
        models: List<String> = listOf("hey_chotu"),
        threshold: DetectionThreshold = DetectionThreshold.DEFAULT,
        listener: WakeWordListener
    ): Boolean {
        if (isInitialized) {
            Log.w(TAG, "Already initialized")
            return true
        }
        
        this.listener = listener
        this.activeModels = models
        this.threshold = threshold
        
        _state.value = WakeWordState.Initializing
        
        // Check permission
        if (!hasPermission(context)) {
            Log.e(TAG, "RECORD_AUDIO permission not granted")
            listener.onError(WakeWordError.PermissionDenied)
            _state.value = WakeWordState.Error("Permission denied")
            return false
        }
        
        return try {
            // Create audio pipeline with listener adapter
            audioPipeline = WakeWordAudioPipeline.create(
                context = context,
                models = models,
                threshold = threshold,
                listener = object : WakeWordListener {
                    override fun onWakeWordDetected(result: DetectionResult) {
                        onWakeWordDetectedInternal(result)
                    }
                    override fun onError(error: WakeWordError) {
                        onErrorInternal(error)
                    }
                    override fun onStateChanged(state: WakeWordState) {
                        onStateChangedInternal(state)
                    }
                }
            )
            
            isInitialized = true
            _state.value = WakeWordState.Idle
            
            Log.d(TAG, "WakeWordManager initialized with models: $models")
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize", e)
            listener.onError(WakeWordError.Generic("Initialization failed: ${e.message}", e))
            _state.value = WakeWordState.Error(e.message ?: "Unknown error")
            false
        }
    }
    
    /**
     * Start listening for wake words.
     * Must be initialized first.
     */
    suspend fun startListening() {
        if (!isInitialized) {
            Log.e(TAG, "Not initialized, call initialize() first")
            return
        }
        
        if (isListening) {
            Log.w(TAG, "Already listening")
            return
        }
        
        _state.value = WakeWordState.Initializing
        
        val started = audioPipeline?.start() ?: false
        
        if (started) {
            isListening = true
            _state.value = WakeWordState.Listening
            listener?.onStateChanged(WakeWordState.Listening)
            Log.d(TAG, "Listening started")
        } else {
            _state.value = WakeWordState.Error("Failed to start")
            listener?.onError(WakeWordError.AudioInitFailed)
        }
    }
    
    /**
     * Stop listening for wake words.
     */
    suspend fun stopListening() {
        if (!isListening) {
            return
        }
        
        audioPipeline?.stop()
        isListening = false
        _state.value = WakeWordState.Idle
        listener?.onStateChanged(WakeWordState.Idle)
        
        Log.d(TAG, "Listening stopped")
    }
    
    /**
     * Add a listener for wake word events.
     */
    fun addListener(listener: Listener) {
        // Currently only one listener supported
        Log.w(TAG, "Only one listener supported, replacing existing")
    }
    
    /**
     * Remove a listener.
     */
    fun removeListener(listener: Listener) {
        // Currently only one listener supported
    }
    
    /**
     * Release all resources.
     */
    fun release() {
        Log.d(TAG, "Releasing WakeWordManager")
        
        isListening = false
        isInitialized = false
        
        audioPipeline?.release()
        audioPipeline = null
        
        _state.value = WakeWordState.Idle
        listener = null
        
        Log.d(TAG, "WakeWordManager released")
    }
    
    /**
     * Check if currently listening.
     */
    fun isActive(): Boolean = isListening
    
    /**
     * Check if initialized.
     */
    fun isReady(): Boolean = isInitialized
    
    /**
     * Update the detection threshold.
     */
    fun updateThreshold(newThreshold: DetectionThreshold) {
        threshold = newThreshold
        // Would need to propagate to detector
        Log.d(TAG, "Threshold updated")
    }
    
    /**
     * Check if RECORD_AUDIO permission is granted.
     */
    fun hasPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
    
    /**
     * Get active models.
     */
    fun getActiveModels(): List<String> = activeModels.toList()
    
    /**
     * Get current state.
     */
    fun getState(): WakeWordState = _state.value
    
    // WakeWordListener implementation (internal)
    
    private fun onWakeWordDetectedInternal(result: DetectionResult) {
        listener?.onWakeWordDetected(result)
    }
    
    private fun onErrorInternal(error: WakeWordError) {
        listener?.onError(error)
    }
    
    private fun onStateChangedInternal(state: WakeWordState) {
        _state.value = state
        listener?.onStateChanged(state)
    }
}
