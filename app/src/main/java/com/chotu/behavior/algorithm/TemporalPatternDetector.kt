package com.chotu.behavior.algorithm

import com.chotu.behavior.domain.model.AbstractedEvent
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Temporal Pattern Detector using Circular Statistics.
 * 
 * Handles circular/rhythmic temporal patterns where 23:59 is adjacent to 00:00.
 * Useful for detecting recurring behaviors like "every morning at 7am" or 
 * "every weekday at lunch time".
 * 
 * Key Features:
 * - Circular mean calculation with midnight wraparound
 * - Circular variance (0 = perfect consistency, 1 = random)
 * - Von Mises kappa (concentration parameter)
 * - Detection threshold: circular variance < 0.3 AND count >= 3
 * - TimeSlot affinity scoring
 * - Day-of-week weighting
 */
class TemporalPatternDetector {
    
    companion object {
        private const val MIN_OBSERVATIONS = 3
        private const val CIRCULAR_VARIANCE_THRESHOLD = 0.3f
        private const val DEFAULT_HALF_LIFE_DAYS = 7.0f
        private const val TWO_PI = 2 * PI
    }
    
    /**
     * Data class representing a detected temporal pattern.
     */
    data class TemporalPattern(
        val meanTime: LocalTime,
        val circularStdDevMinutes: Float,
        val kappa: Float,
        val circularConfidence: Float,
        val observationCount: Int,
        val dayOfWeekMask: Int
    ) {
        val isSignificant: Boolean
            get() = circularConfidence < CIRCULAR_VARIANCE_THRESHOLD && observationCount >= MIN_OBSERVATIONS
    }
    
    /**
     * Detect time pattern from event timestamps.
     * 
     * @param eventTimestamps List of event timestamps to analyze
     * @param targetHour Optional target hour for time affinity (null = detect from data)
     * @param targetMinute Optional target minute for time affinity (null = detect from data)
     * @return TemporalPattern with circular statistics
     */
    fun detectTimePattern(
        eventTimestamps: List<Instant>,
        targetHour: Int? = null,
        targetMinute: Int? = null
    ): TemporalPattern {
        if (eventTimestamps.size < MIN_OBSERVATIONS) {
            return createEmptyPattern()
        }
        
        // Extract hours and minutes
        val times = eventTimestamps.map { ts ->
            val local = ts.atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            local.hour + local.minute / 60f
        }
        
        // Calculate circular mean direction
        val meanDirection = calculateCircularMean(times)
        
        // Convert radians back to hours
        val meanHour = ((meanDirection * 24 / TWO_PI) % 24 + 24) % 24
        val meanTime = LocalTime.of(
            meanHour.toInt(),
            ((meanHour - meanHour.toInt()) * 60).toInt()
        )
        
        // Calculate circular variance
        val circularVariance = calculateCircularVariance(times, meanDirection)
        
        // Calculate circular standard deviation in minutes
        val circularStdDevMinutes = calculateCircularStdDev(circularVariance)
        
        // Calculate Von Mises kappa (concentration parameter)
        val kappa = calculateVonMisesKappa(times.size, circularVariance)
        
        // Calculate circular confidence (1 - circularVariance)
        val circularConfidence = (1f - circularVariance).coerceIn(0f, 1f)
        
        // Calculate day of week mask
        val dayOfWeekMask = calculateDayOfWeekMask(eventTimestamps)
        
        return TemporalPattern(
            meanTime = meanTime,
            circularStdDevMinutes = circularStdDevMinutes,
            kappa = kappa,
            circularConfidence = circularConfidence,
            observationCount = eventTimestamps.size,
            dayOfWeekMask = dayOfWeekMask
        )
    }
    
    /**
     * Calculate circular mean direction.
     * Converts hour to angle on unit circle, then computes mean vector.
     * Handles midnight wraparound correctly.
     */
    private fun calculateCircularMean(times: List<Float>): Double {
        if (times.isEmpty()) return 0.0
        
        // Convert hours to angles (0-24 hours maps to 0-2π)
        val angles = times.map { (it / 24) * TWO_PI }
        
        // Calculate mean of sin and cos components
        val sinSum = angles.sumOf { sin(it) }
        val cosSum = angles.sumOf { cos(it) }
        
        // Mean direction
        return atan2(sinSum, cosSum)
    }
    
    /**
     * Safe atan2 implementation.
     */
    private fun atan2(y: Double, x: Double): Double {
        return when {
            x > 0 -> atan(y / x)
            x < 0 && y >= 0 -> atan(y / x) + PI
            x < 0 && y < 0 -> atan(y / x) - PI
            x == 0.0 && y > 0 -> PI / 2
            x == 0.0 && y < 0 -> -PI / 2
            else -> 0.0
        }
    }
    
    /**
     * Calculate circular variance.
     * R = mean resultant length (0 = random, 1 = perfect alignment)
     * Variance = 1 - R
     */
    private fun calculateCircularVariance(times: List<Float>, meanDirection: Double): Float {
        if (times.isEmpty()) return 1f
        
        val angles = times.map { (it / 24) * TWO_PI }
        
        // Calculate mean resultant length
        val rBar = sqrt(
            (angles.sumOf { cos(it) } / angles.size).let { it * it } +
            (angles.sumOf { sin(it) } / angles.size).let { it * it }
        ).toFloat()
        
        // Circular variance = 1 - R
        return (1f - rBar).coerceIn(0f, 1f)
    }
    
    /**
     * Calculate circular standard deviation in minutes.
     */
    private fun calculateCircularStdDev(circularVariance: Float): Float {
        // Circular standard deviation = sqrt(-2 * ln(R))
        // where R = 1 - circularVariance
        val r = (1f - circularVariance).coerceIn(0.001f, 1f)
        val stdDevRadians = sqrt(-2 * ln(r.toDouble())).toFloat()
        
        // Convert to minutes (24 hours = 2π radians, so 1 radian = 24*60/2π minutes)
        val minutesPerRadian = (24 * 60 / TWO_PI).toFloat()
        return (stdDevRadians * minutesPerRadian).coerceIn(0f, 720f)
    }
    
    /**
     * Calculate Von Mises kappa (concentration parameter).
     * Higher kappa = stronger concentration around mean direction.
     * 
     * Uses empirical approximation formula.
     */
    private fun calculateVonMisesKappa(n: Int, circularVariance: Float): Float {
        if (n < 2) return 0f
        
        // Mean resultant length R = 1 - variance
        val r = (1f - circularVariance).coerceIn(0f, 1f)
        
        // Approximation for kappa based on R
        // For small R: kappa ≈ 2R / (1 - R²) (Fisher's approximation)
        // For large R: kappa ≈ 1 / (2 * (1 - R)) (high concentration)
        return when {
            r < 0.5f -> (2 * r / (1 - r * r)).toFloat().coerceIn(0f, 100f)
            r < 0.9f -> ((1 - (1 - r) * 3).toFloat()).coerceIn(0f, 100f)
            else -> (1 / (2 * (1 - r))).toFloat().coerceIn(0f, 100f)
        }
    }
    
    /**
     * Calculate day of week mask from timestamps.
     * Bits 0-6 represent Monday-Sunday.
     */
    private fun calculateDayOfWeekMask(timestamps: List<Instant>): Int {
        var mask = 0
        for (ts in timestamps) {
            val day = ts.atZone(java.time.ZoneId.systemDefault()).dayOfWeek
            mask = mask or (1 shl (day.value - 1))
        }
        return mask
    }
    
    /**
     * Calculate decay factor based on time since last observation.
     * Uses exponential decay with configurable half-life.
     * 
     * Formula: decay(t) = (1 + t / halfLife)^(-β)
     * where β = ln(2) ≈ 0.693 (gives half-life property)
     * 
     * Simplified to: decay(t) = 2^(-t/halfLife)
     * 
     * @param lastSeenTimestamp When the pattern was last observed
     * @param now Current time
     * @param halfLifeDays Half-life of the pattern in days
     * @return Decay factor between 0 and 1
     */
    fun calculateDecayFactor(
        lastSeenTimestamp: Instant,
        now: Instant,
        halfLifeDays: Float = DEFAULT_HALF_LIFE_DAYS
    ): Float {
        val daysSince = java.time.Duration.between(lastSeenTimestamp, now).toDays()
        
        if (daysSince <= 0) return 1f
        
        // Exponential decay: 2^(-t/halfLife)
        val decay = exp(-ln(2.0) * daysSince / halfLifeDays).toFloat()
        
        return decay.coerceIn(0f, 1f)
    }
    
    /**
     * Calculate time slot affinity score.
     * Measures how well a time matches a target time slot.
     */
    fun calculateTimeSlotAffinity(
        meanTime: LocalTime,
        timeSlot: AbstractedEvent.TimeSlot
    ): Float {
        val slotRange = getTimeSlotRange(timeSlot)
        
        val hour = meanTime.hour + meanTime.minute / 60f
        
        return when {
            hour < slotRange.first -> {
                // Distance from start of slot
                val distance = slotRange.first - hour
                (1f - distance / 12f).coerceIn(0f, 1f)
            }
            hour > slotRange.second -> {
                // Distance from end of slot
                val distance = hour - slotRange.second
                (1f - distance / 12f).coerceIn(0f, 1f)
            }
            else -> 1f
        }
    }
    
    /**
     * Get hour range for a time slot.
     */
    private fun getTimeSlotRange(timeSlot: AbstractedEvent.TimeSlot): Pair<Float, Float> {
        return when (timeSlot) {
            AbstractedEvent.TimeSlot.EARLY_MORNING -> 5f to 7f
            AbstractedEvent.TimeSlot.MORNING -> 7f to 9f
            AbstractedEvent.TimeSlot.LATE_MORNING -> 9f to 12f
            AbstractedEvent.TimeSlot.MIDDAY -> 12f to 14f
            AbstractedEvent.TimeSlot.AFTERNOON -> 14f to 17f
            AbstractedEvent.TimeSlot.EVENING -> 17f to 20f
            AbstractedEvent.TimeSlot.NIGHT -> 20f to 23f
            AbstractedEvent.TimeSlot.LATE_NIGHT -> 23f to 5f
        }
    }
    
    /**
     * Calculate day of week weight.
     * Returns weight based on how frequently the pattern occurs on each day.
     */
    fun calculateDayOfWeekWeight(
        dayOfWeekMask: Int,
        targetDay: DayOfWeek
    ): Float {
        val bit = 1 shl (targetDay.value - 1)
        return if ((dayOfWeekMask and bit) != 0) 1f else 0f
    }
    
    /**
     * Calculate overall pattern strength combining circular statistics
     * with temporal features.
     */
    fun calculatePatternStrength(
        pattern: TemporalPattern,
        now: Instant,
        lastSeen: Instant
    ): Float {
        // Base strength from circular confidence
        val baseStrength = 1f - pattern.circularConfidence
        
        // Recency factor (decay)
        val recencyFactor = calculateDecayFactor(lastSeen, now)
        
        // Observation count factor (logarithmic to avoid over-weighting many observations)
        val countFactor = (ln(pattern.observationCount.toDouble()) / ln(30.0)).toFloat().coerceIn(0f, 1f)
        
        // Day diversity factor (more days = more robust pattern)
        val dayCount = countBits(pattern.dayOfWeekMask)
        val dayDiversityFactor = (dayCount / 7f).coerceIn(0f, 1f)
        
        // Weighted combination
        return (baseStrength * 0.4f + 
                recencyFactor * 0.3f + 
                countFactor * 0.15f + 
                dayDiversityFactor * 0.15f)
    }
    
    /**
     * Count set bits in an integer.
     */
    private fun countBits(n: Int): Int {
        var count = 0
        var value = n
        while (value != 0) {
            count++
            value = value and (value - 1)
        }
        return count
    }
    
    /**
     * Create empty pattern when insufficient data.
     */
    private fun createEmptyPattern(): TemporalPattern {
        return TemporalPattern(
            meanTime = LocalTime.NOON,
            circularStdDevMinutes = Float.MAX_VALUE,
            kappa = 0f,
            circularConfidence = 1f,
            observationCount = 0,
            dayOfWeekMask = 0
        )
    }
    
    /**
     * Detect pattern from AbstractedEvents.
     */
    fun detectFromEvents(events: List<AbstractedEvent>): TemporalPattern {
        return detectTimePattern(events.map { it.timestamp })
    }
    
    /**
     * Check if a pattern meets detection thresholds.
     */
    fun isSignificant(pattern: TemporalPattern): Boolean {
        return pattern.circularConfidence < CIRCULAR_VARIANCE_THRESHOLD &&
               pattern.observationCount >= MIN_OBSERVATIONS
    }
}
