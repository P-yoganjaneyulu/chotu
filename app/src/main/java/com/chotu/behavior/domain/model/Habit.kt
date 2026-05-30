package com.chotu.behavior.domain.model

import java.time.Instant
import java.time.LocalTime
import java.util.UUID

/**
 * Promoted pattern — confirmed behavioral habit.
 * Lives in database long-term (1 year default TTL).
 */
data class Habit(
    val id: String = UUID.randomUUID().toString(),
    
    // Pattern that was promoted
    val sourcePatternId: String,
    val patternType: Pattern.PatternType,
    
    // Habitual time
    val typicalTime: LocalTime,
    val timeConfidence: Float,
    val dayOfWeekMask: Int,
    
    // Action to predict
    val predictedAction: PredictedAction,
    
    // Confidence metrics
    val confidenceScore: ConfidenceScore,
    val promotionTimestamp: Instant,
    val lastTriggeredAt: Instant? = null,
    val triggerCount: Int = 0,
    val acceptanceCount: Int = 0,
    val rejectionCount: Int = 0,
    
    // Weight contribution
    val weight: Float = 0.5f,
    val weightLastUpdated: Instant,
    
    // Decay state
    val currentDecayFactor: Float = 1.0f,
    val decayHalfLifeDays: Int = 7,
    
    // Metadata
    val isExplicitlyLearned: Boolean = false,
    val userAnnotations: Map<String, String> = emptyMap()
) {
    data class PredictedAction(
        val actionType: ActionType,
        val targetPackageHash: String? = null,
        val targetAppName: String? = null,
        val targetAppCategory: AbstractedEvent.AppCategory? = null,
        val voiceCommand: String? = null,
        val automationSequence: List<String>? = null
    ) {
        enum class ActionType {
            OPEN_APP,
            SHOW_NOTIFICATION,
            SUGGEST_VOICE_COMMAND,
            AUTOMATE_SEQUENCE,
            PROVIDE_CONTEXTUAL_CARD,
            NONE
        }
    }
}
