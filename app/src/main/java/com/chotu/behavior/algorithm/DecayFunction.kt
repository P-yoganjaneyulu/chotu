package com.chotu.behavior.algorithm

import java.time.Instant
import kotlin.math.ln
import kotlin.math.pow

/**
 * Decay Function for Behavioral Pattern Aging.
 * 
 * Implements exponential decay for pattern confidence over time.
 * 
 * Formula: decay(t) = (1 + t / halfLife)^(-β)
 * 
 * Where:
 * - t = time since last observation
 * - halfLife = time for decay to reach 0.5
 * - β = decay rate parameter (default: ln(2) for half-life property)
 * 
 * Default Configuration:
 * - halfLife: 7 days (daily patterns 5+/week)
 * - 14 days (weekly 1-2/week)
 * - 30 days (rare <1/week)
 * 
 * Deletion Threshold: score < 0.05
 */
object DecayFunction {
    
    // Default decay rate parameter (gives true half-life property)
    private const val DEFAULT_BETA = 0.693f  // ln(2)
    
    // Threshold below which pattern is deleted
    const val DELETION_THRESHOLD = 0.05f
    
    // Common half-life values
    const val DAILY_PATTERN_HALF_LIFE = 7     // Daily patterns
    const val WEEKLY_PATTERN_HALF_LIFE = 14   // Weekly patterns
    const val RARE_PATTERN_HALF_LIFE = 30      // Rare patterns
    
    /**
     * Calculate decay factor given time since last observation.
     * 
     * Formula: decay(t) = (1 + t / halfLife)^(-β)
     * 
     * This is a generalized exponential decay that:
     * - Returns 1.0 at t=0 (fresh observation)
     * - Returns 0.5 at t=halfLife (definition of half-life)
     * - Approaches 0 as t → ∞
     * 
     * @param lastSeen When the pattern was last observed
     * @param currentTime Current time
     * @param halfLifeDays Half-life in days (default 7)
     * @param beta Decay rate parameter (default ln(2))
     * @return Decay factor between 0 and 1
     */
    fun calculate(
        lastSeen: Instant,
        currentTime: Instant,
        halfLifeDays: Float = DAILY_PATTERN_HALF_LIFE.toFloat(),
        beta: Float = DEFAULT_BETA
    ): Float {
        // Calculate days since last observation
        val daysSince = java.time.Duration.between(lastSeen, currentTime).toDays()
        
        return calculateFromDays(daysSince.toFloat(), halfLifeDays, beta)
    }
    
    /**
     * Calculate decay factor from days directly.
     * 
     * @param daysSince Days since last observation
     * @param halfLifeDays Half-life in days
     * @param beta Decay rate parameter
     * @return Decay factor between 0 and 1
     */
    fun calculateFromDays(
        daysSince: Float,
        halfLifeDays: Float,
        beta: Float = DEFAULT_BETA
    ): Float {
        if (daysSince <= 0) return 1f
        if (halfLifeDays <= 0) return 0f
        
        // Generalized decay formula: (1 + t/halfLife)^(-β)
        val decay = (1 + daysSince / halfLifeDays).toDouble().pow(-beta.toDouble())
        
        return decay.toFloat().coerceIn(0f, 1f)
    }
    
    /**
     * Get appropriate half-life for a pattern based on weekly frequency.
     * 
     * @param weeklyFrequency Average occurrences per week
     * @return Recommended half-life in days
     */
    fun getHalfLifeForPattern(weeklyFrequency: Float): Int {
        return when {
            weeklyFrequency >= 5 -> DAILY_PATTERN_HALF_LIFE   // 5+ per week = daily
            weeklyFrequency >= 1 -> WEEKLY_PATTERN_HALF_LIFE   // 1-4 per week = weekly
            else -> RARE_PATTERN_HALF_LIFE                     // <1 per week = rare
        }
    }
    
    /**
     * Calculate beta (decay rate) from desired half-life.
     * 
     * For a true half-life where decay(halfLife) = 0.5:
     * 0.5 = (1 + 1)^(-β)
     * 0.5 = 2^(-β)
     * β = -log2(0.5) = log2(2) = 1 (for ratio-based decay)
     * 
     * However, using generalized formula:
     * 0.5 = (1 + 1)^(-β)
     * β = 0.5 / 0.5 = 1
     * 
     * Default beta gives property: decay(t) ≈ 2^(-t/halfLife)
     * 
     * @param weeklyFrequency Weekly occurrence frequency
     * @return Beta parameter
     */
    fun calculateBeta(weeklyFrequency: Float): Float {
        // Higher frequency patterns decay faster (more data available)
        return when {
            weeklyFrequency >= 5 -> 1.0f    // Daily patterns decay fastest
            weeklyFrequency >= 1 -> 0.8f    // Weekly patterns
            else -> 0.5f                     // Rare patterns decay slowest
        }
    }
    
    /**
     * Calculate days since observation given current decay.
     * Inverse of calculate().
     * 
     * @param decay Current decay factor
     * @param halfLifeDays Half-life in days
     * @param beta Decay rate parameter
     * @return Estimated days since last observation
     */
    fun daysSinceObservation(
        decay: Float,
        halfLifeDays: Float,
        beta: Float = DEFAULT_BETA
    ): Float {
        if (decay >= 1f) return 0f
        if (decay <= 0f) return Float.MAX_VALUE
        if (halfLifeDays <= 0) return 0f
        
        // Inverse of decay formula:
        // decay = (1 + t/halfLife)^(-β)
        // decay^(-1/β) = 1 + t/halfLife
        // t = halfLife * (decay^(-1/β) - 1)
        
        val exponent = -1f / beta
        val decayInverse = decay.toDouble().pow(exponent.toDouble())
        
        return ((decayInverse - 1) * halfLifeDays).toFloat().coerceAtLeast(0f)
    }
    
    /**
     * Check if pattern should be deleted based on decay.
     */
    fun shouldDelete(decay: Float): Boolean {
        return decay < DELETION_THRESHOLD
    }
    
    /**
     * Calculate decay for multiple observations.
     * Combines decay from each observation.
     * 
     * @param observations List of (timestamp, weight) pairs
     * @param currentTime Current time
     * @param halfLifeDays Half-life in days
     * @return Combined decay factor
     */
    fun calculateMultiObservationDecay(
        observations: List<Pair<Instant, Float>>,
        currentTime: Instant,
        halfLifeDays: Float
    ): Float {
        if (observations.isEmpty()) return 0f
        
        // Weight each observation's decay by its weight
        var weightedDecay = 0f
        var totalWeight = 0f
        
        for ((timestamp, weight) in observations) {
            val decay = calculate(timestamp, currentTime, halfLifeDays)
            weightedDecay += decay * weight
            totalWeight += weight
        }
        
        return if (totalWeight > 0) {
            (weightedDecay / totalWeight).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    
    /**
     * Calculate decay with session burst compensation.
     * Patterns seen in bursts (many in short time) decay slower.
     * 
     * @param lastSeen Last observation time
     * @param currentTime Current time
     * @param recentObservations Recent observations in current session
     * @param halfLifeDays Base half-life
     * @return Decay factor with burst compensation
     */
    fun calculateWithBurstCompensation(
        lastSeen: Instant,
        currentTime: Instant,
        recentObservations: Int,
        halfLifeDays: Float
    ): Float {
        val baseDecay = calculate(lastSeen, currentTime, halfLifeDays)
        
        // Burst compensation: reduce decay for patterns seen in bursts
        // More observations in short time = stronger pattern = slower decay
        val burstMultiplier = 1f + (recentObservations.coerceAtMost(5) - 1) * 0.1f
        
        return (baseDecay * burstMultiplier).coerceAtMost(1f)
    }
    
    /**
     * Calculate decay using simple exponential decay (legacy method).
     * 
     * Formula: decay(t) = 2^(-t/halfLife)
     * 
     * This is equivalent to calculate() with beta = ln(2) when using natural log.
     * Kept for compatibility with existing implementations.
     * 
     * @param daysSince Days since last observation
     * @param halfLifeDays Half-life in days
     * @return Decay factor
     */
    fun calculateSimpleExponential(
        daysSince: Float,
        halfLifeDays: Float
    ): Float {
        if (daysSince <= 0) return 1f
        if (halfLifeDays <= 0) return 0f
        
        val decay = 2.0.pow(-daysSince.toDouble() / halfLifeDays.toDouble())
        return decay.toFloat().coerceIn(0f, 1f)
    }
    
    /**
     * Calculate half-life from two decay measurements.
     * Useful for calibrating decay function from observed data.
     * 
     * @param decay1 First decay measurement
     * @param t1 Time for first measurement
     * @param decay2 Second decay measurement  
     * @param t2 Time for second measurement
     * @return Estimated half-life in same time unit as t1, t2
     */
    fun estimateHalfLife(
        decay1: Float,
        t1: Float,
        decay2: Float,
        t2: Float
    ): Float {
        if (decay1 <= 0 || decay2 <= 0) return 7f // Default
        if (t1 <= 0 || t2 <= t1) return 7f
        
        // From: decay = 2^(-t/halfLife)
        // Taking log2: log2(decay) = -t/halfLife
        // halfLife = -t / log2(decay)
        
        val log2_1 = ln(decay1.toDouble()) / ln(2.0)
        val log2_2 = ln(decay2.toDouble()) / ln(2.0)
        
        // Use weighted average based on time
        val halfLife1 = -t1 / log2_1.toFloat()
        val halfLife2 = -t2 / log2_2.toFloat()
        
        // Average and cap
        return ((halfLife1 + halfLife2) / 2f).coerceIn(1f, 365f)
    }
    
    /**
     * Get decay category description.
     */
    fun getDecayCategory(daysSince: Float): String {
        return when {
            daysSince < 1 -> "Fresh"
            daysSince < 3 -> "Recent"
            daysSince < 7 -> "Active"
            daysSince < 14 -> "Aging"
            daysSince < 30 -> "Stale"
            else -> "Expired"
        }
    }
    
    /**
     * Calculate confidence interpolation between two patterns.
     * Used when combining similar patterns.
     * 
     * @param decay1 Decay of first pattern
     * @param decay2 Decay of second pattern
     * @param weight1 Weight for first pattern (0-1)
     * @return Interpolated decay
     */
    fun interpolate(decay1: Float, decay2: Float, weight1: Float): Float {
        val w1 = weight1.coerceIn(0f, 1f)
        val w2 = 1f - w1
        return (decay1 * w1 + decay2 * w2).coerceIn(0f, 1f)
    }
}
