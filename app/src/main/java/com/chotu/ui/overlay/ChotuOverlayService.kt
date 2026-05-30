package com.chotu.ui.overlay

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chotu.MainActivity
import com.chotu.R
import com.chotu.util.MemoryManager
import dagger.hilt.android.AndroidEntryPoint
import java.lang.ref.WeakReference
import javax.inject.Inject

/**
 * Foreground service that displays an overlay on top of other apps.
 * 
 * Responsibilities:
 * - Service lifecycle management
 * - Foreground notification setup
 * - Callback handling coordination
 * - Delegates UI/position/animation work to focused controller classes
 */
@AndroidEntryPoint
class ChotuOverlayService : Service() {

    @Inject
    lateinit var memoryManager: MemoryManager

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    
    // Controllers for focused responsibilities
    private var positionManager: ChotuOverlayPositionManager? = null
    private var viewController: ChotuOverlayViewController? = null

    companion object {
        private var instance: ChotuOverlayService? = null
        private const val TAG = "ChotuOverlay"
        
        // Class-level flag to prevent auto-restart
        @Volatile
        private var shouldServiceRestart = false
        
        @Volatile private var stopCallbackRef: WeakReference<(() -> Unit)?>? = null
        @Volatile private var continueCallbackRef: WeakReference<(() -> Unit)?>? = null
        @Volatile private var confirmCallbackRef: WeakReference<((Boolean) -> Unit)?>? = null
        private val pendingCallbacks = mutableListOf<() -> Unit>()
        private val callbacksLock = Any()
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "chotu_overlay"
        private const val CHANNEL_NAME = "Chotu Assistant"
        private const val MAX_PENDING_CALLBACKS = 10

        fun show(context: Context, text: String, onStop: (() -> Unit)? = null) {
            shouldServiceRestart = true
            stopCallbackRef = WeakReference(onStop)
            instance?.updateText(text) ?: run {
                val intent = Intent(context, ChotuOverlayService::class.java).apply {
                    putExtra("text", text)
                }
                ContextCompat.startForegroundService(context, intent)
            }
            instance?.setMode(Mode.NORMAL)
        }

        fun hide(context: Context) {
            shouldServiceRestart = false
            clearCallbacks()
            if (instance != null) {
                context.stopService(Intent(context, ChotuOverlayService::class.java))
            }
        }

        fun update(text: String) {
            instance?.updateText(text)
        }

        fun setVisible(visible: Boolean) {
            instance?.overlayView?.post {
                instance?.overlayView?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
            }
        }

        fun showTakeOver(message: String, onContinue: () -> Unit) {
            val action: () -> Unit = {
                continueCallbackRef = WeakReference(onContinue)
                instance?.setMode(Mode.TAKEOVER, message)
            }
            if (instance != null) action() else synchronized(callbacksLock) {
                if (pendingCallbacks.size < MAX_PENDING_CALLBACKS) {
                    pendingCallbacks.add(action)
                } else {
                    Log.w(TAG, "Too many pending callbacks, dropping")
                }
            }
        }

        fun showConfirm(message: String, onConfirm: (Boolean) -> Unit) {
            val action: () -> Unit = {
                confirmCallbackRef = WeakReference(onConfirm)
                instance?.setMode(Mode.CONFIRM, message)
            }
            if (instance != null) action() else synchronized(callbacksLock) {
                if (pendingCallbacks.size < MAX_PENDING_CALLBACKS) {
                    pendingCallbacks.add(action)
                } else {
                    Log.w(TAG, "Too many pending callbacks, dropping")
                }
            }
        }

        private fun clearCallbacks() {
            stopCallbackRef = null
            continueCallbackRef = null
            confirmCallbackRef = null
            synchronized(callbacksLock) { pendingCallbacks.clear() }
        }

        private fun processPendingCallbacks() {
            synchronized(callbacksLock) {
                pendingCallbacks.forEach { callback ->
                    try {
                        callback.invoke()
                    } catch (e: Exception) {
                        Log.e(TAG, "Callback execution failed", e)
                    }
                }
                pendingCallbacks.clear()
            }
        }
        
        private fun invokeCallback(callbackRef: WeakReference<(() -> Unit)?>?) {
            callbackRef?.get()?.invoke()
        }
        
        private fun invokeCallback(callbackRef: WeakReference<((Boolean) -> Unit)?>?, value: Boolean) {
            callbackRef?.get()?.invoke(value)
        }
        
        enum class Mode { NORMAL, TAKEOVER, CONFIRM }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        
        // CRITICAL: Call startForeground FIRST to satisfy Android's 5-second timeout requirement
        startForegroundNotification()
        
        // Check overlay permission AFTER starting foreground service
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission not granted, overlay will not be visible")
            stopSelf()
            return
        }
        
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        
        // Register for configuration changes (rotation, etc.)
        registerForConfigurationChanges()
        
        try {
            initializeControllers()
            createOverlayView()
        } catch (e: Exception) {
            Log.e(TAG, "Overlay setup failed: ${e.message}")
        }
        processPendingCallbacks()
    }

    /**
     * Registers a broadcast receiver to handle configuration changes (screen rotation).
     */
    private fun registerForConfigurationChanges() {
        val filter = IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(configurationReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(configurationReceiver, filter)
        }
    }

    /**
     * Broadcast receiver for handling screen configuration changes (rotation).
     */
    private val configurationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
                Log.d(TAG, "Configuration changed - recalculating overlay dimensions")
                recalculateOverlayDimensions()
            }
        }
    }

    /**
     * Recalculates overlay dimensions when screen rotates.
     * Removes and re-adds the overlay view with updated dimensions.
     */
    private fun recalculateOverlayDimensions() {
        // Update position manager with new display metrics
        positionManager?.updateDisplayMetrics()

        // Remove existing view
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to remove view: ${e.message}")
            }
        }

        // Recreate and add view with new dimensions
        createOverlayView()
    }

    /**
     * Initializes the focused controller classes.
     */
    private fun initializeControllers() {
        val wm = windowManager
        if (wm == null) {
            Log.e(TAG, "WindowManager not available")
            return
        }
        positionManager = ChotuOverlayPositionManager(this, wm)
        val pm = positionManager
        if (pm == null) {
            Log.e(TAG, "Failed to create PositionManager")
            return
        }
        viewController = ChotuOverlayViewController(this, pm)
    }

    @SuppressLint("InflateParams")
    private fun createOverlayView() {
        overlayView = viewController?.createOverlayView()
        
        // Wire up callbacks to view controller
        viewController?.setStopCallback {
            invokeCallback(stopCallbackRef)
            hide(this@ChotuOverlayService)
        }
        viewController?.setContinueCallback {
            invokeCallback(continueCallbackRef)
            setMode(Mode.NORMAL)
        }
        viewController?.setConfirmCallback { confirmed ->
            invokeCallback(confirmCallbackRef, confirmed)
            setMode(Mode.NORMAL)
        }
        
        // Get layout params from position manager
        val params = positionManager?.createLayoutParams()
        
        // Add view to window
        overlayView?.let { view ->
            try {
                windowManager?.addView(view, params)
            } catch (e: Exception) {
                Log.e(TAG, "addView failed: ${e.message}")
            }
        }
    }

    private fun startForegroundNotification() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Chotu Assistant Status"
                    setShowBadge(false)
                }
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager.createNotificationChannel(channel)
            }
            val pendingIntent = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), 
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(CHANNEL_NAME)
                .setContentText("Tap to open")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
            startForeground(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Notification error: ${e.message}")
        }
    }

    /**
     * Service command handler with START_STICKY for crash recovery.
     * 
     * START_STICKY ensures the service restarts if the system kills it due to
     * memory pressure or the service's process dies.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission revoked, stopping service")
            stopSelf()
            return START_NOT_STICKY
        }
        
        val text = intent?.getStringExtra("text") ?: "Chotu"
        updateText(text)
        
        return if (shouldServiceRestart) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null

        // Unregister configuration change receiver
        try {
            unregisterReceiver(configurationReceiver)
        } catch (e: Exception) {
            Log.d(TAG, "Receiver not registered: ${e.message}")
        }
        
        // Cleanup view controller (which handles animation cleanup)
        viewController?.cleanup()
        
        // Remove overlay view
        overlayView?.let { 
            try {
                windowManager?.removeView(it)
            } catch (e: Exception) {
                Log.e(TAG, "removeView error: ${e.message}")
            }
        }
        
        // Clear references
        positionManager = null
        viewController = null
        clearCallbacks()
    }

    /**
     * Updates the displayed text.
     */
    private fun updateText(text: String) {
        viewController?.updateText(text)
    }

    /**
     * Sets the overlay mode with animation transition.
     */
    private fun setMode(mode: Mode, message: String? = null) {
        val viewMode = when (mode) {
            Mode.NORMAL -> ChotuOverlayViewController.Mode.NORMAL
            Mode.TAKEOVER -> ChotuOverlayViewController.Mode.TAKEOVER
            Mode.CONFIRM -> ChotuOverlayViewController.Mode.CONFIRM
        }
        viewController?.setMode(viewMode, message)
    }

    /**
     * Handle memory trim callbacks.
     * 
     * Memory tier handling for overlay service:
     * - MODERATE: Clear caches
     * - LOW: Clear caches, pause animations
     * - CRITICAL: Hide overlay, release resources
     * - UI_HIDDEN: Hide overlay, release view controller
     * - BACKGROUND: Release all resources except essential
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                Log.d(TAG, "Trim memory: MODERATE")
                memoryManager.onTrimMemory(level)
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                Log.d(TAG, "Trim memory: LOW - pausing animations")
                memoryManager.onTrimMemory(level)
                viewController?.pauseAnimations()
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                Log.w(TAG, "Trim memory: CRITICAL - hiding overlay")
                memoryManager.onTrimMemory(level)
                // Hide overlay to save memory but keep service running
                overlayView?.post {
                    overlayView?.visibility = View.INVISIBLE
                }
            }
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                Log.d(TAG, "Trim memory: UI_HIDDEN - releasing overlay resources")
                memoryManager.onTrimMemory(level)
                // Hide overlay when app is in background
                overlayView?.post {
                    overlayView?.visibility = View.INVISIBLE
                }
            }
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                Log.w(TAG, "Trim memory: $level - releasing all resources")
                memoryManager.onTrimMemory(level)
                releaseOverlayResources()
            }
        }
    }

    /**
     * Release overlay-specific resources.
     */
    private fun releaseOverlayResources() {
        // Hide the overlay
        overlayView?.post {
            overlayView?.visibility = View.GONE
        }
        
        // Cleanup view controller
        viewController?.cleanup()
        
        // Let Android's memory management handle GC naturally
        // System.gc() is an anti-pattern on modern Android
    }

    /**
     * Handle low memory situations.
     */
    override fun onLowMemory() {
        super.onLowMemory()
        Log.e(TAG, "Low memory warning")
        memoryManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        releaseOverlayResources()
    }
}
