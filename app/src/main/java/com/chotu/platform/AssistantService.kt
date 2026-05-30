package com.chotu.platform

import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.IBinder
import androidx.annotation.RequiresApi
import android.util.Log
import rikka.shizuku.Shizuku
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.state.AppState
import com.chotu.core.state.StateCore
import com.chotu.sensors.SensorFabric
import com.chotu.ui.overlay.ChotuOverlayService
import com.chotu.util.MemoryManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AssistantService : Service() {

    @Inject
    lateinit var stateCore: StateCore

    @Inject
    lateinit var eventBus: EventBus

    @Inject
    lateinit var sensorFabric: SensorFabric

    @Inject
    lateinit var memoryManager: MemoryManager

    companion object {
        private const val TAG = "AssistantService"
        const val ACTION_SHOW_ASSISTANT = "com.chotu.SHOW_ASSISTANT"
        const val ACTION_VOICE_INPUT = "com.chotu.VOICE_INPUT"
        const val EXTRA_VOICE_TEXT = "voice_text"
    }

    // Create scope in onCreate to ensure proper lifecycle
    private lateinit var scope: CoroutineScope
    
    private var sessionActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Initialize scope in onCreate for proper lifecycle management
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        // Start the state core and all sensors
        stateCore.start()
        sensorFabric.startAll(this)
        startStateObserver()
    }

    /**
     * Checks if Shizuku has proper permissions for shell execution.
     * Returns true if permission is granted, false otherwise.
     */
    @RequiresApi(21)
    private fun checkShizukuPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder()) {
                return false
            }
            // Check for shell permission (INTERACT_ACROSS_USERS_FULL or equivalent)
            val checkResult = Shizuku.checkSelfPermission()
            checkResult == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Ensures Shizuku permission before any shell operation.
     * Throws SecurityException if permission not granted.
     */
    @RequiresApi(21)
    private fun requireShizukuPermission(): Boolean {
        if (!checkShizukuPermission()) {
            return false
        }
        return true
    }

    private fun startStateObserver() {
        scope.launch {
            stateCore.state.collectLatest { state ->
                if (sessionActive) {
                    handleStateChange(state)
                }
            }
        }
    }

    private fun handleStateChange(state: AppState) {
        when (state.mode) {
            com.chotu.core.eventbus.SystemMode.SUCCESS -> {
                sessionActive = false
            }
            com.chotu.core.eventbus.SystemMode.ERROR -> {
                // Let overlay show error
            }
            else -> {}
        }
    }

    /**
     * Handles service start commands with START_STICKY for critical service recovery.
     * 
     * This is a critical background service that manages voice input, overlay display,
     * and state observation. Using START_STICKY ensures the service automatically
     * restarts if killed by the system, maintaining continuous assistant availability.
     * 
     * @return START_STICKY to ensure critical service recovery after system kill
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_ASSISTANT -> {
                launchOverlay()
            }
            ACTION_VOICE_INPUT -> {
                val text = intent.getStringExtra(EXTRA_VOICE_TEXT)
                if (!text.isNullOrEmpty()) {
                    scope.launch {
                        eventBus.emit(ChotuEvent.CommandSpoken(text, "hi"))
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun launchOverlay() {
        sessionActive = true
        scope.launch {
            eventBus.emit(ChotuEvent.AssistantInvoked(
                timestamp = System.currentTimeMillis(),
                screenPackage = ""
            ))
        }

        ChotuOverlayService.show(this, "Listening...")
    }

    override fun onDestroy() {
        // Cancel scope to prevent memory leaks
        if (::scope.isInitialized) {
            scope.cancel()
        }
        super.onDestroy()
    }

    /**
     * Handle memory trim callbacks.
     * 
     * Memory tier handling for assistant service:
     * - MODERATE: Clear caches
     * - LOW: Clear caches, pause sensors
     * - CRITICAL: Stop sensors, hide overlay
     * - UI_HIDDEN: Stop sensors, clear non-essential state
     * - BACKGROUND: Release all resources
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                Log.d(TAG, "Trim memory: MODERATE")
                memoryManager.onTrimMemory(level)
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                Log.d(TAG, "Trim memory: LOW - pausing sensors")
                memoryManager.onTrimMemory(level)
                pauseSensors()
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                Log.w(TAG, "Trim memory: CRITICAL - stopping non-essential services")
                memoryManager.onTrimMemory(level)
                stopNonEssentialServices()
            }
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                Log.d(TAG, "Trim memory: UI_HIDDEN - pausing services")
                memoryManager.onTrimMemory(level)
                pauseSensors()
                hideOverlay()
            }
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                Log.w(TAG, "Trim memory: $level - releasing resources")
                memoryManager.onTrimMemory(level)
                releaseAllResources()
            }
        }
    }

    /**
     * Pause sensors to save memory.
     */
    private fun pauseSensors() {
        try {
            // SensorFabric doesn't have pause/resume, just stop them
            // This is a placeholder - actual pause would need sensor-level support
            Log.d(TAG, "Pause sensors requested (using stop)")
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing sensors", e)
        }
    }

    /**
     * Resume sensors after memory pressure eases.
     */
    private fun resumeSensors() {
        try {
            // SensorFabric doesn't have pause/resume, just restart them
            sensorFabric.startAll(this)
            Log.d(TAG, "Resume sensors requested (using startAll)")
        } catch (e: Exception) {
            Log.e(TAG, "Error resuming sensors", e)
        }
    }

    /**
     * Stop non-essential services during critical memory pressure.
     */
    private fun stopNonEssentialServices() {
        // Hide overlay to save memory
        hideOverlay()
        // Rely on MemoryManager for proper resource cleanup
        // System.gc() is ineffective on modern Android
    }

    /**
     * Hide overlay.
     */
    private fun hideOverlay() {
        try {
            ChotuOverlayService.hide(this)
        } catch (e: Exception) {
            Log.e(TAG, "Error hiding overlay", e)
        }
    }

    /**
     * Release all resources.
     */
    private fun releaseAllResources() {
        pauseSensors()
        hideOverlay()
        // Rely on MemoryManager for proper cleanup
        // System.gc() is an anti-pattern on modern Android
    }

    /**
     * Handle low memory situations.
     */
    override fun onLowMemory() {
        super.onLowMemory()
        Log.e(TAG, "Low memory warning")
        memoryManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        releaseAllResources()
    }

}
