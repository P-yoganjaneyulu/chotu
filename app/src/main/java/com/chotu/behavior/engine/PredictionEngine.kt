package com.chotu.behavior.engine

import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.PredictionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Execution tier for predictions.
 */
enum class ExecutionTier {
    /** Requires user confirmation */
    SUGGEST,
    
    /** Auto-execute after delay unless cancelled */
    AUTO_EXECUTE,
    
    /** Silent execution without user interaction */
    SILENT_EXECUTE
}

/**
 * Main orchestrator for the Behavior Prediction Engine.
 * 
 * Combines all predictors (RuleBased, HabitBased, Sequence) in parallel and
 * applies confidence tiers for different execution strategies:
 * - 0.75+ → suggest to user
 * - 0.85+ → auto-execute after 5 seconds
 * - 0.95+ → silent execution
 * 
 * Exposes predictions flow for real-time updates.
 */
@Singleton
class PredictionEngine @Inject constructor(
    private val ruleBasedPredictor: RuleBasedPredictor,
    private val habitBasedPredictor: HabitBasedPredictor,
    private val sequencePredictor: SequencePredictor,
    private val ensembleScorer: EnsembleScorer
) {
    
    companion object {
        /** Confidence thresholds for execution tiers */
        const val SUGGEST_THRESHOLD = 0.75f
        const val AUTO_EXECUTE_THRESHOLD = 0.85f
        const val SILENT_EXECUTE_THRESHOLD = 0.95f
        
        /** Auto-execution delay in milliseconds (5 seconds) */
        const val AUTO_EXECUTE_DELAY_MS = 5000L
        
        /** Maximum predictions to return */
        const val MAX_PREDICTIONS = 10
    }
    
    /** Flow for real-time prediction updates */
    private val _predictionsFlow = MutableSharedFlow<List<PredictionResult>>(
        replay = 1,
        extraBufferCapacity = 10
    )
    val predictionsFlow: SharedFlow<List<PredictionResult>> = _predictionsFlow.asSharedFlow()
    
    /** Current active profile for predictions */
    private var currentProfile: BehaviorProfile? = null
    
    /**
     * Set the current profile for predictions.
     */
    fun setProfile(profile: BehaviorProfile) {
        currentProfile = profile
    }
    
    /**
     * Get predictions for the current context.
     * Runs all predictors in parallel and combines results.
     * 
     * @param currentContext The current behavior context
     * @param profile Optional profile override (uses cached if null)
     * @return List of ranked prediction results
     */
    suspend fun getPredictions(
        currentContext: BehaviorContext,
        profile: BehaviorProfile? = null
    ): List<PredictionResult> = withContext(Dispatchers.Default) {
        val effectiveProfile = profile ?: currentProfile ?: return@withContext emptyList()
        
        // Update cached profile
        currentProfile = effectiveProfile
        
        // Run all predictors in parallel
        val predictions = coroutineScope {
            val ruleBasedDeferred = async { 
                runRuleBasedPrediction(currentContext, effectiveProfile) 
            }
            val habitBasedDeferred = async { 
                runHabitBasedPrediction(currentContext, effectiveProfile) 
            }
            val sequenceDeferred = async { 
                runSequencePrediction(currentContext, effectiveProfile) 
            }
            
            // Await all results
            listOf(
                ruleBasedDeferred,
                habitBasedDeferred,
                sequenceDeferred
            ).awaitAll().flatten()
        }
        
        // Ensemble score and rank predictions
        val rankedPredictions = ensembleScorer.ensembleScore(
            predictions = predictions,
            context = currentContext,
            profile = effectiveProfile
        ).take(MAX_PREDICTIONS)
        
        // Emit to flow for real-time updates
        _predictionsFlow.emit(rankedPredictions)
        
        rankedPredictions
    }
    
    /**
     * Get the highest confidence prediction for auto-execution.
     * 
     * @param currentContext The current behavior context
     * @param profile Optional profile override
     * @return The highest confidence prediction or null if below threshold
     */
    suspend fun getHighConfidencePrediction(
        currentContext: BehaviorContext,
        profile: BehaviorProfile? = null
    ): PredictionResult? {
        val predictions = getPredictions(currentContext, profile)
        return predictions.maxByOrNull { it.confidence.bayesian }
            ?.takeIf { it.confidence.bayesian >= SUGGEST_THRESHOLD }
    }
    
    /**
     * Get the top prediction for the current context.
     * Convenience method that returns the first prediction or null.
     * 
     * @param context The current behavior context
     * @return The top prediction or null if no predictions available
     */
    suspend fun predictNext(context: BehaviorContext): PredictionResult? {
        return getPredictions(context).firstOrNull()
    }
    
    /**
     * Get predictions with execution tier classification.
     * 
     * @param currentContext The current behavior context
     * @param profile Optional profile override
     * @return Map of execution tier to predictions
     */
    suspend fun getTieredPredictions(
        currentContext: BehaviorContext,
        profile: BehaviorProfile? = null
    ): Map<ExecutionTier, List<PredictionResult>> = withContext(Dispatchers.Default) {
        val predictions = getPredictions(currentContext, profile)
        
        predictions.groupBy { prediction ->
            when {
                prediction.confidence.bayesian >= SILENT_EXECUTE_THRESHOLD -> ExecutionTier.SILENT_EXECUTE
                prediction.confidence.bayesian >= AUTO_EXECUTE_THRESHOLD -> ExecutionTier.AUTO_EXECUTE
                else -> ExecutionTier.SUGGEST // Default to suggest for sub-threshold
            }
        }
    }
    
    /**
     * Get execution tier for a given confidence score.
     */
    fun getExecutionTier(confidence: Float): ExecutionTier {
        return when {
            confidence >= SILENT_EXECUTE_THRESHOLD -> ExecutionTier.SILENT_EXECUTE
            confidence >= AUTO_EXECUTE_THRESHOLD -> ExecutionTier.AUTO_EXECUTE
            else -> ExecutionTier.SUGGEST
        }
    }
    
    /**
     * Calculate auto-execution delay based on confidence.
     * Higher confidence = shorter delay (faster execution).
     */
    fun calculateAutoExecuteDelay(confidence: Float): Long {
        return when {
            confidence >= SILENT_EXECUTE_THRESHOLD -> 0L
            confidence >= AUTO_EXECUTE_THRESHOLD -> AUTO_EXECUTE_DELAY_MS
            else -> AUTO_EXECUTE_DELAY_MS * 2 // Longer delay for lower confidence
        }
    }
    
    /**
     * Run rule-based prediction.
     */
    private suspend fun runRuleBasedPrediction(
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        return try {
            ruleBasedPredictor.predict(context)
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    /**
     * Run habit-based prediction.
     */
    private suspend fun runHabitBasedPrediction(
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        return try {
            habitBasedPredictor.predict(context, profile.habits.values.toList())
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    /**
     * Run sequence prediction.
     */
    private suspend fun runSequencePrediction(
        context: BehaviorContext,
        profile: BehaviorProfile
    ): List<PredictionResult> {
        return try {
            context.previousAppPackageHash?.let { prevAppHash ->
                sequencePredictor.predict(prevAppHash)
            } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    /**
     * Get prediction statistics for monitoring.
     */
    fun getPredictionStats(): PredictionStats {
        return PredictionStats(
            suggestCount = _predictionsFlow.replayCache.firstOrNull()
                ?.count { it.confidence.bayesian >= SUGGEST_THRESHOLD } ?: 0,
            autoExecuteCount = _predictionsFlow.replayCache.firstOrNull()
                ?.count { it.confidence.bayesian >= AUTO_EXECUTE_THRESHOLD } ?: 0,
            silentExecuteCount = _predictionsFlow.replayCache.firstOrNull()
                ?.count { it.confidence.bayesian >= SILENT_EXECUTE_THRESHOLD } ?: 0,
            lastPredictionTime = _predictionsFlow.replayCache.firstOrNull()
                ?.firstOrNull()?.latencyMs
        )
    }
    
    /**
     * Statistics about recent predictions.
     */
    data class PredictionStats(
        val suggestCount: Int,
        val autoExecuteCount: Int,
        val silentExecuteCount: Int,
        val lastPredictionTime: Long?
    )
}
