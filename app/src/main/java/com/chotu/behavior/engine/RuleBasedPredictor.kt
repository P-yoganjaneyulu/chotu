package com.chotu.behavior.engine

import com.chotu.behavior.coldstart.ColdStartStrategy
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.PredictionResult
import com.chotu.behavior.weight.WeightedPredictionScorer
import java.time.DayOfWeek
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Time/location rule-based predictor.
 * 
 * Uses ColdStartStrategy priors for Day 1 users and BehaviorProfile.appUsageByTimeSlot
 * for learned patterns. This predictor is Day 1 ready without requiring ML model training.
 * 
 * Confidence range: 0.5-0.7
 */
@Singleton
class RuleBasedPredictor @Inject constructor(
    private val coldStartStrategy: ColdStartStrategy,
    private val weightedScorer: WeightedPredictionScorer
) {
    
    companion object {
        /** Minimum confidence for cold start predictions */
        const val COLD_START_MIN_CONFIDENCE = 0.50f
        
        /** Maximum confidence for cold start predictions */
        const val COLD_START_MAX_CONFIDENCE = 0.70f
        
        /** Time slot weight factor */
        const val TIME_SLOT_WEIGHT = 0.4f
        
        /** Day of week weight factor */
        const val DAY_WEIGHT = 0.3f
        
        /** Location weight factor */
        const val LOCATION_WEIGHT = 0.3f
        
        /** Default top apps to return per time slot */
        const val DEFAULT_TOP_APPS = 3
    }
    
    /**
     * Predict apps/actions based on current context using rule-based approach.
     * 
     * @param context Current behavior context
     * @return List of prediction results
     */
    fun predict(context: BehaviorContext): List<PredictionResult> {
        val startTime = System.currentTimeMillis()
        
        val predictions = mutableListOf<PredictionResult>()
        
        // 1. Get cold start priors for Day 1
        val coldStartHabits = coldStartStrategy.getColdStartPredictions(
            timeSlot = context.timeSlot,
            dayOfWeek = context.dayOfWeek
        )
        
        // 2. Convert cold start habits to predictions
        coldStartHabits.forEach { habit ->
            predictions.add(createPredictionFromHabit(habit, context, startTime))
        }
        
        // 3. If we have a profile with learned patterns, use them
        // (This would be populated from BehaviorProfile.appUsageByTimeSlot in real usage)
        // For now, rely on cold start strategies
        
        // 4. Boost predictions that match current context well
        val boostedPredictions = predictions.map { prediction ->
            boostForContextMatch(prediction, context)
        }
        
        return boostedPredictions.sortedByDescending { it.confidence.bayesian }
    }
    
    /**
     * Get top apps for a specific time slot.
     * Useful for quick lookups without full context.
     * 
     * @param timeSlot The time slot to query
     * @return List of habits for this time slot
     */
    fun getTopAppsForTimeSlot(timeSlot: AbstractedEvent.TimeSlot): List<Habit> {
        return coldStartStrategy.getColdStartPredictions(
            timeSlot = timeSlot,
            dayOfWeek = DayOfWeek.MONDAY // Default to Monday, use getTopAppsForDay for specific day
        )
    }
    
    /**
     * Get top apps for a specific day of week.
     * Combines time slot predictions with day-of-week filtering.
     * 
     * @param dayOfWeek The day to query
     * @return List of habits for this day
     */
    fun getTopAppsForDay(dayOfWeek: DayOfWeek): List<Habit> {
        val allHabits = mutableListOf<Habit>()
        
        // Query all time slots and filter by day
        AbstractedEvent.TimeSlot.entries.forEach { timeSlot ->
            val habits = coldStartStrategy.getColdStartPredictions(
                timeSlot = timeSlot,
                dayOfWeek = dayOfWeek
            )
            allHabits.addAll(habits)
        }
        
        // Remove duplicates and sort by confidence
        return allHabits.distinctBy { it.id }
            .sortedByDescending { it.confidenceScore.bayesian }
            .take(DEFAULT_TOP_APPS * 2) // Get more, will be filtered by context later
    }
    
    /**
     * Get apps ranked by time slot preference from profile.
     * 
     * @param timeSlotPreferences Map of time slot to preference score
     * @return Map of app category to combined score
     */
    fun getAppsByTimeSlotPreference(
        timeSlotPreferences: Map<AbstractedEvent.TimeSlot, Float>
    ): Map<AbstractedEvent.AppCategory, Float> {
        // This would combine cold start priors with learned preferences
        val coldStartRankings = coldStartStrategy.initializeIndianAppRankings()
        
        return coldStartRankings.mapValues { (category, baseScore) ->
            // Weight by time slot preference
            val timeSlotPref = timeSlotPreferences.entries.maxByOrNull { 
                calculateTimeSlotRelevance(it.key) 
            }?.value ?: 0.5f
            
            baseScore * (0.5f + timeSlotPref * 0.5f)
        }.toSortedMap(compareByDescending { coldStartRankings[it] ?: 0f })
    }
    
    /**
     * Calculate time slot relevance score.
     */
    private fun calculateTimeSlotRelevance(timeSlot: AbstractedEvent.TimeSlot): Float {
        return when (timeSlot) {
            AbstractedEvent.TimeSlot.EARLY_MORNING -> 0.7f
            AbstractedEvent.TimeSlot.MORNING -> 0.8f
            AbstractedEvent.TimeSlot.LATE_MORNING -> 0.5f
            AbstractedEvent.TimeSlot.MIDDAY -> 0.6f
            AbstractedEvent.TimeSlot.AFTERNOON -> 0.5f
            AbstractedEvent.TimeSlot.EVENING -> 0.9f
            AbstractedEvent.TimeSlot.NIGHT -> 0.85f
            AbstractedEvent.TimeSlot.LATE_NIGHT -> 0.3f
        }
    }
    
    /**
     * Create a prediction result from a habit.
     */
    private fun createPredictionFromHabit(
        habit: Habit,
        context: BehaviorContext,
        startTime: Long
    ): PredictionResult {
        // Adjust confidence based on cold start range
        val adjustedConfidence = habit.confidenceScore.bayesian.coerceIn(
            COLD_START_MIN_CONFIDENCE,
            COLD_START_MAX_CONFIDENCE
        )
        
        return PredictionResult(
            predictionId = "rule_${habit.id}_${System.currentTimeMillis()}",
            action = habit.predictedAction,
            confidence = ConfidenceScore(
                raw = habit.confidenceScore.raw,
                bayesian = adjustedConfidence,
                prior = habit.confidenceScore.prior,
                alpha = habit.confidenceScore.alpha,
                beta = habit.confidenceScore.beta,
                effectiveSampleSize = habit.confidenceScore.effectiveSampleSize,
                confidenceLevel = when {
                    adjustedConfidence >= 0.65f -> ConfidenceScore.ConfidenceLevel.HIGH
                    adjustedConfidence >= 0.55f -> ConfidenceScore.ConfidenceLevel.MEDIUM
                    else -> ConfidenceScore.ConfidenceLevel.LOW
                }
            ),
            contributingHabits = listOf(habit.id),
            featureAttributions = mapOf(
                "timeSlot" to TIME_SLOT_WEIGHT,
                "dayOfWeek" to DAY_WEIGHT,
                "location" to LOCATION_WEIGHT,
                "coldStartPrior" to 1.0f
            ),
            context = PredictionResult.PredictionContext(
                timeSlot = context.timeSlot,
                dayOfWeek = context.dayOfWeek,
                locationType = context.currentLocationType,
                minutesSinceLastAppLaunch = null,
                lastAppCategory = context.appCategory
            ),
            modelSource = PredictionResult.ModelSource.RULE_ENGINE,
            latencyMs = System.currentTimeMillis() - startTime
        )
    }
    
    /**
     * Boost prediction confidence based on context match.
     */
    private fun boostForContextMatch(
        prediction: PredictionResult,
        context: BehaviorContext
    ): PredictionResult {
        var boostFactor = 0f
        
        // Check time slot match
        if (prediction.context.timeSlot == context.timeSlot) {
            boostFactor += TIME_SLOT_WEIGHT * 0.1f
        }
        
        // Check day of week match
        if (prediction.context.dayOfWeek == context.dayOfWeek) {
            boostFactor += DAY_WEIGHT * 0.1f
        }
        
        // Check location match
        if (prediction.context.locationType == context.currentLocationType) {
            boostFactor += LOCATION_WEIGHT * 0.1f
        }
        
        if (boostFactor > 0) {
            val newBayesian = (prediction.confidence.bayesian + boostFactor).coerceIn(
                COLD_START_MIN_CONFIDENCE,
                COLD_START_MAX_CONFIDENCE
            )
            
            return prediction.copy(
                confidence = prediction.confidence.copy(
                    raw = newBayesian,
                    bayesian = newBayesian
                )
            )
        }
        
        return prediction
    }
    
    /**
     * Check if profile is in cold start mode.
     */
    fun isColdStart(profile: BehaviorProfile?): Boolean {
        return profile == null || coldStartStrategy.isInColdStart(profile.totalEventsProcessed)
    }
    
    /**
     * Get cold start confidence level.
     */
    fun getColdStartConfidence(eventCount: Long): Float {
        return coldStartStrategy.getColdStartConfidence(eventCount)
    }
}
