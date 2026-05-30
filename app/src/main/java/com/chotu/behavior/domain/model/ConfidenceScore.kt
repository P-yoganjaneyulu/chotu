package com.chotu.behavior.domain.model

/**
 * Confidence score with Bayesian backing.
 * Uses Beta-Binomial conjugate for continuous updates.
 */
data class ConfidenceScore(
    val raw: Float,
    val bayesian: Float,
    val prior: Float = 0.5f,
    val alpha: Int = 2,
    val beta: Int = 2,
    val effectiveSampleSize: Int = 0,
    val confidenceLevel: ConfidenceLevel
) {
    enum class ConfidenceLevel {
        LOW,
        MEDIUM,
        HIGH
    }
    
    companion object {
        fun fromObservations(
            successes: Int,
            failures: Int,
            priorAlpha: Int = 2,
            priorBeta: Int = 2
        ): ConfidenceScore {
            val alpha = priorAlpha + successes
            val beta = priorBeta + failures
            val bayesian = alpha.toFloat() / (alpha + beta)
            val totalObs = successes + failures
            
            val level = when {
                bayesian < 0.5f -> ConfidenceLevel.LOW
                bayesian < 0.8f -> ConfidenceLevel.MEDIUM
                else -> ConfidenceLevel.HIGH
            }
            
            return ConfidenceScore(
                raw = bayesian,
                bayesian = bayesian,
                prior = priorAlpha.toFloat() / (priorAlpha + priorBeta),
                alpha = alpha,
                beta = beta,
                effectiveSampleSize = totalObs,
                confidenceLevel = level
            )
        }
    }
}
