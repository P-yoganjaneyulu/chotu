package com.chotu.behavior.algorithm

import com.chotu.behavior.domain.model.ConfidenceScore
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Confidence Scorer using Beta-Binomial Bayesian Model.
 * 
 * Implements Bayesian updating for behavioral pattern confidence.
 * 
 * Prior: Beta(2, 2) — weak prior, dominated by data quickly
 * Posterior: Beta(α + successes, β + failures)
 * 
 * Features:
 * - Wilson score for small samples
 * - Promotion decision based on exploration rate
 * - Methods to sample from Beta distribution
 */
class ConfidenceScorer {
    
    companion object {
        // Default weak prior: Beta(2, 2) - center of [0, 1]
        const val DEFAULT_ALPHA_PRIOR = 2
        const val DEFAULT_BETA_PRIOR = 2
        
        // Wilson score confidence level (95%)
        private const val WILSON_Z = 1.96f
        
        // Minimum effective sample size for Wilson score
        private const val MIN_SAMPLE_SIZE_FOR_WILSON = 5
    }
    
    /**
     * Promotion decision based on confidence and exploration rate.
     */
    enum class PromotionDecision {
        PROMOTE,           // High confidence, should be promoted
        CONTINUE_LEARNING,  // Learning in progress
        INSUFFICIENT_DATA,  // Not enough data to decide
        DISCARD            // Pattern should be discarded
    }
    
    /**
     * Update confidence score based on user feedback.
     * 
     * @param currentScore Current confidence score
     * @param wasAccepted Whether the pattern/action was accepted by user
     * @param wasShown Whether the pattern was shown to user
     * @return Updated confidence score
     */
    fun updateConfidence(
        currentScore: ConfidenceScore,
        wasAccepted: Boolean,
        wasShown: Boolean
    ): ConfidenceScore {
        // If not shown, no update
        if (!wasShown) return currentScore
        
        // Update counts
        val successes = if (wasAccepted) 1 else 0
        val failures = if (wasAccepted) 0 else 1
        
        // Bayesian update: posterior = Beta(α + successes, β + failures)
        val newAlpha = currentScore.alpha + successes
        val newBeta = currentScore.beta + failures
        
        // Calculate new Bayesian estimate
        val bayesian = newAlpha.toFloat() / (newAlpha + newBeta)
        
        // Calculate effective sample size
        val totalObs = newAlpha + newBeta - DEFAULT_ALPHA_PRIOR - DEFAULT_BETA_PRIOR
        
        // Determine confidence level
        val level = when {
            bayesian < 0.5f -> ConfidenceScore.ConfidenceLevel.LOW
            bayesian < 0.8f -> ConfidenceScore.ConfidenceLevel.MEDIUM
            else -> ConfidenceScore.ConfidenceLevel.HIGH
        }
        
        return ConfidenceScore(
            raw = bayesian,
            bayesian = bayesian,
            prior = currentScore.prior,
            alpha = newAlpha,
            beta = newBeta,
            effectiveSampleSize = totalObs.toInt(),
            confidenceLevel = level
        )
    }
    
    /**
     * Determine if a pattern should be promoted based on score and exploration rate.
     * 
     * @param score Current confidence score
     * @param explorationRate Current exploration rate (0 = exploit only, 1 = explore only)
     * @return PromotionDecision
     */
    fun shouldPromote(
        score: ConfidenceScore,
        explorationRate: Float
    ): PromotionDecision {
        // Insufficient data check
        if (score.effectiveSampleSize < MIN_SAMPLE_SIZE_FOR_WILSON) {
            return PromotionDecision.INSUFFICIENT_DATA
        }
        
        // High confidence threshold
        val promotionThreshold = 0.7f - (explorationRate * 0.2f)
        
        // Discard threshold (confidence drops too low)
        val discardThreshold = 0.3f
        
        return when {
            score.bayesian >= promotionThreshold -> PromotionDecision.PROMOTE
            score.bayesian >= discardThreshold -> PromotionDecision.CONTINUE_LEARNING
            else -> PromotionDecision.DISCARD
        }
    }
    
    /**
     * Calculate Wilson score confidence interval for small samples.
     * 
     * Wilson score provides better bounds than normal approximation for small n
     * and extreme probabilities.
     * 
     * Formula:
     * score = (p + z²/2n ± z*sqrt(p(1-p)/n + z²/4n²)) / (1 + z²/n)
     * 
     * @param successes Number of successes
     * @param total Total number of trials
     * @param confidence Confidence level (default 95%)
     * @return Wilson score estimate
     */
    fun wilsonScore(successes: Int, total: Int, confidence: Float = 0.95f): Float {
        if (total == 0) return 0.5f
        
        val p = successes.toFloat() / total
        val z = when (confidence) {
            0.90f -> 1.645f
            0.95f -> 1.96f
            0.99f -> 2.576f
            else -> 1.96f
        }
        
        val zSquared = z * z
        val n = total.toFloat()
        
        // Wilson score center
        val denominator = 1 + zSquared / n
        val center = (p + zSquared / (2 * n)) / denominator
        
        // Wilson score margin
        val margin = z * sqrt((p * (1 - p) / n + zSquared / (4 * n * n))) / denominator
        
        // Return lower bound (conservative)
        return (center - margin).coerceIn(0f, 1f)
    }
    
    /**
     * Sample from Beta distribution using gamma method.
     * 
     * Beta(α, β) = Gamma(α) * Gamma(β) / Gamma(α + β)
     * 
     * @param alpha Shape parameter α (must be > 0)
     * @param beta Shape parameter β (must be > 0)
     * @return Random sample from Beta(α, β)
     */
    fun sampleFromBeta(alpha: Float, beta: Float): Float {
        if (alpha <= 0 || beta <= 0) return 0.5f
        
        // Sample from Gamma using Marsaglia and Tsang's method
        val x = sampleGamma(alpha)
        val y = sampleGamma(beta)
        
        return (x / (x + y)).coerceIn(0f, 1f)
    }
    
    /**
     * Sample from Gamma distribution using Marsaglia and Tsang's method.
     * 
     * @param shape Shape parameter (must be > 0)
     * @return Random sample from Gamma(shape)
     */
    fun sampleGamma(shape: Float): Float {
        if (shape <= 0) return 0f
        
        // For shape >= 1, use the standard method
        if (shape >= 1f) {
            val d = shape - 1f / 3f
            val c = 1f / sqrt(9f * d)
            
            while (true) {
                var x: Float
                var v: Float
                
                do {
                    x = gaussianSample()
                    v = 1f + c * x
                } while (v <= 0)
                
                v = v * v * v
                val u = Math.random().toFloat()
                
                val xSquared = x * x
                if (u < 1f - 0.0331f * xSquared * xSquared) {
                    return d * v
                }
                
                if (ln(u) < 0.5f * xSquared + d * (1f - v + ln(v))) {
                    return d * v
                }
            }
        } else {
            // For shape < 1, use shape + 1 and adjust
            val adjustedShape = shape + 1f
            val x = sampleGamma(adjustedShape)
            val u = Math.random().toFloat()
            return x * u.pow(1f / shape)
        }
    }
    
    /**
     * Sample from standard normal distribution using Box-Muller transform.
     * 
     * @return Random sample from N(0, 1)
     */
    fun gaussianSample(): Float {
        val u1 = Math.random().toFloat()
        val u2 = Math.random().toFloat()
        
        // Box-Muller transform
        return sqrt(-2f * ln(u1)) * cos(2f * PI.toFloat() * u2)
    }
    
    /**
     * Create confidence score from population prior.
     * Uses empirical Bayes approach with population statistics.
     * 
     * @param populationSuccessRate Success rate across population
     * @param populationSampleSize Sample size of population estimate
     * @return Initial confidence score with population prior
     */
    fun fromPopulationPrior(
        populationSuccessRate: Float,
        populationSampleSize: Int
    ): ConfidenceScore {
        // Convert population stats to Beta parameters
        // Mean = α / (α + β) = populationSuccessRate
        // ESS = α + β = populationSampleSize
        
        val alpha = populationSuccessRate * populationSampleSize
        val beta = (1 - populationSuccessRate) * populationSampleSize
        
        val bayesian = populationSuccessRate
        
        val level = when {
            bayesian < 0.5f -> ConfidenceScore.ConfidenceLevel.LOW
            bayesian < 0.8f -> ConfidenceScore.ConfidenceLevel.MEDIUM
            else -> ConfidenceScore.ConfidenceLevel.HIGH
        }
        
        return ConfidenceScore(
            raw = bayesian,
            bayesian = bayesian,
            prior = populationSuccessRate,
            alpha = alpha.toInt(),
            beta = beta.toInt(),
            effectiveSampleSize = 0,
            confidenceLevel = level
        )
    }
    
    /**
     * Calculate credible interval for confidence score.
     * Returns (lower, upper) bounds of the interval.
     */
    fun credibleInterval(score: ConfidenceScore, confidence: Float = 0.95f): Pair<Float, Float> {
        if (score.alpha + score.beta < 4) {
            // Too few samples for reliable interval
            val margin = 0.1f
            return Pair((score.bayesian - margin).coerceAtLeast(0f), 
                        (score.bayesian + margin).coerceAtMost(1f))
        }
        
        // Use Wilson score for interval
        val successes = score.alpha - DEFAULT_ALPHA_PRIOR
        val failures = score.beta - DEFAULT_BETA_PRIOR
        
        val z = when (confidence) {
            0.90f -> 1.645f
            0.95f -> 1.96f
            0.99f -> 2.576f
            else -> 1.96f
        }
        
        val p = score.bayesian
        val n = successes + failures
        val zSquared = z * z
        
        val denominator = 1 + zSquared / n
        val center = (p + zSquared / (2 * n)) / denominator
        val margin = z * sqrt((p * (1 - p) / n + zSquared / (4 * n * n))) / denominator
        
        return Pair(
            (center - margin).coerceAtLeast(0f),
            (center + margin).coerceAtMost(1f)
        )
    }
    
    /**
     * Compare two confidence scores statistically.
     * Returns true if a is significantly better than b.
     */
    fun isSignificantlyBetter(a: ConfidenceScore, b: ConfidenceScore): Boolean {
        // Sample from both distributions
        val samplesA = (0 until 1000).map { sampleFromBeta(a.alpha.toFloat(), a.beta.toFloat()) }
        val samplesB = (0 until 1000).map { sampleFromBeta(b.alpha.toFloat(), b.beta.toFloat()) }
        
        // Count how often A > B
        val wins = samplesA.zip(samplesB).count { it.first > it.second }
        
        // If A beats B more than 95% of the time, it's significantly better
        return wins > 950
    }
    
    /**
     * Merge multiple confidence scores (for distributed learning).
     */
    fun mergeScores(scores: List<ConfidenceScore>): ConfidenceScore {
        if (scores.isEmpty()) {
            return fromPopulationPrior(0.5f, 0)
        }
        
        // Sum up alpha and beta (subtract priors once)
        val totalAlpha = scores.sumOf { it.alpha } - DEFAULT_ALPHA_PRIOR * scores.size
        val totalBeta = scores.sumOf { it.beta } - DEFAULT_BETA_PRIOR * scores.size
        
        val alpha = (totalAlpha + DEFAULT_ALPHA_PRIOR).toInt()
        val beta = (totalBeta + DEFAULT_BETA_PRIOR).toInt()
        
        val bayesian = alpha.toFloat() / (alpha + beta)
        
        val level = when {
            bayesian < 0.5f -> ConfidenceScore.ConfidenceLevel.LOW
            bayesian < 0.8f -> ConfidenceScore.ConfidenceLevel.MEDIUM
            else -> ConfidenceScore.ConfidenceLevel.HIGH
        }
        
        return ConfidenceScore(
            raw = bayesian,
            bayesian = bayesian,
            prior = scores.first().prior,
            alpha = alpha,
            beta = beta,
            effectiveSampleSize = alpha + beta - DEFAULT_ALPHA_PRIOR - DEFAULT_BETA_PRIOR,
            confidenceLevel = level
        )
    }
}
