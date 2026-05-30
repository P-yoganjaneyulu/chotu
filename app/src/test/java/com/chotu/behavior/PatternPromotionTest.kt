package com.chotu.behavior

import com.chotu.behavior.algorithm.PatternPromotionEngine
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Unit tests for PatternPromotionEngine.
 * Tests pattern-to-habit promotion lifecycle, tier assignment, and capacity management.
 */
class PatternPromotionTest {

    private lateinit var engine: PatternPromotionEngine

    // ==========================================================================
    // Test Setup
    // ==========================================================================

    @Before
    fun setUp() {
        engine = PatternPromotionEngine()
    }

    // ==========================================================================
    // Promotion Criteria Tests
    // ==========================================================================

    @Test
    fun `all promotion criteria must be met for pattern to promote`() {
        // Arrange: Pattern meeting all criteria
        val threeDaysAgo = Instant.now().minus(3, ChronoUnit.DAYS)
        val pattern = createPattern(
            confidenceRaw = 0.75f,
            observationCount = 7,
            firstSeenAt = threeDaysAgo,
            circularConfidence = 0.65f,
            dayOfWeekMask = 0x7F // All days
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 3)

        // Assert
        assertTrue("Pattern should be promoted when all criteria met", result is PatternPromotionEngine.PromotionResult.Promote)
    }

    @Test
    fun `confidence below 0_7 threshold fails promotion`() {
        // Arrange: Pattern with confidence below threshold
        val pattern = createPattern(
            confidenceRaw = 0.69f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 5)

        // Assert
        val promoteResult = result as? PatternPromotionEngine.PromotionResult.Promote
        assertNull("Pattern should not be promoted with confidence below 0.7", promoteResult)
    }

    @Test
    fun `insufficient occurrences fails promotion`() {
        // Arrange: Pattern with only 6 occurrences (threshold is 7)
        val pattern = createPattern(
            confidenceRaw = 0.8f,
            observationCount = 6,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 5)

        // Assert
        val promoteResult = result as? PatternPromotionEngine.PromotionResult.Promote
        assertNull("Pattern should not be promoted with fewer than 7 occurrences", promoteResult)
    }

    @Test
    fun `pattern younger than 3 days fails promotion`() {
        // Arrange: Pattern only 2 days old
        val twoDaysAgo = Instant.now().minus(2, ChronoUnit.DAYS)
        val pattern = createPattern(
            confidenceRaw = 0.85f,
            observationCount = 10,
            firstSeenAt = twoDaysAgo,
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 2)

        // Assert
        val promoteResult = result as? PatternPromotionEngine.PromotionResult.Promote
        assertNull("Pattern should not be promoted when younger than 3 days", promoteResult)
    }

    @Test
    fun `consistency below 0_6 threshold fails promotion`() {
        // Arrange: Pattern with low consistency (only weekday mask = Mon-Fri)
        val weekdayMask = 0x3E // Mon-Fri only, spread across 5 days
        val pattern = createPattern(
            confidenceRaw = 0.8f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(7, ChronoUnit.DAYS),
            circularConfidence = 0.5f, // Low time consistency
            dayOfWeekMask = weekdayMask
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 7)

        // Assert
        val promoteResult = result as? PatternPromotionEngine.PromotionResult.Promote
        assertNull("Pattern should not be promoted with consistency below 0.6", promoteResult)
    }

    // ==========================================================================
    // Habit Tier Assignment Tests
    // ==========================================================================

    @Test
    fun `EMERGING tier assigned for confidence 0_7 to 0_79`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.72f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 5) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Pattern should be promoted", result)
        assertEquals(
            "Confidence 0.72 should be EMERGING tier",
            PatternPromotionEngine.HabitTier.EMERGING,
            result?.tier
        )
    }

    @Test
    fun `ESTABLISHED tier assigned for confidence 0_8 to 0_89`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.85f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 5) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Pattern should be promoted", result)
        assertEquals(
            "Confidence 0.85 should be ESTABLISHED tier",
            PatternPromotionEngine.HabitTier.ESTABLISHED,
            result?.tier
        )
    }

    @Test
    fun `STRONG tier assigned for confidence 0_9 to 0_94`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.92f,
            observationCount = 15,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.75f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 5) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Pattern should be promoted", result)
        assertEquals(
            "Confidence 0.92 should be STRONG tier",
            PatternPromotionEngine.HabitTier.STRONG,
            result?.tier
        )
    }

    @Test
    fun `DOMINANT tier assigned for confidence 0_95 plus`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.97f,
            observationCount = 20,
            firstSeenAt = Instant.now().minus(10, ChronoUnit.DAYS),
            circularConfidence = 0.85f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 10) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Pattern should be promoted", result)
        assertEquals(
            "Confidence 0.97 should be DOMINANT tier",
            PatternPromotionEngine.HabitTier.DOMINANT,
            result?.tier
        )
    }

    // ==========================================================================
    // Demotion Flow Tests
    // ==========================================================================

    @Test
    fun `confidence drops below 0_5 results in demotion`() {
        // Arrange: Pattern with low confidence
        val pattern = createPattern(
            confidenceRaw = 0.45f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(7, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 7)

        // Assert
        assertEquals(
            "Pattern with confidence < 0.5 should be discarded",
            PatternPromotionEngine.PromotionResult.Discarded,
            result
        )
    }

    @Test
    fun `demoteHabit creates new pattern from habit`() {
        // Arrange: Existing habit
        val habit = createHabit(confidence = 0.45f)

        // Act
        val demotedPattern = engine.demoteHabit(habit)

        // Assert
        assertNotNull("Demoted pattern should not be null", demotedPattern)
        assertEquals(
            "Demoted pattern should have low confidence",
            0.45f,
            demotedPattern.confidenceRaw,
            0.01f
        )
        assertEquals(
            "Demoted pattern status should be DETECTED",
            Pattern.PatternStatus.DETECTED,
            demotedPattern.status
        )
    }

    // ==========================================================================
    // Cold Start Bypass Tests
    // ==========================================================================

    @Test
    fun `explicit confirmation bypasses all thresholds`() {
        // Arrange: Stable pattern (explicitly confirmed)
        val pattern = createPattern(
            confidenceRaw = 0.5f, // Low confidence
            observationCount = 1,  // Only 1 occurrence
            firstSeenAt = Instant.now(), // Just now - too young
            circularConfidence = 0.3f, // Low consistency
            dayOfWeekMask = 0x01, // Only Monday
            status = Pattern.PatternStatus.STABLE
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 0) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Explicitly confirmed pattern should bypass all thresholds", result)
        assertTrue(
            "Cold start override should be flagged",
            result?.wasColdStartOverride == true
        )
    }

    @Test
    fun `stable pattern bypasses threshold regardless of confidence`() {
        // Arrange: Stable pattern with any confidence
        val pattern = createPattern(
            confidenceRaw = 0.3f, // Very low confidence
            observationCount = 1,
            firstSeenAt = Instant.now(),
            circularConfidence = 0.1f,
            dayOfWeekMask = 0x01,
            status = Pattern.PatternStatus.STABLE
        )

        // Act
        val result = engine.evaluateForPromotion(pattern, profileAgeDays = 0) as? PatternPromotionEngine.PromotionResult.Promote

        // Assert
        assertNotNull("Stable pattern should always be promoted", result)
        assertEquals(
            "Stable pattern should become ESTABLISHED tier",
            PatternPromotionEngine.HabitTier.ESTABLISHED,
            result?.tier
        )
    }

    // ==========================================================================
    // Habit Capacity (Fifty Cap) Tests
    // ==========================================================================

    @Test
    fun `no demotion needed when under 50 habits`() {
        // Arrange: 49 habits (under cap)
        val habits = (1..49).map { createHabit(id = "habit_$it", confidence = 0.8f) }

        // Act
        val habitToDemote = engine.needsToDemoteForNewHabit(habits)

        // Assert
        assertNull(
            "Should not need to demote when under 50 habits",
            habitToDemote
        )
    }

    @Test
    fun `demotion triggered when at 50 habits`() {
        // Arrange: 50 habits (at cap)
        val habits = (1..50).map { createHabit(id = "habit_$it", confidence = 0.8f) }

        // Act
        val habitToDemote = engine.needsToDemoteForNewHabit(habits)

        // Assert
        assertNotNull(
            "Should need to demote when at 50 habits",
            habitToDemote
        )
    }

    @Test
    fun `lowest confidence habit is selected for demotion`() {
        // Arrange: 50 habits with varying confidence
        val habits = listOf(
            createHabit(id = "high", confidence = 0.95f),
            createHabit(id = "medium", confidence = 0.75f),
            createHabit(id = "low", confidence = 0.55f)
        ) + (1..47).map { createHabit(id = "other_$it", confidence = 0.85f) }

        // Act
        val habitToDemote = engine.needsToDemoteForNewHabit(habits)

        // Assert
        assertNotNull("Should select habit for demotion", habitToDemote)
        assertEquals(
            "Lowest confidence habit should be demoted",
            "low",
            habitToDemote?.id
        )
    }

    @Test
    fun `promoteWithCapacityManagement returns both new and demoted habit`() {
        // Arrange: Pattern meeting all criteria, 50 existing habits
        val pattern = createPattern(
            confidenceRaw = 0.85f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F
        )
        val existingHabits = (1..50).map { createHabit(id = "habit_$it", confidence = 0.8f) }

        // Act
        val (newHabit, habitToDemote) = engine.promoteWithCapacityManagement(
            pattern = pattern,
            currentHabits = existingHabits,
            profileAgeDays = 5
        )

        // Assert
        assertNotNull("New habit should be created", newHabit)
        assertNotNull("Habit to demote should be returned", habitToDemote)
    }

    // ==========================================================================
    // Habit Building Tests
    // ==========================================================================

    @Test
    fun `buildHabit creates correct habit structure`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.85f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F,
            patternType = Pattern.PatternType.TIME_OF_DAY
        )

        // Act
        val habit = engine.buildHabit(
            pattern = pattern,
            confidence = 0.85f,
            tier = PatternPromotionEngine.HabitTier.ESTABLISHED
        )

        // Assert
        assertEquals("Source pattern ID should be preserved", pattern.id, habit.sourcePatternId)
        assertEquals("Pattern type should be preserved", Pattern.PatternType.TIME_OF_DAY, habit.patternType)
        assertTrue("Habit should have explicit flag set", habit.isExplicitlyLearned)
        assertEquals(
            "Weight should match ESTABLISHED tier",
            0.8f,
            habit.weight,
            0.01f
        )
    }

    @Test
    fun `habit tier affects weight correctly`() {
        // Arrange & Act & Assert
        val dominantHabit = engine.buildHabit(
            pattern = createPattern(confidenceRaw = 0.96f),
            confidence = 0.96f,
            tier = PatternPromotionEngine.HabitTier.DOMINANT
        )
        assertEquals("DOMINANT weight should be 1.0", 1.0f, dominantHabit.weight, 0.01f)

        val strongHabit = engine.buildHabit(
            pattern = createPattern(confidenceRaw = 0.92f),
            confidence = 0.92f,
            tier = PatternPromotionEngine.HabitTier.STRONG
        )
        assertEquals("STRONG weight should be 0.9", 0.9f, strongHabit.weight, 0.01f)

        val establishedHabit = engine.buildHabit(
            pattern = createPattern(confidenceRaw = 0.85f),
            confidence = 0.85f,
            tier = PatternPromotionEngine.HabitTier.ESTABLISHED
        )
        assertEquals("ESTABLISHED weight should be 0.8", 0.8f, establishedHabit.weight, 0.01f)

        val emergingHabit = engine.buildHabit(
            pattern = createPattern(confidenceRaw = 0.72f),
            confidence = 0.72f,
            tier = PatternPromotionEngine.HabitTier.EMERGING
        )
        assertEquals("EMERGING weight should be 0.7", 0.7f, emergingHabit.weight, 0.01f)
    }

    // ==========================================================================
    // Confidence Calculation Tests
    // ==========================================================================

    @Test
    fun `calculatePatternConfidence applies decay factor`() {
        // Arrange
        val pattern = createPattern(
            confidenceRaw = 0.8f,
            observationCount = 10,
            firstSeenAt = Instant.now().minus(5, ChronoUnit.DAYS),
            circularConfidence = 0.7f,
            dayOfWeekMask = 0x7F,
            decayFactor = 0.9f
        )

        // Act
        val confidence = engine.calculatePatternConfidence(pattern)

        // Assert
        assertEquals(
            "Decayed confidence should be 0.8 * 0.9 = 0.72",
            0.72f,
            confidence,
            0.01f
        )
    }

    @Test
    fun `confidence is bounded between 0 and 1`() {
        // Arrange: Pattern with extreme decay
        val pattern = createPattern(
            confidenceRaw = 0.9f,
            observationCount = 1,
            firstSeenAt = Instant.now(),
            circularConfidence = 0.8f,
            dayOfWeekMask = 0x01,
            decayFactor = 0.1f
        )

        // Act
        val confidence = engine.calculatePatternConfidence(pattern)

        // Assert
        assertTrue("Confidence should be >= 0", confidence >= 0f)
        assertTrue("Confidence should be <= 1", confidence <= 1f)
    }

    // ==========================================================================
    // Tier Description Tests
    // ==========================================================================

    @Test
    fun `getTierDescription returns correct strings`() {
        assertEquals("EMERGING description", "Emerging Habit", engine.getTierDescription(PatternPromotionEngine.HabitTier.EMERGING))
        assertEquals("ESTABLISHED description", "Established Habit", engine.getTierDescription(PatternPromotionEngine.HabitTier.ESTABLISHED))
        assertEquals("STRONG description", "Strong Habit", engine.getTierDescription(PatternPromotionEngine.HabitTier.STRONG))
        assertEquals("DOMINANT description", "Dominant Pattern", engine.getTierDescription(PatternPromotionEngine.HabitTier.DOMINANT))
    }

    @Test
    fun `getTierColorHex returns valid hex colors`() {
        assertEquals("#4CAF50", engine.getTierColorHex(PatternPromotionEngine.HabitTier.EMERGING))
        assertEquals("#2196F3", engine.getTierColorHex(PatternPromotionEngine.HabitTier.ESTABLISHED))
        assertEquals("#9C27B0", engine.getTierColorHex(PatternPromotionEngine.HabitTier.STRONG))
        assertEquals("#FF9800", engine.getTierColorHex(PatternPromotionEngine.HabitTier.DOMINANT))
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createPattern(
        id: String = "test_pattern",
        confidenceRaw: Float = 0.7f,
        observationCount: Int = 7,
        firstSeenAt: Instant = Instant.now().minus(5, ChronoUnit.DAYS),
        circularConfidence: Float? = 0.6f,
        dayOfWeekMask: Int = 0x7F,
        patternType: Pattern.PatternType = Pattern.PatternType.TIME_OF_DAY,
        status: Pattern.PatternStatus = Pattern.PatternStatus.LEARNING,
        decayFactor: Float = 1.0f
    ): Pattern {
        return Pattern(
            id = id,
            patternType = patternType,
            confidenceRaw = confidenceRaw,
            timeSlot = AbstractedEvent.TimeSlot.MORNING,
            dayOfWeekMask = dayOfWeekMask,
            averageTime = LocalTime.of(8, 0),
            circularConfidence = circularConfidence,
            timeStdDevMinutes = 60,
            involvedPackageHashes = setOf("hash1", "hash2"),
            involvedAppCategories = setOf(AbstractedEvent.AppCategory.SOCIAL),
            firstSeenAt = firstSeenAt,
            lastSeenAt = Instant.now(),
            observationCount = observationCount,
            decayFactor = decayFactor,
            status = status
        )
    }

    private fun createHabit(
        id: String = "test_habit",
        confidence: Float = 0.8f,
        patternType: Pattern.PatternType = Pattern.PatternType.TIME_OF_DAY
    ): Habit {
        return Habit(
            id = id,
            sourcePatternId = "source_$id",
            patternType = patternType,
            typicalTime = LocalTime.of(8, 0),
            timeConfidence = confidence,
            dayOfWeekMask = 0x7F,
            predictedAction = Habit.PredictedAction(
                actionType = Habit.PredictedAction.ActionType.OPEN_APP,
                targetAppCategory = AbstractedEvent.AppCategory.SOCIAL
            ),
            confidenceScore = ConfidenceScore(
                raw = confidence,
                bayesian = confidence,
                prior = 0.5f,
                alpha = (confidence * 100).toInt(),
                beta = ((1 - confidence) * 100).toInt(),
                effectiveSampleSize = 50,
                confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH
            ),
            promotionTimestamp = Instant.now().minus(30, ChronoUnit.DAYS),
            triggerCount = 10,
            acceptanceCount = 8,
            rejectionCount = 2,
            weight = confidence,
            weightLastUpdated = Instant.now(),
            currentDecayFactor = 1.0f,
            decayHalfLifeDays = 7
        )
    }
}
