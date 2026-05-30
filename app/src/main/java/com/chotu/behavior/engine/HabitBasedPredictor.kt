package com.chotu.behavior.engine

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.PredictionResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Habit matching predictor.
 * 
 * Matches current context against stored habits and scores based on:
 * - Time slot match: +0.3
 * - Day of week match: +0.2
 * - Location match: +0.2
 * - App context match: +0.3
 * 
 * Returns matched habits as PredictionResult with calculated habit confidence.
 */
@Singleton
class HabitBasedPredictor @Inject constructor() {
    
    companion object {
        /** Scoring weights for context matching */
        const val TIME_SLOT_WEIGHT = 0.3f
        const val DAY_OF_WEEK_WEIGHT = 0.2f
        const val LOCATION_WEIGHT = 0.2f
        const val APP_CONTEXT_WEIGHT = 0.3f
        
        /** Minimum match score to include in results */
        const val MIN_MATCH_SCORE = 0.3f
        
        /** Maximum base confidence from matching */
        const val MAX_MATCH_CONFIDENCE = 0.9f
        
        /** Minimum base confidence from matching */
        const val MIN_MATCH_CONFIDENCE = 0.4f
    }
    
    /**
     * Predict based on habit matching.
     * 
     * @param context Current behavior context
     * @param habits List of habits to match against
     * @return List of prediction results with match scores
     */
    fun predict(context: BehaviorContext, habits: List<Habit>): List<PredictionResult> {
        val startTime = System.currentTimeMillis()
        
        if (habits.isEmpty()) {
            return emptyList()
        }
        
        // Calculate match scores for all habits
        val scoredHabits = habits.mapNotNull { habit ->
            val matchScore = calculateMatchScore(habit, context)
            
            if (matchScore >= MIN_MATCH_SCORE) {
                habit to matchScore
            } else {
                null
            }
        }
        
        // Sort by match score and convert to predictions
        return scoredHabits
            .sortedByDescending { it.second }
            .map { (habit, matchScore) ->
                createPredictionFromHabit(habit, context, matchScore, startTime)
            }
    }
    
    /**
     * Calculate match score between a habit and current context.
     * 
     * @param habit The habit to score
     * @param context Current behavior context
     * @return Match score between 0.0 and 1.0
     */
    fun calculateMatchScore(habit: Habit, context: BehaviorContext): Float {
        var totalScore = 0f
        var totalWeight = 0f
        
        // Time slot matching
        val timeSlotScore = calculateTimeSlotMatch(habit, context)
        totalScore += timeSlotScore * TIME_SLOT_WEIGHT
        totalWeight += TIME_SLOT_WEIGHT
        
        // Day of week matching
        val dayScore = calculateDayOfWeekMatch(habit, context)
        totalScore += dayScore * DAY_OF_WEEK_WEIGHT
        totalWeight += DAY_OF_WEEK_WEIGHT
        
        // Location matching
        val locationScore = calculateLocationMatch(habit, context)
        totalScore += locationScore * LOCATION_WEIGHT
        totalWeight += LOCATION_WEIGHT
        
        // App context matching
        val appScore = calculateAppContextMatch(habit, context)
        totalScore += appScore * APP_CONTEXT_WEIGHT
        totalWeight += APP_CONTEXT_WEIGHT
        
        // Normalize by total weight
        return if (totalWeight > 0) totalScore / totalWeight else 0f
    }
    
    /**
     * Calculate time slot match score.
     */
    private fun calculateTimeSlotMatch(habit: Habit, context: BehaviorContext): Float {
        // Check if typical time falls within current time slot
        val typicalHour = habit.typicalTime.hour
        
        // Convert typical time to time slot
        val habitTimeSlot = when (typicalHour) {
            in 5..6 -> AbstractedEvent.TimeSlot.EARLY_MORNING
            in 7..8 -> AbstractedEvent.TimeSlot.MORNING
            in 9..11 -> AbstractedEvent.TimeSlot.LATE_MORNING
            in 12..13 -> AbstractedEvent.TimeSlot.MIDDAY
            in 14..16 -> AbstractedEvent.TimeSlot.AFTERNOON
            in 17..19 -> AbstractedEvent.TimeSlot.EVENING
            in 20..22 -> AbstractedEvent.TimeSlot.NIGHT
            else -> AbstractedEvent.TimeSlot.LATE_NIGHT
        }
        
        // Exact match = 1.0, adjacent = 0.5, else = 0
        return when {
            habitTimeSlot == context.timeSlot -> 1.0f
            isAdjacentTimeSlot(habitTimeSlot, context.timeSlot) -> 0.5f
            else -> 0f
        }
    }
    
    /**
     * Check if two time slots are adjacent.
     */
    private fun isAdjacentTimeSlot(slot1: AbstractedEvent.TimeSlot, slot2: AbstractedEvent.TimeSlot): Boolean {
        val ordinalDiff = kotlin.math.abs(slot1.ordinal - slot2.ordinal)
        return ordinalDiff == 1
    }
    
    /**
     * Calculate day of week match score.
     */
    private fun calculateDayOfWeekMatch(habit: Habit, context: BehaviorContext): Float {
        val dayIndex = when (context.dayOfWeek) {
            java.time.DayOfWeek.MONDAY -> 0
            java.time.DayOfWeek.TUESDAY -> 1
            java.time.DayOfWeek.WEDNESDAY -> 2
            java.time.DayOfWeek.THURSDAY -> 3
            java.time.DayOfWeek.FRIDAY -> 4
            java.time.DayOfWeek.SATURDAY -> 5
            java.time.DayOfWeek.SUNDAY -> 6
        }
        
        val dayBit = 1 shl dayIndex
        return if ((habit.dayOfWeekMask and dayBit) != 0) 1.0f else 0f
    }
    
    /**
     * Calculate location match score.
     */
    private fun calculateLocationMatch(habit: Habit, context: BehaviorContext): Float {
        // For habits without specific location context, use a neutral score
        // In a real implementation, we'd check habit.locationContext
        return when {
            // Unknown location - partial match
            context.currentLocationType == Event.LocationType.UNKNOWN -> 0.5f
            // Known location - check if it matches any pattern
            else -> 0.5f
        }
    }
    
    /**
     * Calculate app context match score.
     */
    private fun calculateAppContextMatch(habit: Habit, context: BehaviorContext): Float {
        // Check if the previous app or its category matches the habit's target
        val previousCategory = context.appCategory ?: context.sourcePackageHash?.let {
            // Would need to look up category from hash
            AbstractedEvent.AppCategory.UNKNOWN
        } ?: AbstractedEvent.AppCategory.UNKNOWN
        
        val targetCategory = habit.predictedAction.targetAppCategory
        
        return when {
            // No target category specified - neutral match
            targetCategory == null -> 0.5f
            // Exact category match
            targetCategory == previousCategory -> 1.0f
            // Related categories (e.g., SOCIAL and MESSAGING)
            isRelatedCategory(targetCategory, previousCategory) -> 0.7f
            // Different categories
            else -> 0.2f
        }
    }
    
    /**
     * Check if two app categories are related.
     */
    private fun isRelatedCategory(
        cat1: AbstractedEvent.AppCategory,
        cat2: AbstractedEvent.AppCategory
    ): Boolean {
        val relatedGroups = listOf(
            setOf(AbstractedEvent.AppCategory.SOCIAL, AbstractedEvent.AppCategory.MESSAGING),
            setOf(AbstractedEvent.AppCategory.NEWS, AbstractedEvent.AppCategory.SOCIAL),
            setOf(AbstractedEvent.AppCategory.ENTERTAINMENT, AbstractedEvent.AppCategory.SOCIAL),
            setOf(AbstractedEvent.AppCategory.NAVIGATION, AbstractedEvent.AppCategory.UTILITY)
        )
        
        return relatedGroups.any { group ->
            cat1 in group && cat2 in group
        }
    }
    
    /**
     * Create a prediction result from a matched habit.
     */
    private fun createPredictionFromHabit(
        habit: Habit,
        context: BehaviorContext,
        matchScore: Float,
        startTime: Long
    ): PredictionResult {
        // Combine habit's inherent confidence with match score
        val habitConfidence = habit.confidenceScore.bayesian
        val combinedConfidence = calculateCombinedConfidence(habitConfidence, matchScore)
        
        return PredictionResult(
            predictionId = "habit_${habit.id}_${System.currentTimeMillis()}",
            action = habit.predictedAction,
            confidence = combinedConfidence,
            contributingHabits = listOf(habit.id),
            featureAttributions = mapOf(
                "habitInherentConfidence" to habitConfidence,
                "contextMatchScore" to matchScore,
                "timeSlotMatch" to calculateTimeSlotMatch(habit, context) * TIME_SLOT_WEIGHT,
                "dayMatch" to calculateDayOfWeekMatch(habit, context) * DAY_OF_WEEK_WEIGHT,
                "locationMatch" to calculateLocationMatch(habit, context) * LOCATION_WEIGHT,
                "appContextMatch" to calculateAppContextMatch(habit, context) * APP_CONTEXT_WEIGHT
            ),
            context = PredictionResult.PredictionContext(
                timeSlot = context.timeSlot,
                dayOfWeek = context.dayOfWeek,
                locationType = context.currentLocationType,
                minutesSinceLastAppLaunch = null,
                lastAppCategory = context.appCategory
            ),
            modelSource = PredictionResult.ModelSource.THOMPSON_SAMPLING,
            latencyMs = System.currentTimeMillis() - startTime
        )
    }
    
    /**
     * Calculate combined confidence from habit and match score.
     */
    private fun calculateCombinedConfidence(
        habitConfidence: Float,
        matchScore: Float
    ): ConfidenceScore {
        // Weighted combination: 60% habit confidence, 40% match score
        val combined = habitConfidence * 0.6f + matchScore * 0.4f
        
        val bayesian = combined.coerceIn(MIN_MATCH_CONFIDENCE, MAX_MATCH_CONFIDENCE)
        
        val level = when {
            bayesian >= 0.75f -> ConfidenceScore.ConfidenceLevel.HIGH
            bayesian >= 0.55f -> ConfidenceScore.ConfidenceLevel.MEDIUM
            else -> ConfidenceScore.ConfidenceLevel.LOW
        }
        
        return ConfidenceScore(
            raw = combined,
            bayesian = bayesian,
            prior = habitConfidence,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = level
        )
    }
    
    /**
     * Get habits ranked by match score for a context.
     * Useful for debugging and analysis.
     */
    fun getRankedHabits(
        context: BehaviorContext,
        habits: List<Habit>
    ): List<Pair<Habit, Float>> {
        return habits.map { habit ->
            habit to calculateMatchScore(habit, context)
        }.sortedByDescending { it.second }
    }
    
    /**
     * Get feature breakdown for a specific habit-context pair.
     */
    fun getFeatureBreakdown(
        habit: Habit,
        context: BehaviorContext
    ): Map<String, Float> {
        return mapOf(
            "timeSlot" to calculateTimeSlotMatch(habit, context) * TIME_SLOT_WEIGHT,
            "dayOfWeek" to calculateDayOfWeekMatch(habit, context) * DAY_OF_WEEK_WEIGHT,
            "location" to calculateLocationMatch(habit, context) * LOCATION_WEIGHT,
            "appContext" to calculateAppContextMatch(habit, context) * APP_CONTEXT_WEIGHT
        )
    }
}
