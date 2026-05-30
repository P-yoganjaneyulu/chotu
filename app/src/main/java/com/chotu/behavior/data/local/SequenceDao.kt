package com.chotu.behavior.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

/**
 * DAO for Sequence operations.
 */
@Dao
interface SequenceDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sequence: SequenceEntity)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sequences: List<SequenceEntity>)
    
    @Update
    suspend fun update(sequence: SequenceEntity)
    
    @Query("SELECT * FROM sequences WHERE id = :id")
    suspend fun getById(id: String): SequenceEntity?
    
    @Query("SELECT * FROM sequences WHERE firstStepHash = :startHash ORDER BY confidence DESC")
    suspend fun getByStartAppHash(startHash: String): List<SequenceEntity>
    
    @Query("SELECT * FROM sequences WHERE chainLength >= :minLength ORDER BY confidence DESC")
    suspend fun getByMinLength(minLength: Int): List<SequenceEntity>
    
    @Query("SELECT * FROM sequences ORDER BY lastSeenAt DESC LIMIT :limit")
    suspend fun getRecentSequences(limit: Int): List<SequenceEntity>
    
    @Query("UPDATE sequences SET support = :support, confidence = :confidence, lastSeenAt = :lastSeen WHERE id = :id")
    suspend fun updateSequenceStats(id: String, support: Int, confidence: Float, lastSeen: Long)
    
    @Query("UPDATE sequences SET confidence = confidence * :decayFactor WHERE lastSeenAt < :threshold")
    suspend fun decayOldSequences(decayFactor: Float, threshold: Long)
    
    @Query("DELETE FROM sequences WHERE lastSeenAt < :threshold")
    suspend fun deleteOldSequences(threshold: Long): Int
    
    @Query("DELETE FROM sequences WHERE id = :id")
    suspend fun delete(id: String)
    
    @Query("DELETE FROM sequences")
    suspend fun deleteAll()
    
    @Query("SELECT COUNT(*) FROM sequences")
    suspend fun getSequenceCount(): Int
}
