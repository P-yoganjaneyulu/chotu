package com.chotu.behavior.integration

import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.data.repository.ProfileRepository
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import kotlinx.coroutines.flow.firstOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds privacy-safe context for LLM enrichment.
 * 
 * PRIVACY GUARANTEES:
 * - NEVER includes raw app names
 * - NEVER includes contact names
 * - NEVER includes message content
 * - NEVER includes exact location
 * 
 * ONLY includes:
 * - Predicted intent as natural language
 * - Time slot and day of week
 * - Abstract habit labels (not specific apps)
 * - Preferred language
 * - Top 3 predicted actions as descriptions
 * 
 * Total context is kept under 200 tokens.
 */
@Singleton
class VLMContextEnricher @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val habitRepository: HabitRepository
) {
    
    companion object {
        private const val MAX_CONTEXT_TOKENS = 200
        private const val MAX_PREDICTIONS = 3
        private const val MAX_HABITS = 5
    }
    
    /**
     * Get privacy-safe context summary.
     * Returns null if profile is empty — never blocks VLM calls.
     */
    suspend fun getContextSummary(): BehaviorContext? {
        val profile = profileRepository.getProfile() ?: return null
        val topHabits = habitRepository.getTopHabitsFlow(MAX_HABITS).firstOrNull() ?: emptyList()
        
        val currentTime = LocalTime.now()
        val timeSlot = getTimeSlot(currentTime)
        val dayOfWeek = DayOfWeek.from(currentTime)
        
        // Build abstract context from habits (no raw app data)
        // Note: abstractHabits can be used by prediction engine for context
        @Suppress("UNUSED_VARIABLE")
        val abstractHabits = topHabits.take(MAX_HABITS).map { habit ->
            AbstractHabit(
                label = habit.userAnnotations["abstract_label"] 
                    ?: getAbstractLabel(habit),
                frequency = getFrequencyLabel(habit),
                typicalTime = habit.typicalTime.toString()
            )
        }
        
        // Get user preferences (abstract)
        val preferredLanguage = profile.primaryLanguage.code
        
        val locationType = if (profile.consentLedger.locationBasedPredictions) {
            com.chotu.behavior.domain.model.Event.LocationType.HOME
        } else {
            com.chotu.behavior.domain.model.Event.LocationType.UNKNOWN
        }
        
        return BehaviorContext(
            timestamp = Instant.now(),
            dayOfWeek = dayOfWeek,
            currentTime = currentTime,
            timeSlot = timeSlot,
            currentLocationType = locationType,
            previousAppPackageHash = null, // Never expose
            recentNotifications = emptyList(), // Never expose content
            recentCalls = emptyList(), // Never expose content
            topPredictions = emptyList(), // Will be populated by prediction engine
            userBehaviorSummary = BehaviorContext.UserBehaviorSummary(
                top3Apps = emptyList(), // Never expose raw app names
                peakUsageTime = profile.wakeTime, // LocalTime field exists in BehaviorProfile
                preferredTimeSlot = getPreferredTimeSlot(profile),
                habitCount = profile.habits.size,
                learningProgress = calculateLearningProgress(profile),
                profileAgeDays = profile.observationDays
            ),
            sourcePackageHash = null,
            sourceNameEncrypted = null,
            appCategory = null
        )
    }
    
    /**
     * Enrich prompt with context block.
     * Prepends privacy-safe context to the original prompt.
     */
    suspend fun enrichPrompt(originalPrompt: String): String {
        val context = getContextSummary() ?: return originalPrompt
        
        val contextBlock = buildContextBlock(context)
        
        // Ensure total context stays under limit
        val truncatedContext = truncateIfNeeded(contextBlock, MAX_CONTEXT_TOKENS)
        
        return """
            |# Context (privacy-safe)
            |$truncatedContext
            |
            |# User Request
            |$originalPrompt
        """.trimMargin()
    }
    
    /**
     * Build compact context block for LLM.
     */
    private fun buildContextBlock(context: BehaviorContext): String {
        val timeSlot = getTimeSlotLabel(context.timeSlot)
        val dayLabel = getDayLabel(context.dayOfWeek)
        val preferredSlot = getTimeSlotLabel(context.userBehaviorSummary.preferredTimeSlot)
        val habitCount = context.userBehaviorSummary.habitCount
        val progress = context.userBehaviorSummary.learningProgress
        
        return buildString {
            appendLine("Time: $dayLabel $timeSlot")
            appendLine("Preferred slot: $preferredSlot")
            appendLine("Learned behaviors: $habitCount")
            appendLine("Learning progress: ${(progress * 100).toInt()}%")
        }
    }
    
    /**
     * Get abstract label for a habit (no raw app data).
     */
    private fun getAbstractLabel(habit: Habit): String {
        return when (habit.patternType) {
            Pattern.PatternType.APP_SEQUENCE ->
                habit.predictedAction.actionType.name.lowercase().replace("_", " ")
            Pattern.PatternType.TIME_OF_DAY ->
                "morning/evening routine"
            Pattern.PatternType.APP_SEQUENCE ->
                "app sequence"
            else -> "behavioral pattern"
        }
    }
    
    /**
     * Get frequency label from habit.
     */
    private fun getFrequencyLabel(habit: Habit): String {
        val totalTriggers = habit.triggerCount
        return when {
            totalTriggers >= 50 -> "very frequent"
            totalTriggers >= 20 -> "frequent"
            totalTriggers >= 5 -> "occasional"
            else -> "new"
        }
    }
    
    /**
     * Calculate learning progress based on profile state.
     */
    private fun calculateLearningProgress(profile: BehaviorProfile): Float {
        val observationWeight = (profile.observationDays / 30f).coerceIn(0f, 1f)
        val habitWeight = (profile.habits.size / 20f).coerceIn(0f, 1f)
        val eventWeight = (profile.totalEventsProcessed / 1000f).coerceIn(0f, 1f)
        
        return (observationWeight * 0.3f + habitWeight * 0.4f + eventWeight * 0.3f)
            .coerceIn(0f, 1f)
    }
    
    /**
     * Get preferred time slot from profile.
     */
    private fun getPreferredTimeSlot(profile: BehaviorProfile): AbstractedEvent.TimeSlot {
        return profile.timeSlotPreferences.maxByOrNull { it.value }?.key
            ?: AbstractedEvent.TimeSlot.MORNING
    }
    
    /**
     * Get time slot enum value.
     */
    private fun getTimeSlot(time: LocalTime): AbstractedEvent.TimeSlot {
        return when (time.hour) {
            in 5..6 -> AbstractedEvent.TimeSlot.EARLY_MORNING
            in 7..8 -> AbstractedEvent.TimeSlot.MORNING
            in 9..11 -> AbstractedEvent.TimeSlot.LATE_MORNING
            in 12..13 -> AbstractedEvent.TimeSlot.MIDDAY
            in 14..16 -> AbstractedEvent.TimeSlot.AFTERNOON
            in 17..19 -> AbstractedEvent.TimeSlot.EVENING
            in 20..22 -> AbstractedEvent.TimeSlot.NIGHT
            else -> AbstractedEvent.TimeSlot.LATE_NIGHT
        }
    }
    
    /**
     * Get human-readable time slot label.
     */
    private fun getTimeSlotLabel(slot: AbstractedEvent.TimeSlot): String {
        return when (slot) {
            AbstractedEvent.TimeSlot.EARLY_MORNING -> "early morning"
            AbstractedEvent.TimeSlot.MORNING -> "morning"
            AbstractedEvent.TimeSlot.LATE_MORNING -> "late morning"
            AbstractedEvent.TimeSlot.MIDDAY -> "midday"
            AbstractedEvent.TimeSlot.AFTERNOON -> "afternoon"
            AbstractedEvent.TimeSlot.EVENING -> "evening"
            AbstractedEvent.TimeSlot.NIGHT -> "night"
            AbstractedEvent.TimeSlot.LATE_NIGHT -> "late night"
        }
    }
    
    /**
     * Get human-readable day label.
     */
    private fun getDayLabel(day: DayOfWeek): String {
        return when (day) {
            DayOfWeek.MONDAY -> "Monday"
            DayOfWeek.TUESDAY -> "Tuesday"
            DayOfWeek.WEDNESDAY -> "Wednesday"
            DayOfWeek.THURSDAY -> "Thursday"
            DayOfWeek.FRIDAY -> "Friday"
            DayOfWeek.SATURDAY -> "Saturday"
            DayOfWeek.SUNDAY -> "Sunday"
        }
    }
    
    /**
     * Truncate context to fit token limit.
     * Simple heuristic: ~4 characters per token.
     */
    private fun truncateIfNeeded(context: String, maxTokens: Int): String {
        val maxChars = maxTokens * 4
        return if (context.length > maxChars) {
            context.take(maxChars - 3) + "..."
        } else {
            context
        }
    }
    
    /**
     * Data class for abstract habit representation.
     */
    data class AbstractHabit(
        val label: String,
        val frequency: String,
        val typicalTime: String
    )
}
