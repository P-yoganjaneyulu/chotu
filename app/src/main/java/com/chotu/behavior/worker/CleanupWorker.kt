package com.chotu.behavior.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chotu.behavior.algorithm.DecayFunction
import com.chotu.behavior.data.local.BehaviorDatabase
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.data.repository.PatternRepository
import com.chotu.behavior.data.repository.SequenceRepository
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * CleanupWorker — Performs database maintenance and cleanup.
 * 
 * Runs every hour to:
 * 1. Delete events past 24hr TTL
 * 2. Delete patterns under 0.05 score threshold
 * 3. Delete decayed sequences
 * 4. Enforce 200MB hard cap on database
 * 5. Clean up demoted/deleted habits
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=true (only runs when device is idle)
 * - BatteryNotLow=true (won't run on low battery)
 * 
 * This worker ensures the database doesn't grow unbounded and maintains data quality.
 * 
 * @see DecayFunction for deletion thresholds
 */
@HiltWorker
class CleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val eventRepository: EventRepository,
    private val patternRepository: PatternRepository,
    private val sequenceRepository: SequenceRepository,
    private val habitRepository: HabitRepository,
    private val behaviorDatabase: BehaviorDatabase,
    private val healthGuard: HealthGuard
    ) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "CleanupWorker"
        const val WORK_NAME = "behavior_cleanup_work"
        
        // Work data keys
        private const val KEY_EVENTS_DELETED = "events_deleted"
        private const val KEY_PATTERNS_DELETED = "patterns_deleted"
        private const val KEY_SEQUENCES_DELETED = "sequences_deleted"
        private const val KEY_DB_SIZE_REDUCED = "db_size_reduced_bytes"
        private const val KEY_DATABASE_SIZE_MB = "database_size_mb"
        
        // Database size limits
        private const val DATABASE_SIZE_LIMIT_MB = 200L
        private const val DATABASE_SIZE_WARNING_MB = 180L
        
        // Resource thresholds
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Cleanup batch sizes
        private const val MAX_EVENTS_PER_BATCH = 1000
        private const val MAX_PATTERNS_PER_BATCH = 100
        private const val MAX_SEQUENCES_PER_BATCH = 100
        
        /**
         * Create the periodic work request with constraints.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .build()
            
            return PeriodicWorkRequestBuilder<CleanupWorker>(
                1, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .build()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting CleanupWorker...")
        
        // Check HealthGuard
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            var totalEventsDeleted = 0
            var totalPatternsDeleted = 0
            var totalSequencesDeleted = 0
            var totalDbSizeReduced = 0L
            
            // 1. Delete expired events (past 24hr TTL)
            val eventsResult = deleteExpiredEvents()
            totalEventsDeleted = eventsResult.deleted
            Log.d(TAG, "Deleted ${eventsResult.deleted} expired events")
            
            // 2. Delete low-score patterns
            val patternsResult = deleteLowScorePatterns()
            totalPatternsDeleted = patternsResult.deleted
            Log.d(TAG, "Deleted ${patternsResult.deleted} low-score patterns")
            
            // 3. Delete decayed sequences
            val sequencesResult = deleteDecayedSequences()
            totalSequencesDeleted = sequencesResult.deleted
            Log.d(TAG, "Deleted ${sequencesResult.deleted} decayed sequences")
            
            // 4. Clean up discarded patterns
            val discardedResult = deleteDiscardedPatterns()
            totalPatternsDeleted += discardedResult.deleted
            Log.d(TAG, "Deleted ${discardedResult.deleted} discarded patterns")
            
            // 5. Check and enforce database size limit
            val dbSizeResult = enforceDatabaseSizeLimit()
            totalDbSizeReduced = dbSizeResult.sizeReduced
            Log.d(TAG, "Database size: ${dbSizeResult.currentSizeMb}MB, " +
                    "reduced by ${dbSizeResult.sizeReduced / (1024 * 1024)}MB")
            
            // 6. Vacuum database to reclaim space
            if (totalDbSizeReduced > 1024 * 1024) { // If more than 1MB was freed
                vacuumDatabase()
            }
            
            // Build output data
            val outputData = workDataOf(
                KEY_EVENTS_DELETED to totalEventsDeleted,
                KEY_PATTERNS_DELETED to totalPatternsDeleted,
                KEY_SEQUENCES_DELETED to totalSequencesDeleted,
                KEY_DB_SIZE_REDUCED to totalDbSizeReduced,
                KEY_DATABASE_SIZE_MB to dbSizeResult.currentSizeMb
            )
            
            Log.d(TAG, "CleanupWorker completed: " +
                    "$totalEventsDeleted events, $totalPatternsDeleted patterns, " +
                    "$totalSequencesDeleted sequences deleted, " +
                    "${dbSizeResult.sizeReduced / (1024 * 1024)}MB freed")
            
            Result.success(outputData)
            
        } catch (e: Exception) {
            Log.e(TAG, "CleanupWorker failed with error", e)
            
            // Cleanup failures are non-critical, retry but don't fail hard
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Delete events past 24hr TTL.
     * Returns number of events deleted.
     */
    private suspend fun deleteExpiredEvents(): CleanupResult = withContext(Dispatchers.IO) {
        try {
            val deleted = eventRepository.deleteExpiredEvents()
            CleanupResult(deleted)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete expired events", e)
            CleanupResult(0)
        }
    }
    
    /**
     * Delete patterns under 0.05 score threshold.
     * Returns number of patterns deleted.
     */
    private suspend fun deleteLowScorePatterns(): CleanupResult = withContext(Dispatchers.IO) {
        try {
            val decayedPatterns = patternRepository.getDecayedPatterns()
            var deleted = 0
            
            for (pattern in decayedPatterns) {
                // Additional check for deletion threshold
                if (pattern.decayFactor < DecayFunction.DELETION_THRESHOLD) {
                    patternRepository.scheduleForDeletion(pattern.id)
                    deleted++
                    
                    // Batch limit
                    if (deleted >= MAX_PATTERNS_PER_BATCH) break
                }
            }
            
            CleanupResult(deleted)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete low-score patterns", e)
            CleanupResult(0)
        }
    }
    
    /**
     * Delete discarded patterns from database.
     * Returns number of patterns deleted.
     */
    private suspend fun deleteDiscardedPatterns(): CleanupResult = withContext(Dispatchers.IO) {
        try {
            val deleted = patternRepository.deleteDiscardedPatterns()
            CleanupResult(deleted)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete discarded patterns", e)
            CleanupResult(0)
        }
    }
    
    /**
     * Delete sequences that have decayed below threshold.
     * Returns number of sequences deleted.
     */
    private suspend fun deleteDecayedSequences(): CleanupResult = withContext(Dispatchers.IO) {
        try {
            val now = Instant.now()
            // Delete sequences not seen in 30+ days
            val threshold = now.minusSeconds(30 * 24 * 60 * 60L).toEpochMilli()
            val deleted = sequenceRepository.deleteOldSequences(threshold)
            CleanupResult(deleted)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete decayed sequences", e)
            CleanupResult(0)
        }
    }
    
    /**
     * Enforce 200MB database size limit.
     * If over limit, delete oldest data first.
     * Returns database size information.
     */
    private suspend fun enforceDatabaseSizeLimit(): DatabaseSizeResult = 
        withContext(Dispatchers.IO) {
            try {
                val dbFile = applicationContext.getDatabasePath(behaviorDatabase.openHelper.databaseName)
                val currentSize = dbFile.length()
                val currentSizeMb = currentSize / (1024 * 1024)
                
                if (currentSizeMb <= DATABASE_SIZE_LIMIT_MB) {
                    return@withContext DatabaseSizeResult(
                        currentSizeMb = currentSizeMb,
                        currentSizeBytes = currentSize,
                        sizeReduced = 0
                    )
                }
                
                // Database is over limit - need to reduce
                val targetSize = DATABASE_SIZE_WARNING_MB * 1024 * 1024 // Target 180MB
                var sizeReduced = 0L
                
                // Strategy: Delete oldest events first
                var deletedEvents = 0
                while (dbFile.length() > targetSize && deletedEvents < 10000) {
                    val deleted = eventRepository.deleteExpiredEvents()
                    if (deleted == 0) break
                    deletedEvents += deleted
                    sizeReduced += deleted * 500L // Estimate 500 bytes per event
                }
                
                // If still over limit, delete oldest patterns
                if (dbFile.length() > targetSize) {
                    val oldPatterns = patternRepository.getActivePatterns(limit = 1000)
                        .sortedBy { it.lastSeenAt }
                        .take(50)
                    
                    for (pattern in oldPatterns) {
                        if (dbFile.length() <= targetSize) break
                        patternRepository.scheduleForDeletion(pattern.id)
                        sizeReduced += 1000L // Estimate
                    }
                }
                
                // If still over limit, delete oldest sequences
                if (dbFile.length() > targetSize) {
                    val now = Instant.now()
                    val threshold = now.minusSeconds(7 * 24 * 60 * 60L).toEpochMilli() // 7 days
                    val deleted = sequenceRepository.deleteOldSequences(threshold)
                    sizeReduced += deleted * 200L // Estimate
                }
                
                val newSizeMb = dbFile.length() / (1024 * 1024)
                DatabaseSizeResult(
                    currentSizeMb = newSizeMb,
                    currentSizeBytes = dbFile.length(),
                    sizeReduced = sizeReduced
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enforce database size limit", e)
                DatabaseSizeResult(currentSizeMb = 0, currentSizeBytes = 0, sizeReduced = 0)
            }
        }
    
    /**
     * Vacuum database to reclaim freed space.
     */
    private suspend fun vacuumDatabase() = withContext(Dispatchers.IO) {
        try {
            behaviorDatabase.openHelper.writableDatabase.apply {
                execSQL("VACUUM")
            }
            Log.d(TAG, "Database vacuum completed")
        } catch (e: Exception) {
            Log.e(TAG, "Database vacuum failed", e)
        }
    }
    
    /**
     * Check HealthGuard for system resource availability.
     */
    private fun checkHealthGuard(): Boolean {
        val healthStatus = healthGuard.check()
        
        when (healthStatus) {
            HealthStatus.BLOCKED -> {
                Log.w(TAG, "HealthGuard blocked: system resources critical")
                return false
            }
            HealthStatus.WARNING -> {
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
                
                if (availMb < MIN_RAM_THRESHOLD_MB || batteryLevel < MIN_BATTERY_THRESHOLD) {
                    Log.w(TAG, "Low resources: RAM=${availMb}MB, Battery=${batteryLevel}%")
                    return false
                }
            }
            HealthStatus.OK -> {}
        }
        
        return true
    }
    
    /**
     * Result of cleanup operation.
     */
    private data class CleanupResult(val deleted: Int)
    
    /**
     * Result of database size check.
     */
    private data class DatabaseSizeResult(
        val currentSizeMb: Long,
        val currentSizeBytes: Long,
        val sizeReduced: Long
    )
}
