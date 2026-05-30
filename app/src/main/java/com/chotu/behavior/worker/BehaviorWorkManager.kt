package com.chotu.behavior.worker

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BehaviorWorkManager — Orchestrates all Behavior Engine workers.
 * 
 * Provides a unified interface for:
 * - Scheduling all workers with appropriate constraints
 * - Pausing/resuming all work based on battery status
 * - Querying worker status
 * - Adjusting work based on system conditions
 * 
 * Worker Schedule:
 * - SyncWorker: Every 15 minutes
 * - PatternEngineWorker: Every 30 minutes
 * - SequenceMiningWorker: Every 2 hours
 * - HabitDetectionWorker: Daily at 3 AM
 * - ProfileUpdateWorker: Daily at 4 AM
 * - CleanupWorker: Every hour
 * 
 * All workers respect HealthGuard constraints:
 * - Abort if battery < 20%
 * - Abort if RAM < 500MB
 * 
 * @see SyncWorker
 * @see PatternEngineWorker
 * @see SequenceMiningWorker
 * @see HabitDetectionWorker
 * @see ProfileUpdateWorker
 * @see CleanupWorker
 */
@Singleton
class BehaviorWorkManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    
    companion object {
        private const val TAG = "BehaviorWorkManager"
        
        // Worker tags
        const val TAG_SYNC_WORKER = "behavior_sync"
        const val TAG_PATTERN_WORKER = "behavior_pattern"
        const val TAG_SEQUENCE_WORKER = "behavior_sequence"
        const val TAG_HABIT_WORKER = "behavior_habit"
        const val TAG_PROFILE_WORKER = "behavior_profile"
        const val TAG_CLEANUP_WORKER = "behavior_cleanup"
        
        // Battery thresholds for work adjustment
        private const val BATTERY_LOW_THRESHOLD = 20
        private const val BATTERY_CRITICAL_THRESHOLD = 15
        
        // RAM threshold for aborting work (MB)
        private const val RAM_LOW_THRESHOLD = 500L
    }
    
    private val workManager: WorkManager by lazy {
        WorkManager.getInstance(context)
    }
    
    /**
     * Schedule all Behavior Engine workers.
     * Call this during app initialization.
     * 
     * Uses KEEP policy to avoid rescheduling if already scheduled.
     */
    suspend fun scheduleAll() = withContext(Dispatchers.IO) {
        Log.d(TAG, "Scheduling all Behavior Engine workers...")
        
        try {
            // 1. Schedule SyncWorker (every 15 minutes)
            workManager.enqueueUniquePeriodicWork(
                SyncWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                SyncWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled SyncWorker")
            
            // 2. Schedule PatternEngineWorker (every 30 minutes)
            workManager.enqueueUniquePeriodicWork(
                PatternEngineWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PatternEngineWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled PatternEngineWorker")
            
            // 3. Schedule SequenceMiningWorker (every 2 hours)
            workManager.enqueueUniquePeriodicWork(
                SequenceMiningWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                SequenceMiningWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled SequenceMiningWorker")
            
            // 4. Schedule HabitDetectionWorker (daily at 3 AM)
            workManager.enqueueUniquePeriodicWork(
                HabitDetectionWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                HabitDetectionWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled HabitDetectionWorker")
            
            // 5. Schedule ProfileUpdateWorker (daily at 4 AM)
            workManager.enqueueUniquePeriodicWork(
                ProfileUpdateWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                ProfileUpdateWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled ProfileUpdateWorker")
            
            // 6. Schedule CleanupWorker (every hour)
            workManager.enqueueUniquePeriodicWork(
                CleanupWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                CleanupWorker.createWorkRequest()
            )
            Log.d(TAG, "Scheduled CleanupWorker")
            
            Log.d(TAG, "All Behavior Engine workers scheduled successfully")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule workers", e)
            throw e
        }
    }
    
    /**
     * Pause all Behavior Engine workers.
     * Call this when battery is low or system is under stress.
     * 
     * Uses CANCEL to stop running work and prevent future runs.
     */
    suspend fun pauseWorkers() = withContext(Dispatchers.IO) {
        Log.d(TAG, "Pausing all Behavior Engine workers...")
        
        try {
            workManager.cancelUniqueWork(SyncWorker.WORK_NAME)
            workManager.cancelUniqueWork(PatternEngineWorker.WORK_NAME)
            workManager.cancelUniqueWork(SequenceMiningWorker.WORK_NAME)
            workManager.cancelUniqueWork(HabitDetectionWorker.WORK_NAME)
            workManager.cancelUniqueWork(ProfileUpdateWorker.WORK_NAME)
            workManager.cancelUniqueWork(CleanupWorker.WORK_NAME)
            
            Log.d(TAG, "All Behavior Engine workers paused")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pause workers", e)
        }
    }
    
    /**
     * Resume all Behavior Engine workers.
     * Call this after pauseWorkers when conditions improve.
     * 
     * Uses REPLACE policy to restart workers.
     */
    suspend fun resumeWorkers() = withContext(Dispatchers.IO) {
        Log.d(TAG, "Resuming all Behavior Engine workers...")
        
        try {
            // Reschedule with REPLACE to restart
            workManager.enqueueUniquePeriodicWork(
                SyncWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                SyncWorker.createWorkRequest()
            )
            
            workManager.enqueueUniquePeriodicWork(
                PatternEngineWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                PatternEngineWorker.createWorkRequest()
            )
            
            workManager.enqueueUniquePeriodicWork(
                SequenceMiningWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                SequenceMiningWorker.createWorkRequest()
            )
            
            workManager.enqueueUniquePeriodicWork(
                HabitDetectionWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                HabitDetectionWorker.createWorkRequest()
            )
            
            workManager.enqueueUniquePeriodicWork(
                ProfileUpdateWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                ProfileUpdateWorker.createWorkRequest()
            )
            
            workManager.enqueueUniquePeriodicWork(
                CleanupWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                CleanupWorker.createWorkRequest()
            )
            
            Log.d(TAG, "All Behavior Engine workers resumed")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resume workers", e)
        }
    }
    
    /**
     * Get the status of all Behavior Engine workers.
     * Returns a map of worker name to WorkInfo.State.
     * 
     * Uses timeout to prevent hanging on WorkManager queries.
     */
    suspend fun getWorkerStatus(): Map<String, WorkInfo.State> = withContext(Dispatchers.IO) {
        val status = mutableMapOf<String, WorkInfo.State>()
        
        val workers = listOf(
            SyncWorker.WORK_NAME,
            PatternEngineWorker.WORK_NAME,
            SequenceMiningWorker.WORK_NAME,
            HabitDetectionWorker.WORK_NAME,
            ProfileUpdateWorker.WORK_NAME,
            CleanupWorker.WORK_NAME
        )
        
        // Use timeout to prevent hanging
        val result = withTimeoutOrNull(5000L) {
            workers.mapNotNull { workerName ->
                try {
                    val workInfos = workManager.getWorkInfosForUniqueWork(workerName).get()
                    val state = workInfos.firstOrNull()?.state ?: WorkInfo.State.ENQUEUED
                    workerName to state
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to get status for $workerName", e)
                    null
                }
            }.toMap()
        }
        
        result ?: run {
            Log.w(TAG, "WorkManager query timed out, returning default status")
            workers.associateWith { WorkInfo.State.ENQUEUED }
        }
    }
    
    /**
     * Adjust workers based on current battery status.
     * Called by BatteryBroadcastReceiver or similar.
     * 
     * @param batteryLevel Current battery percentage (0-100)
     * @param isCharging Whether device is currently charging
     */
    suspend fun adjustForBatteryStatus(batteryLevel: Int, isCharging: Boolean) {
        Log.d(TAG, "Adjusting workers for battery: $batteryLevel%, charging: $isCharging")
        
        when {
            // Critical battery - pause all work
            batteryLevel < BATTERY_CRITICAL_THRESHOLD && !isCharging -> {
                Log.w(TAG, "Critical battery ($batteryLevel%), pausing all workers")
                pauseWorkers()
            }
            
            // Low battery - pause heavy workers, keep only essential
            batteryLevel < BATTERY_LOW_THRESHOLD && !isCharging -> {
                Log.w(TAG, "Low battery ($batteryLevel%), pausing heavy workers")
                pauseHeavyWorkers()
            }
            
            // Charging - can run all workers
            isCharging -> {
                Log.d(TAG, "Device charging, ensuring workers are scheduled")
                ensureWorkersScheduled()
            }
            
            // Normal battery, not charging - standard operation
            else -> {
                Log.d(TAG, "Normal battery status, standard operation")
            }
        }
    }
    
    /**
     * Pause only heavy workers (pattern mining, sequence mining).
     * Keep essential workers (sync, cleanup) running.
     */
    private suspend fun pauseHeavyWorkers() = withContext(Dispatchers.IO) {
        try {
            workManager.cancelUniqueWork(PatternEngineWorker.WORK_NAME)
            workManager.cancelUniqueWork(SequenceMiningWorker.WORK_NAME)
            workManager.cancelUniqueWork(HabitDetectionWorker.WORK_NAME)
            workManager.cancelUniqueWork(ProfileUpdateWorker.WORK_NAME)
            
            Log.d(TAG, "Heavy workers paused")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pause heavy workers", e)
        }
    }
    
    /**
     * Ensure essential workers are scheduled.
     */
    private suspend fun ensureWorkersScheduled() = withContext(Dispatchers.IO) {
        try {
            // Check status of essential workers
            val status = getWorkerStatus()
            
            val essentialWorkers = listOf(
                SyncWorker.WORK_NAME,
                CleanupWorker.WORK_NAME
            )
            
            for (worker in essentialWorkers) {
                val state = status[worker]
                if (state == WorkInfo.State.CANCELLED || state == WorkInfo.State.SUCCEEDED) {
                    Log.d(TAG, "Re-scheduling $worker")
                    val request = when (worker) {
                        SyncWorker.WORK_NAME -> SyncWorker.createWorkRequest()
                        CleanupWorker.WORK_NAME -> CleanupWorker.createWorkRequest()
                        else -> continue
                    }
                    workManager.enqueueUniquePeriodicWork(
                        worker,
                        ExistingPeriodicWorkPolicy.REPLACE,
                        request
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to ensure workers scheduled", e)
        }
    }
    
    /**
     * Get detailed status including last run time and next scheduled time.
     */
    suspend fun getDetailedStatus(): List<WorkerStatusDetail> = withContext(Dispatchers.IO) {
        val workers = listOf(
            WorkerInfo(SyncWorker.WORK_NAME, "Syncs buffered events"),
            WorkerInfo(PatternEngineWorker.WORK_NAME, "Detects patterns"),
            WorkerInfo(SequenceMiningWorker.WORK_NAME, "Mines sequences"),
            WorkerInfo(HabitDetectionWorker.WORK_NAME, "Promotes habits"),
            WorkerInfo(ProfileUpdateWorker.WORK_NAME, "Updates profile"),
            WorkerInfo(CleanupWorker.WORK_NAME, "Cleans database")
        )
        
        workers.mapNotNull { info ->
            try {
                val workInfos = workManager.getWorkInfosForUniqueWork(info.name).get()
                val workInfo = workInfos.firstOrNull()
                
                if (workInfo != null) {
                    // Use nextScheduleTimeMillis as proxy for last run time if available
                    val nextRun = try {
                        workInfo.nextScheduleTimeMillis
                    } catch (e: Exception) {
                        -1L
                    }
                    WorkerStatusDetail(
                        name = info.name,
                        description = info.description,
                        state = workInfo.state,
                        runAttemptCount = workInfo.runAttemptCount,
                        lastRunTime = -1L, // WorkInfo doesn't expose lastRunTime directly
                        nextScheduledRunTime = nextRun
                    )
                } else {
                    WorkerStatusDetail(
                        name = info.name,
                        description = info.description,
                        state = WorkInfo.State.ENQUEUED,
                        runAttemptCount = 0,
                        lastRunTime = -1,
                        nextScheduledRunTime = -1
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to get detailed status for ${info.name}", e)
                null
            }
        }
    }
    
    /**
     * Request immediate execution of a specific worker.
     * Useful for testing or forcing an update.
     */
    suspend fun runWorkerNow(workerName: String) = withContext(Dispatchers.IO) {
        try {
            // Get the one-time work request
            val request = when (workerName) {
                SyncWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<SyncWorker>().build()
                PatternEngineWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<PatternEngineWorker>().build()
                SequenceMiningWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<SequenceMiningWorker>().build()
                HabitDetectionWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<HabitDetectionWorker>().build()
                ProfileUpdateWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<ProfileUpdateWorker>().build()
                CleanupWorker.WORK_NAME -> 
                    androidx.work.OneTimeWorkRequestBuilder<CleanupWorker>().build()
                else -> {
                    Log.w(TAG, "Unknown worker: $workerName")
                    return@withContext
                }
            }
            
            workManager.enqueue(request)
            Log.d(TAG, "Requested immediate run of $workerName")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to run worker $workerName immediately", e)
        }
    }
    
    /**
     * Cancel all work and clear all schedules.
     * Use with caution - this resets all worker schedules.
     */
    suspend fun cancelAllAndClear() = withContext(Dispatchers.IO) {
        Log.w(TAG, "Cancelling all Behavior Engine work...")
        
        try {
            workManager.cancelAllWorkByTag(TAG_SYNC_WORKER)
            workManager.cancelAllWorkByTag(TAG_PATTERN_WORKER)
            workManager.cancelAllWorkByTag(TAG_SEQUENCE_WORKER)
            workManager.cancelAllWorkByTag(TAG_HABIT_WORKER)
            workManager.cancelAllWorkByTag(TAG_PROFILE_WORKER)
            workManager.cancelAllWorkByTag(TAG_CLEANUP_WORKER)
            
            Log.d(TAG, "All Behavior Engine work cancelled and cleared")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cancel all work", e)
        }
    }
    
    /**
     * Internal data class for worker information.
     */
    private data class WorkerInfo(
        val name: String,
        val description: String
    )
    
    /**
     * Detailed worker status information.
     */
    data class WorkerStatusDetail(
        val name: String,
        val description: String,
        val state: WorkInfo.State,
        val runAttemptCount: Int,
        val lastRunTime: Long,
        val nextScheduledRunTime: Long
    ) {
        val lastRunTimeFormatted: String
            get() = if (lastRunTime > 0) {
                Instant.ofEpochMilli(lastRunTime).toString()
            } else {
                "Never"
            }
        
        val nextScheduledFormatted: String
            get() = if (nextScheduledRunTime > 0) {
                Instant.ofEpochMilli(nextScheduledRunTime).toString()
            } else {
                "Not scheduled"
            }
        
        val stateName: String
            get() = state.name
    }
}
