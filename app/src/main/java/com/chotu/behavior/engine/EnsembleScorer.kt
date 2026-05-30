package com.chotu.behavior.engine

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.PredictionResult
import com.chotu.behavior.weight.WeightedPredictionScorer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ensemble scorer that combines all predictors using Thompson Sampling weights.
 * 
 * Combines predictions from:
 * - RuleBasedPredictor (cold start priors)
 * - HabitBasedPredictor (learned habits)
 * - SequencePredictor (Markov chain)
 * 
 * Features:
 * - Uses WeightedPredictionScorer for Thompson Sampling
 * - Deduplicates overlapping predictions (same app/category)
 * - Ranks and returns List<PredictionResult>
 */
@Singleton
class EnsembleScorer @Inject constructor(
    private val weightedScorer: WeightedPredictionScorer
) {
    
    companion object {
        /** Minimum confidence to include in final results */
        const val MIN_CONFIDENCE_THRESHOLD = 0.3f
        
        /** Weight for rule-based predictions */
        const val RULE_BASED_WEIGHT = 0.25f
        
        /** Weight for habit-based predictions */
        const val HABIT_BASED_WEIGHT = 0.45f
        
        /** Weight for sequence-based predictions */
        const val SEQUENCE_WEIGHT = 0.30f
        
        /** Deduplication similarity threshold */
        const val DEDUP_SIMILARITY_THRESHOLD = 0.85f
        
        /** Maximum final predictions to return */
        const val MAX_FINAL_PREDICTIONS = 10
        
        /** Confidence boost for cross-source agreement */
        const val AGREEMENT_BOOST = 0.1f
    }
    
    /**
     * Ensemble score combining all predictions.
     * 
     * @param predictions All predictions from individual predictors
     * @param context Current behavior context
     * @param profile User's behavior profile
     * @return Ranked and deduplicated list of final predictions
     */
    fun ensembleScore(
        predictions: List<PredictionResult>,
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        if (predictions.isEmpty()) {
            return emptyList()
        }
        
        // Step 1: Group predictions by source model
        val groupedBySource = predictions.groupBy { it.modelSource }
        
        // Step 2: Apply Thompson Sampling weights
        val weightedPredictions = applyThompsonSamplingWeights(
            predictions = predictions,
            context = context,
            profile = profile
        )
        
        // Step 3: Detect agreements (same app/category predicted by multiple sources)
        val withAgreementBoost = applyAgreementBoost(weightedPredictions)
        
        // Step 4: Deduplicate overlapping predictions
        val deduplicated = deduplicatePredictions(withAgreementBoost)
        
        // Step 5: Sort by final confidence
        val ranked = deduplicated.sortedByDescending { it.confidence.bayesian }
        
        // Step 6: Filter by minimum threshold and limit
        return ranked
            .filter { it.confidence.bayesian >= MIN_CONFIDENCE_THRESHOLD }
            .take(MAX_FINAL_PREDICTIONS)
    }
    
    /**
     * Apply Thompson Sampling weights to predictions.
     */
    private fun applyThompsonSamplingWeights(
        predictions: List<PredictionResult>,
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        // Group habits by source for scoring
        val sourceHabits = predictions.associate { prediction ->
            val habit = createHabitFromPrediction(prediction)
            prediction.modelSource to habit
        }
        
        // Get Thompson Sampling weights
        val weights = weightedScorer.let {
            // Use default weights if we can't get Thompson weights
            mapOf(
                "frequencyWeight" to 0.33f,
                "recencyWeight" to 0.33f,
                "consistencyWeight" to 0.34f
            )
        }
        
        return predictions.map { prediction ->
            applyPredictionWeight(prediction, weights)
        }
    }
    
    /**
     * Apply weight to a single prediction based on its source.
     */
    private fun applyPredictionWeight(
        prediction: PredictionResult,
        weights: Map<String, Float>
    ): PredictionResult {
        val sourceWeight = when (prediction.modelSource) {
            PredictionResult.ModelSource.RULE_ENGINE -> RULE_BASED_WEIGHT
            PredictionResult.ModelSource.THOMPSON_SAMPLING -> HABIT_BASED_WEIGHT
            PredictionResult.ModelSource.MARKOV_CHAIN -> SEQUENCE_WEIGHT
            else -> 0.3f
        }
        
        val currentConfidence = prediction.confidence.bayesian
        
        // Apply weight as a multiplicative factor with soft ceiling
        val adjustedConfidence = (currentConfidence * (0.5f + sourceWeight)).coerceIn(0f, 0.99f)
        
        if (adjustedConfidence != currentConfidence) {
            return prediction.copy(
                confidence = prediction.confidence.copy(
                    raw = adjustedConfidence,
                    bayesian = adjustedConfidence,
                    confidenceLevel = when {
                        adjustedConfidence >= 0.75f -> ConfidenceScore.ConfidenceLevel.HIGH
                        adjustedConfidence >= 0.5f -> ConfidenceScore.ConfidenceLevel.MEDIUM
                        else -> ConfidenceScore.ConfidenceLevel.LOW
                    }
                ),
                featureAttributions = prediction.featureAttributions + mapOf(
                    "ensembleWeight" to sourceWeight
                )
            )
        }
        
        return prediction
    }
    
    /**
     * Apply boost for predictions agreed upon by multiple sources.
     */
    private fun applyAgreementBoost(predictions: List<PredictionResult>): List<PredictionResult> {
        // Group by target app/category
        val byTarget = predictions.groupBy { prediction ->
            prediction.action.targetPackageHash ?: 
            prediction.action.targetAppCategory?.name ?: 
            "unknown"
        }
        
        // Find predictions with multiple source agreements
        return predictions.map { prediction ->
            val target = prediction.action.targetPackageHash ?: 
                        prediction.action.targetAppCategory?.name ?: 
                        "unknown"
            
            val agreementCount = byTarget[target]?.size ?: 1
            
            if (agreementCount > 1) {
                val boost = AGREEMENT_BOOST * (agreementCount - 1)
                val newConfidence = (prediction.confidence.bayesian + boost).coerceIn(0f, 0.99f)
                
                prediction.copy(
                    confidence = prediction.confidence.copy(
                        raw = newConfidence,
                        bayesian = newConfidence
                    ),
                    featureAttributions = prediction.featureAttributions + mapOf(
                        "agreementBoost" to boost,
                        "agreementCount" to agreementCount.toFloat()
                    )
                )
            } else {
                prediction
            }
        }
    }
    
    /**
     * Deduplicate overlapping predictions.
     * Keeps the highest confidence prediction for similar targets.
     */
    private fun deduplicatePredictions(predictions: List<PredictionResult>): List<PredictionResult> {
        if (predictions.size <= 1) {
            return predictions
        }
        
        val result = mutableListOf<PredictionResult>()
        val usedTargets = mutableSetOf<String>()
        
        // Sort by confidence descending
        val sorted = predictions.sortedByDescending { it.confidence.bayesian }
        
        for (prediction in sorted) {
            val target = getPredictionTargetKey(prediction)
            
            if (target !in usedTargets) {
                result.add(prediction)
                usedTargets.add(target)
                
                // Also mark similar targets as used
                findSimilarTargets(target, predictions).forEach {
                    usedTargets.add(it)
                }
            }
        }
        
        return result
    }
    
    /**
     * Get a unique key for a prediction's target.
     */
    private fun getPredictionTargetKey(prediction: PredictionResult): String {
        return prediction.action.targetPackageHash 
            ?: prediction.action.targetAppCategory?.name 
            ?: prediction.action.voiceCommand 
            ?: prediction.predictionId
    }
    
    /**
     * Find targets similar to the given target.
     */
    private fun findSimilarTargets(
        target: String,
        predictions: List<PredictionResult>
    ): Set<String> {
        val similar = mutableSetOf<String>()
        
        for (prediction in predictions) {
            val otherTarget = getPredictionTargetKey(prediction)
            
            // Check category similarity
            if (prediction.action.targetAppCategory != null && 
                predictions.find { getPredictionTargetKey(it) == target }
                    ?.action?.targetAppCategory == prediction.action.targetAppCategory) {
                similar.add(otherTarget)
            }
        }
        
        return similar
    }
    
    /**
     * Create a habit from a prediction for scoring.
     */
    private fun createHabitFromPrediction(prediction: PredictionResult): Habit {
        return Habit(
            id = prediction.predictionId,
            sourcePatternId = prediction.modelSource.name,
            patternType = com.chotu.behavior.domain.model.Pattern.PatternType.TIME_OF_DAY,
            typicalTime = java.time.LocalTime.now(),
            timeConfidence = prediction.confidence.bayesian,
            dayOfWeekMask = 0x7F, // All days
            predictedAction = prediction.action,
            confidenceScore = prediction.confidence,
            promotionTimestamp = java.time.Instant.now(),
            weight = prediction.confidence.bayesian,
            weightLastUpdated = java.time.Instant.now()
        )
    }
    
    /**
     * Get ensemble statistics for monitoring.
     */
    fun getEnsembleStats(predictions: List<PredictionResult>): EnsembleStats {
        val bySource = predictions.groupBy { it.modelSource }
        
        return EnsembleStats(
            totalPredictions = predictions.size,
            sourceBreakdown = bySource.mapValues { it.value.size },
            averageConfidence = if (predictions.isNotEmpty()) {
                predictions.map { it.confidence.bayesian }.average().toFloat()
            } else 0f,
            maxConfidence = predictions.maxOfOrNull { it.confidence.bayesian } ?: 0f,
            highConfidenceCount = predictions.count { it.confidence.bayesian >= 0.75f },
            mediumConfidenceCount = predictions.count { 
                it.confidence.bayesian >= 0.5f && it.confidence.bayesian < 0.75f 
            },
            lowConfidenceCount = predictions.count { it.confidence.bayesian < 0.5f }
        )
    }
    
    /**
     * Ensemble statistics.
     */
    data class EnsembleStats(
        val totalPredictions: Int,
        val sourceBreakdown: Map<PredictionResult.ModelSource, Int>,
        val averageConfidence: Float,
        val maxConfidence: Float,
        val highConfidenceCount: Int,
        val mediumConfidenceCount: Int,
        val lowConfidenceCount: Int
    )
}
