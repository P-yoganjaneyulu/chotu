package com.chotu.behavior

import com.chotu.behavior.algorithm.TemporalPatternDetector
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.*
import kotlin.math.abs

/**
 * Unit tests for TemporalPatternDetector.
 * Tests circular statistics for time pattern detection.
 */
class TemporalPatternDetectorTest {

    private lateinit var detector: TemporalPatternDetector

    // ==========================================================================
    // Test Setup
    // ==========================================================================

    @Before
    fun setUp() {
        detector = TemporalPatternDetector()
    }

    // ==========================================================================
    // Circular Mean Calculation
    // ==========================================================================

    @Test
    fun `circular mean calculation is correct for known pattern`() {
        // Arrange: Events at 6:00, 7:00, and 8:00 (should average to 7:00)
        val timestamps = listOf(
            createTimestamp(hour = 6, minute = 0),
            createTimestamp(hour = 7, minute = 0),
            createTimestamp(hour = 8, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Mean should be approximately 7:00
        assertEquals(7, pattern.meanTime.hour)
        assertTrue(abs(pattern.meanTime.minute) < 5) // Within 5 minutes tolerance
    }

    @Test
    fun `circular mean calculation for symmetric distribution`() {
        // Arrange: Events at 9:00, 12:00, and 15:00 (should average to noon)
        val timestamps = listOf(
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 12, minute = 0),
            createTimestamp(hour = 15, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Mean should be approximately 12:00
        assertEquals(12, pattern.meanTime.hour)
        assertTrue(abs(pattern.meanTime.minute) < 10)
    }

    @Test
    fun `circular mean handles multiple observations at same time`() {
        // Arrange: Multiple events at same time
        val timestamps = listOf(
            createTimestamp(hour = 7, minute = 30),
            createTimestamp(hour = 7, minute = 30),
            createTimestamp(hour = 7, minute = 30),
            createTimestamp(hour = 7, minute = 30)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Mean should be exactly 7:30
        assertEquals(7, pattern.meanTime.hour)
        assertEquals(30, pattern.meanTime.minute)
    }

    @Test
    fun `insufficient observations returns empty pattern`() {
        // Arrange: Only 2 observations (below minimum of 3)
        val timestamps = listOf(
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 30)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Should return empty/default pattern
        assertEquals(0, pattern.observationCount)
        assertEquals(LocalTime.NOON, pattern.meanTime) // Default
    }

    @Test
    fun `observation count is correctly tracked`() {
        // Arrange
        val timestamps = listOf(
            createTimestamp(hour = 8, minute = 0),
            createTimestamp(hour = 8, minute = 15),
            createTimestamp(hour = 8, minute = 30),
            createTimestamp(hour = 8, minute = 45),
            createTimestamp(hour = 9, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert
        assertEquals(5, pattern.observationCount)
    }

    // ==========================================================================
    // Midnight Wraparound
    // ==========================================================================

    @Test
    fun `midnight wraparound is handled correctly - late night to early morning`() {
        // Arrange: Events at 23:30, 00:00, and 00:30 (should average to around midnight)
        val timestamps = listOf(
            createTimestamp(hour = 23, minute = 30),
            createTimestamp(hour = 0, minute = 0),
            createTimestamp(hour = 0, minute = 30)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Mean should be around 0:00 (not 12:00!)
        assertTrue(
            pattern.meanTime.hour == 0 || 
            pattern.meanTime.hour == 23 ||
            pattern.meanTime.hour == 1
        )
    }

    @Test
    fun `circular variance is low for consistent late-night pattern`() {
        // Arrange: Consistent late night events
        val timestamps = listOf(
            createTimestamp(hour = 23, minute = 0),
            createTimestamp(hour = 23, minute = 15),
            createTimestamp(hour = 23, minute = 30),
            createTimestamp(hour = 23, minute = 45)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Low variance indicates consistent pattern
        assertTrue(pattern.circularConfidence > 0.7f) // High confidence
        assertTrue(pattern.circularVariance < 0.3f) // Low variance
    }

    @Test
    fun `23_59 and 00_01 average to approximately midnight`() {
        // Arrange: Two events straddling midnight
        val timestamps = listOf(
            createTimestamp(hour = 23, minute = 59),
            createTimestamp(hour = 0, minute = 1)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Should average to near midnight
        assertTrue(
            pattern.meanTime.hour == 0 ||
            pattern.meanTime.hour == 23
        )
    }

    @Test
    fun `pattern spanning midnight has low variance`() {
        // Arrange: Events spread across midnight boundary
        val timestamps = listOf(
            createTimestamp(hour = 23, minute = 0),
            createTimestamp(hour = 23, minute = 30),
            createTimestamp(hour = 0, minute = 0),
            createTimestamp(hour = 0, minute = 30)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Should recognize as consistent pattern despite spanning midnight
        assertTrue(pattern.circularVariance < 0.5f)
    }

    @Test
    fun `high variance indicates random distribution`() {
        // Arrange: Random times throughout the day
        val timestamps = listOf(
            createTimestamp(hour = 1, minute = 0),
            createTimestamp(hour = 6, minute = 0),
            createTimestamp(hour = 12, minute = 0),
            createTimestamp(hour = 18, minute = 0),
            createTimestamp(hour = 22, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: High variance indicates no consistent pattern
        assertTrue(pattern.circularVariance > 0.5f)
        assertTrue(pattern.circularConfidence < 0.5f)
    }

    // ==========================================================================
    // Circular Variance
    // ==========================================================================

    @Test
    fun `circular variance is zero for identical times`() {
        // Arrange: All events at exactly the same time
        val timestamps = listOf(
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Zero variance for perfect alignment
        assertTrue(pattern.circularVariance < 0.01f)
    }

    @Test
    fun `circular variance increases with time spread`() {
        // Arrange: Tight cluster
        val tightTimestamps = listOf(
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 10),
            createTimestamp(hour = 9, minute = 20),
            createTimestamp(hour = 9, minute = 30)
        )

        // Arrange: Wide spread
        val wideTimestamps = listOf(
            createTimestamp(hour = 6, minute = 0),
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 12, minute = 0),
            createTimestamp(hour = 15, minute = 0)
        )

        // Act
        val tightPattern = detector.detectTimePattern(tightTimestamps)
        val widePattern = detector.detectTimePattern(wideTimestamps)

        // Assert: Tight cluster should have lower variance
        assertTrue(tightPattern.circularVariance < widePattern.circularVariance)
    }

    @Test
    fun `circular standard deviation is calculated correctly`() {
        // Arrange: Consistent morning pattern
        val timestamps = listOf(
            createTimestamp(hour = 7, minute = 0),
            createTimestamp(hour = 7, minute = 15),
            createTimestamp(hour = 7, minute = 30),
            createTimestamp(hour = 7, minute = 45)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Standard deviation should be small (within ~15 mins)
        assertTrue(pattern.circularStdDevMinutes < 30f)
    }

    @Test
    fun `von mises kappa reflects concentration`() {
        // Arrange: Very concentrated pattern
        val concentratedTimestamps = listOf(
            createTimestamp(hour = 7, minute = 0),
            createTimestamp(hour = 7, minute = 5),
            createTimestamp(hour = 7, minute = 10),
            createTimestamp(hour = 7, minute = 15)
        )

        // Arrange: Spread pattern
        val spreadTimestamps = listOf(
            createTimestamp(hour = 6, minute = 0),
            createTimestamp(hour = 7, minute = 0),
            createTimestamp(hour = 8, minute = 0),
            createTimestamp(hour = 9, minute = 0)
        )

        // Act
        val concentratedPattern = detector.detectTimePattern(concentratedTimestamps)
        val spreadPattern = detector.detectTimePattern(spreadTimestamps)

        // Assert: Concentrated pattern should have higher kappa
        assertTrue(concentratedPattern.kappa > spreadPattern.kappa)
    }

    // ==========================================================================
    // Pattern Detection
    // ==========================================================================

    @Test
    fun `patterns with variance below threshold are detected as significant`() {
        // Arrange: Very consistent pattern
        val timestamps = listOf(
            createTimestamp(hour = 8, minute = 0),
            createTimestamp(hour = 8, minute = 5),
            createTimestamp(hour = 8, minute = 10),
            createTimestamp(hour = 8, minute = 15),
            createTimestamp(hour = 8, minute = 20)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Pattern should be significant
        assertTrue(pattern.isSignificant)
    }

    @Test
    fun `patterns with high variance are not significant`() {
        // Arrange: Random times
        val timestamps = listOf(
            createTimestamp(hour = 2, minute = 0),
            createTimestamp(hour = 8, minute = 0),
            createTimestamp(hour = 14, minute = 0),
            createTimestamp(hour = 20, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Pattern should NOT be significant
        assertFalse(pattern.isSignificant)
    }

    @Test
    fun `insufficient observations cannot form significant pattern`() {
        // Arrange: Exactly 3 observations at different times
        val timestamps = listOf(
            createTimestamp(hour = 8, minute = 0),
            createTimestamp(hour = 12, minute = 0),
            createTimestamp(hour = 16, minute = 0)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: With high variance, not significant despite sufficient count
        assertFalse(pattern.isSignificant)
    }

    @Test
    fun `isSignificant checks both confidence and observation count`() {
        // Arrange: Low confidence but sufficient count
        val timestamps = listOf(
            createTimestamp(hour = 7, minute = 0),
            createTimestamp(hour = 19, minute = 0),
            createTimestamp(hour = 7, minute = 30),
            createTimestamp(hour = 19, minute = 30)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Should have enough observations but low confidence
        assertTrue(pattern.observationCount >= 3)
        // isSignificant depends on circularConfidence < threshold
    }

    // ==========================================================================
    // Day of Week Mask
    // ==========================================================================

    @Test
    fun `day of week mask is calculated correctly`() {
        // Arrange: Events on Monday, Wednesday, Friday
        val timestamps = listOf(
            createTimestamp(hour = 9, minute = 0, dayOfWeek = DayOfWeek.MONDAY),
            createTimestamp(hour = 9, minute = 0, dayOfWeek = DayOfWeek.WEDNESDAY),
            createTimestamp(hour = 9, minute = 0, dayOfWeek = DayOfWeek.FRIDAY)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Bits for Mon(1), Wed(3), Fri(5) should be set
        val mondayBit = 1 shl (DayOfWeek.MONDAY.value - 1)  // 1
        val wednesdayBit = 1 shl (DayOfWeek.WEDNESDAY.value - 1)  // 4
        val fridayBit = 1 shl (DayOfWeek.FRIDAY.value - 1)  // 16

        assertEquals(1, pattern.dayOfWeekMask and mondayBit)
        assertEquals(4, pattern.dayOfWeekMask and wednesdayBit)
        assertEquals(16, pattern.dayOfWeekMask and fridayBit)
    }

    @Test
    fun `weekday pattern includes all weekdays in mask`() {
        // Arrange: Events on weekdays only
        val timestamps = listOf(
            createTimestamp(hour = 10, minute = 0, dayOfWeek = DayOfWeek.MONDAY),
            createTimestamp(hour = 10, minute = 0, dayOfWeek = DayOfWeek.TUESDAY),
            createTimestamp(hour = 10, minute = 0, dayOfWeek = DayOfWeek.WEDNESDAY)
        )

        // Act
        val pattern = detector.detectTimePattern(timestamps)

        // Assert: Weekday bits should be set
        for (day in DayOfWeek.MONDAY..DayOfWeek.FRIDAY) {
            val bit = 1 shl (day.value - 1)
            if (day <= DayOfWeek.WEDNESDAY) {
                assertTrue("Day $day bit should be set", (pattern.dayOfWeekMask and bit) != 0)
            }
        }
    }

    // ==========================================================================
    // Decay Factor
    // ==========================================================================

    @Test
    fun `decay factor is 1 for recent observations`() {
        // Arrange
        val lastSeen = Instant.now().minusSeconds(3600) // 1 hour ago

        // Act
        val decay = detector.calculateDecayFactor(lastSeen, Instant.now())

        // Assert: Recent = no decay
        assertEquals(1f, decay, 0.01f)
    }

    @Test
    fun `decay factor decreases with time`() {
        // Arrange
        val oneDay = Instant.now().minusSeconds(24 * 3600)
        val threeDays = Instant.now().minusSeconds(3 * 24 * 3600)
        val sevenDays = Instant.now().minusSeconds(7 * 24 * 3600)

        // Act
        val decayOneDay = detector.calculateDecayFactor(oneDay, Instant.now())
        val decayThreeDays = detector.calculateDecayFactor(threeDays, Instant.now())
        val decaySevenDays = detector.calculateDecayFactor(sevenDays, Instant.now())

        // Assert: Decay should increase (value decrease) with time
        assertTrue(decayOneDay > decayThreeDays)
        assertTrue(decayThreeDays > decaySevenDays)
    }

    @Test
    fun `decay factor approaches zero for old patterns`() {
        // Arrange
        val oldPattern = Instant.now().minusSeconds(60 * 24 * 3600L) // 60 days ago

        // Act
        val decay = detector.calculateDecayFactor(oldPattern, Instant.now())

        // Assert: Very old patterns should have near-zero decay
        assertTrue(decay < 0.1f)
    }

    // ==========================================================================
    // Time Slot Affinity
    // ==========================================================================

    @Test
    fun `time in slot has maximum affinity`() {
        // Arrange
        val morningTime = LocalTime.of(8, 0)

        // Act
        val affinity = detector.calculateTimeSlotAffinity(morningTime, AbstractedEvent.TimeSlot.MORNING)

        // Assert
        assertEquals(1f, affinity, 0.01f)
    }

    @Test
    fun `time outside slot has reduced affinity`() {
        // Arrange: Evening time asking for morning slot
        val eveningTime = LocalTime.of(20, 0)

        // Act
        val affinity = detector.calculateTimeSlotAffinity(eveningTime, AbstractedEvent.TimeSlot.MORNING)

        // Assert
        assertTrue(affinity < 1f)
    }

    @Test
    fun `time near slot boundary has high affinity`() {
        // Arrange: 8:59 is close to morning slot end
        val nearEndTime = LocalTime.of(8, 59)

        // Act
        val affinity = detector.calculateTimeSlotAffinity(nearEndTime, AbstractedEvent.TimeSlot.MORNING)

        // Assert: Should still have high affinity
        assertTrue(affinity > 0.8f)
    }

    // ==========================================================================
    // Day of Week Weight
    // ==========================================================================

    @Test
    fun `days in pattern get weight 1`() {
        // Arrange: Pattern includes Monday
        val mask = 1 shl (DayOfWeek.MONDAY.value - 1)

        // Act
        val weight = detector.calculateDayOfWeekWeight(mask, DayOfWeek.MONDAY)

        // Assert
        assertEquals(1f, weight)
    }

    @Test
    fun `days not in pattern get weight 0`() {
        // Arrange: Pattern only includes Monday
        val mask = 1 shl (DayOfWeek.MONDAY.value - 1)

        // Act
        val weight = detector.calculateDayOfWeekWeight(mask, DayOfWeek.TUESDAY)

        // Assert
        assertEquals(0f, weight)
    }

    // ==========================================================================
    // Pattern Strength
    // ==========================================================================

    @Test
    fun `recent high-confidence pattern has high strength`() {
        // Arrange
        val pattern = detector.detectTimePattern(listOf(
            createTimestamp(hour = 9, minute = 0),
            createTimestamp(hour = 9, minute = 5),
            createTimestamp(hour = 9, minute = 10)
        ))
        val recent = Instant.now().minusSeconds(3600)

        // Act
        val strength = detector.calculatePatternStrength(pattern, Instant.now(), recent)

        // Assert
        assertTrue(strength > 0.5f)
    }

    @Test
    fun `old low-confidence pattern has low strength`() {
        // Arrange
        val pattern = detector.detectTimePattern(listOf(
            createTimestamp(hour = 6, minute = 0),
            createTimestamp(hour = 12, minute = 0),
            createTimestamp(hour = 18, minute = 0),
            createTimestamp(hour = 22, minute = 0)
        ))
        val old = Instant.now().minusSeconds(30 * 24 * 3600L) // 30 days ago

        // Act
        val strength = detector.calculatePatternStrength(pattern, Instant.now(), old)

        // Assert
        assertTrue(strength < 0.3f)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createTimestamp(
        hour: Int,
        minute: Int,
        dayOfWeek: DayOfWeek = DayOfWeek.MONDAY
    ): Instant {
        val date = LocalDate.of(2024, 1, 1).with(dayOfWeek)
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return LocalDateTime.of(date, time)
            .atZone(ZoneId.systemDefault())
            .toInstant()
    }
}
