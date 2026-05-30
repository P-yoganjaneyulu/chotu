package com.chotu.behavior.engine

import com.chotu.behavior.data.local.SequenceDao
import com.chotu.behavior.data.local.SequenceEntity
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.PredictionResult
import com.chotu.behavior.domain.model.Sequence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Markov chain app sequence predictor.
 * 
 * Given the current app hash, looks up transition probabilities from stored sequences
 * and returns predicted next apps with their probabilities as confidence scores.
 * 
 * Uses transition probability from Sequence.SequenceStep as confidence.
 */
@Singleton
class SequencePredictor @Inject constructor(
    private val sequenceDao: SequenceDao
) {
    
    companion object {
        /** Minimum transition probability to consider */
        const val MIN_TRANSITION_PROBABILITY = 0.1f
        
        /** Default probability for unknown transitions */
        const val DEFAULT_UNKNOWN_PROBABILITY = 0.3f
        
        /** Maximum predictions to return */
        const val MAX_PREDICTIONS = 5
        
        /** Cache TTL in milliseconds */
        const val CACHE_TTL_MS = 60_000L // 1 minute
    }
    
    /** Coroutine scope for async operations */
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    /** Cache for recent predictions */
    private val predictionCache = MutableStateFlow<Map<String, List<PredictionResult>>>(emptyMap())
    val cachedPredictions: StateFlow<Map<String, List<PredictionResult>>> = predictionCache.asStateFlow()
    
    /** Cache timestamp for TTL management */
    private var cacheTimestamp = 0L
    
    /**
     * Predict next app(s) given the current app hash.
     * 
     * @param currentAppHash Hash of the currently active app
     * @return List of predictions with probabilities as confidence, or null if no data
     */
    suspend fun predict(currentAppHash: String): List<PredictionResult> {
        // Check cache first
        val cached = predictionCache.value[currentAppHash]
        if (cached != null && isCacheValid()) {
            return cached
        }
        
        // Query sequences starting from current app
        val sequences = sequenceDao.getByStartAppHash(currentAppHash)
        
        if (sequences.isEmpty()) {
            return emptyList()
        }
        
        // Convert to predictions
        val predictions = sequences
            .mapNotNull { entity -> entityToPrediction(entity) }
            .sortedByDescending { it.confidence.bayesian }
            .take(MAX_PREDICTIONS)
        
        // Update cache
        updateCache(currentAppHash, predictions)
        
        return predictions
    }
    
    /**
     * Get next app probabilities for a given app.
     * Returns a map of target app hash to transition probability.
     * 
     * @param appHash The source app hash
     * @return Map of target app hash to probability
     */
    suspend fun getNextAppProbs(appHash: String): Map<String, Float> {
        val sequences = sequenceDao.getByStartAppHash(appHash)
        
        if (sequences.isEmpty()) {
            return emptyMap()
        }
        
        return sequences.associate { entity ->
            // Get the next step's target hash
            val nextTarget = parseNextTargetFromEntity(entity)
            nextTarget to entity.confidence
        }
    }
    
    /**
     * Get all possible transitions from an app with their probabilities.
     * 
     * @param appHash Source app hash
     * @return List of pairs (targetHash, probability)
     */
    suspend fun getTransitions(appHash: String): List<Pair<String, Float>> {
        val probs = getNextAppProbs(appHash)
        return probs.toList().sortedByDescending { it.second }
    }
    
    /**
     * Get top N predicted next apps.
     * 
     * @param appHash Source app hash
     * @param limit Maximum number of predictions
     * @return List of target app hashes sorted by probability
     */
    suspend fun getTopNextApps(appHash: String, limit: Int = MAX_PREDICTIONS): List<String> {
        return getTransitions(appHash)
            .take(limit)
            .map { it.first }
    }
    
    /**
     * Get probability of transitioning from one app to another.
     * 
     * @param fromAppHash Source app hash
     * @param toAppHash Target app hash
     * @return Transition probability or null if unknown
     */
    suspend fun getTransitionProbability(
        fromAppHash: String,
        toAppHash: String
    ): Float? {
        val probs = getNextAppProbs(fromAppHash)
        return probs[toAppHash]
    }
    
    /**
     * Predict with fallback to category-level prediction.
     * If no app-specific sequence is found, uses app category transitions.
     * 
     * @param currentAppHash Hash of current app
     * @param currentCategory Category of current app
     * @return Predictions with app-level or category-level granularity
     */
    suspend fun predictWithCategoryFallback(
        currentAppHash: String,
        currentCategory: AbstractedEvent.AppCategory
    ): List<PredictionResult> {
        // Try app-specific prediction first
        var predictions = predict(currentAppHash)
        
        // If no results, try category-level prediction
        if (predictions.isEmpty()) {
            predictions = predictByCategory(currentCategory)
        }
        
        return predictions
    }
    
    /**
     * Predict based on app category transitions.
     * Uses category-level sequences as fallback.
     * 
     * @param category Source app category
     * @return Predictions based on category transitions
     */
    private suspend fun predictByCategory(category: AbstractedEvent.AppCategory): List<PredictionResult> {
        // This would look for category-level sequences
        // For now, return empty - category sequences would be stored separately
        return emptyList()
    }
    
    /**
     * Convert a SequenceEntity to a PredictionResult.
     */
    private fun entityToPrediction(entity: SequenceEntity): PredictionResult? {
        if (entity.confidence < MIN_TRANSITION_PROBABILITY) {
            return null
        }
        
        // Parse the next target from the sequence
        val steps = SequenceEntity.parseSteps(entity.stepsJson)
        if (steps.isEmpty()) {
            return null
        }
        
        // Get the first step's target (next app in sequence)
        val firstStep = steps.firstOrNull()
        val nextTarget = firstStep?.targetPackageHash ?: return null
        val targetCategory = firstStep.targetAppCategory
        
        return PredictionResult(
            predictionId = "sequence_${entity.id}_${System.currentTimeMillis()}",
            action = Habit.PredictedAction(
                actionType = Habit.PredictedAction.ActionType.OPEN_APP,
                targetPackageHash = nextTarget,
                targetAppCategory = targetCategory
            ),
            confidence = ConfidenceScore(
                raw = entity.confidence,
                bayesian = entity.confidence,
                prior = DEFAULT_UNKNOWN_PROBABILITY,
                alpha = (entity.support * entity.confidence).toInt().coerceAtLeast(1),
                beta = (entity.support * (1 - entity.confidence)).toInt().coerceAtLeast(1),
                effectiveSampleSize = entity.support,
                confidenceLevel = when {
                    entity.confidence >= 0.7f -> ConfidenceScore.ConfidenceLevel.HIGH
                    entity.confidence >= 0.5f -> ConfidenceScore.ConfidenceLevel.MEDIUM
                    else -> ConfidenceScore.ConfidenceLevel.LOW
                }
            ),
            contributingHabits = listOf(entity.id),
            featureAttributions = mapOf(
                "transitionProbability" to entity.confidence,
                "support" to entity.support.toFloat(),
                "chainLength" to entity.chainLength.toFloat()
            ),
            context = PredictionResult.PredictionContext(
                timeSlot = AbstractedEvent.TimeSlot.entries.first(),
                dayOfWeek = java.time.DayOfWeek.MONDAY,
                locationType = com.chotu.behavior.domain.model.Event.LocationType.UNKNOWN,
                minutesSinceLastAppLaunch = null,
                lastAppCategory = null
            ),
            modelSource = PredictionResult.ModelSource.MARKOV_CHAIN,
            latencyMs = 0L
        )
    }
    
    /**
     * Parse the next target hash from a sequence entity.
     */
    private fun parseNextTargetFromEntity(entity: SequenceEntity): String {
        // Use the shared parseSteps method from SequenceEntity
        val steps = SequenceEntity.parseSteps(entity.stepsJson)
        return when {
            steps.size >= 2 -> steps[1].sourcePackageHash
            steps.isNotEmpty() -> steps[0].targetPackageHash
            else -> ""
        }
    }
    
    /**
     * Update the prediction cache.
     */
    private fun updateCache(appHash: String, predictions: List<PredictionResult>) {
        scope.launch {
            val currentCache = predictionCache.value.toMutableMap()
            currentCache[appHash] = predictions
            predictionCache.value = currentCache
            cacheTimestamp = System.currentTimeMillis()
        }
    }
    
    /**
     * Check if cache is still valid.
     */
    private fun isCacheValid(): Boolean {
        return System.currentTimeMillis() - cacheTimestamp < CACHE_TTL_MS
    }
    
    /**
     * Clear the prediction cache.
     */
    fun clearCache() {
        scope.launch {
            predictionCache.value = emptyMap()
            cacheTimestamp = 0L
        }
    }
    
    /**
     * Get cache statistics.
     */
    fun getCacheStats(): CacheStats {
        return CacheStats(
            cachedApps = predictionCache.value.size,
            isValid = isCacheValid(),
            ageMs = if (cacheTimestamp > 0) System.currentTimeMillis() - cacheTimestamp else 0L
        )
    }
    
    /**
     * Cache statistics.
     */
    data class CacheStats(
        val cachedApps: Int,
        val isValid: Boolean,
        val ageMs: Long
    )
}
