package com.chotu.behavior.coldstart

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cold Start Strategy for Chotu Behavior Engine.
 * 
 * Day 1: Population priors + explicit onboarding (immediate value)
 * Days 3-7: Early patterns emerging from data
 * Days 7-14: ~80% personalization achieved (100 interactions)
 * Days 14-30: Stable habits, exploration rate → 5%
 * 
 * Target: Perceived personalization within 24 hours.
 */
@Singleton
class ColdStartStrategy @Inject constructor() {
    
    companion object {
        /** Minimum events to be considered out of cold start */
        const val COLD_START_THRESHOLD = 50
        
        /** Exploration rates by day */
        private val EXPLORATION_RATES = mapOf(
            1 to 0.30f,
            7 to 0.15f,
            14 to 0.08f,
            30 to 0.05f
        )
        
        /** Confirmation frequency by day */
        private val CONFIRMATION_FREQUENCY = mapOf(
            0..3 to 5,
            4..7 to 8,
            8..14 to 10,
            15..Int.MAX_VALUE to 15
        )
    }
    
    /**
     * Check if user is in cold start phase.
     */
    fun isInColdStart(): Boolean {
        // This would check the actual event count from ProfileRepository
        return true // Placeholder - would be injected
    }
    
    /**
     * Check if user is in cold start based on event count.
     */
    fun isInColdStart(eventCount: Long): Boolean {
        return eventCount < COLD_START_THRESHOLD
    }
    
    /**
     * Get cold start confidence level.
     * Returns 0.0-1.0 indicating how confident we are in predictions.
     */
    fun getColdStartConfidence(): Float {
        // Linear increase from 0.0 to 1.0 over COLD_START_THRESHOLD events
        return 0.3f // Placeholder
    }
    
    /**
     * Get cold start confidence based on event count.
     */
    fun getColdStartConfidence(eventCount: Long): Float {
        if (eventCount >= COLD_START_THRESHOLD) return 1.0f
        return (eventCount.toFloat() / COLD_START_THRESHOLD).coerceIn(0.1f, 0.9f)
    }
    
    /**
     * Get exploration rate for a given day number.
     */
    fun getExplorationRate(dayNumber: Int): Float {
        val sortedDays = EXPLORATION_RATES.keys.sorted()
        
        for (i in sortedDays.indices.reversed()) {
            if (dayNumber >= sortedDays[i]) {
                val currentDay = sortedDays[i]
                val currentRate = EXPLORATION_RATES[currentDay]!!
                
                if (i + 1 < sortedDays.size) {
                    val nextDay = sortedDays[i + 1]
                    val nextRate = EXPLORATION_RATES[nextDay]!!
                    val progress = (dayNumber - currentDay).toFloat() / (nextDay - currentDay)
                    return currentRate + (nextRate - currentRate) * progress
                }
                
                return currentRate
            }
        }
        
        return EXPLORATION_RATES[1] ?: 0.30f
    }
    
    /**
     * Get confirmation frequency for a given day number.
     */
    fun getConfirmationFrequency(dayNumber: Int): Int {
        for ((range, frequency) in CONFIRMATION_FREQUENCY) {
            if (dayNumber in range) {
                return frequency
            }
        }
        return 15
    }
    
    /**
     * Initialize Day 1 profile with Indian population priors.
     * These provide immediate value without requiring user data.
     */
    fun initializeDayOneProfile(
        userId: String,
        language: BehaviorProfile.Language = BehaviorProfile.Language.ENGLISH
    ): BehaviorProfile {
        val now = Instant.now()
        
        return BehaviorProfile(
            id = java.util.UUID.randomUUID().toString(),
            userId = userId,
            primaryLanguage = language,
            wakeTime = LocalTime.of(6, 30),
            sleepTime = LocalTime.of(23, 0),
            
            // Initialize with Indian population priors
            habits = initializeIndianHabits(),
            sequences = emptyMap(),
            appUsageRankings = initializeIndianAppRankings(),
            timeSlotPreferences = initializeIndianTimeSlotPreferences(),
            
            // Exploratory weights
            contextWeights = initializeExploratoryWeights(),
            explorationRate = 0.30f,
            lastWeightUpdate = now,
            
            // Consent - must be explicitly granted
            consentLedger = BehaviorProfile.ConsentLedger(
                behaviorTrackingConsent = false
            ),
            
            profileCreatedAt = now,
            lastUpdated = now,
            observationDays = 0,
            totalEventsProcessed = 0
        )
    }
    
    /**
     * Indian-specific population priors.
     * Based on Indian usage patterns research.
     */
    private fun initializeIndianHabits(): Map<String, Habit> {
        val now = Instant.now()
        
        return mapOf(
            // Morning news (5-7 AM) - very common in India
            "prior_morning_news" to Habit(
                id = "prior_morning_news",
                sourcePatternId = "population_prior",
                patternType = Pattern.PatternType.TIME_OF_DAY,
                typicalTime = LocalTime.of(6, 30),
                timeConfidence = 0.7f,
                dayOfWeekMask = 0x7F, // All days
                predictedAction = Habit.PredictedAction(
                    actionType = Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND,
                    targetAppCategory = AbstractedEvent.AppCategory.NEWS,
                    voiceCommand = "Aaj ki khabar"
                ),
                confidenceScore = ConfidenceScore(
                    raw = 0.7f,
                    bayesian = 0.7f,
                    confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
                ),
                promotionTimestamp = now,
                triggerCount = 0,
                acceptanceCount = 0,
                rejectionCount = 0,
                weight = 0.8f,
                weightLastUpdated = now,
                currentDecayFactor = 1.0f,
                isExplicitlyLearned = false
            ),
            
            // Evening entertainment (6-9 PM)
            "prior_evening_entertainment" to Habit(
                id = "prior_evening_entertainment",
                sourcePatternId = "population_prior",
                patternType = Pattern.PatternType.TIME_OF_DAY,
                typicalTime = LocalTime.of(19, 0),
                timeConfidence = 0.75f,
                dayOfWeekMask = 0x7F,
                predictedAction = Habit.PredictedAction(
                    actionType = Habit.PredictedAction.ActionType.OPEN_APP,
                    targetAppCategory = AbstractedEvent.AppCategory.ENTERTAINMENT
                ),
                confidenceScore = ConfidenceScore(
                    raw = 0.75f,
                    bayesian = 0.75f,
                    confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
                ),
                promotionTimestamp = now,
                weight = 0.75f,
                weightLastUpdated = now,
                isExplicitlyLearned = false
            ),
            
            // Late night binge (9-11 PM)
            "prior_night_binge" to Habit(
                id = "prior_night_binge",
                sourcePatternId = "population_prior",
                patternType = Pattern.PatternType.USAGE_DURATION,
                typicalTime = LocalTime.of(21, 30),
                timeConfidence = 0.6f,
                dayOfWeekMask = 0x7F,
                predictedAction = Habit.PredictedAction(
                    actionType = Habit.PredictedAction.ActionType.PROVIDE_CONTEXTUAL_CARD,
                    targetAppCategory = AbstractedEvent.AppCategory.ENTERTAINMENT
                ),
                confidenceScore = ConfidenceScore(
                    raw = 0.6f,
                    bayesian = 0.6f,
                    confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
                ),
                promotionTimestamp = now,
                weight = 0.7f,
                weightLastUpdated = now,
                isExplicitlyLearned = false
            ),
            
            // Morning commute (7-9 AM weekdays)
            "prior_morning_commute" to Habit(
                id = "prior_morning_commute",
                sourcePatternId = "population_prior",
                patternType = Pattern.PatternType.LOCATION_CONTEXT,
                typicalTime = LocalTime.of(8, 0),
                timeConfidence = 0.65f,
                dayOfWeekMask = 0x3E, // Weekdays only
                predictedAction = Habit.PredictedAction(
                    actionType = Habit.PredictedAction.ActionType.OPEN_APP,
                    targetAppCategory = AbstractedEvent.AppCategory.NAVIGATION
                ),
                confidenceScore = ConfidenceScore(
                    raw = 0.65f,
                    bayesian = 0.65f,
                    confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
                ),
                promotionTimestamp = now,
                weight = 0.7f,
                weightLastUpdated = now,
                isExplicitlyLearned = false
            )
        )
    }
    
    /**
     * Indian app category rankings based on popularity data.
     */
    internal fun initializeIndianAppRankings(): Map<AbstractedEvent.AppCategory, Float> {
        return mapOf(
            AbstractedEvent.AppCategory.MESSAGING to 0.95f,
            AbstractedEvent.AppCategory.SOCIAL to 0.90f,
            AbstractedEvent.AppCategory.ENTERTAINMENT to 0.85f,
            AbstractedEvent.AppCategory.NAVIGATION to 0.70f,
            AbstractedEvent.AppCategory.NEWS to 0.65f,
            AbstractedEvent.AppCategory.SHOPPING to 0.60f
        )
    }
    
    /**
     * Indian time slot preferences.
     */
    private fun initializeIndianTimeSlotPreferences(): Map<AbstractedEvent.TimeSlot, Float> {
        return mapOf(
            AbstractedEvent.TimeSlot.EARLY_MORNING to 0.8f,
            AbstractedEvent.TimeSlot.MORNING to 0.7f,
            AbstractedEvent.TimeSlot.LATE_MORNING to 0.5f,
            AbstractedEvent.TimeSlot.MIDDAY to 0.6f,
            AbstractedEvent.TimeSlot.AFTERNOON to 0.5f,
            AbstractedEvent.TimeSlot.EVENING to 0.9f,
            AbstractedEvent.TimeSlot.NIGHT to 0.85f,
            AbstractedEvent.TimeSlot.LATE_NIGHT to 0.3f
        )
    }
    
    /**
     * Initialize exploratory weights for cold start.
     */
    private fun initializeExploratoryWeights(): Map<BehaviorProfile.ContextType, BehaviorProfile.ContextWeightSet> {
        val now = Instant.now()
        
        return BehaviorProfile.ContextType.entries.associateWith { contextType ->
            BehaviorProfile.ContextWeightSet(
                weights = getDefaultWeights(contextType),
                lastUpdated = now,
                observationCount = 0,
                explorationRate = 0.30f
            )
        }
    }
    
    /**
     * Default weights for each context type.
     */
    private fun getDefaultWeights(contextType: BehaviorProfile.ContextType): Map<String, Float> {
        return when (contextType) {
            BehaviorProfile.ContextType.TIME_OF_DAY -> mapOf(
                "hour_sin" to 0.85f,
                "hour_cos" to 0.85f,
                "timeslot" to 1.0f
            )
            BehaviorProfile.ContextType.DAY_OF_WEEK -> mapOf(
                "day_sin" to 0.82f,
                "day_cos" to 0.82f,
                "is_weekend" to 0.5f
            )
            BehaviorProfile.ContextType.LOCATION -> mapOf(
                "location_type_home" to 0.75f,
                "location_type_work" to 0.75f,
                "location_type_commute" to 0.60f
            )
            BehaviorProfile.ContextType.PREVIOUS_APP -> mapOf(
                "prev_app_same" to 0.80f,
                "prev_app_category_match" to 0.70f
            )
            BehaviorProfile.ContextType.RECENT_NOTIFICATIONS -> mapOf(
                "notification_count" to 0.40f,
                "notification_from_top_app" to 0.50f
            )
            BehaviorProfile.ContextType.CALL_STATE -> mapOf(
                "recent_call" to 0.30f,
                "call_from_contact" to 0.40f
            )
            BehaviorProfile.ContextType.TIME_SINCE_LAST_USE -> mapOf(
                "minutes_since" to 0.50f,
                "hours_since" to 0.50f
            )
        }
    }
    
    /**
     * Get cold start predictions for a time slot and day.
     */
    fun getColdStartPredictions(
        timeSlot: AbstractedEvent.TimeSlot,
        dayOfWeek: java.time.DayOfWeek,
        installedApps: Set<String> = emptySet()
    ): List<Habit> {
        val habits = initializeIndianHabits()
        
        // Filter by time slot relevance
        return habits.values.filter { habit ->
            val matchesTimeSlot = when (timeSlot) {
                AbstractedEvent.TimeSlot.EARLY_MORNING -> 
                    habit.typicalTime.hour in 5..7
                AbstractedEvent.TimeSlot.MORNING -> 
                    habit.typicalTime.hour in 7..9
                AbstractedEvent.TimeSlot.LATE_MORNING -> 
                    habit.typicalTime.hour in 9..12
                AbstractedEvent.TimeSlot.MIDDAY -> 
                    habit.typicalTime.hour in 12..14
                AbstractedEvent.TimeSlot.AFTERNOON -> 
                    habit.typicalTime.hour in 14..17
                AbstractedEvent.TimeSlot.EVENING -> 
                    habit.typicalTime.hour in 17..20
                AbstractedEvent.TimeSlot.NIGHT -> 
                    habit.typicalTime.hour in 20..23
                AbstractedEvent.TimeSlot.LATE_NIGHT -> 
                    habit.typicalTime.hour < 5 || habit.typicalTime.hour >= 23
            }
            
            val matchesDay = (habit.dayOfWeekMask shr (dayOfWeek.value - 1)) and 1 == 1
            
            matchesTimeSlot && matchesDay
        }
    }
    
    /**
     * Check if profile is considered "warm".
     */
    fun isProfileWarm(profile: BehaviorProfile): Boolean {
        return profile.observationDays >= 7 &&
               profile.habits.size >= 2 &&
               profile.totalEventsProcessed >= 100
    }
}
