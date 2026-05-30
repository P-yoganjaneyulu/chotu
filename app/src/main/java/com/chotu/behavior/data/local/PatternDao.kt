package com.chotu.behavior.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chotu.behavior.domain.model.Pattern
import kotlinx.coroutines.flow.Flow

/**
 * DAO for Pattern operations.
 */
@Dao
interface PatternDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(pattern: PatternEntity)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(patterns: List<PatternEntity>)
    
    @Update
    suspend fun update(pattern: PatternEntity)
    
    @Query("SELECT * FROM patterns WHERE id = :id")
    suspend fun getById(id: String): PatternEntity?
    
    @Query("SELECT * FROM patterns WHERE status = :status ORDER BY confidenceRaw DESC")
    fun getByStatus(status: Pattern.PatternStatus): Flow<List<PatternEntity>>
    
    @Query("SELECT * FROM patterns WHERE status IN ('DETECTED', 'LEARNING') ORDER BY confidenceRaw DESC LIMIT :limit")
    suspend fun getActivePatterns(limit: Int): List<PatternEntity>
    
    @Query("SELECT * FROM patterns WHERE patternType = :type ORDER BY confidenceRaw DESC")
    suspend fun getByType(type: Pattern.PatternType): List<PatternEntity>
    
    @Query("SELECT * FROM patterns WHERE status = 'DECAYING' ORDER BY lastSeenAt ASC")
    suspend fun getDecayedPatterns(): List<PatternEntity>
    
    @Query("SELECT * FROM patterns WHERE status IN ('DETECTED', 'LEARNING')")
    suspend fun getPatternsNeedingEvaluation(): List<PatternEntity>
    
    @Query("UPDATE patterns SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: Pattern.PatternStatus)
    
    @Query("UPDATE patterns SET confidenceRaw = :confidence, decayFactor = :decay WHERE id = :id")
    suspend fun updateConfidence(id: String, confidence: Float, decay: Float)
    
    @Query("DELETE FROM patterns WHERE status = 'DISCARDED'")
    suspend fun deleteDiscarded(): Int
    
    @Query("DELETE FROM patterns WHERE lastSeenAt < :threshold OR decayFactor < 0.05")
    fun deleteDecayedSync(threshold: Long): Int
    
    @Query("DELETE FROM patterns WHERE id = :id")
    suspend fun deleteById(id: String)
    
    @Query("DELETE FROM patterns")
    suspend fun deleteAll()
    
    @Query("SELECT COUNT(*) FROM patterns")
    fun countAllSync(): Long
    
    @Query("SELECT COUNT(*) FROM patterns WHERE status = :status")
    suspend fun countByStatus(status: Pattern.PatternStatus): Int
}
