package com.chotu.behavior.algorithm

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import java.time.Instant
import java.time.LocalTime
import java.util.UUID

/**
 * Pattern Promotion Engine.
 * 
 * Manages the lifecycle of patterns as they evolve into habits.
 * 
 * Promotion Criteria:
 * - confidence > 0.7
 * - occurrences >= 7
 * - age >= 3 days
 * - consistency > 0.6
 * 
 * Habit Tiers:
 * - EMERGING (0.7-0.79): Newly confirmed habit
 * - ESTABLISHED (0.8-0.89): Well-confirmed habit
 * - STRONG (0.9-0.94): Very reliable habit
 * - DOMINANT (0.95+): Core behavior pattern
 * 
 * Demotion: confidence drops below 0.5 → demote back to Pattern
 * 
 * Cold Start Override: explicit user confirmation → immediately ESTABLISHED
 * 
 * Cap: max 50 habits, delete lowest confidence before promoting
 */
class PatternPromotionEngine(
    private val confidenceScorer: ConfidenceScorer = ConfidenceScorer()
) {
    
    companion object {
        private const val MIN_CONFIDENCE_THRESHOLD = 0.7f
        private const val MIN_OCCURRENCES = 7
        private const val MIN_AGE_DAYS = 3L
        private const val MIN_CONSISTENCY = 0.6f
        
        private const val DEMOTION_THRESHOLD = 0.5f
        
        private const val MAX_HABITS = 50
        
        // Consistency weights for time slot vs day of week
        private const val TIME_CONSISTENCY_WEIGHT = 0.6f
        private const val DAY_CONSISTENCY_WEIGHT = 0.4f
    }
    
    /**
     * Habit tier based on confidence level.
     */
    enum class HabitTier {
        EMERGING,     // 0.7-0.79
        ESTABLISHED,  // 0.8-0.89
        STRONG,       // 0.9-0.94
        DOMINANT      // 0.95+
    }
    
    /**
     * Sealed class representing promotion result.
     */
    sealed class PromotionResult {
        data object Observe : PromotionResult()
        data class Promote(
            val habit: Habit,
            val tier: HabitTier,
            val wasColdStartOverride: Boolean = false
        ) : PromotionResult()
        data object Discarded : PromotionResult()
    }
    
    /**
     * Evaluate a pattern for promotion to habit.
     * 
     * @param pattern Pattern to evaluate
     * @param profileAgeDays Age of behavior profile in days
     * @param currentTime Current timestamp
     * @return PromotionResult indicating what action to take
     */
    fun evaluateForPromotion(
        pattern: Pattern,
        profileAgeDays: Int,
        currentTime: Instant = Instant.now()
    ): PromotionResult {
        // Calculate pattern confidence
        val confidence = calculatePatternConfidence(pattern)
        
        // Check cold start override first (explicit user confirmation)
        if (pattern.status == Pattern.PatternStatus.STABLE) {
            val tier = determineTier(confidence)
            val habit = buildHabit(pattern, confidence, tier, isExplicitlyLearned = true)
            return PromotionResult.Promote(habit, tier, wasColdStartOverride = true)
        }
        
        // Check promotion criteria
        val criteriaMet = evaluatePromotionCriteria(
            confidence = confidence,
            observationCount = pattern.observationCount,
            firstSeenAt = pattern.firstSeenAt,
            currentTime = currentTime,
            pattern = pattern
        )
        
        return when {
            criteriaMet.canPromote -> {
                // Check if we need to demote existing habit or make room
                val tier = determineTier(confidence)
                PromotionResult.Promote(
                    habit = buildHabit(pattern, confidence, tier),
                    tier = tier
                )
            }
            criteriaMet.shouldDiscard -> {
                PromotionResult.Discarded
            }
            else -> {
                PromotionResult.Observe
            }
        }
    }
    
    /**
     * Promotion criteria evaluation result.
     */
    data class PromotionCriteriaResult(
        val canPromote: Boolean,
        val shouldDiscard: Boolean,
        val reasons: List<String>
    )
    
    /**
     * Evaluate all promotion criteria.
     */
    private fun evaluatePromotionCriteria(
        confidence: Float,
        observationCount: Int,
        firstSeenAt: Instant,
        currentTime: Instant,
        pattern: Pattern
    ): PromotionCriteriaResult {
        val reasons = mutableListOf<String>()
        
        // Check confidence threshold
        val meetsConfidence = confidence > MIN_CONFIDENCE_THRESHOLD
        if (!meetsConfidence) {
            reasons.add("Confidence ${String.format("%.2f", confidence)} below threshold $MIN_CONFIDENCE_THRESHOLD")
        }
        
        // Check occurrence count
        val meetsOccurrences = observationCount >= MIN_OCCURRENCES
        if (!meetsOccurrences) {
            reasons.add("Occurrences $observationCount below threshold $MIN_OCCURRENCES")
        }
        
        // Check age
        val ageDays = java.time.Duration.between(firstSeenAt, currentTime).toDays()
        val meetsAge = ageDays >= MIN_AGE_DAYS
        if (!meetsAge) {
            reasons.add("Age ${ageDays}days below threshold ${MIN_AGE_DAYS}days")
        }
        
        // Check consistency
        val consistency = calculateConsistency(pattern)
        val meetsConsistency = consistency > MIN_CONSISTENCY
        if (!meetsConsistency) {
            reasons.add("Consistency ${String.format("%.2f", consistency)} below threshold $MIN_CONSISTENCY")
        }
        
        // Discard if confidence very low
        val shouldDiscard = confidence < DEMOTION_THRESHOLD
        
        val canPromote = meetsConfidence && meetsOccurrences && meetsAge && meetsConsistency
        
        return PromotionCriteriaResult(
            canPromote = canPromote,
            shouldDiscard = shouldDiscard,
            reasons = reasons
        )
    }
    
    /**
     * Calculate confidence score for a pattern.
     * Combines raw confidence with temporal decay.
     */
    fun calculatePatternConfidence(pattern: Pattern): Float {
        // Base confidence from pattern
        val baseConfidence = pattern.confidenceRaw
        
        // Apply decay factor
        val decayedConfidence = baseConfidence * pattern.decayFactor
        
        // If pattern has Bayesian confidence score, use it
        // This would typically come from ConfidenceScore stored in pattern
        
        return decayedConfidence.coerceIn(0f, 1f)
    }
    
    /**
     * Calculate consistency score for a pattern.
     * Combines time consistency and day-of-week consistency.
     */
    private fun calculateConsistency(pattern: Pattern): Float {
        // Time consistency: based on circular confidence (if available)
        val timeConsistency = pattern.circularConfidence 
            ?: (1f - (pattern.timeStdDevMinutes?.toFloat()?.div(360f) ?: 0.5f))
        
        // Day of week consistency: based on day mask spread
        val dayCount = countBits(pattern.dayOfWeekMask)
        val dayConsistency = if (dayCount > 0) {
            kotlin.math.min(dayCount.toFloat() / 7f, 1f)
        } else {
            0.5f // Neutral if no day data
        }
        
        // Weighted combination
        return (timeConsistency * TIME_CONSISTENCY_WEIGHT + 
                dayConsistency * DAY_CONSISTENCY_WEIGHT)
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
     * Determine habit tier based on confidence.
     */
    private fun determineTier(confidence: Float): HabitTier {
        return when {
            confidence >= 0.95f -> HabitTier.DOMINANT
            confidence >= 0.90f -> HabitTier.STRONG
            confidence >= 0.80f -> HabitTier.ESTABLISHED
            else -> HabitTier.EMERGING
        }
    }
    
    /**
     * Build a Habit from a Pattern.
     */
    fun buildHabit(
        pattern: Pattern,
        confidence: Float,
        tier: HabitTier,
        isExplicitlyLearned: Boolean = false
    ): Habit {
        // Determine action type based on pattern type
        val actionType = when (pattern.patternType) {
            Pattern.PatternType.TIME_OF_DAY -> Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND
            Pattern.PatternType.APP_SEQUENCE,
            Pattern.PatternType.APP_TRANSITION -> Habit.PredictedAction.ActionType.OPEN_APP
            Pattern.PatternType.USAGE_DURATION -> Habit.PredictedAction.ActionType.PROVIDE_CONTEXTUAL_CARD
            Pattern.PatternType.LOCATION_CONTEXT -> Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND
            else -> Habit.PredictedAction.ActionType.NONE
        }
        
        // Get first involved app category
        val appCategory = pattern.involvedAppCategories.firstOrNull() 
            ?: AbstractedEvent.AppCategory.UNKNOWN
        
        // Get typical time from pattern
        val typicalTime = pattern.averageTime ?: LocalTime.NOON
        
        // Calculate confidence score
        val confidenceScore = ConfidenceScore.fromObservations(
            successes = (pattern.observationCount * confidence).toInt(),
            failures = (pattern.observationCount * (1 - confidence)).toInt()
        )
        
        // Determine weight based on tier
        val weight = when (tier) {
            HabitTier.DOMINANT -> 1.0f
            HabitTier.STRONG -> 0.9f
            HabitTier.ESTABLISHED -> 0.8f
            HabitTier.EMERGING -> 0.7f
        }
        
        return Habit(
            id = UUID.randomUUID().toString(),
            sourcePatternId = pattern.id,
            patternType = pattern.patternType,
            typicalTime = typicalTime,
            timeConfidence = pattern.circularConfidence ?: confidence,
            dayOfWeekMask = pattern.dayOfWeekMask,
            predictedAction = Habit.PredictedAction(
                actionType = actionType,
                targetPackageHash = pattern.involvedPackageHashes.firstOrNull(),
                targetAppCategory = appCategory
            ),
            confidenceScore = confidenceScore,
            promotionTimestamp = Instant.now(),
            triggerCount = 0,
            acceptanceCount = 0,
            rejectionCount = 0,
            weight = weight,
            weightLastUpdated = Instant.now(),
            currentDecayFactor = 1.0f,
            decayHalfLifeDays = calculateDecayHalfLife(pattern),
            isExplicitlyLearned = isExplicitlyLearned
        )
    }
    
    /**
     * Calculate decay half-life based on pattern frequency.
     */
    private fun calculateDecayHalfLife(pattern: Pattern): Int {
        // Calculate weekly frequency from observation count and age
        val ageDays = kotlin.math.max(1, pattern.observationCount) // Avoid division by zero
        val weeklyFrequency = pattern.observationCount.toFloat() / ageDays * 7
        
        return when {
            weeklyFrequency >= 5 -> 7  // Daily patterns
            weeklyFrequency >= 1 -> 14  // Weekly patterns
            else -> 30                   // Rare patterns
        }
    }
    
    /**
     * Demote a habit back to pattern.
     * Called when confidence drops below threshold.
     */
    fun demoteHabit(habit: Habit): Pattern {
        return Pattern(
            id = UUID.randomUUID().toString(), // New pattern ID
            patternType = habit.patternType,
            confidenceRaw = habit.confidenceScore.bayesian,
            timeSlot = null, // Would need to derive from habit
            dayOfWeekMask = habit.dayOfWeekMask,
            averageTime = habit.typicalTime,
            circularConfidence = habit.timeConfidence,
            eventSequence = emptyList(),
            clusterId = null,
            involvedPackageHashes = habit.predictedAction.targetPackageHash?.let { setOf(it) } ?: emptySet(),
            involvedAppCategories = habit.predictedAction.targetAppCategory?.let { setOf(it) } ?: emptySet(),
            firstSeenAt = habit.promotionTimestamp,
            lastSeenAt = Instant.now(),
            observationCount = habit.triggerCount,
            decayFactor = habit.currentDecayFactor,
            status = Pattern.PatternStatus.DETECTED
        )
    }
    
    /**
     * Check if we need to make room for a new habit.
     * Returns habit to demote (lowest confidence) or null if under cap.
     */
    fun needsToDemoteForNewHabit(currentHabits: List<Habit>): Habit? {
        if (currentHabits.size < MAX_HABITS) {
            return null
        }
        
        // Find lowest confidence habit
        return currentHabits.minByOrNull { it.confidenceScore.bayesian }
    }
    
    /**
     * Promote pattern and handle capacity limits.
     * Returns the habit to promote and any habit that needs demotion.
     */
    fun promoteWithCapacityManagement(
        pattern: Pattern,
        currentHabits: List<Habit>,
        profileAgeDays: Int,
        currentTime: Instant = Instant.now()
    ): Pair<Habit, Habit?> {
        val result = evaluateForPromotion(pattern, profileAgeDays, currentTime)
        
        return when (result) {
            is PromotionResult.Promote -> {
                val habitToDemote = needsToDemoteForNewHabit(currentHabits)
                Pair(result.habit, habitToDemote)
            }
            else -> {
                throw IllegalStateException("Cannot promote pattern: $result")
            }
        }
    }
    
    /**
     * Update habit confidence based on user feedback.
     */
    fun updateHabitConfidence(
        habit: Habit,
        wasAccepted: Boolean,
        wasShown: Boolean
    ): Habit {
        val updatedScore = confidenceScorer.updateConfidence(
            habit.confidenceScore,
            wasAccepted,
            wasShown
        )
        
        return habit.copy(
            confidenceScore = updatedScore,
            acceptanceCount = if (wasAccepted && wasShown) habit.acceptanceCount + 1 else habit.acceptanceCount,
            rejectionCount = if (!wasAccepted && wasShown) habit.rejectionCount + 1 else habit.rejectionCount
        )
    }
    
    /**
     * Update habit decay factor.
     */
    fun updateHabitDecay(
        habit: Habit,
        currentTime: Instant = Instant.now()
    ): Habit {
        val decayFactor = DecayFunction.calculate(
            habit.lastTriggeredAt ?: habit.promotionTimestamp,
            currentTime,
            habit.decayHalfLifeDays.toFloat()
        )
        
        // Check if habit should be demoted due to decay
        if (decayFactor < DecayFunction.DELETION_THRESHOLD) {
            // Return habit with zero decay (will be filtered out)
            return habit.copy(currentDecayFactor = 0f)
        }
        
        return habit.copy(currentDecayFactor = decayFactor)
    }
    
    /**
     * Get tier description for UI display.
     */
    fun getTierDescription(tier: HabitTier): String {
        return when (tier) {
            HabitTier.EMERGING -> "Emerging Habit"
            HabitTier.ESTABLISHED -> "Established Habit"
            HabitTier.STRONG -> "Strong Habit"
            HabitTier.DOMINANT -> "Dominant Pattern"
        }
    }
    
    /**
     * Get tier color for UI display (hex color).
     */
    fun getTierColorHex(tier: HabitTier): String {
        return when (tier) {
            HabitTier.EMERGING -> "#4CAF50"    // Green
            HabitTier.ESTABLISHED -> "#2196F3" // Blue
            HabitTier.STRONG -> "#9C27B0"      // Purple
            HabitTier.DOMINANT -> "#FF9800"    // Orange
        }
    }
}
