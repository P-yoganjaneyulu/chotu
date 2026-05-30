package com.chotu.behavior.data.repository

import com.chotu.behavior.data.local.SequenceDao
import com.chotu.behavior.data.local.SequenceEntity
import com.chotu.behavior.domain.model.Sequence
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for Sequence data access.
 * Wraps SequenceDao with domain models.
 */
@Singleton
class SequenceRepository @Inject constructor(
    private val sequenceDao: SequenceDao
) {
    
    /**
     * Save a sequence.
     */
    suspend fun saveSequence(sequence: Sequence) {
        val entity = SequenceEntity.fromSequence(sequence)
        sequenceDao.insert(entity)
    }
    
    /**
     * Save multiple sequences.
     */
    suspend fun saveSequences(sequences: List<Sequence>) {
        val entities = sequences.map { SequenceEntity.fromSequence(it) }
        sequenceDao.insertAll(entities)
    }
    
    /**
     * Update a sequence.
     */
    suspend fun updateSequence(sequence: Sequence) {
        val entity = SequenceEntity.fromSequence(sequence)
        sequenceDao.update(entity)
    }
    
    /**
     * Get sequence by ID.
     */
    suspend fun getSequenceById(id: String): Sequence? {
        return sequenceDao.getById(id)?.toSequence()
    }
    
    /**
     * Get sequences by starting app hash.
     */
    suspend fun getSequencesByStartApp(startHash: String): List<Sequence> {
        return sequenceDao.getByStartAppHash(startHash).map { it.toSequence() }
    }
    
    /**
     * Get sequences by minimum length.
     */
    suspend fun getSequencesByMinLength(minLength: Int): List<Sequence> {
        return sequenceDao.getByMinLength(minLength).map { it.toSequence() }
    }
    
    /**
     * Get recent sequences.
     */
    suspend fun getRecentSequences(limit: Int = 50): List<Sequence> {
        return sequenceDao.getRecentSequences(limit).map { it.toSequence() }
    }
    
    /**
     * Update sequence statistics.
     */
    suspend fun updateSequenceStats(id: String, support: Int, confidence: Float, lastSeen: Long) {
        sequenceDao.updateSequenceStats(id, support, confidence, lastSeen)
    }
    
    /**
     * Decay old sequences.
     */
    suspend fun decayOldSequences(decayFactor: Float, threshold: Long) {
        sequenceDao.decayOldSequences(decayFactor, threshold)
    }
    
    /**
     * Delete old sequences.
     */
    suspend fun deleteOldSequences(threshold: Long): Int {
        return sequenceDao.deleteOldSequences(threshold)
    }
    
    /**
     * Delete a sequence.
     */
    suspend fun deleteSequence(id: String) {
        sequenceDao.delete(id)
    }
    
    /**
     * Delete all sequences.
     */
    suspend fun deleteAllSequences() {
        sequenceDao.deleteAll()
    }
    
    /**
     * Get sequence count.
     */
    suspend fun getSequenceCount(): Int {
        return sequenceDao.getSequenceCount()
    }
}
