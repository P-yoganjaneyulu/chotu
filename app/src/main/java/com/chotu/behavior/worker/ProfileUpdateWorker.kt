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
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.data.repository.ProfileRepository
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.engine.PredictionEngine
import com.chotu.behavior.weight.ThompsonSamplingWeightManager
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * ProfileUpdateWorker — Updates user behavior profile and pre-computes predictions.
 * 
 * Runs daily at 4 AM to:
 * 1. Update BehaviorProfile statistics
 * 2. Pre-compute predictions for common contexts
 * 3. Update Thompson Sampling weights from feedback
 * 4. Update observation day count
 * 
 * Constraints:
 * - Charging=true (requires device charging)
 * - DeviceIdle=true (only runs when device is idle)
 * 
 * This worker ensures the behavior profile is always ready for real-time predictions.
 * 
 * @see PredictionEngine for pre-computation
 * @see ThompsonSamplingWeightManager for weight updates
 */
@HiltWorker
class ProfileUpdateWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val profileRepository: ProfileRepository,
    private val eventRepository: EventRepository,
    private val habitRepository: HabitRepository,
    private val predictionEngine: PredictionEngine,
    private val weightManager: ThompsonSamplingWeightManager,
    private val healthGuard: HealthGuard
    ) : CoroutineWorker(context, params) {
    
    companion object {
        private const val TAG = "ProfileUpdateWorker"
        const val WORK_NAME = "behavior_profile_update_work"
        
        // Work data keys
        private const val KEY_PROFILE_UPDATED = "profile_updated"
        private const val KEY_PREDICTIONS_PRECOMPUTED = "predictions_precomputed"
        private const val KEY_WEIGHTS_UPDATED = "weights_updated"
        private const val KEY_EVENTS_PROCESSED = "events_processed"
        
        // Resource thresholds
        private const val MIN_BATTERY_THRESHOLD = 20
        private const val MIN_RAM_THRESHOLD_MB = 500L
        
        // Pre-computation contexts
        private val PRECOMPUTE_TIMES = listOf(
            LocalTime.of(7, 0),   // Morning
            LocalTime.of(12, 0),  // Lunch
            LocalTime.of(18, 0),  // Evening
            LocalTime.of(21, 0)   // Night
        )
        
        private val PRECOMPUTE_DAYS = listOf(
            DayOfWeek.MONDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY
        )
        
        /**
         * Create the periodic work request with daily scheduling.
         * Runs at 4 AM by setting initial delay appropriately.
         */
        fun createWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()
            
            return PeriodicWorkRequestBuilder<ProfileUpdateWorker>(
                24, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .addTag(WORK_NAME)
                .setInitialDelay(calculateDelayTo4AM(), TimeUnit.MILLISECONDS)
                .build()
        }
        
        /**
         * Calculate delay to 4 AM.
         */
        private fun calculateDelayTo4AM(): Long {
            val now = java.time.LocalDateTime.now()
            val target = now.toLocalDate().atTime(4, 0)
            
            val targetInstant = if (target.isAfter(now)) {
                target
            } else {
                target.plusDays(1)
            }
            
            return java.time.Duration.between(now, targetInstant).toMillis()
        }
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting ProfileUpdateWorker...")
        
        // Check HealthGuard
        if (!checkHealthGuard()) {
            Log.w(TAG, "HealthGuard check failed, aborting work")
            return@withContext Result.failure()
        }
        
        try {
            // 1. Get or create profile
            var profile = profileRepository.getProfile()
            if (profile == null) {
                profile = createDefaultProfile()
                profileRepository.upsertProfile(profile)
                Log.d(TAG, "Created new behavior profile")
            }
            
            // 2. Update profile statistics
            val updateResult = updateProfileStatistics(profile)
            Log.d(TAG, "Profile statistics updated: ${updateResult.eventsProcessed} events processed")
            
            // 3. Update Thompson Sampling weights
            val weightUpdateResult = updateThompsonSamplingWeights(profile)
            Log.d(TAG, "Thompson Sampling weights updated: ${weightUpdateResult.contextsUpdated} contexts")
            
            // 4. Pre-compute predictions for common contexts
            val predictionsPrecomputed = precomputePredictions(profile)
            Log.d(TAG, "Pre-computed ${predictionsPrecomputed} predictions")
            
            // 5. Increment observation day
            profileRepository.incrementObservationDay()
            
            // Build output data
            val outputData = workDataOf(
                KEY_PROFILE_UPDATED to true,
                KEY_PREDICTIONS_PRECOMPUTED to predictionsPrecomputed,
                KEY_WEIGHTS_UPDATED to (weightUpdateResult.contextsUpdated > 0),
                KEY_EVENTS_PROCESSED to updateResult.eventsProcessed
            )
            
            Log.d(TAG, "ProfileUpdateWorker completed successfully")
            Result.success(outputData)
            
        } catch (e: Exception) {
            Log.e(TAG, "ProfileUpdateWorker failed with error", e)
            
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
    
    /**
     * Create default behavior profile.
     */
    private fun createDefaultProfile(): BehaviorProfile {
        return BehaviorProfile(
            userId = java.util.UUID.randomUUID().toString(),
            explorationRate = 0.30f,
            lastWeightUpdate = Instant.now(),
            consentLedger = BehaviorProfile.ConsentLedger(
                behaviorTrackingConsent = false,
                learningFromAcceptances = true,
                learningFromRejections = true,
                locationBasedPredictions = false,
                appUsagePatterns = true,
                notificationPatterns = true
            ),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now(),
            observationDays = 0,
            totalEventsProcessed = 0
        )
    }
    
    /**
     * Update profile statistics.
     * Returns statistics about the update.
     */
    private suspend fun updateProfileStatistics(profile: BehaviorProfile): ProfileUpdateResult = 
        withContext(Dispatchers.IO) {
            try {
                // Count recent events
                val todayEvents = eventRepository.countTodayEvents()
                val weeklyEvents = eventRepository.countSince(
                    Instant.now().minusSeconds(7 * 24 * 60 * 60)
                )
                
                // Update profile with new counts
                val updatedProfile = profile.copy(
                    lastUpdated = Instant.now(),
                    totalEventsProcessed = profile.totalEventsProcessed + todayEvents
                )
                
                profileRepository.updateProfile(updatedProfile)
                
                // Update event count
                profileRepository.incrementEventCount(todayEvents)
                
                ProfileUpdateResult(
                    eventsProcessed = todayEvents,
                    weeklyEvents = weeklyEvents,
                    totalEvents = updatedProfile.totalEventsProcessed
                )
            } catch (e: Exception) {
                Log.e(TAG, "Profile statistics update failed", e)
                ProfileUpdateResult(0, 0, 0)
            }
        }
    
    /**
     * Update Thompson Sampling weights from recent feedback.
     * Returns result about weight updates.
     */
    private suspend fun updateThompsonSamplingWeights(
        profile: BehaviorProfile
    ): WeightUpdateResult = withContext(Dispatchers.IO) {
        try {
            var contextsUpdated = 0
            
            // Update weights for each time context
            for (timeContext in ThompsonSamplingWeightManager.Companion.TimeContextType.entries) {
                // Get recent habits for this context
                val habits = habitRepository.getTop20Habits()
                
                if (habits.isNotEmpty()) {
                    // Calculate average performance for this context
                    val avgSuccess = habits.map { it.confidenceScore.bayesian }.average().toFloat()
                    
                    // Create mock feature map (in production, track actual features)
                    val features = mapOf(
                        ThompsonSamplingWeightManager.DIMENSION_FREQUENCY to avgSuccess,
                        ThompsonSamplingWeightManager.DIMENSION_RECENCY to 0.5f,
                        ThompsonSamplingWeightManager.DIMENSION_CONSISTENCY to 0.5f
                    )
                    
                    // Update weights based on performance
                    weightManager.updateWeights(
                        profile = profile,
                        contextType = timeContext,
                        features = features,
                        wasAccepted = avgSuccess > 0.5f,
                        wasShown = true
                    )
                    
                    contextsUpdated++
                }
            }
            
            // Update profile with new exploration rate
            val newExplorationRate = calculateExplorationRate(profile.observationDays)
            profileRepository.updateExplorationRate(newExplorationRate)
            
            WeightUpdateResult(contextsUpdated)
        } catch (e: Exception) {
            Log.e(TAG, "Thompson Sampling weight update failed", e)
            WeightUpdateResult(0)
        }
    }
    
    /**
     * Calculate exploration rate based on profile age.
     */
    private fun calculateExplorationRate(observationDays: Int): Float {
        return when {
            observationDays < 7 -> 0.30f   // Day 1-7: 30%
            observationDays < 14 -> 0.15f  // Day 7-14: 15%
            observationDays < 30 -> 0.08f   // Day 14-30: 8%
            else -> 0.05f                    // Day 30+: 5%
        }
    }
    
    /**
     * Pre-compute predictions for common contexts.
     * Returns number of predictions pre-computed.
     */
    private suspend fun precomputePredictions(profile: BehaviorProfile): Int = 
        withContext(Dispatchers.Default) {
            try {
                var predictionsCount = 0
                
                // Pre-compute for each time slot
                for (time in PRECOMPUTE_TIMES) {
                    for (day in PRECOMPUTE_DAYS) {
                        try {
                            // Create context for prediction
                            val context = createPredictionContext(time, day)
                            
                            // Pre-compute prediction (store in cache/prediction engine)
                            predictionEngine.predictNext(context)
                            
                            predictionsCount++
                        } catch (e: Exception) {
                            Log.w(TAG, "Pre-computation failed for $time on $day", e)
                        }
                    }
                }
                
                predictionsCount
            } catch (e: Exception) {
                Log.e(TAG, "Pre-computation failed", e)
                0
            }
        }
    
    /**
     * Create prediction context for a specific time and day.
     */
    private fun createPredictionContext(
        time: LocalTime,
        day: DayOfWeek
    ): com.chotu.behavior.domain.model.BehaviorContext {
        return com.chotu.behavior.domain.model.BehaviorContext(
            timestamp = Instant.now(),
            currentTime = time,
            dayOfWeek = day,
            timeSlot = AbstractedEvent.TimeSlot.MORNING,
            previousAppPackageHash = null,
            recentNotifications = emptyList(),
            recentCalls = emptyList(),
            currentLocationType = com.chotu.behavior.domain.model.Event.LocationType.UNKNOWN,
            topPredictions = emptyList(),
            userBehaviorSummary = com.chotu.behavior.domain.model.BehaviorContext.UserBehaviorSummary(
                top3Apps = emptyList(),
                peakUsageTime = LocalTime.of(8, 0),
                preferredTimeSlot = AbstractedEvent.TimeSlot.MORNING,
                habitCount = 0,
                learningProgress = 0f,
                profileAgeDays = 0
            )
        )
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
     * Result of profile statistics update.
     */
    private data class ProfileUpdateResult(
        val eventsProcessed: Int,
        val weeklyEvents: Int,
        val totalEvents: Long
    )
    
    /**
     * Result of weight update.
     */
    private data class WeightUpdateResult(
        val contextsUpdated: Int
    )
}
