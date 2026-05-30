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
import com.chotu.behavior.algorithm.EventClusterer
import com.chotu.behavior.algorithm.TemporalPatternDetector
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.data.repository.PatternRepository
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Pattern
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * PatternEngineWorker — Detects and updates behavioral patterns.
 * 
 * Runs every 30 minutes to:
 * 1. Run EventClusterer on last 24 hours of events
 * 2. Run TemporalPatternDetector for recurring behaviors
 * 3. Update pattern scores with decay function
 * 4. Save/update patterns in database
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=true (only runs when device is idle)
 * - BatteryNotLow=true (won't run on low battery)
 * 
 * @see EventClusterer for clustering algorithm
 * @see TemporalPatternDetector for circular statistics
 * @see DecayFunction for pattern aging
 */
@HiltWorker
class PatternEngineWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val eventRepository: EventRepository,
    private val patternRepository: PatternRepository,
    private val eventClusterer: EventClusterer,
    private val temporalPatternDetector: TemporalPatternDetector,
    private val healthGuard: HealthGuard
) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "PatternEngineWorker"
        const val WORK_NAME = "behavior_pattern_engine_work"
        
        // Resource thresholds
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Pattern detection window
        private const val PATTERN_WINDOW_HOURS = 24
        
        /**
         * Create the periodic work request with constraints.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .build()
            
            return PeriodicWorkRequestBuilder<PatternEngineWorker>(
                30, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .build()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting PatternEngineWorker...")
        
        // Check HealthGuard
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            val now = Instant.now()
            
            // 1. Get events from last 24 hours
            val recentEvents = eventRepository.getRecentEvents(PATTERN_WINDOW_HOURS)
            Log.d(TAG, "Processing ${recentEvents.size} events from last $PATTERN_WINDOW_HOURS hours")
            
            if (recentEvents.size < 10) {
                Log.d(TAG, "Insufficient events for pattern detection")
                return@withContext Result.success()
            }
            
            // 2. Run EventClusterer
            val clusterResults = runEventClustering(recentEvents)
            Log.d(TAG, "Clustering complete: ${clusterResults.first} clusters, " +
                    "${clusterResults.second} events processed")
            
            // 3. Run TemporalPatternDetector
            val temporalPatterns = runTemporalPatternDetection(recentEvents)
            Log.d(TAG, "Temporal pattern detection: ${temporalPatterns.size} patterns detected")
            
            // 4. Apply decay to existing patterns
            val decayResult = applyDecayToPatterns(now)
            Log.d(TAG, "Decay applied to ${decayResult.first} patterns, " +
                    "${decayResult.second} patterns deleted")
            
            // 5. Save/update patterns
            if (clusterResults.first > 0 || temporalPatterns.isNotEmpty()) {
                savePatterns(clusterResults.first, temporalPatterns)
            }
            
            Log.d(TAG, "PatternEngineWorker completed successfully")
            Result.success()
            
        } catch (e: Exception) {
            Log.e(TAG, "PatternEngineWorker failed with error", e)
            
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Run event clustering algorithm.
     * Returns pair of (cluster count, events processed).
     */
    private suspend fun runEventClustering(
        events: List<AbstractedEvent>
    ): Pair<Int, Int> = withContext(Dispatchers.Default) {
        try {
            val centroids = eventClusterer.getCentroids()
            val updatedCentroids = eventClusterer.incrementalUpdate(centroids, events)
            
            // Check memory budget
            if (!eventClusterer.isWithinMemoryBudget()) {
                Log.w(TAG, "Clusterer exceeded memory budget, resetting")
                eventClusterer.reset()
            }
            
            Pair(updatedCentroids.size, events.size)
        } catch (e: Exception) {
            Log.e(TAG, "Clustering failed", e)
            Pair(0, 0)
        }
    }
    
    /**
     * Run temporal pattern detection.
     */
    private suspend fun runTemporalPatternDetection(
        events: List<AbstractedEvent>
    ): List<Pattern> = withContext(Dispatchers.Default) {
        try {
            // Group events by type and detect temporal patterns
            val eventsByType = events.groupBy { it.eventType }
            val detectedPatterns = mutableListOf<Pattern>()
            
            for ((eventType, typeEvents) in eventsByType) {
                if (typeEvents.size < 3) continue
                
                val timestamps = typeEvents.map { it.timestamp }
                val temporalPattern = temporalPatternDetector.detectTimePattern(timestamps)
                
                // Only create pattern if significant
                if (temporalPattern.isSignificant) {
                    val pattern = Pattern(
                        patternType = Pattern.PatternType.TIME_OF_DAY,
                        confidenceRaw = 1f - temporalPattern.circularConfidence,
                        timeSlot = typeEvents.first().timeSlot,
                        dayOfWeekMask = temporalPattern.dayOfWeekMask,
                        averageTime = temporalPattern.meanTime,
                        circularConfidence = 1f - temporalPattern.circularConfidence,
                        firstSeenAt = timestamps.minOrNull() ?: Instant.now(),
                        lastSeenAt = timestamps.maxOrNull() ?: Instant.now(),
                        observationCount = typeEvents.size,
                        status = Pattern.PatternStatus.DETECTED
                    )
                    detectedPatterns.add(pattern)
                }
            }
            
            detectedPatterns
        } catch (e: Exception) {
            Log.e(TAG, "Temporal pattern detection failed", e)
            emptyList()
        }
    }
    
    /**
     * Apply decay function to existing patterns.
     * Returns pair of (patterns updated, patterns deleted).
     */
    private suspend fun applyDecayToPatterns(now: Instant): Pair<Int, Int> = 
        withContext(Dispatchers.IO) {
            try {
                val activePatterns = patternRepository.getActivePatterns(limit = 500)
                var updated = 0
                var deleted = 0
                
                for (pattern in activePatterns) {
                    val decayFactor = DecayFunction.calculate(
                        pattern.lastSeenAt,
                        now,
                        getHalfLifeForPattern(pattern)
                    )
                    
                    if (DecayFunction.shouldDelete(decayFactor)) {
                        patternRepository.scheduleForDeletion(pattern.id)
                        deleted++
                    } else {
                        val newConfidence = pattern.confidenceRaw * decayFactor
                        patternRepository.updateConfidence(
                            pattern.id,
                            newConfidence,
                            decayFactor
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
     * Get appropriate half-life based on pattern frequency.
     */
    private fun getHalfLifeForPattern(pattern: Pattern): Float {
        val daysSinceFirst = java.time.Duration.between(
            pattern.firstSeenAt, Instant.now()
        ).toDays()
        
        if (daysSinceFirst <= 0) return DecayFunction.DAILY_PATTERN_HALF_LIFE.toFloat()
        
        val weeklyFrequency = pattern.observationCount.toFloat() / daysSinceFirst * 7
        return DecayFunction.getHalfLifeForPattern(weeklyFrequency).toFloat()
    }
    
    /**
     * Save detected patterns to repository.
     */
    private suspend fun savePatterns(
        clusterCount: Int,
        temporalPatterns: List<Pattern>
    ): Unit = withContext(Dispatchers.IO) {
        try {
            if (temporalPatterns.isNotEmpty()) {
                patternRepository.savePatterns(temporalPatterns)
                Log.d(TAG, "Saved ${temporalPatterns.size} temporal patterns")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save patterns", e)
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
                    return false
                }
            }
            HealthStatus.OK -> {}
        }
        
        return true
    }
}
