package com.chotu.behavior.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import java.time.Instant
import java.time.LocalTime

/**
 * Room entity for Habit.
 * Promoted pattern with confidence scoring.
 */
@Entity(
    tableName = "habits",
    indices = [
        Index(value = ["sourcePatternId"]),
        Index(value = ["patternType"]),
        Index(value = ["typicalTime"]),
        Index(value = ["dayOfWeekMask"])
    ]
)
data class HabitEntity(
    @PrimaryKey
    val id: String,
    val sourcePatternId: String,
    val patternType: Pattern.PatternType,
    
    // Habitual time
    val typicalTime: LocalTime,
    val timeConfidence: Float,
    val dayOfWeekMask: Int,
    
    // Predicted action
    val actionType: Habit.PredictedAction.ActionType,
    val targetPackageHash: String?,
    val targetAppName: String?,
    val targetAppCategory: AbstractedEvent.AppCategory?,
    val voiceCommand: String?,
    val automationSequence: String?,  // JSON array
    
    // Confidence metrics
    val confidenceRaw: Float,
    val confidenceBayesian: Float,
    val confidencePrior: Float,
    val confidenceAlpha: Int,
    val confidenceBeta: Int,
    val confidenceEffectiveSampleSize: Int,
    val confidenceLevel: ConfidenceScore.ConfidenceLevel,
    
    val promotionTimestamp: Instant,
    val lastTriggeredAt: Instant?,
    val triggerCount: Int,
    val acceptanceCount: Int,
    val rejectionCount: Int,
    
    // Weight
    val weight: Float,
    val weightLastUpdated: Instant,
    
    // Decay
    val currentDecayFactor: Float,
    val decayHalfLifeDays: Int,
    
    // Metadata
    val isExplicitlyLearned: Boolean,
    val userAnnotations: String  // JSON map
) {
    fun toHabit(): Habit {
        return Habit(
            id = id,
            sourcePatternId = sourcePatternId,
            patternType = patternType,
            typicalTime = typicalTime,
            timeConfidence = timeConfidence,
            dayOfWeekMask = dayOfWeekMask,
            predictedAction = Habit.PredictedAction(
                actionType = actionType,
                targetPackageHash = targetPackageHash,
                targetAppName = targetAppName,
                targetAppCategory = targetAppCategory,
                voiceCommand = voiceCommand,
                automationSequence = automationSequence?.split("|")
            ),
            confidenceScore = ConfidenceScore(
                raw = confidenceRaw,
                bayesian = confidenceBayesian,
                prior = confidencePrior,
                alpha = confidenceAlpha,
                beta = confidenceBeta,
                effectiveSampleSize = confidenceEffectiveSampleSize,
                confidenceLevel = confidenceLevel
            ),
            promotionTimestamp = promotionTimestamp,
            lastTriggeredAt = lastTriggeredAt,
            triggerCount = triggerCount,
            acceptanceCount = acceptanceCount,
            rejectionCount = rejectionCount,
            weight = weight,
            weightLastUpdated = weightLastUpdated,
            currentDecayFactor = currentDecayFactor,
            decayHalfLifeDays = decayHalfLifeDays,
            isExplicitlyLearned = isExplicitlyLearned,
            userAnnotations = parseAnnotations(userAnnotations)
        )
    }
    
    companion object {
        fun fromHabit(habit: Habit): HabitEntity {
            return HabitEntity(
                id = habit.id,
                sourcePatternId = habit.sourcePatternId,
                patternType = habit.patternType,
                typicalTime = habit.typicalTime,
                timeConfidence = habit.timeConfidence,
                dayOfWeekMask = habit.dayOfWeekMask,
                actionType = habit.predictedAction.actionType,
                targetPackageHash = habit.predictedAction.targetPackageHash,
                targetAppName = habit.predictedAction.targetAppName,
                targetAppCategory = habit.predictedAction.targetAppCategory,
                voiceCommand = habit.predictedAction.voiceCommand,
                automationSequence = habit.predictedAction.automationSequence?.joinToString("|"),
                confidenceRaw = habit.confidenceScore.raw,
                confidenceBayesian = habit.confidenceScore.bayesian,
                confidencePrior = habit.confidenceScore.prior,
                confidenceAlpha = habit.confidenceScore.alpha,
                confidenceBeta = habit.confidenceScore.beta,
                confidenceEffectiveSampleSize = habit.confidenceScore.effectiveSampleSize,
                confidenceLevel = habit.confidenceScore.confidenceLevel,
                promotionTimestamp = habit.promotionTimestamp,
                lastTriggeredAt = habit.lastTriggeredAt,
                triggerCount = habit.triggerCount,
                acceptanceCount = habit.acceptanceCount,
                rejectionCount = habit.rejectionCount,
                weight = habit.weight,
                weightLastUpdated = habit.weightLastUpdated,
                currentDecayFactor = habit.currentDecayFactor,
                decayHalfLifeDays = habit.decayHalfLifeDays,
                isExplicitlyLearned = habit.isExplicitlyLearned,
                userAnnotations = serializeAnnotations(habit.userAnnotations)
            )
        }
        
        private fun parseAnnotations(json: String): Map<String, String> {
            if (json.isEmpty()) return emptyMap()
            return json.split(";")
                .filter { it.contains("=") }
                .associate { 
                    val parts = it.split("=", limit = 2)
                    parts[0] to parts.getOrElse(1) { "" }
                }
        }
        
        private fun serializeAnnotations(map: Map<String, String>): String {
            return map.entries.joinToString(";") { "${it.key}=${it.value}" }
        }
    }
}
