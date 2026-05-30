package com.chotu.behavior

import com.chotu.behavior.algorithm.ConfidenceScorer
import com.chotu.behavior.domain.model.ConfidenceScore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * Unit tests for ConfidenceScorer.
 * Tests Beta-Binomial Bayesian model for behavioral pattern confidence,
 * including Wilson score, population priors, promotion decisions, and score merging.
 */
class ConfidenceScorerTest {

    private lateinit var scorer: ConfidenceScorer

    @Before
    fun setUp() {
        scorer = ConfidenceScorer()
    }

    // ==========================================================================
    // Beta-Binomial Update on Accept Tests
    // ==========================================================================

    @Test
    fun `alpha increments when pattern is accepted`() {
        val initialScore = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            prior = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val updatedScore = scorer.updateConfidence(
            currentScore = initialScore,
            wasAccepted = true,
            wasShown = true
        )

        assertEquals("Alpha should increment by 1 on accept", 3, updatedScore.alpha)
        assertEquals("Beta should remain unchanged on accept", 2, updatedScore.beta)
    }

    @Test
    fun `multiple accepts accumulate alpha`() {
        var score = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        score = scorer.updateConfidence(score, wasAccepted = true, wasShown = true)
        score = scorer.updateConfidence(score, wasAccepted = true, wasShown = true)
        score = scorer.updateConfidence(score, wasAccepted = true, wasShown = true)

        assertEquals("Alpha should be 2 + 3 = 5 after 3 accepts", 5, score.alpha)
    }

    @Test
    fun `accept increases bayesian estimate when starting from prior`() {
        val priorScore = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            prior = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val updatedScore = scorer.updateConfidence(
            currentScore = priorScore,
            wasAccepted = true,
            wasShown = true
        )

        assertTrue("Bayesian should increase above 0.5 after accept", updatedScore.bayesian > 0.5f)
    }

    @Test
    fun `accept with not-shown does not update`() {
        val initialScore = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val updatedScore = scorer.updateConfidence(
            currentScore = initialScore,
            wasAccepted = true,
            wasShown = false
        )

        assertEquals("Alpha should not change when not shown", initialScore.alpha, updatedScore.alpha)
        assertEquals("Beta should not change when not shown", initialScore.beta, updatedScore.beta)
    }

    // ==========================================================================
    // Beta-Binomial Update on Ignore Tests
    // ==========================================================================

    @Test
    fun `beta increments when pattern is ignored`() {
        val initialScore = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            prior = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val updatedScore = scorer.updateConfidence(
            currentScore = initialScore,
            wasAccepted = false,
            wasShown = true
        )

        assertEquals("Alpha should remain unchanged on ignore", 2, updatedScore.alpha)
        assertEquals("Beta should increment by 1 on ignore", 3, updatedScore.beta)
    }

    @Test
    fun `multiple ignores accumulate beta`() {
        var score = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        score = scorer.updateConfidence(score, wasAccepted = false, wasShown = true)
        score = scorer.updateConfidence(score, wasAccepted = false, wasShown = true)
        score = scorer.updateConfidence(score, wasAccepted = false, wasShown = true)

        assertEquals("Alpha should remain at 2", 2, score.alpha)
        assertEquals("Beta should be 2 + 3 = 5 after 3 ignores", 5, score.beta)
    }

    @Test
    fun `mixed accepts and ignores produce correct bayesian estimate`() {
        var score = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 2,
            beta = 2,
            effectiveSampleSize = 0,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        repeat(7) {
            score = scorer.updateConfidence(score, wasAccepted = true, wasShown = true)
        }

        repeat(3) {
            score = scorer.updateConfidence(score, wasAccepted = false, wasShown = true)
        }

        assertEquals("Alpha should be 2 + 7 = 9", 9, score.alpha)
        assertEquals("Beta should be 2 + 3 = 5", 5, score.beta)
        assertTrue("Bayesian should be 9/14 ≈ 0.64", abs(score.bayesian - 9f/14f) < 0.01f)
    }

    // ==========================================================================
    // Wilson Score Tests
    // ==========================================================================

    @Test
    fun `wilson score returns 0_5 for zero trials`() {
        val score = scorer.wilsonScore(successes = 0, total = 0)

        assertEquals("Zero trials should return 0.5", 0.5f, score, 0.001f)
    }

    @Test
    fun `wilson score is conservative for small samples`() {
        val total = 3
        val successes = 3

        val score = scorer.wilsonScore(successes, total)
        val rawProportion = successes.toFloat() / total

        assertTrue("Wilson should be less than raw proportion", score < rawProportion)
    }

    @Test
    fun `wilson score approaches raw proportion for large samples`() {
        val total = 1000
        val successes = 800

        val score = scorer.wilsonScore(successes, total)
        val rawProportion = successes.toFloat() / total

        assertTrue("Wilson should be close to raw proportion", abs(score - rawProportion) < 0.05f)
    }

    @Test
    fun `wilson score handles extreme cases`() {
        val scoreAllSuccess = scorer.wilsonScore(successes = 10, total = 10)
        val scoreAllFailure = scorer.wilsonScore(successes = 0, total = 10)

        assertTrue("All success should be valid probability", scoreAllSuccess in 0f..1f)
        assertTrue("All failure should be valid probability", scoreAllFailure in 0f..1f)
        assertTrue("Success should be greater than failure", scoreAllSuccess > scoreAllFailure)
    }

    @Test
    fun `wilson score with different confidence levels`() {
        val successes = 8
        val total = 10

        val score90 = scorer.wilsonScore(successes, total, 0.90f)
        val score95 = scorer.wilsonScore(successes, total, 0.95f)
        val score99 = scorer.wilsonScore(successes, total, 0.99f)

        assertTrue("Higher confidence should have lower lower bound", score90 >= score95)
        assertTrue("Higher confidence should have lower lower bound", score95 >= score99)
    }

    // ==========================================================================
    // From Population Prior Tests
    // ==========================================================================

    @Test
    fun `bootstrap from prior creates correct alpha and beta`() {
        val populationSuccessRate = 0.7f
        val populationSampleSize = 1000

        val score = scorer.fromPopulationPrior(populationSuccessRate, populationSampleSize)

        assertEquals("Alpha should be 0.7 * 1000 = 700", 700, score.alpha)
        assertEquals("Beta should be 0.3 * 1000 = 300", 300, score.beta)
    }

    @Test
    fun `fromPopulationPrior sets correct bayesian estimate`() {
        val populationRate = 0.6f
        val sampleSize = 50

        val score = scorer.fromPopulationPrior(populationRate, sampleSize)

        assertEquals("Bayesian should equal population rate", populationRate, score.bayesian, 0.001f)
    }

    @Test
    fun `small population sample produces weak prior`() {
        val populationRate = 0.5f
        val smallSample = 10

        val score = scorer.fromPopulationPrior(populationRate, smallSample)

        assertEquals("Small sample should have alpha = 5", 5, score.alpha)
        assertEquals("Small sample should have beta = 5", 5, score.beta)
    }

    @Test
    fun `fromPopulationPrior sets confidence level correctly`() {
        val highScore = scorer.fromPopulationPrior(0.85f, 100)
        val mediumScore = scorer.fromPopulationPrior(0.6f, 100)
        val lowScore = scorer.fromPopulationPrior(0.3f, 100)

        assertEquals("High rate should be HIGH confidence", ConfidenceScore.ConfidenceLevel.HIGH, highScore.confidenceLevel)
        assertEquals("Medium rate should be MEDIUM confidence", ConfidenceScore.ConfidenceLevel.MEDIUM, mediumScore.confidenceLevel)
        assertEquals("Low rate should be LOW confidence", ConfidenceScore.ConfidenceLevel.LOW, lowScore.confidenceLevel)
    }

    // ==========================================================================
    // Promotion Decision Tests
    // ==========================================================================

    @Test
    fun `high confidence pattern is promoted`() {
        val score = ConfidenceScore(
            raw = 0.8f,
            bayesian = 0.8f,
            alpha = 50,
            beta = 12,
            effectiveSampleSize = 58,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH
        )

        val decision = scorer.shouldPromote(score, explorationRate = 0.0f)

        assertEquals("High confidence should be promoted", ConfidenceScorer.PromotionDecision.PROMOTE, decision)
    }

    @Test
    fun `insufficient data returns INSUFFICIENT_DATA`() {
        val score = ConfidenceScore(
            raw = 0.9f,
            bayesian = 0.9f,
            alpha = 3,
            beta = 1,
            effectiveSampleSize = 2,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH
        )

        val decision = scorer.shouldPromote(score, explorationRate = 0.0f)

        assertEquals("Insufficient data should not be promoted", ConfidenceScorer.PromotionDecision.INSUFFICIENT_DATA, decision)
    }

    @Test
    fun `low confidence pattern is discarded`() {
        val score = ConfidenceScore(
            raw = 0.2f,
            bayesian = 0.2f,
            alpha = 10,
            beta = 40,
            effectiveSampleSize = 48,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.LOW
        )

        val decision = scorer.shouldPromote(score, explorationRate = 0.0f)

        assertEquals("Low confidence should be discarded", ConfidenceScorer.PromotionDecision.DISCARD, decision)
    }

    @Test
    fun `medium confidence continues learning`() {
        val score = ConfidenceScore(
            raw = 0.6f,
            bayesian = 0.6f,
            alpha = 30,
            beta = 20,
            effectiveSampleSize = 48,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val decision = scorer.shouldPromote(score, explorationRate = 0.0f)

        assertEquals("Medium confidence should continue learning", ConfidenceScorer.PromotionDecision.CONTINUE_LEARNING, decision)
    }

    // ==========================================================================
    // Credible Interval Tests
    // ==========================================================================

    @Test
    fun `credible interval is computed correctly`() {
        val score = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 10,
            beta = 10,
            effectiveSampleSize = 18,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
        )

        val (lower, upper) = scorer.credibleInterval(score, 0.95f)

        assertTrue("Lower bound should be less than 0.5", lower < 0.5f)
        assertTrue("Upper bound should be greater than 0.5", upper > 0.5f)
        assertTrue("Lower should be less than upper", lower < upper)
    }

    @Test
    fun `credible interval with few samples is wider`() {
        val fewSamples = ConfidenceScore(
            raw = 0.5f,
            bayesian = 0.5f,
            alpha = 3,
            beta = 3,
            effectiveSampleSize = 4,
            confidenceLevel = ConfidenceScore.ConfidenceLevel.LOW
        )

        val (lower, upper) = scorer.credibleInterval(fewSamples, 0.95f)

        assertTrue("Few samples should have wide interval", upper - lower > 0.2f)
    }

    // ==========================================================================
    // Score Merging Tests
    // ==========================================================================

    @Test
    fun `merge scores combines alpha and beta correctly`() {
        val scores = listOf(
            ConfidenceScore(0.8f, 0.8f, alpha = 5, beta = 2, effectiveSampleSize = 5, confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH),
            ConfidenceScore(0.6f, 0.6f, alpha = 4, beta = 3, effectiveSampleSize = 5, confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM)
        )

        val merged = scorer.mergeScores(scores)

        assertTrue("Merged alpha should be reasonable", merged.alpha >= 5)
        assertTrue("Merged beta should be reasonable", merged.beta >= 2)
    }

    @Test
    fun `merge empty list returns default score`() {
        val merged = scorer.mergeScores(emptyList())

        assertEquals("Empty merge should return default alpha", ConfidenceScorer.DEFAULT_ALPHA_PRIOR, merged.alpha)
        assertEquals("Empty merge should return default beta", ConfidenceScorer.DEFAULT_BETA_PRIOR, merged.beta)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun ConfidenceScore(
        raw: Float,
        bayesian: Float,
        alpha: Int,
        beta: Int,
        effectiveSampleSize: Int,
        confidenceLevel: ConfidenceScore.ConfidenceLevel,
        prior: Float = 0.5f
    ): ConfidenceScore {
        return ConfidenceScore(
            raw = raw,
            bayesian = bayesian,
            prior = prior,
            alpha = alpha,
            beta = beta,
            effectiveSampleSize = effectiveSampleSize,
            confidenceLevel = confidenceLevel
        )
    }
}
