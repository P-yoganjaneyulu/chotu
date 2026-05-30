package com.chotu.behavior

import com.chotu.behavior.algorithm.DecayFunction
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

/**
 * Unit tests for DecayFunction.
 * Tests exponential decay for behavioral pattern aging including
 * power law calculations, deletion thresholds, half-life adaptation,
 * burst compensation, and decay categories.
 */
class DecayFunctionTest {

    // ==========================================================================
    // Power Law Values Tests
    // ==========================================================================

    @Test
    fun `decay at t equals 1 equals expected power law value`() {
        val lastSeen = Instant.now().minusSeconds(24 * 3600L)
        val current = Instant.now()

        val decay = DecayFunction.calculate(lastSeen, current, halfLifeDays = 7f)

        assertTrue("Decay at day 1 should be ~0.909", abs(decay - 0.909f) < 0.01f)
    }

    @Test
    fun `decay at t equals 7 equals 0_5 half-life`() {
        val lastSeen = Instant.now().minusSeconds(7 * 24 * 3600L)
        val current = Instant.now()

        val decay = DecayFunction.calculate(lastSeen, current, halfLifeDays = 7f)

        assertEquals("Half-life should produce decay of 0.5", 0.5f, decay, 0.01f)
    }

    @Test
    fun `decay at t equals 30 follows power law`() {
        val lastSeen = Instant.now().minusSeconds(30 * 24 * 3600L)
        val current = Instant.now()

        val decay = DecayFunction.calculate(lastSeen, current, halfLifeDays = 7f)

        assertTrue("Decay at 30 days should be < 0.1", decay < 0.1f)
        assertTrue("Decay at 30 days should be > 0.01", decay > 0.01f)
    }

    @Test
    fun `decay at t equals 0 returns 1`() {
        val lastSeen = Instant.now()
        val current = Instant.now()

        val decay = DecayFunction.calculate(lastSeen, current)

        assertEquals("No decay for current observation", 1f, decay, 0.001f)
    }

    @Test
    fun `decay decreases monotonically with time`() {
        val now = Instant.now()

        val decay1 = DecayFunction.calculate(now.minusSeconds(1 * 24 * 3600L), now)
        val decay3 = DecayFunction.calculate(now.minusSeconds(3 * 24 * 3600L), now)
        val decay7 = DecayFunction.calculate(now.minusSeconds(7 * 24 * 3600L), now)
        val decay14 = DecayFunction.calculate(now.minusSeconds(14 * 24 * 3600L), now)

        assertTrue("Decay should decrease", decay3 < decay1)
        assertTrue("Decay should decrease", decay7 < decay3)
        assertTrue("Decay should decrease", decay14 < decay7)
    }

    @Test
    fun `calculateFromDays matches calculate for same intervals`() {
        val lastSeen = Instant.now().minusSeconds(5 * 24 * 3600L)
        val current = Instant.now()

        val byInstant = DecayFunction.calculate(lastSeen, current, halfLifeDays = 7f)
        val byDays = DecayFunction.calculateFromDays(5f, halfLifeDays = 7f)

        assertEquals("Both methods should produce same result", byInstant, byDays, 0.001f)
    }

    @Test
    fun `different half-lives produce different decay curves`() {
        val lastSeen = Instant.now().minusSeconds(14 * 24 * 3600L)

        val decayWeekly = DecayFunction.calculate(lastSeen, Instant.now(), halfLifeDays = 7f)
        val decayRare = DecayFunction.calculate(lastSeen, Instant.now(), halfLifeDays = 30f)

        assertTrue("Weekly half-life decays faster", decayWeekly < decayRare)
    }

    // ==========================================================================
    // Deletion Threshold Tests
    // ==========================================================================

    @Test
    fun `patterns below threshold should be deleted`() {
        val veryOld = Instant.now().minusSeconds(60 * 24 * 3600L)

        val decay = DecayFunction.calculate(veryOld, Instant.now(), halfLifeDays = 7f)
        val shouldDelete = DecayFunction.shouldDelete(decay)

        assertTrue("Very old patterns should be deleted", shouldDelete)
    }

    @Test
    fun `patterns above threshold should not be deleted`() {
        val recent = Instant.now().minusSeconds(2 * 24 * 3600L)

        val decay = DecayFunction.calculate(recent, Instant.now(), halfLifeDays = 7f)
        val shouldDelete = DecayFunction.shouldDelete(decay)

        assertFalse("Recent patterns should not be deleted", shouldDelete)
    }

    @Test
    fun `deletion threshold is exactly 0_05`() {
        assertEquals("Deletion threshold should be 0.05", 0.05f, DecayFunction.DELETION_THRESHOLD, 0.001f)
    }

    @Test
    fun `shouldDelete returns false for decay exactly at threshold`() {
        val atThreshold = 0.05f

        val shouldDelete = DecayFunction.shouldDelete(atThreshold)

        assertFalse("At threshold should not be deleted (strict less than)", shouldDelete)
    }

    @Test
    fun `shouldDelete returns true for decay below threshold`() {
        val belowThreshold = 0.049f

        val shouldDelete = DecayFunction.shouldDelete(belowThreshold)

        assertTrue("Below threshold should be deleted", shouldDelete)
    }

    // ==========================================================================
    // Half-Life Adaptation Tests
    // ==========================================================================

    @Test
    fun `daily patterns use 7-day half-life`() {
        val weeklyFrequency = 6f

        val halfLife = DecayFunction.getHalfLifeForPattern(weeklyFrequency)

        assertEquals("Daily patterns should use 7-day half-life", 7, halfLife)
    }

    @Test
    fun `weekly patterns use 14-day half-life`() {
        val weeklyFrequency = 2f

        val halfLife = DecayFunction.getHalfLifeForPattern(weeklyFrequency)

        assertEquals("Weekly patterns should use 14-day half-life", 14, halfLife)
    }

    @Test
    fun `rare patterns use 30-day half-life`() {
        val weeklyFrequency = 0.5f

        val halfLife = DecayFunction.getHalfLifeForPattern(weeklyFrequency)

        assertEquals("Rare patterns should use 30-day half-life", 30, halfLife)
    }

    @Test
    fun `daily patterns decay faster than weekly patterns`() {
        val age = Instant.now().minusSeconds(10 * 24 * 3600L)

        val decayDaily = DecayFunction.calculate(age, Instant.now(), halfLifeDays = 7f)
        val decayWeekly = DecayFunction.calculate(age, Instant.now(), halfLifeDays = 14f)
        val decayRare = DecayFunction.calculate(age, Instant.now(), halfLifeDays = 30f)

        assertTrue("Daily decays fastest", decayDaily < decayWeekly)
        assertTrue("Weekly decays slower than daily", decayWeekly < decayRare)
    }

    @Test
    fun `beta parameter varies by frequency`() {
        val betaDaily = DecayFunction.calculateBeta(6f)
        val betaWeekly = DecayFunction.calculateBeta(2f)
        val betaRare = DecayFunction.calculateBeta(0.5f)

        assertTrue("Daily patterns have highest beta", betaDaily > betaWeekly)
        assertTrue("Weekly patterns have medium beta", betaWeekly > betaRare)
    }

    // ==========================================================================
    // Inverse Calculation Tests
    // ==========================================================================

    @Test
    fun `daysSinceObservation inverts calculate correctly`() {
        val halfLifeDays = 7f
        val daysSince = 14f

        val decay = DecayFunction.calculateFromDays(daysSince, halfLifeDays)
        val recoveredDays = DecayFunction.daysSinceObservation(decay, halfLifeDays)

        assertEquals("Inverse calculation should recover original days", daysSince, recoveredDays, 0.1f)
    }

    @Test
    fun `daysSinceObservation returns 0 for decay of 1`() {
        val days = DecayFunction.daysSinceObservation(1f, 7f)

        assertEquals("Decay of 1 means 0 days ago", 0f, days, 0.001f)
    }

    @Test
    fun `daysSinceObservation returns MAX_VALUE for decay of 0`() {
        val days = DecayFunction.daysSinceObservation(0f, 7f)

        assertEquals("Decay of 0 means infinite days ago", Float.MAX_VALUE, days, 0.001f)
    }

    @Test
    fun `inverse calculation is consistent across time ranges`() {
        val halfLifeDays = 7f
        val testDays = listOf(1f, 3f, 7f, 14f, 21f, 30f)

        for (originalDays in testDays) {
            val decay = DecayFunction.calculateFromDays(originalDays, halfLifeDays)
            val recoveredDays = DecayFunction.daysSinceObservation(decay, halfLifeDays)

            assertEquals(
                "Failed for $originalDays days",
                originalDays,
                recoveredDays,
                originalDays * 0.1f
            )
        }
    }

    // ==========================================================================
    // Multi-Observation Decay Tests
    // ==========================================================================

    @Test
    fun `multiObservationDecay weights observations by recency`() {
        val now = Instant.now()
        val recentObs = Pair(now.minusSeconds(1 * 24 * 3600L), 1f)
        val oldObs = Pair(now.minusSeconds(10 * 24 * 3600L), 1f)

        val multiDecay = DecayFunction.calculateMultiObservationDecay(
            observations = listOf(recentObs, oldObs),
            currentTime = now,
            halfLifeDays = 7f
        )

        val recentDecay = DecayFunction.calculate(recentObs.first, now, 7f)
        val oldDecay = DecayFunction.calculate(oldObs.first, now, 7f)

        assertTrue("Multi-decay should be between recent and old", multiDecay > oldDecay)
        assertTrue("Multi-decay should be between recent and old", multiDecay < recentDecay)
    }

    @Test
    fun `multiObservationDecay handles empty list`() {
        val decay = DecayFunction.calculateMultiObservationDecay(
            observations = emptyList(),
            currentTime = Instant.now(),
            halfLifeDays = 7f
        )

        assertEquals("Empty observations should return 0 decay", 0f, decay, 0.001f)
    }

    @Test
    fun `multiObservationDecay with weighted observations`() {
        val now = Instant.now()
        val observations = listOf(
            Pair(now.minusSeconds(2 * 24 * 3600L), 3f),
            Pair(now.minusSeconds(14 * 24 * 3600L), 1f)
        )

        val decay = DecayFunction.calculateMultiObservationDecay(
            observations = observations,
            currentTime = now,
            halfLifeDays = 7f
        )

        val recentOnlyDecay = DecayFunction.calculate(now.minusSeconds(2 * 24 * 3600L), now, 7f)
        assertTrue("Weighted decay should be adjusted by weights", decay > recentOnlyDecay * 0.5f)
    }

    // ==========================================================================
    // Burst Compensation Tests
    // ==========================================================================

    @Test
    fun `burst compensation reduces decay for frequent observations`() {
        val lastSeen = Instant.now().minusSeconds(2 * 24 * 3600L)
        val current = Instant.now()

        val baseDecay = DecayFunction.calculate(lastSeen, current, 7f)
        val burstDecay = DecayFunction.calculateWithBurstCompensation(
            lastSeen = lastSeen,
            currentTime = current,
            recentObservations = 5,
            halfLifeDays = 7f
        )

        assertTrue("Burst compensation should reduce decay (stronger pattern)", burstDecay >= baseDecay)
    }

    @Test
    fun `burst compensation caps at maximum`() {
        val lastSeen = Instant.now().minusSeconds(1 * 24 * 3600L)
        val current = Instant.now()

        val decay = DecayFunction.calculateWithBurstCompensation(
            lastSeen = lastSeen,
            currentTime = current,
            recentObservations = 100,
            halfLifeDays = 7f
        )

        assertTrue("Decay should not exceed 1.0", decay <= 1f)
    }

    @Test
    fun `single observation has no burst compensation`() {
        val lastSeen = Instant.now().minusSeconds(3 * 24 * 3600L)
        val current = Instant.now()

        val baseDecay = DecayFunction.calculate(lastSeen, current, 7f)
        val burstDecay = DecayFunction.calculateWithBurstCompensation(
            lastSeen = lastSeen,
            currentTime = current,
            recentObservations = 1,
            halfLifeDays = 7f
        )

        assertEquals("Single observation should have no compensation", baseDecay, burstDecay, 0.001f)
    }

    // ==========================================================================
    // Decay Categories Tests
    // ==========================================================================

    @Test
    fun `decay category is Fresh for recent observations`() {
        assertEquals("Fresh", DecayFunction.getDecayCategory(0.5f))
        assertEquals("Fresh", DecayFunction.getDecayCategory(0f))
    }

    @Test
    fun `decay category is Recent for 1-3 days`() {
        assertEquals("Recent", DecayFunction.getDecayCategory(1f))
        assertEquals("Recent", DecayFunction.getDecayCategory(2f))
        assertEquals("Recent", DecayFunction.getDecayCategory(2.9f))
    }

    @Test
    fun `decay category is Active for 3-7 days`() {
        assertEquals("Active", DecayFunction.getDecayCategory(3f))
        assertEquals("Active", DecayFunction.getDecayCategory(5f))
        assertEquals("Active", DecayFunction.getDecayCategory(6.9f))
    }

    @Test
    fun `decay category is Aging for 7-14 days`() {
        assertEquals("Aging", DecayFunction.getDecayCategory(7f))
        assertEquals("Aging", DecayFunction.getDecayCategory(10f))
        assertEquals("Aging", DecayFunction.getDecayCategory(13.9f))
    }

    @Test
    fun `decay category is Stale for 14-30 days`() {
        assertEquals("Stale", DecayFunction.getDecayCategory(14f))
        assertEquals("Stale", DecayFunction.getDecayCategory(20f))
        assertEquals("Stale", DecayFunction.getDecayCategory(29.9f))
    }

    @Test
    fun `decay category is Expired for 30+ days`() {
        assertEquals("Expired", DecayFunction.getDecayCategory(30f))
        assertEquals("Expired", DecayFunction.getDecayCategory(60f))
        assertEquals("Expired", DecayFunction.getDecayCategory(365f))
    }

    // ==========================================================================
    // Edge Cases Tests
    // ==========================================================================

    @Test
    fun `calculate handles negative halfLife`() {
        val days = 5f

        val decay = DecayFunction.calculateFromDays(days, -7f)

        assertEquals("Invalid half-life should return 0", 0f, decay, 0.001f)
    }

    @Test
    fun `calculate handles zero halfLife`() {
        val days = 5f

        val decay = DecayFunction.calculateFromDays(days, 0f)

        assertEquals("Zero half-life should return 0", 0f, decay, 0.001f)
    }

    @Test
    fun `calculate handles negative days`() {
        val future = Instant.now()
        val past = future.minusSeconds(-1 * 24 * 3600L)

        val decay = DecayFunction.calculate(past, future)

        assertEquals("Future/negative days should return 1", 1f, decay, 0.001f)
    }
}
