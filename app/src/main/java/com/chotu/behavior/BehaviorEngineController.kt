package com.chotu.behavior

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.chotu.behavior.signal.AccessibilitySignalSource
import com.chotu.behavior.worker.BehaviorWorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BehaviorEngineController — Master controller for Behavior Engine.
 * 
 * Responsibilities:
 * - Master on/off switch for entire Behavior Engine
 * - Reads enabled/disabled state from SharedPreferences
 * - When enabled: starts BehaviorWorkManager + AccessibilitySignalSource
 * - When disabled: cancels all WorkManager jobs, stops subscriptions, clears buffers
 * 
 * This is the single entry point for enabling/disabling the Behavior Engine.
 */
@Singleton
class BehaviorEngineController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: BehaviorWorkManager,
    private val signalSource: AccessibilitySignalSource
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    @Volatile private var isInitialized = false
    
    companion object {
        private const val TAG = "BehaviorEngineController"
        private const val PREFS_NAME = "behavior_engine_prefs"
        private const val KEY_BEHAVIOR_ENABLED = "behavior_engine_enabled"
        private const val KEY_CONTEXT_ENRICHMENT_ENABLED = "context_enrichment_enabled"
    }
    
    /**
     * Initialize the Behavior Engine controller.
     * Call this once during app startup.
     */
    fun initialize() {
        if (isInitialized) {
            Log.w(TAG, "BehaviorEngineController already initialized")
            return
        }
        
        Log.d(TAG, "Initializing BehaviorEngineController...")
        
        // Start listening to events regardless of enabled state
        // SignalSource will buffer events, WorkManager will sync them
        signalSource.startListening()
        
        // If enabled in settings, start the engine
        if (isEnabled()) {
            enable()
        } else {
            Log.d(TAG, "Behavior Engine is disabled in settings")
        }
        
        isInitialized = true
        Log.d(TAG, "BehaviorEngineController initialized")
    }
    
    /**
     * Enable the Behavior Engine.
     * Schedules all workers and starts signal processing.
     */
    fun enable() {
        Log.d(TAG, "Enabling Behavior Engine...")
        
        scope.launch {
            try {
                // Schedule all workers
                workManager.scheduleAll()
                
                // Start signal source if not already started
                if (!signalSource.isActive()) {
                    signalSource.startListening()
                }
                
                // Save preference
                setEnabled(true)
                
                Log.d(TAG, "Behavior Engine enabled successfully")
                
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enable Behavior Engine", e)
            }
        }
    }
    
    /**
     * Disable the Behavior Engine.
     * Cancels all workers and clears buffers.
     */
    fun disable() {
        Log.d(TAG, "Disabling Behavior Engine...")
        
        scope.launch {
            try {
                // Cancel all work
                workManager.cancelAllAndClear()
                
                // Stop signal source
                signalSource.stopListening()
                
                // Flush and clear buffers
                signalSource.flushBuffer()
                
                // Save preference
                setEnabled(false)
                
                Log.d(TAG, "Behavior Engine disabled successfully")
                
            } catch (e: Exception) {
                Log.e(TAG, "Failed to disable Behavior Engine", e)
            }
        }
    }
    
    /**
     * Check if Behavior Engine is enabled.
     */
    fun isEnabled(): Boolean {
        return prefs.getBoolean(KEY_BEHAVIOR_ENABLED, false)
    }
    
    /**
     * Set enabled state in SharedPreferences.
     */
    private fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BEHAVIOR_ENABLED, enabled).apply()
    }
    
    /**
     * Check if context enrichment is enabled.
     * Used by ChotuAgentLoop to decide whether to enrich prompts.
     */
    fun isContextEnrichmentEnabled(): Boolean {
        return prefs.getBoolean(KEY_CONTEXT_ENRICHMENT_ENABLED, true)
    }
    
    /**
     * Set context enrichment state.
     */
    fun setContextEnrichmentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTEXT_ENRICHMENT_ENABLED, enabled).apply()
    }
    
    /**
     * Get current buffer size from signal source.
     * Useful for debugging/monitoring.
     */
    fun getBufferSize(): Int {
        return signalSource.getBufferSize()
    }
    
    /**
     * Force flush the event buffer.
     * Called by SyncWorker during sync.
     */
    fun flushBuffer(): List<com.chotu.behavior.domain.model.AbstractedEvent> {
        return signalSource.flushBuffer()
    }
    
    /**
     * Check if controller is initialized.
     */
    fun isControllerInitialized(): Boolean = isInitialized
}
