package com.chotu.behavior.domain.model

import java.time.DayOfWeek

/**
 * Prediction result for a single context.
 */
data class PredictionResult(
    val predictionId: String,
    val action: Habit.PredictedAction,
    val confidence: ConfidenceScore,
    val contributingHabits: List<String>,
    val featureAttributions: Map<String, Float>,
    val context: PredictionContext,
    val modelSource: ModelSource,
    val latencyMs: Long
) {
    data class PredictionContext(
        val timeSlot: AbstractedEvent.TimeSlot,
        val dayOfWeek: DayOfWeek,
        val locationType: Event.LocationType,
        val minutesSinceLastAppLaunch: Long?,
        val lastAppCategory: AbstractedEvent.AppCategory?
    )
    
    enum class ModelSource {
        THOMPSON_SAMPLING,
        MARKOV_CHAIN,
        KNN,
        POPULATION_PRIOR,
        RULE_ENGINE,
        LLM_ENRICHED
    }
}
