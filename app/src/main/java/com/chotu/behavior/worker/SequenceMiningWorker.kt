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
import com.chotu.behavior.algorithm.DecayFunction
import com.chotu.behavior.algorithm.SequenceMiner
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.data.repository.SequenceRepository
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * SequenceMiningWorker — Mines app sequence patterns using BIDE algorithm.
 * 
 * Runs every 2 hours to:
 * 1. Read events from last 24 hours
 * 2. Run BIDE Sequence Miner
 * 3. Update sequence support counts
 * 4. Save new sequences to database
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=true (only runs when device is idle)
 * - BatteryNotLow=true (won't run on low battery)
 * 
 * @see SequenceMiner for BIDE algorithm implementation
 */
@HiltWorker
class SequenceMiningWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val eventRepository: EventRepository,
    private val sequenceRepository: SequenceRepository,
    private val sequenceMiner: SequenceMiner,
    private val healthGuard: HealthGuard
) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "SequenceMiningWorker"
        const val WORK_NAME = "behavior_sequence_mining_work"
        
        // Resource thresholds
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Sequence mining window
        private const val MINING_WINDOW_HOURS = 24
        
        // Decay threshold for deleting old sequences
        private const val DECAY_THRESHOLD = 0.05f
        
        /**
         * Create the periodic work request with constraints.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .build()
            
            return PeriodicWorkRequestBuilder<SequenceMiningWorker>(
                2, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .build()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting SequenceMiningWorker...")
        
        // Check HealthGuard
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            val now = Instant.now()
            
            // 1. Get events from last 24 hours
            val events = eventRepository.getRecentEvents(MINING_WINDOW_HOURS)
            Log.d(TAG, "Retrieved ${events.size} events for sequence mining")
            
            if (events.size < 10) {
                Log.d(TAG, "Insufficient events for sequence mining")
                return@withContext Result.success()
            }
            
            // 2. Run BIDE Sequence Miner
            val minedSequences = runSequenceMining(events)
            Log.d(TAG, "Mined ${minedSequences.size} frequent sequences")
            
            // 3. Apply decay to existing sequences
            val decayResult = applyDecayToSequences(now)
            Log.d(TAG, "Decay applied: ${decayResult.first} updated, ${decayResult.second} deleted")
            
            // 4. Save/update mined sequences
            if (minedSequences.isNotEmpty()) {
                sequenceRepository.saveSequences(minedSequences)
                Log.d(TAG, "Saved ${minedSequences.size} new sequences")
            }
            
            // 5. Update support counts for existing sequences
            updateExistingSequenceSupport(events)
            
            Log.d(TAG, "SequenceMiningWorker completed successfully")
            Result.success()
            
        } catch (e: Exception) {
            Log.e(TAG, "SequenceMiningWorker failed with error", e)
            
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Run BIDE sequence mining algorithm.
     */
    private suspend fun runSequenceMining(
        events: List<com.chotu.behavior.domain.model.AbstractedEvent>
    ): List<com.chotu.behavior.domain.model.Sequence> = withContext(Dispatchers.Default) {
        try {
            // Sort events by timestamp
            val sortedEvents = events.sortedBy { it.timestamp }
            
            // Apply sliding window if needed
            val processedEvents = sequenceMiner.applySlidingWindow(sortedEvents)
            
            // Mine sequences using BIDE algorithm
            val minedSequences = sequenceMiner.mineSequences(processedEvents)
            
            // Update existing sequences with new observations
            minedSequences.map { sequence ->
                sequence.copy(
                    lastSeenAt = Instant.now().toEpochMilli(),
                    support = sequence.support + 1
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Sequence mining failed", e)
            emptyList()
        }
    }
    
    /**
     * Apply decay to existing sequences.
     * Returns pair of (sequences updated, sequences deleted).
     */
    private suspend fun applyDecayToSequences(now: Instant): Pair<Int, Int> = 
        withContext(Dispatchers.IO) {
            try {
                // Threshold for decay calculation (30 days)
                val decayThreshold = now.minusSeconds(30 * 24 * 60 * 60L)
                    .toEpochMilli()
                
                // Get recent sequences
                val recentSequences = sequenceRepository.getRecentSequences(limit = 500)
                var updated = 0
                var deleted = 0
                
                for (sequence in recentSequences) {
                    val daysSince = java.time.Duration.between(
                        Instant.ofEpochMilli(sequence.lastSeenAt),
                        now
                    ).toDays()
                    
                    val decayFactor = DecayFunction.calculateFromDays(
                        daysSince.toFloat(),
                        DecayFunction.WEEKLY_PATTERN_HALF_LIFE.toFloat()
                    )
                    
                    if (decayFactor < DECAY_THRESHOLD) {
                        sequenceRepository.deleteSequence(sequence.id)
                        deleted++
                    } else {
                        val newConfidence = sequence.confidence * decayFactor
                        sequenceRepository.updateSequenceStats(
                            sequence.id,
                            sequence.support,
                            newConfidence,
                            sequence.lastSeenAt
                        )
                        updated++
                    }
                }
                
                Pair(updated, deleted)
            } catch (e: Exception) {
                Log.e(TAG, "Decay application failed", e)
                Pair(0, 0)
            }
        }
    
    /**
     * Update support counts for existing sequences based on current events.
     */
    private suspend fun updateExistingSequenceSupport(
        events: List<com.chotu.behavior.domain.model.AbstractedEvent>
    ) = withContext(Dispatchers.IO) {
        try {
            // Get existing sequences
            val existingSequences = sequenceRepository.getRecentSequences(limit = 100)
            
            for (sequence in existingSequences) {
                // Count how many times this sequence appears in recent events
                val supportCount = countSequenceOccurrences(sequence, events)
                
                if (supportCount > 0) {
                    val newSupport = sequence.support + supportCount
                    val newConfidence = newSupport.toFloat() / (newSupport + 10)
                    
                    sequenceRepository.updateSequenceStats(
                        sequence.id,
                        newSupport,
                        newConfidence,
                        Instant.now().toEpochMilli()
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Support count update failed", e)
        }
    }
    
    /**
     * Count how many times a sequence appears in events.
     */
    private fun countSequenceOccurrences(
        sequence: com.chotu.behavior.domain.model.Sequence,
        events: List<com.chotu.behavior.domain.model.AbstractedEvent>
    ): Int {
        if (sequence.steps.isEmpty()) return 0
        
        val packageHashes = events.map { it.sourcePackageHash }
        var count = 0
        
        // Create pattern from sequence
        val pattern = sequence.steps.map { it.sourcePackageHash }
        
        // Count occurrences
        var index = 0
        while (index <= packageHashes.size - pattern.size) {
            var match = true
            for (i in pattern.indices) {
                if (packageHashes[index + i] != pattern[i]) {
                    match = false
                    break
                }
            }
            if (match) count++
            index++
        }
        
        return count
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
                    return false
                }
            }
            HealthStatus.OK -> {}
        }
        
        return true
    }
}
