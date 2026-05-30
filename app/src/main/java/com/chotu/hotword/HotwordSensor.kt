package com.chotu.hotword

import android.content.Context
import android.content.Intent
import android.util.Log
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sensor that listens for wake word detection events.
 * Provides a sensor-like interface for the wake word system.
 * 
 * Use this class to receive wake word detection events and
 * manage the wake word service lifecycle.
 */
@Singleton
class HotwordSensor @Inject constructor(
    private val eventBus: EventBus
) {
    private val parentJob = SupervisorJob()
    private val scope = CoroutineScope(parentJob + Dispatchers.Main)
    
    /** Whether the sensor is active */
    @Volatile
    private var isActive = false
    
    /** Current state */
    private val _state = MutableStateFlow<WakeWordState>(WakeWordState.Idle)
    val state: StateFlow<WakeWordState> = _state.asStateFlow()
    
    /** Listener for detection events */
    private var listener: HotwordListener? = null
    
    /**
     * Listener interface for hotword events.
     */
    interface HotwordListener {
        fun onHotwordDetected(keyword: String, confidence: Float)
        fun onStateChanged(state: WakeWordState)
    }
    
    /**
     * Start listening for wake words.
     * Launches the WakeWordService as a foreground service.
     */
    fun startListening(context: Context) {
        if (isActive) {
            Log.w(TAG, "Already active")
            return
        }
        
        isActive = true
        _state.value = WakeWordState.Initializing
        
        // Launch foreground service
        WakeWordService.start(context)
        
        Log.d(TAG, "HotwordSensor started")
    }
    
    /**
     * Stop listening for wake words.
     */
    fun stopListening(context: Context) {
        if (!isActive) {
            return
        }
        
        isActive = false
        
        // Stop foreground service
        WakeWordService.stop(context)
        
        _state.value = WakeWordState.Idle
        
        Log.d(TAG, "HotwordSensor stopped")
    }
    
    /**
     * Set a listener for hotword events.
     */
    fun setListener(listener: HotwordListener?) {
        this.listener = listener
    }
    
    /**
     * Handle incoming broadcast events.
     * Call this from your broadcast receiver.
     */
    fun handleBroadcast(intent: Intent) {
        when (intent.action) {
            WakeWordService.ACTION_WAKE_WORD_DETECTED -> {
                val keyword = intent.getStringExtra(WakeWordService.EXTRA_WAKE_WORD) ?: return
                val confidence = intent.getFloatExtra(WakeWordService.EXTRA_CONFIDENCE, 0f)
                
                Log.d(TAG, "Hotword detected: $keyword ($confidence)")
                
                listener?.onHotwordDetected(keyword, confidence)
                
                // Also emit to event bus
                scope.launch {
                    eventBus.emit(ChotuEvent.HotwordDetected(keyword, confidence))
                }
            }
        }
    }
    
    /**
     * Update state from internal state changes.
     */
    fun updateState(newState: WakeWordState) {
        _state.value = newState
        listener?.onStateChanged(newState)
    }
    
    /**
     * Check if the sensor is active.
     */
    fun isActive(): Boolean = isActive
    
    /**
     * Release resources.
     */
    fun destroy() {
        isActive = false
        parentJob.cancel()
        listener = null
    }
    
    companion object {
        private const val TAG = "HotwordSensor"
    }
}
