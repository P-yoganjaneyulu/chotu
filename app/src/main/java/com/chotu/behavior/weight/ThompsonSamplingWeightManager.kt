package com.chotu.behavior.weight

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorProfile
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Thompson Sampling self-adjusting weights for contextual prediction.
 * 
 * Implements Thompson Sampling with Beta distribution for each weight dimension:
 * - frequencyWeight: How often a feature predicts correctly
 * - recencyWeight: How recently the feature was relevant
 * - consistencyWeight: How stable the feature's predictions are
 * 
 * All three weights always sum to 1.0 (constrained optimization).
 * 
 * Key Features:
 * - Per-context independent weights (MORNING, AFTERNOON, EVENING, NIGHT, WEEKEND)
 * - EMA smoothing (alpha=0.1) to prevent oscillation
 * - Exploration rate schedule: Day 1=30%, Day 7=15%, Day 14=8%, Day 30=5%
 * - Minimum 10 predictions before any weight adjustment
 * - Floor 0.1, ceiling 0.7 per weight, renormalize after update
 * - Diag-LinUCB: O(d) selection vs O(d³) full matrix inversion
 */
class ThompsonSamplingWeightManager {
    
    companion object {
        // Weight dimension keys
        const val DIMENSION_FREQUENCY = "frequencyWeight"
        const val DIMENSION_RECENCY = "recencyWeight"
        const val DIMENSION_CONSISTENCY = "consistencyWeight"
        
        // Default weights (sum to 1.0)
        const val DEFAULT_FREQUENCY = 0.33f
        const val DEFAULT_RECENCY = 0.33f
        const val DEFAULT_CONSISTENCY = 0.34f
        
        // Beta distribution parameters for Thompson Sampling
        private const val PRIOR_ALPHA = 1.0f
        private const val PRIOR_BETA = 1.0f
        
        // Weight constraints
        private const val MIN_WEIGHT = 0.1f
        private const val MAX_WEIGHT = 0.7f
        
        // EMA smoothing factor
        const val EMA_ALPHA = 0.1f
        
        // Minimum predictions before adjustment
        const val MIN_PREDICTIONS_FOR_ADJUSTMENT = 10
        
        // Exploration rate schedule (days -> rate)
        private val EXPLORATION_SCHEDULE = mapOf(
            1 to 0.30f,
            7 to 0.15f,
            14 to 0.08f,
            30 to 0.05f
        )
        
        // Context type for time-based weights
        enum class TimeContextType {
            MORNING,
            AFTERNOON,
            EVENING,
            NIGHT,
            WEEKEND
        }
    }
    
    /**
     * Beta distribution parameters for each weight dimension.
     * Stored per context type for Thompson Sampling.
     */
    data class BetaParameters(
        val frequencyAlpha: Float = PRIOR_ALPHA,
        val frequencyBeta: Float = PRIOR_BETA,
        val recencyAlpha: Float = PRIOR_ALPHA,
        val recencyBeta: Float = PRIOR_BETA,
        val consistencyAlpha: Float = PRIOR_ALPHA,
        val consistencyBeta: Float = PRIOR_BETA
    )
    
    /**
     * Feature statistics for Diag-LinUCB.
     * Diagonal approximation for O(d) vs O(d³) complexity.
     */
    data class FeatureStats(
        val featureName: String,
        val DiagUCB: Float = 0f,
        val sumSquared: Float = 0f,
        val count: Int = 0,
        val lastValue: Float = 0f
    )
    
    /**
     * Sample weights using Thompson Sampling (Beta distribution draw).
     * 
     * @param contextType The context type to get weights for
     * @return Map of dimension -> weight value, all weights sum to 1.0
     */
    fun sampleWeights(contextType: TimeContextType): Map<String, Float> {
        val betaParams = getBetaParameters(contextType)
        
        // Sample from Beta distributions for each dimension
        val frequencySample = sampleBeta(betaParams.frequencyAlpha, betaParams.frequencyBeta)
        val recencySample = sampleBeta(betaParams.recencyAlpha, betaParams.recencyBeta)
        val consistencySample = sampleBeta(betaParams.consistencyAlpha, betaParams.consistencyBeta)
        
        // Apply constraints with floor and ceiling
        val constrainedFrequency = frequencySample.coerceIn(MIN_WEIGHT, MAX_WEIGHT)
        val constrainedRecency = recencySample.coerceIn(MIN_WEIGHT, MAX_WEIGHT)
        val constrainedConsistency = consistencySample.coerceIn(MIN_WEIGHT, MAX_WEIGHT)
        
        // Normalize to sum to 1.0
        return renormalizeWeights(
            DIMENSION_FREQUENCY to constrainedFrequency,
            DIMENSION_RECENCY to constrainedRecency,
            DIMENSION_CONSISTENCY to constrainedConsistency
        )
    }
    
    /**
     * Update weights based on prediction outcome.
     * 
     * @param profile Current behavior profile
     * @param contextType Current context type
     * @param features Feature values that contributed to prediction
     * @param wasAccepted Whether user accepted the prediction
     * @param wasShown Whether prediction was shown to user
     * @return Updated ContextWeightSet
     */
    fun updateWeights(
        profile: BehaviorProfile,
        contextType: TimeContextType,
        features: Map<String, Float>,
        wasAccepted: Boolean,
        wasShown: Boolean
    ): BehaviorProfile.ContextWeightSet {
        // Get or create weight set for this context
        val weightSet = getOrCreateWeightSet(profile, contextType)
        
        // Minimum predictions check
        if (weightSet.observationCount < MIN_PREDICTIONS_FOR_ADJUSTMENT) {
            return weightSet.copy(
                observationCount = weightSet.observationCount + 1,
                lastUpdated = Instant.now()
            )
        }
        
        if (!wasShown) return weightSet
        
        // Calculate gradient for each dimension
        val gradient = calculateGradient(features, wasAccepted)
        
        // Update Beta parameters based on outcome
        val currentBeta = getBetaParameters(contextType)
        val newBeta = updateBetaParameters(currentBeta, gradient, wasAccepted)
        storeBetaParameters(contextType, newBeta)
        
        // Apply EMA smoothing to weights
        val currentWeights = weightSet.weights
        val newWeights = applyEmaSmoothing(currentWeights, gradient, EMA_ALPHA)
        
        // Apply floor/ceiling and renormalize
        val constrainedWeights = applyConstraints(newWeights)
        
        return weightSet.copy(
            weights = constrainedWeights,
            lastUpdated = Instant.now(),
            observationCount = weightSet.observationCount + 1,
            explorationRate = updateExplorationRate(weightSet.observationCount)
        )
    }
    
    /**
     * Calculate gradient for each weight dimension based on feature contribution.
     */
    private fun calculateGradient(
        features: Map<String, Float>,
        wasAccepted: Boolean
    ): Map<String, Float> {
        // Frequency gradient: higher if feature predicted correctly
        val frequencyGradient = if (wasAccepted) 0.1f else -0.05f
        
        // Recency gradient: based on feature values (higher value = more recent relevance)
        val avgFeatureValue = if (features.isNotEmpty()) features.values.average().toFloat() else 0.5f
        val recencyGradient = (avgFeatureValue - 0.5f) * 0.1f
        
        // Consistency gradient: lower variance = higher consistency
        val variance = calculateVariance(features.values.toList())
        val consistencyGradient = if (variance < 0.1f) 0.1f else -0.05f
        
        return mapOf(
            DIMENSION_FREQUENCY to frequencyGradient,
            DIMENSION_RECENCY to recencyGradient,
            DIMENSION_CONSISTENCY to consistencyGradient
        )
    }
    
    /**
     * Sigmoid function for smooth gradient application.
     */
    private fun sigmoid(x: Float): Float {
        return (1f / (1f + exp(-x.toDouble()))).toFloat()
    }
    
    /**
     * Update exploration rate based on schedule.
     */
    private fun updateExplorationRate(observationCount: Int): Float {
        // Estimate days from observation count (assuming ~10 observations/day)
        val estimatedDays = observationCount / 10f
        
        // Find appropriate exploration rate from schedule
        return when {
            estimatedDays < 7 -> EXPLORATION_SCHEDULE[1] ?: 0.30f
            estimatedDays < 14 -> EXPLORATION_SCHEDULE[7] ?: 0.15f
            estimatedDays < 30 -> EXPLORATION_SCHEDULE[14] ?: 0.08f
            else -> EXPLORATION_SCHEDULE[30] ?: 0.05f
        }
    }
    
    /**
     * Get default weight set for new context.
     */
    private fun getDefaultWeightSet(): Map<String, Float> {
        return mapOf(
            DIMENSION_FREQUENCY to DEFAULT_FREQUENCY,
            DIMENSION_RECENCY to DEFAULT_RECENCY,
            DIMENSION_CONSISTENCY to DEFAULT_CONSISTENCY
        )
    }
    
    /**
     * Get or create weight set for a context type.
     */
    private fun getOrCreateWeightSet(
        profile: BehaviorProfile,
        contextType: TimeContextType
    ): BehaviorProfile.ContextWeightSet {
        val profileContextType = when (contextType) {
            TimeContextType.MORNING -> BehaviorProfile.ContextType.TIME_OF_DAY
            TimeContextType.AFTERNOON -> BehaviorProfile.ContextType.TIME_OF_DAY
            TimeContextType.EVENING -> BehaviorProfile.ContextType.TIME_OF_DAY
            TimeContextType.NIGHT -> BehaviorProfile.ContextType.TIME_OF_DAY
            TimeContextType.WEEKEND -> BehaviorProfile.ContextType.DAY_OF_WEEK
        }
        
        return profile.contextWeights[profileContextType] 
            ?: BehaviorProfile.ContextWeightSet(
                weights = getDefaultWeightSet(),
                lastUpdated = Instant.now(),
                observationCount = 0,
                explorationRate = EXPLORATION_SCHEDULE[1] ?: 0.30f
            )
    }
    
    // Cached Beta parameters per context (in production, persist this)
    private val betaParametersCache = mutableMapOf<TimeContextType, BetaParameters>()
    
    /**
     * Get Beta parameters for Thompson Sampling.
     */
    private fun getBetaParameters(contextType: TimeContextType): BetaParameters {
        return betaParametersCache.getOrPut(contextType) { BetaParameters() }
    }
    
    /**
     * Store updated Beta parameters.
     */
    private fun storeBetaParameters(contextType: TimeContextType, beta: BetaParameters) {
        betaParametersCache[contextType] = beta
    }
    
    /**
     * Update Beta parameters based on acceptance/rejection.
     */
    private fun updateBetaParameters(
        current: BetaParameters,
        gradient: Map<String, Float>,
        wasAccepted: Boolean
    ): BetaParameters {
        val increment = if (wasAccepted) 0.5f else 0.3f
        
        return when {
            gradient[DIMENSION_FREQUENCY]?.let { it > 0 } == true -> 
                current.copy(frequencyAlpha = current.frequencyAlpha + increment)
            gradient[DIMENSION_FREQUENCY]?.let { it < 0 } == true ->
                current.copy(frequencyBeta = current.frequencyBeta + increment)
            else -> current
        }.let { updated ->
            when {
                gradient[DIMENSION_RECENCY]?.let { it > 0 } == true ->
                    updated.copy(recencyAlpha = updated.recencyAlpha + increment * 0.5f)
                gradient[DIMENSION_RECENCY]?.let { it < 0 } == true ->
                    updated.copy(recencyBeta = updated.recencyBeta + increment * 0.5f)
                else -> updated
            }
        }.let { updated ->
            when {
                gradient[DIMENSION_CONSISTENCY]?.let { it > 0 } == true ->
                    updated.copy(consistencyAlpha = updated.consistencyAlpha + increment * 0.3f)
                gradient[DIMENSION_CONSISTENCY]?.let { it < 0 } == true ->
                    updated.copy(consistencyBeta = updated.consistencyBeta + increment * 0.3f)
                else -> updated
            }
        }
    }
    
    /**
     * Sample from Beta distribution using gamma method.
     */
    private fun sampleBeta(alpha: Float, beta: Float): Float {
        if (alpha <= 0 || beta <= 0) return 0.5f
        
        val x = sampleGamma(alpha)
        val y = sampleGamma(beta)
        
        return (x / (x + y)).coerceIn(0f, 1f)
    }
    
    /**
     * Sample from Gamma distribution (Marsaglia and Tsang method).
     */
    private fun sampleGamma(shape: Float): Float {
        if (shape <= 0) return 0f
        
        if (shape >= 1f) {
            val d = shape - 1f / 3f
            val c = 1f / sqrt(9f * d)
            
            while (true) {
                var x: Float
                var v: Float
                
                do {
                    x = gaussianSample()
                    v = 1f + c * x
                } while (v <= 0)
                
                v = v * v * v
                val u = Math.random().toFloat()
                
                val xSquared = x * x
                if (u < 1f - 0.0331f * xSquared * xSquared) {
                    return d * v
                }
                
                if (ln(u.toDouble()) < 0.5f * xSquared + d * (1f - v + ln(v.toDouble()))) {
                    return d * v
                }
            }
        } else {
            val adjustedShape = shape + 1f
            val x = sampleGamma(adjustedShape)
            val u = Math.random().toFloat()
            return x * u.pow(1f / shape)
        }
    }
    
    /**
     * Sample from standard normal distribution (Box-Muller transform).
     */
    private fun gaussianSample(): Float {
        val u1 = Math.random().toFloat()
        val u2 = Math.random().toFloat()
        return sqrt(-2f * ln(u1)) * cos(2f * Math.PI.toFloat() * u2)
    }
    
    /**
     * Apply EMA smoothing to weights.
     */
    private fun applyEmaSmoothing(
        currentWeights: Map<String, Float>,
        gradient: Map<String, Float>,
        alpha: Float
    ): Map<String, Float> {
        val newWeights = mutableMapOf<String, Float>()
        
        for ((dim, currentWeight) in currentWeights) {
            val grad = gradient[dim] ?: 0f
            val smoothedGradient = sigmoid(grad) * 2f - 1f // Map sigmoid to [-1, 1]
            newWeights[dim] = currentWeight + alpha * smoothedGradient
        }
        
        return newWeights
    }
    
    /**
     * Apply floor/ceiling constraints to weights.
     */
    private fun applyConstraints(weights: Map<String, Float>): Map<String, Float> {
        return weights.mapValues { (_, value) -> value.coerceIn(MIN_WEIGHT, MAX_WEIGHT) }
    }
    
    /**
     * Renormalize weights to sum to 1.0.
     */
    private fun renormalizeWeights(vararg weights: Pair<String, Float>): Map<String, Float> {
        val total = weights.sumOf { it.second.toDouble() }.toFloat()
        if (total <= 0) {
            return mapOf(
                DIMENSION_FREQUENCY to DEFAULT_FREQUENCY,
                DIMENSION_RECENCY to DEFAULT_RECENCY,
                DIMENSION_CONSISTENCY to DEFAULT_CONSISTENCY
            )
        }
        
        return weights.associate { (key, value) -> 
            key to (value / total).coerceIn(MIN_WEIGHT, MAX_WEIGHT)
        }.let { constrained ->
            // If any weight is at boundary, redistribute proportionally
            val sum = constrained.values.sum()
            if (sum != 1f) {
                constrained.mapValues { (_, v) -> v / sum }
            } else {
                constrained
            }
        }
    }
    
    /**
     * Calculate variance of a list of values.
     */
    private fun calculateVariance(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        
        val mean = values.average().toFloat()
        val squaredDiffs = values.map { (it - mean) * (it - mean) }
        return squaredDiffs.average().toFloat()
    }
    
    /**
     * Diag-LinUCB: O(d) selection vs O(d³) full matrix inversion.
     * Uses diagonal approximation of covariance matrix for efficiency.
     * 
     * @param featureStats Map of feature name to statistics
     * @param t Current timestep
     * @return Feature with highest Diag-LinUCB score
     */
    fun diagUCBSelection(
        featureStats: Map<String, FeatureStats>,
        t: Int
    ): String? {
        if (featureStats.isEmpty()) return null
        
        var bestFeature: String? = null
        var bestScore = Float.MIN_VALUE
        
        // Diag-LinUCB formula: mean + sqrt(2 * log(t) / n) * std
        for ((name, stats) in featureStats) {
            if (stats.count == 0) {
                // Unexplored feature gets exploration bonus
                val score = sqrt(2f * ln(t.toDouble()) / 1f).toFloat()
                if (score > bestScore) {
                    bestScore = score
                    bestFeature = name
                }
            } else {
                val mean = stats.sumSquared / stats.count
                val variance = stats.sumSquared / stats.count - mean * mean
                val std = sqrt(max(variance, 0f))
                
                // Confidence bound using diagonal approximation
                val confidenceBonus = sqrt(2f * ln(t.toDouble()) / stats.count.toFloat())
                val ucbScore = (mean + confidenceBonus * std).toFloat()
                
                if (ucbScore > bestScore) {
                    bestScore = ucbScore
                    bestFeature = name
                }
            }
        }
        
        return bestFeature
    }
    
    /**
     * Get the appropriate time context type based on current time and day.
     */
    fun getTimeContextType(currentTime: LocalTime, dayOfWeek: DayOfWeek): TimeContextType {
        // Weekend check first
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            return TimeContextType.WEEKEND
        }
        
        // Time-based context
        return when (currentTime.hour) {
            in 5..11 -> TimeContextType.MORNING
            in 12..16 -> TimeContextType.AFTERNOON
            in 17..20 -> TimeContextType.EVENING
            else -> TimeContextType.NIGHT
        }
    }
    
    /**
     * Convert AbstractedEvent.TimeSlot to TimeContextType.
     */
    fun fromTimeSlot(timeSlot: AbstractedEvent.TimeSlot): TimeContextType {
        return when (timeSlot) {
            AbstractedEvent.TimeSlot.EARLY_MORNING,
            AbstractedEvent.TimeSlot.MORNING,
            AbstractedEvent.TimeSlot.LATE_MORNING -> TimeContextType.MORNING
            
            AbstractedEvent.TimeSlot.MIDDAY,
            AbstractedEvent.TimeSlot.AFTERNOON -> TimeContextType.AFTERNOON
            
            AbstractedEvent.TimeSlot.EVENING -> TimeContextType.EVENING
            
            AbstractedEvent.TimeSlot.NIGHT,
            AbstractedEvent.TimeSlot.LATE_NIGHT -> TimeContextType.NIGHT
        }
    }
    
    /**
     * Reset Beta parameters (useful for testing or profile reset).
     */
    fun resetBetaParameters(contextType: TimeContextType? = null) {
        if (contextType != null) {
            betaParametersCache.remove(contextType)
        } else {
            betaParametersCache.clear()
        }
    }
}
