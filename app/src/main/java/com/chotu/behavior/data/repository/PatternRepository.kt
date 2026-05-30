package com.chotu.behavior.data.repository

import com.chotu.behavior.data.local.PatternDao
import com.chotu.behavior.data.local.PatternEntity
import com.chotu.behavior.domain.model.Pattern
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for Pattern data access.
 * Wraps PatternDao with domain models.
 */
@Singleton
class PatternRepository @Inject constructor(
    private val patternDao: PatternDao
) {
    
    /**
     * Save a pattern.
     */
    suspend fun savePattern(pattern: Pattern) {
        val entity = PatternEntity.fromPattern(pattern)
        patternDao.insert(entity)
    }
    
    /**
     * Save multiple patterns.
     */
    suspend fun savePatterns(patterns: List<Pattern>) {
        val entities = patterns.map { PatternEntity.fromPattern(it) }
        patternDao.insertAll(entities)
    }
    
    /**
     * Update a pattern.
     */
    suspend fun updatePattern(pattern: Pattern) {
        val entity = PatternEntity.fromPattern(pattern)
        patternDao.update(entity)
    }
    
    /**
     * Get pattern by ID.
     */
    suspend fun getPatternById(id: String): Pattern? {
        return patternDao.getById(id)?.toPattern()
    }
    
    /**
     * Get active patterns (DETECTED or LEARNING).
     */
    suspend fun getActivePatterns(limit: Int = 100): List<Pattern> {
        return patternDao.getActivePatterns(limit).map { it.toPattern() }
    }
    
    /**
     * Get patterns by status flow.
     */
    fun getPatternsByStatus(status: Pattern.PatternStatus): Flow<List<Pattern>> {
        return patternDao.getByStatus(status)
            .map { entities -> entities.map { it.toPattern() } }
    }
    
    /**
     * Get patterns by type.
     */
    suspend fun getPatternsByType(type: Pattern.PatternType): List<Pattern> {
        return patternDao.getByType(type).map { it.toPattern() }
    }
    
    /**
     * Get patterns needing evaluation.
     */
    suspend fun getPatternsNeedingEvaluation(): List<Pattern> {
        return patternDao.getPatternsNeedingEvaluation().map { it.toPattern() }
    }
    
    /**
     * Get decayed patterns (for cleanup).
     */
    suspend fun getDecayedPatterns(): List<Pattern> {
        return patternDao.getDecayedPatterns().map { it.toPattern() }
    }
    
    /**
     * Update pattern confidence and decay.
     */
    suspend fun updateConfidence(id: String, confidence: Float, decay: Float) {
        patternDao.updateConfidence(id, confidence, decay)
    }
    
    /**
     * Update pattern status.
     */
    suspend fun updatePatternStatus(id: String, status: Pattern.PatternStatus) {
        patternDao.updateStatus(id, status)
    }
    
    /**
     * Schedule pattern for deletion.
     */
    suspend fun scheduleForDeletion(id: String) {
        patternDao.deleteById(id)
    }
    
    /**
     * Delete discarded patterns.
     */
    suspend fun deleteDiscardedPatterns(): Int {
        return patternDao.deleteDiscarded()
    }
    
    /**
     * Delete all patterns.
     */
    suspend fun deleteAllPatterns() {
        patternDao.deleteAll()
    }
    
    /**
     * Count patterns by status.
     */
    suspend fun countByStatus(status: Pattern.PatternStatus): Int {
        return patternDao.countByStatus(status)
    }
}
