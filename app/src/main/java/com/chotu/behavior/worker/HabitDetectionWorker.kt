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
import com.chotu.behavior.algorithm.PatternPromotionEngine
import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.data.repository.PatternRepository
import com.chotu.behavior.data.repository.ProfileRepository
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * HabitDetectionWorker — Promotes patterns to habits using PatternPromotionEngine.
 * 
 * Runs daily at 3 AM to:
 * 1. Evaluate patterns for promotion to habits
 * 2. Apply decay to existing habits
 * 3. Demote habits that have lost confidence
 * 4. Manage habit capacity limits
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=true (only runs when device is idle)
 * 
 * Note: This is a daily worker, so constraints are stricter than hourly workers.
 * 
 * @see PatternPromotionEngine for promotion criteria
 * @see DecayFunction for habit aging
 */
@HiltWorker
class HabitDetectionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val patternRepository: PatternRepository,
    private val habitRepository: HabitRepository,
    private val profileRepository: ProfileRepository,
    private val patternPromotionEngine: PatternPromotionEngine,
    private val healthGuard: HealthGuard
    ) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "HabitDetectionWorker"
        const val WORK_NAME = "behavior_habit_detection_work"
        
        // Work data keys
        private const val KEY_PATTERNS_EVALUATED = "patterns_evaluated"
        private const val KEY_PATTERNS_PROMOTED = "patterns_promoted"
        private const val KEY_HABITS_DECAYED = "habits_decayed"
        private const val KEY_HABITS_DEMOTED = "habits_demoted"
        
        // Resource thresholds (stricter for daily work)
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Maximum habits allowed
        private const val MAX_HABITS = 50
        
        /**
         * Create the periodic work request with daily scheduling.
         * Runs at 3 AM by setting initial delay appropriately.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()
            
            return PeriodicWorkRequestBuilder<HabitDetectionWorker>(
                24, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .setInitialDelay(calculateDelayTo3AM(), TimeUnit.MILLISECONDS)
                .build()
        }
        
        /**
         * Calculate delay to 3 AM.
         */
        private fun calculateDelayTo3AM(): Long {
            val now = java.time.LocalDateTime.now()
            val target = now.toLocalDate().atTime(3, 0)
            
            val targetInstant = if (target.isAfter(now)) {
                target
            } else {
                target.plusDays(1)
            }
            
            return java.time.Duration.between(now, targetInstant).toMillis()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting HabitDetectionWorker...")
        
        // Check HealthGuard - stricter checks for daily work
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            val now = Instant.now()
            val profile = profileRepository.getProfile()
            val profileAgeDays = profile?.observationDays ?: 0
            
            // 1. Get patterns needing evaluation
            val patternsToEvaluate = patternRepository.getPatternsNeedingEvaluation()
            Log.d(TAG, "Evaluating ${patternsToEvaluate.size} patterns for promotion")
            
            // 2. Evaluate and promote patterns
            val promotionResult = evaluateAndPromotePatterns(patternsToEvaluate, profileAgeDays, now)
            Log.d(TAG, "Promotion result: ${promotionResult.promoted} promoted, " +
                    "${promotionResult.discarded} discarded")
            
            // 3. Apply decay to existing habits
            val decayResult = applyDecayToHabits(now)
            Log.d(TAG, "Decay result: ${decayResult.first} habits decayed, " +
                    "${decayResult.second} habits removed")
            
            // 4. Demote low-confidence habits
            val demotionResult = demoteLowConfidenceHabits()
            Log.d(TAG, "Demotion result: ${demotionResult} habits demoted")
            
            // 5. Update profile habit count
            val habitCount = habitRepository.getHabitCount()
            profileRepository.updateHabitCount(habitCount)
            
            // Build output data
            val outputData = workDataOf(
                KEY_PATTERNS_EVALUATED to patternsToEvaluate.size,
                KEY_PATTERNS_PROMOTED to promotionResult.promoted,
                KEY_HABITS_DECAYED to decayResult.first,
                KEY_HABITS_DEMOTED to demotionResult
            )
            
            Log.d(TAG, "HabitDetectionWorker completed successfully")
            Result.success(outputData)
            
        } catch (e: Exception) {
            Log.e(TAG, "HabitDetectionWorker failed with error", e)
            
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Evaluate patterns and promote to habits.
     * Returns promotion statistics.
     */
    private suspend fun evaluateAndPromotePatterns(
        patterns: List<com.chotu.behavior.domain.model.Pattern>,
        profileAgeDays: Int,
        now: Instant
    ): PromotionResult = withContext(Dispatchers.IO) {
        var promoted = 0
        var discarded = 0
        
        // Get current habits for capacity management
        val currentHabits = habitRepository.getTop20Habits()
        
        for (pattern in patterns) {
            val result = patternPromotionEngine.evaluateForPromotion(
                pattern = pattern,
                profileAgeDays = profileAgeDays,
                currentTime = now
            )
            
            when (result) {
                is PatternPromotionEngine.PromotionResult.Promote -> {
                    // Check capacity
                    if (currentHabits.size >= MAX_HABITS) {
                        // Find lowest confidence habit to demote
                        val lowestHabit = currentHabits.minByOrNull { 
                            it.confidenceScore.bayesian 
                        }
                        
                        if (lowestHabit != null && 
                            lowestHabit.confidenceScore.bayesian < result.habit.confidenceScore.bayesian) {
                            // Demote old habit
                            val demotedPattern = patternPromotionEngine.demoteHabit(lowestHabit)
                            patternRepository.savePattern(demotedPattern)
                            habitRepository.deleteHabit(lowestHabit.id)
                        } else {
                            // Not enough room, skip promotion
                            discarded++
                            continue
                        }
                    }
                    
                    // Save new habit
                    habitRepository.saveHabit(result.habit)
                    
                    // Update pattern status
                    patternRepository.updatePatternStatus(
                        pattern.id,
                        com.chotu.behavior.domain.model.Pattern.PatternStatus.STABLE
                    )
                    
                    promoted++
                }
                
                is PatternPromotionEngine.PromotionResult.Discarded -> {
                    patternRepository.scheduleForDeletion(pattern.id)
                    discarded++
                }
                
                is PatternPromotionEngine.PromotionResult.Observe -> {
                    // Keep observing - no action needed
                }
            }
        }
        
        PromotionResult(promoted, discarded)
    }
    
    /**
     * Apply decay to existing habits.
     * Returns pair of (habits decayed, habits removed).
     */
    private suspend fun applyDecayToHabits(now: Instant): Pair<Int, Int> = 
        withContext(Dispatchers.IO) {
            try {
                val topHabits = habitRepository.getTop20Habits()
                var decayed = 0
                var removed = 0
                
                for (habit in topHabits) {
                    val decayFactor = DecayFunction.calculate(
                        habit.lastTriggeredAt ?: habit.promotionTimestamp,
                        now,
                        habit.decayHalfLifeDays.toFloat()
                    )
                    
                    // Update decay in repository
                    habitRepository.updateHabitDecay(habit.id, decayFactor)
                    
                    if (decayFactor < DecayFunction.DELETION_THRESHOLD) {
                        habitRepository.deleteHabit(habit.id)
                        removed++
                    } else {
                        decayed++
                    }
                }
                
                Pair(decayed, removed)
            } catch (e: Exception) {
                Log.e(TAG, "Habit decay failed", e)
                Pair(0, 0)
            }
        }
    
    /**
     * Demote habits that have lost confidence.
     */
    private suspend fun demoteLowConfidenceHabits(): Int = withContext(Dispatchers.IO) {
        try {
            val topHabits = habitRepository.getTop20Habits()
            var demoted = 0
            
            for (habit in topHabits) {
                // Demotion threshold: confidence below 0.5
                if (habit.confidenceScore.bayesian < 0.5f) {
                    val demotedPattern = patternPromotionEngine.demoteHabit(habit)
                    patternRepository.savePattern(demotedPattern)
                    habitRepository.deleteHabit(habit.id)
                    demoted++
                }
            }
            
            demoted
        } catch (e: Exception) {
            Log.e(TAG, "Habit demotion failed", e)
            0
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
     * Data class for promotion results.
     */
    private data class PromotionResult(val promoted: Int, val discarded: Int)
}
