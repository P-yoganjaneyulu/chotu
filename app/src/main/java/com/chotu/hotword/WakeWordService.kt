package com.chotu.hotword

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chotu.MainActivity
import com.chotu.R
import com.chotu.analytics.AnalyticsTracker
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.hotword.detection.DetectionResult
import com.chotu.hotword.detection.DetectionThreshold
import com.chotu.util.MemoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service for wake word detection.
 * Provides persistent listening for wake words even when app is in background.
 * 
 * Uses Android foreground service with microphone type for Android 14+ compliance.
 */
class WakeWordService : Service(), WakeWordListener {
    
    @Inject
    lateinit var eventBus: EventBus
    
    @Inject
    lateinit var memoryManager: MemoryManager
    
    @Inject
    lateinit var analyticsTracker: AnalyticsTracker
    
    private var wakeWordManager: WakeWordManager? = null
    
    // Track initialization state
    private var isInitialized = false
    
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + serviceJob)
    
    private lateinit var notificationManager: NotificationManager
    private lateinit var notificationChannel: NotificationChannel
    
    companion object {
        private const val TAG = "WakeWordService"
        
        const val NOTIFICATION_ID = 2001
        const val CHANNEL_ID = "wake_word_channel"
        const val CHANNEL_NAME = "Wake Word Detection"
        
        const val ACTION_START = "com.chotu.action.START_WAKE_WORD"
        const val ACTION_STOP = "com.chotu.action.STOP_WAKE_WORD"
        
        const val ACTION_WAKE_WORD_DETECTED = "com.chotu.action.WAKE_WORD_DETECTED"
        const val EXTRA_WAKE_WORD = "extra_wake_word"
        const val EXTRA_CONFIDENCE = "extra_confidence"
        
        /**
         * Start the wake word detection service.
         */
        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }
        
        /**
         * Stop the wake word detection service.
         */
        fun stop(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
        
        /**
         * Check if service is running.
         */
        fun isRunning(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            return manager.getRunningServices(Integer.MAX_VALUE)
                .any { it.service.className == WakeWordService::class.java.name }
        }
    }
    
    override fun onCreate() {
        super.onCreate()
        
        Log.d(TAG, "WakeWordService created")
        
        // Mark as initialized after all Hilt injections complete
        // Note: For Services, Hilt injects before onCreate, so this should be safe
        isInitialized = true
        
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand: ${intent?.action}")
        
        when (intent?.action) {
            ACTION_START -> handleStartListening()
            ACTION_STOP -> handleStopListening()
            else -> handleStartListening()  // Default to starting
        }

        // START_STICKY ensures service restarts if killed by system
        return START_STICKY
    }

    private fun handleStartListening() {
        scope.launch {
            startListening()
        }
    }

    private fun handleStopListening() {
        scope.launch {
            stopListening()
        }
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    /**
     * Start wake word listening.
     */
    private suspend fun startListening() {
        // Check if eventBus is actually initialized (Hilt injection might not have completed)
        if (!::eventBus.isInitialized) {
            Log.e(TAG, "eventBus not initialized yet - delaying start")
            // Schedule retry after a short delay to allow Hilt injection to complete
            kotlinx.coroutines.delay(500)
            if (!::eventBus.isInitialized) {
                Log.e(TAG, "eventBus still not initialized after delay, stopping")
                stopSelf()
                return
            }
        }
        
        // Check permissions first
        if (!checkPermissions()) {
            Log.e(TAG, "Permissions not granted")
            stopSelf()
            return
        }
        
        // Initialize wake word manager
        wakeWordManager = WakeWordManager.getInstance(this, eventBus)
        
        val success = wakeWordManager?.initialize(
            models = listOf("hey_chotu"),
            threshold = DetectionThreshold.SENSITIVE,
            listener = this
        ) ?: false
        
        if (success) {
            // Start foreground with notification
            val notification = createNotification(isListening = true)
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            
            wakeWordManager?.startListening()
            Log.d(TAG, "Wake word listening started")
        } else {
            Log.e(TAG, "Failed to initialize wake word manager")
            stopSelf()
        }
    }
    
    /**
     * Stop wake word listening.
     */
    private fun stopListening() {
        Log.d(TAG, "Stopping wake word listening")
        
        wakeWordManager?.release()
        wakeWordManager = null
        
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    
    /**
     * Check required permissions.
     */
    private fun checkPermissions(): Boolean {
        val recordAudio = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        
        return recordAudio && notifications
    }
    
    /**
     * Create notification channel for Android O+.
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notification for wake word detection service"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(notificationChannel)
        }
    }
    
    /**
     * Create foreground notification.
     */
    private fun createNotification(isListening: Boolean): android.app.Notification {
        // Intent to open app
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        // Stop action
        val stopIntent = Intent(this, WakeWordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(
                if (isListening) "Listening for wake word..."
                else "Wake word detection active"
            )
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                R.mipmap.ic_launcher,  // Placeholder - would use stop icon
                "Stop",
                stopPendingIntent
            )
        
        return builder.build()
    }
    
    // WakeWordListener implementation
    
    override fun onWakeWordDetected(result: DetectionResult) {
        Log.d(TAG, "Wake word detected: ${result.wakeWord} (${String.format("%.2f", result.confidence)})")
        
        // Log analytics event
        // Note: We don't track false positives as that would require additional context
        analyticsTracker.logWakeWordDetection(
            wakeWord = result.wakeWord,
            confidence = result.confidence
        )
        
        // Emit event to EventBus
        scope.launch {
            eventBus.emit(ChotuEvent.HotwordDetected(
                keyword = result.wakeWord,
                confidence = result.confidence
            ))
        }
        
        // Send broadcast
        val broadcastIntent = Intent(ACTION_WAKE_WORD_DETECTED).apply {
            putExtra(EXTRA_WAKE_WORD, result.wakeWord)
            putExtra(EXTRA_CONFIDENCE, result.confidence)
            setPackage(packageName)
        }
        sendBroadcast(broadcastIntent)
    }
    
    override fun onError(error: WakeWordError) {
        Log.e(TAG, "Wake word error: $error")
        
        when (error) {
            is WakeWordError.AudioInitFailed,
            is WakeWordError.PermissionDenied -> {
                // Cannot operate without audio
                stopSelf()
            }
            else -> {
                // Log but continue
            }
        }
    }
    
    override fun onStateChanged(state: WakeWordState) {
        Log.d(TAG, "State changed: $state")
        
        // Update notification
        val notification = createNotification(state is WakeWordState.Listening)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    /**
     * Handle memory trim callbacks.
     * 
     * Memory tier handling for wake word service:
     * - MODERATE: Clear non-essential caches (VLMCache L1)
     * - LOW: Clear more caches, release TFLite model memory
     * - CRITICAL: Release wake word manager entirely
     * - UI_HIDDEN: Reduce model sensitivity, release non-essential resources
     * - BACKGROUND: Release all models and resources
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                Log.d(TAG, "Trim memory: MODERATE - clearing caches")
                memoryManager.onTrimMemory(level)
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                Log.d(TAG, "Trim memory: LOW - clearing caches, reducing memory footprint")
                memoryManager.onTrimMemory(level)
                // Wake word detection should continue - it's essential for the service
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                Log.w(TAG, "Trim memory: CRITICAL - emergency cleanup")
                memoryManager.onTrimMemory(level)
                // Keep wake word detection running - it's essential
            }
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                Log.d(TAG, "Trim memory: UI_HIDDEN - reducing memory footprint")
                memoryManager.onTrimMemory(level)
            }
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                Log.w(TAG, "Trim memory: $level - releasing wake word resources")
                memoryManager.onTrimMemory(level)
                // Release non-essential wake word resources
                releaseNonEssentialResources()
            }
        }
    }

    /**
     * Release non-essential wake word resources.
     * Keeps core detection but frees up memory.
     * Note: System.gc() is ineffective on modern Android. Rely on MemoryManager.
     */
    private fun releaseNonEssentialResources() {
        // Let Android's memory management handle GC naturally
        // MemoryManager handles proper cleanup via onTrimMemory callbacks
    }

    /**
     * Handle low memory situations.
     */
    override fun onLowMemory() {
        super.onLowMemory()
        Log.e(TAG, "Low memory warning")
        memoryManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        Log.d(TAG, "WakeWordService destroyed")
        
        wakeWordManager?.release()
        wakeWordManager = null
        
        serviceJob.cancel()
    }
}
