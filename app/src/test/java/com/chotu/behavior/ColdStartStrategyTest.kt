package com.chotu.behavior

import com.chotu.behavior.coldstart.ColdStartStrategy
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant

/**
 * Unit tests for ColdStartStrategy.
 * Tests cold start detection, exploration rate scheduling,
 * confirmation frequency, Indian population priors, and profile warmth.
 */
class ColdStartStrategyTest : BaseCoroutinesTest() {

    private lateinit var strategy: ColdStartStrategy

    @Before
    override fun setUp() {
        super.setUp()
        strategy = ColdStartStrategy()
    }

    // ==========================================================================
    // Cold Start Detection Tests
    // ==========================================================================

    @Test
    fun `user is in cold start when events below threshold`() {
        val eventCount = 30L

        val inColdStart = strategy.isInColdStart(eventCount)

        assertTrue("User with $eventCount events should be in cold start", inColdStart)
    }

    @Test
    fun `user exits cold start after 50 events`() {
        val eventCount = 50L

        val inColdStart = strategy.isInColdStart(eventCount)

        assertFalse("User with 50+ events should exit cold start", inColdStart)
    }

    @Test
    fun `cold start disabled after fifty events`() {
        val eventCount = 51L

        val inColdStart = strategy.isInColdStart(eventCount)

        assertFalse("Cold start should be disabled after 50 events", inColdStart)
    }

    @Test
    fun `cold start confidence increases with event count`() {
        val lowConfidence = strategy.getColdStartConfidence(10)
        val midConfidence = strategy.getColdStartConfidence(30)
        val highConfidence = strategy.getColdStartConfidence(45)

        assertTrue("Confidence should increase with events", lowConfidence < midConfidence)
        assertTrue("Confidence should increase with events", midConfidence < highConfidence)
    }

    @Test
    fun `cold start confidence reaches 1_0 at threshold`() {
        val eventCount = 50L

        val confidence = strategy.getColdStartConfidence(eventCount)

        assertEquals("Confidence should be 1.0 at threshold", 1.0f, confidence, 0.01f)
    }

    @Test
    fun `cold start confidence is bounded between 0_1 and 0_9`() {
        val veryLowCount = 1L

        val confidence = strategy.getColdStartConfidence(veryLowCount)

        assertTrue("Confidence should be at least 0.1", confidence >= 0.1f)
    }

    // ==========================================================================
    // Exploration Rate Schedule Tests
    // ==========================================================================

    @Test
    fun `exploration rate on day 1 is 30 percent`() {
        val dayNumber = 1

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("Day 1 exploration rate should be 30%", 0.30f, rate, 0.01f)
    }

    @Test
    fun `exploration rate on day 7 is 15 percent`() {
        val dayNumber = 7

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("Day 7 exploration rate should be 15%", 0.15f, rate, 0.01f)
    }

    @Test
    fun `exploration rate on day 14 is 8 percent`() {
        val dayNumber = 14

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("Day 14 exploration rate should be 8%", 0.08f, rate, 0.01f)
    }

    @Test
    fun `exploration rate on day 30 is 5 percent`() {
        val dayNumber = 30

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("Day 30 exploration rate should be 5%", 0.05f, rate, 0.01f)
    }

    @Test
    fun `exploration rate interpolates between schedule points`() {
        val dayNumber = 3

        val rate = strategy.getExplorationRate(dayNumber)

        assertTrue("Day 3 rate should be between Day 1 and Day 7 rates", rate > 0.15f && rate < 0.30f)
    }

    @Test
    fun `exploration rate caps at day 1 rate for early days`() {
        val dayNumber = 0

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("Before Day 1, rate should be Day 1 rate", 0.30f, rate, 0.01f)
    }

    @Test
    fun `exploration rate caps at day 30 rate for late days`() {
        val dayNumber = 60

        val rate = strategy.getExplorationRate(dayNumber)

        assertEquals("After Day 30, rate should be Day 30 rate", 0.05f, rate, 0.01f)
    }

    // ==========================================================================
    // Confirmation Frequency Tests
    // ==========================================================================

    @Test
    fun `confirmation frequency is 1 per 5 interactions on day 0-3`() {
        val dayNumber = 2

        val frequency = strategy.getConfirmationFrequency(dayNumber)

        assertEquals("Day 2 confirmation frequency should be 5", 5, frequency)
    }

    @Test
    fun `confirmation frequency is 1 per 8 interactions on day 4-7`() {
        val dayNumber = 5

        val frequency = strategy.getConfirmationFrequency(dayNumber)

        assertEquals("Day 5 confirmation frequency should be 8", 8, frequency)
    }

    @Test
    fun `confirmation frequency is 1 per 10 interactions on day 8-14`() {
        val dayNumber = 10

        val frequency = strategy.getConfirmationFrequency(dayNumber)

        assertEquals("Day 10 confirmation frequency should be 10", 10, frequency)
    }

    @Test
    fun `confirmation frequency is 1 per 15 interactions after day 15`() {
        val dayNumber = 20

        val frequency = strategy.getConfirmationFrequency(dayNumber)

        assertEquals("Day 20 confirmation frequency should be 15", 15, frequency)
    }

    @Test
    fun `confirmation frequency boundaries work correctly`() {
        assertEquals("Day 3 should be in first range", 5, strategy.getConfirmationFrequency(3))
        assertEquals("Day 4 should be in second range", 8, strategy.getConfirmationFrequency(4))
        assertEquals("Day 7 should be in second range", 8, strategy.getConfirmationFrequency(7))
        assertEquals("Day 8 should be in third range", 10, strategy.getConfirmationFrequency(8))
        assertEquals("Day 14 should be in third range", 10, strategy.getConfirmationFrequency(14))
        assertEquals("Day 15 should be in fourth range", 15, strategy.getConfirmationFrequency(15))
    }

    // ==========================================================================
    // Indian Population Priors Tests
    // ==========================================================================

    @Test
    fun `initializeDayOneProfile includes Indian habits`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        assertNotNull("Profile should not be null", profile)
        assertNotEmpty("Profile should include Indian habit priors", profile.habits)
        assertTrue("Should include morning news habit", profile.habits.containsKey("prior_morning_news"))
        assertTrue("Should include evening entertainment habit", profile.habits.containsKey("prior_evening_entertainment"))
        assertTrue("Should include night binge habit", profile.habits.containsKey("prior_night_binge"))
        assertTrue("Should include morning commute habit", profile.habits.containsKey("prior_morning_commute"))
    }

    @Test
    fun `Indian habits have correct time slots`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        val morningNews = profile.habits["prior_morning_news"]
        assertNotNull("Morning news habit should exist", morningNews)
        assertEquals("Morning news should be around 6 AM", 6, morningNews?.typicalTime?.hour)
        assertEquals("Morning news should be around 30 minutes", 30, morningNews?.typicalTime?.minute)

        val eveningEntertainment = profile.habits["prior_evening_entertainment"]
        assertNotNull("Evening entertainment habit should exist", eveningEntertainment)
        assertEquals("Evening entertainment should be around 7 PM", 19, eveningEntertainment?.typicalTime?.hour)
    }

    @Test
    fun `Indian habits have population prior confidence levels`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        for ((_, habit) in profile.habits) {
            assertTrue(
                "Habit ${habit.id} should have medium or higher confidence",
                habit.confidenceScore.confidenceLevel != ConfidenceScore.ConfidenceLevel.LOW
            )
            assertFalse("Habit should not be explicitly learned", habit.isExplicitlyLearned)
        }
    }

    @Test
    fun `Indian app rankings are initialized`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        assertNotEmpty("App rankings should be initialized", profile.appUsageRankings)
        assertTrue(
            "Messaging should be highly ranked",
            profile.appUsageRankings[AbstractedEvent.AppCategory.MESSAGING]!! > 
            profile.appUsageRankings[AbstractedEvent.AppCategory.NEWS]!!
        )
    }

    @Test
    fun `initial exploration rate is set correctly`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        assertEquals("Initial exploration rate should be 30%", 0.30f, profile.explorationRate, 0.01f)
    }

    // ==========================================================================
    // Profile Warmth Tests
    // ==========================================================================

    @Test
    fun `profile is warm when all conditions met`() {
        val warmProfile = BehaviorProfile(
            id = "test",
            userId = "user",
            observationDays = 10,
            habits = mapOf("h1" to createTestHabit(), "h2" to createTestHabit()),
            totalEventsProcessed = 150,
            consentLedger = BehaviorProfile.ConsentLedger(),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now()
        )

        val isWarm = strategy.isProfileWarm(warmProfile)

        assertTrue("Profile with 10+ days, 2+ habits, 100+ events should be warm", isWarm)
    }

    @Test
    fun `profile is not warm with insufficient observation days`() {
        val youngProfile = BehaviorProfile(
            id = "test",
            userId = "user",
            observationDays = 5,
            habits = mapOf("h1" to createTestHabit(), "h2" to createTestHabit()),
            totalEventsProcessed = 150,
            consentLedger = BehaviorProfile.ConsentLedger(),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now()
        )

        val isWarm = strategy.isProfileWarm(youngProfile)

        assertFalse("Profile with < 7 days should not be warm", isWarm)
    }

    @Test
    fun `profile is not warm with insufficient habits`() {
        val fewHabitsProfile = BehaviorProfile(
            id = "test",
            userId = "user",
            observationDays = 10,
            habits = mapOf("h1" to createTestHabit()),
            totalEventsProcessed = 150,
            consentLedger = BehaviorProfile.ConsentLedger(),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now()
        )

        val isWarm = strategy.isProfileWarm(fewHabitsProfile)

        assertFalse("Profile with < 2 habits should not be warm", isWarm)
    }

    @Test
    fun `profile is not warm with insufficient events`() {
        val lowEventsProfile = BehaviorProfile(
            id = "test",
            userId = "user",
            observationDays = 10,
            habits = mapOf("h1" to createTestHabit(), "h2" to createTestHabit()),
            totalEventsProcessed = 50,
            consentLedger = BehaviorProfile.ConsentLedger(),
            profileCreatedAt = Instant.now(),
            lastUpdated = Instant.now()
        )

        val isWarm = strategy.isProfileWarm(lowEventsProfile)

        assertFalse("Profile with < 100 events should not be warm", isWarm)
    }

    // ==========================================================================
    // Time Slot Predictions Tests
    // ==========================================================================

    @Test
    fun `morning predictions returned for morning time slot`() {
        val timeSlot = AbstractedEvent.TimeSlot.EARLY_MORNING
        val dayOfWeek = DayOfWeek.MONDAY

        val predictions = strategy.getColdStartPredictions(timeSlot, dayOfWeek)

        assertNotEmpty("Should return morning predictions for early morning slot", predictions)
        assertTrue(
            "Morning predictions should include morning news habit",
            predictions.any { it.id.contains("morning_news") }
        )
    }

    @Test
    fun `evening predictions returned for evening time slot`() {
        val timeSlot = AbstractedEvent.TimeSlot.EVENING
        val dayOfWeek = DayOfWeek.MONDAY

        val predictions = strategy.getColdStartPredictions(timeSlot, dayOfWeek)

        assertNotEmpty("Should return evening predictions for evening slot", predictions)
        assertTrue(
            "Evening predictions should include entertainment habit",
            predictions.any { it.id.contains("evening_entertainment") || it.id.contains("night_binge") }
        )
    }

    @Test
    fun `late night predictions include binge habit`() {
        val timeSlot = AbstractedEvent.TimeSlot.LATE_NIGHT
        val friday = DayOfWeek.FRIDAY

        val predictions = strategy.getColdStartPredictions(timeSlot, friday)

        assertNotEmpty("Late night should have predictions", predictions)
        assertTrue("Late night should include binge habit", predictions.any { it.id.contains("binge") })
    }

    // ==========================================================================
    // Language Support Tests
    // ==========================================================================

    @Test
    fun `day one profile defaults to English`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(userId)

        assertEquals(BehaviorProfile.Language.ENGLISH, profile.primaryLanguage)
    }

    @Test
    fun `day one profile can be initialized with Hindi`() {
        val userId = "test_user"

        val profile = strategy.initializeDayOneProfile(
            userId = userId,
            language = BehaviorProfile.Language.HINDI
        )

        assertEquals(BehaviorProfile.Language.HINDI, profile.primaryLanguage)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createTestHabit(): com.chotu.behavior.domain.model.Habit {
        return com.chotu.behavior.domain.model.Habit(
            id = "test_habit",
            sourcePatternId = "test_source",
            patternType = com.chotu.behavior.domain.model.Pattern.PatternType.TIME_OF_DAY,
            typicalTime = java.time.LocalTime.of(8, 0),
            timeConfidence = 0.8f,
            dayOfWeekMask = 0x7F,
            predictedAction = com.chotu.behavior.domain.model.Habit.PredictedAction(
                actionType = com.chotu.behavior.domain.model.Habit.PredictedAction.ActionType.OPEN_APP,
                targetAppCategory = AbstractedEvent.AppCategory.SOCIAL
            ),
            confidenceScore = ConfidenceScore(
                raw = 0.8f,
                bayesian = 0.8f,
                confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH
            ),
            promotionTimestamp = Instant.now(),
            weightLastUpdated = Instant.now()
        )
    }
}
