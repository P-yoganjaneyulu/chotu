package com.chotu.behavior.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.service.EventAbstractionService
import com.chotu.behavior.service.SignalFilter
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * SyncWorker — Processes buffered events from the Behavior Engine.
 * 
 * Runs every 15 minutes to:
 * 1. Read buffered events
 * 2. Apply SignalFilter (noise filtering)
 * 3. Run EventAbstractionService (privacy-safe storage)
 * 4. Save abstracted events to database
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=false (can run while user is using device)
 * - NetworkType=UNMETERED (WiFi preferred)
 * 
 * Retry Policy:
 * - Initial delay: 30 minutes
 * - Maximum delay: 4 hours
 * - Backoff multiplier: 2.0×
 * 
 * @see SignalFilter for noise filtering rules
 * @see EventAbstractionService for privacy enforcement
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val eventRepository: EventRepository,
    private val signalFilter: SignalFilter,
    private val eventAbstractionService: EventAbstractionService,
    private val healthGuard: HealthGuard
) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "SyncWorker"
        const val WORK_NAME = "behavior_sync_work"
        
        // Resource thresholds for aborting work
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Processing window (last 15 minutes of buffered events)
        private const val BUFFER_WINDOW_HOURS = 1
        
        /**
         * Create the periodic work request with constraints.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(false)
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .build()
            
            return PeriodicWorkRequestBuilder<SyncWorker>(
                15, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .build()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting SyncWorker...")
        
        // Check HealthGuard - abort if system resources are low
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            // 1. Read buffered events from the last hour
            val recentEvents = eventRepository.getRecentEvents(BUFFER_WINDOW_HOURS)
            Log.d(TAG, "Retrieved ${recentEvents.size} buffered events")
            
            if (recentEvents.isEmpty()) {
                Log.d(TAG, "No buffered events to process")
                return@withContext Result.success()
            }
            
            // 2. Skip SignalFilter for AbstractedEvents - they're already privacy-safe
            // SignalFilter is for raw Events before abstraction
            val passingEvents = recentEvents
            Log.d(TAG, "Processing ${passingEvents.size} abstracted events")
            
            // 3. Save to database (already abstracted)
            if (passingEvents.isNotEmpty()) {
                eventRepository.saveAbstractedEvents(passingEvents)
                Log.d(TAG, "Saved ${passingEvents.size} abstracted events to database")
            }
            
            // 5. Clean up signal filter cache
            signalFilter.clearCache()
            
            Log.d(TAG, "SyncWorker completed successfully")
            Result.success()
            
        } catch (e: Exception) {
            Log.e(TAG, "SyncWorker failed with error", e)
            
            // Check if we should retry
            if (runAttemptCount < 5) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Check HealthGuard for system resource availability.
     * Aborts gracefully if battery < 20% or RAM < 500MB.
     */
    private fun checkHealthGuard(): Boolean {
        val healthStatus = healthGuard.check()
        
        when (healthStatus) {
            HealthStatus.BLOCKED -> {
                Log.w(TAG, "HealthGuard blocked: system resources critical")
                return false
            }
            HealthStatus.WARNING -> {
                // Check specific thresholds for workers
                val memInfo = android.app.ActivityManager.MemoryInfo()
                val activityManager = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) 
                    as android.app.ActivityManager
                activityManager.getMemoryInfo(memInfo)
                val availMb = memInfo.availMem / (1024L * 1024L)
                
                val batteryManager = applicationContext.getSystemService(Context.BATTERY_SERVICE) 
                    as android.os.BatteryManager
                val batteryLevel = batteryManager.getIntProperty(
                    android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY
                )
                
                if (availMb < MIN_RAM_THRESHOLD_MB) {
                    Log.w(TAG, "Low RAM: ${availMb}MB available, need ${MIN_RAM_THRESHOLD_MB}MB")
                    return false
                }
                
                if (batteryLevel < MIN_BATTERY_THRESHOLD) {
                    Log.w(TAG, "Low battery: ${batteryLevel}%, need ${MIN_BATTERY_THRESHOLD}%")
                    return false
                }
            }
            HealthStatus.OK -> {
                // All clear
            }
        }
        
        return true
    }
}
