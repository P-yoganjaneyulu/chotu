package com.chotu.behavior.weight

import com.chotu.behavior.algorithm.DecayFunction
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.PredictionResult
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Applies learned Thompson Sampling weights to prediction scoring.
 * 
 * Uses weighted ensemble scoring:
 * Final score = Σ(weight_i × feature_i)
 * 
 * Features considered:
 * - Time match: Habit's typical time matches current time
 * - Day match: Habit is active on current day of week
 * - Frequency weight: Historical success rate
 * - Recency weight: How recently the habit was triggered
 * - Consistency weight: Stability of the pattern
 * - Decay factor: Pattern aging
 * 
 * Bonuses:
 * - Time match bonus for close time matches
 * - Day match bonus for weekly patterns
 */
class WeightedPredictionScorer(
    private val weightManager: ThompsonSamplingWeightManager = ThompsonSamplingWeightManager()
) {
    
    companion object {
        // Time match thresholds (in minutes)
        private const val EXACT_TIME_MATCH_THRESHOLD = 15
        private const val NEAR_TIME_MATCH_THRESHOLD = 60
        private const val LOOSE_TIME_MATCH_THRESHOLD = 120
        
        // Score bonuses
        private const val EXACT_TIME_BONUS = 0.3f
        private const val NEAR_TIME_BONUS = 0.2f
        private const val LOOSE_TIME_BONUS = 0.1f
        private const val DAY_MATCH_BONUS = 0.15f
        
        // Minimum score threshold
        private const val MIN_SCORE_THRESHOLD = 0.1f
        
        // Weight dimension keys (shared with ThompsonSamplingWeightManager)
        private const val DIMENSION_FREQUENCY = "frequencyWeight"
        private const val DIMENSION_RECENCY = "recencyWeight"
        private const val DIMENSION_CONSISTENCY = "consistencyWeight"
    }
    
    /**
     * Score all habits for the given context and return ranked predictions.
     * 
     * @param habits Available habits to score
     * @param context Current behavior context
     * @param profile User's behavior profile
     * @return Sorted list of PredictionResults (highest score first)
     */
    fun scorePredictions(
        habits: List<Habit>,
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        if (habits.isEmpty()) return emptyList()
        
        // Get time context type for weight sampling
        val timeContext = weightManager.getTimeContextType(
            context.currentTime,
            context.dayOfWeek
        )
        
        // Sample weights using Thompson Sampling
        val weights = weightManager.sampleWeights(timeContext)
        
        // Build feature weights for each habit
        val featureWeights = buildFeatureWeights(weights)
        
        // Score each habit
        val scoredHabits = habits.map { habit ->
            val score = calculateHabitScore(habit, context, profile, featureWeights)
            habit to score
        }
        
        // Filter and sort by score
        return scoredHabits
            .filter { it.second >= MIN_SCORE_THRESHOLD }
            .sortedByDescending { it.second }
            .mapIndexed { index, (habit, score) ->
                buildPredictionResult(
                    habit = habit,
                    context = context,
                    score = score,
                    weights = weights,
                    featureWeights = featureWeights,
                    rank = index + 1
                )
            }
    }
    
    /**
     * Build feature weights from Thompson Sampling weights.
     * Converts weight dimensions to feature importance values.
     */
    private fun buildFeatureWeights(weights: Map<String, Float>): Map<String, Float> {
        val frequencyWeight = weights[DIMENSION_FREQUENCY] ?: 0.33f
        val recencyWeight = weights[DIMENSION_RECENCY] ?: 0.33f
        val consistencyWeight = weights[DIMENSION_CONSISTENCY] ?: 0.34f
        
        return mapOf(
            "frequency" to frequencyWeight,
            "recency" to recencyWeight,
            "consistency" to consistencyWeight,
            "timeMatch" to (frequencyWeight * 0.5f + recencyWeight * 0.3f + consistencyWeight * 0.2f),
            "dayMatch" to (frequencyWeight * 0.4f + consistencyWeight * 0.6f)
        )
    }
    
    /**
     * Calculate weighted score for a single habit.
     * 
     * Score = Σ(weight_i × feature_i) + bonuses
     */
    private fun calculateHabitScore(
        habit: Habit,
        context: BehaviorContext,
        profile: BehaviorProfile,
        featureWeights: Map<String, Float>
    ): Float {
        val startTime = System.currentTimeMillis()
        
        // Calculate base features
        val frequencyScore = habit.confidenceScore.bayesian
        val recencyScore = calculateRecencyScore(habit)
        val consistencyScore = calculateConsistencyScore(habit)
        val timeMatchScore = calculateTimeMatchScore(habit, context.currentTime)
        val dayMatchScore = calculateDayMatchScore(habit, context.dayOfWeek)
        
        // Apply feature weights
        var weightedScore = 
            featureWeights["frequency"]!! * frequencyScore +
            featureWeights["recency"]!! * recencyScore +
            featureWeights["consistency"]!! * consistencyScore +
            featureWeights["timeMatch"]!! * timeMatchScore +
            featureWeights["dayMatch"]!! * dayMatchScore
        
        // Apply decay factor
        val decayFactor = calculateDecayFactor(habit)
        weightedScore *= decayFactor
        
        // Add bonuses
        weightedScore += calculateTimeMatchBonus(habit, context.currentTime)
        weightedScore += calculateDayMatchBonus(habit, context.dayOfWeek)
        
        return weightedScore.coerceIn(0f, 1f)
    }
    
    /**
     * Calculate recency score based on time since last trigger.
     * Higher score for more recent triggers.
     */
    private fun calculateRecencyScore(habit: Habit): Float {
        val lastTriggered = habit.lastTriggeredAt ?: habit.promotionTimestamp
        val now = Instant.now()
        
        val daysSince = Duration.between(lastTriggered, now).toDays().toFloat()
        
        // Exponential decay based score
        // Score = 1.0 at t=0, approaches 0 as t increases
        return if (daysSince <= 0) {
            1f
        } else {
            DecayFunction.calculateFromDays(daysSince, DecayFunction.DAILY_PATTERN_HALF_LIFE.toFloat())
        }
    }
    
    /**
     * Calculate consistency score based on acceptance rate stability.
     * Higher score for more consistent acceptance patterns.
     */
    private fun calculateConsistencyScore(habit: Habit): Float {
        val total = habit.acceptanceCount + habit.rejectionCount
        if (total == 0) return 0.5f
        
        val acceptanceRate = habit.acceptanceCount.toFloat() / total
        
        // Consider both rate and sample size
        // More observations = higher confidence in consistency
        val sampleSizeFactor = min(total.toFloat() / 20f, 1f)
        
        return acceptanceRate * sampleSizeFactor + 0.5f * (1f - sampleSizeFactor)
    }
    
    /**
     * Calculate time match score based on typical habit time vs current time.
     * Score from 0 to 1 based on how close current time is to typical time.
     */
    private fun calculateTimeMatchScore(habit: Habit, currentTime: LocalTime): Float {
        val typicalTime = habit.typicalTime
        
        val minutesDiff = abs(
            Duration.between(typicalTime, currentTime).toMinutes()
        ).let { diff ->
            // Handle wraparound at midnight
            min(diff, 24 * 60 - diff)
        }
        
        return when {
            minutesDiff <= EXACT_TIME_MATCH_THRESHOLD -> 1.0f
            minutesDiff <= NEAR_TIME_MATCH_THRESHOLD -> 0.8f
            minutesDiff <= LOOSE_TIME_MATCH_THRESHOLD -> 0.5f
            else -> max(0f, 1f - minutesDiff / (12f * 60f)) // Linear decay after loose threshold
        }
    }
    
    /**
     * Calculate day match score based on day of week mask.
     */
    private fun calculateDayMatchScore(habit: Habit, dayOfWeek: DayOfWeek): Float {
        val dayIndex = when (dayOfWeek) {
            DayOfWeek.MONDAY -> 0
            DayOfWeek.TUESDAY -> 1
            DayOfWeek.WEDNESDAY -> 2
            DayOfWeek.THURSDAY -> 3
            DayOfWeek.FRIDAY -> 4
            DayOfWeek.SATURDAY -> 5
            DayOfWeek.SUNDAY -> 6
        }
        
        val mask = habit.dayOfWeekMask
        val dayBit = 1 shl dayIndex
        
        return if ((mask and dayBit) != 0) 1f else 0f
    }
    
    /**
     * Calculate time match bonus (additional score for close time match).
     */
    private fun calculateTimeMatchBonus(habit: Habit, currentTime: LocalTime): Float {
        val typicalTime = habit.typicalTime
        
        val minutesDiff = abs(
            Duration.between(typicalTime, currentTime).toMinutes()
        ).let { diff -> min(diff, 24 * 60 - diff) }
        
        return when {
            minutesDiff <= EXACT_TIME_MATCH_THRESHOLD -> EXACT_TIME_BONUS
            minutesDiff <= NEAR_TIME_MATCH_THRESHOLD -> NEAR_TIME_BONUS
            minutesDiff <= LOOSE_TIME_MATCH_THRESHOLD -> LOOSE_TIME_BONUS
            else -> 0f
        }
    }
    
    /**
     * Calculate day match bonus (additional score for active day).
     */
    private fun calculateDayMatchBonus(habit: Habit, dayOfWeek: DayOfWeek): Float {
        return if (calculateDayMatchScore(habit, dayOfWeek) > 0) {
            DAY_MATCH_BONUS
        } else {
            0f
        }
    }
    
    /**
     * Calculate decay factor for habit score.
     * Combines habit's own decay with time-based decay.
     */
    private fun calculateDecayFactor(habit: Habit): Float {
        // Use habit's stored decay factor
        val storedDecay = habit.currentDecayFactor
        
        // Additional time-based adjustment if needed
        val lastTriggered = habit.lastTriggeredAt ?: habit.promotionTimestamp
        val now = Instant.now()
        val daysSince = Duration.between(lastTriggered, now).toDays().toFloat()
        
        val timeDecay = DecayFunction.calculateFromDays(
            daysSince,
            habit.decayHalfLifeDays.toFloat()
        )
        
        // Combine both decay factors
        return min(storedDecay, timeDecay)
    }
    
    /**
     * Build feature attributions for prediction explanation.
     * Shows which features contributed most to the score.
     */
    private fun buildFeatureAttributions(
        habit: Habit,
        context: BehaviorContext,
        featureWeights: Map<String, Float>
    ): Map<String, Float> {
        val frequencyScore = habit.confidenceScore.bayesian
        val recencyScore = calculateRecencyScore(habit)
        val consistencyScore = calculateConsistencyScore(habit)
        val timeMatchScore = calculateTimeMatchScore(habit, context.currentTime)
        val dayMatchScore = calculateDayMatchScore(habit, context.dayOfWeek)
        
        return mapOf(
            "frequency" to frequencyScore * (featureWeights["frequency"] ?: 0f),
            "recency" to recencyScore * (featureWeights["recency"] ?: 0f),
            "consistency" to consistencyScore * (featureWeights["consistency"] ?: 0f),
            "timeMatch" to timeMatchScore * (featureWeights["timeMatch"] ?: 0f),
            "dayMatch" to dayMatchScore * (featureWeights["dayMatch"] ?: 0f)
        )
    }
    
    /**
     * Build final PredictionResult from scored habit.
     */
    private fun buildPredictionResult(
        habit: Habit,
        context: BehaviorContext,
        score: Float,
        weights: Map<String, Float>,
        featureWeights: Map<String, Float>,
        rank: Int
    ): PredictionResult {
        val startTime = System.currentTimeMillis()
        
        val featureAttributions = buildFeatureAttributions(habit, context, featureWeights)
        
        return PredictionResult(
            predictionId = "${habit.id}_${System.currentTimeMillis()}",
            action = habit.predictedAction,
            confidence = habit.confidenceScore,
            contributingHabits = listOf(habit.id),
            featureAttributions = featureAttributions,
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
     * Re-score a single habit with updated weights (for real-time adjustment).
     */
    fun rescoreHabit(
        habit: Habit,
        context: BehaviorContext,
        weights: Map<String, Float>
    ): Float {
        val featureWeights = buildFeatureWeights(weights)
        return calculateHabitScore(habit, context, BehaviorProfile(
            userId = "",
            contextWeights = emptyMap(),
            consentLedger = BehaviorProfile.ConsentLedger(),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now(),
            lastWeightUpdate = Instant.now()
        ), featureWeights)
    }
}
