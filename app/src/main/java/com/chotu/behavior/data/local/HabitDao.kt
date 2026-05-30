package com.chotu.behavior.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chotu.behavior.domain.model.AbstractedEvent
import kotlinx.coroutines.flow.Flow

/**
 * DAO for Habit operations.
 */
@Dao
interface HabitDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(habit: HabitEntity)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(habits: List<HabitEntity>)
    
    @Update
    suspend fun update(habit: HabitEntity)
    
    @Update
    suspend fun updateAll(habits: List<HabitEntity>)
    
    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun getById(id: String): HabitEntity?
    
    @Query("SELECT * FROM habits ORDER BY confidenceBayesian DESC LIMIT :limit")
    fun getTopByConfidence(limit: Int): Flow<List<HabitEntity>>
    
    @Query("SELECT * FROM habits ORDER BY confidenceBayesian DESC LIMIT 20")
    suspend fun getTop20ByConfidence(): List<HabitEntity>
    
    @Query("SELECT * FROM habits WHERE typicalTime BETWEEN :startTime AND :endTime")
    suspend fun getByTimeSlot(startTime: String, endTime: String): List<HabitEntity>
    
    @Query("SELECT * FROM habits WHERE (dayOfWeekMask & :dayMask) != 0")
    suspend fun getByDayOfWeek(dayMask: Int): List<HabitEntity>
    
    @Query("SELECT * FROM habits WHERE sourcePatternId = :patternId")
    suspend fun getByTrigger(patternId: String): HabitEntity?
    
    @Query("UPDATE habits SET confidenceBayesian = :bayesian, confidenceAlpha = :alpha, confidenceBeta = :beta, confidenceEffectiveSampleSize = :sampleSize WHERE id = :id")
    suspend fun updateConfidence(id: String, bayesian: Float, alpha: Int, beta: Int, sampleSize: Int)
    
    @Query("UPDATE habits SET lastTriggeredAt = :timestamp, triggerCount = triggerCount + 1 WHERE id = :id")
    suspend fun recordTrigger(id: String, timestamp: Long)
    
    @Query("UPDATE habits SET acceptanceCount = acceptanceCount + 1 WHERE id = :id")
    suspend fun recordAcceptance(id: String)
    
    @Query("UPDATE habits SET rejectionCount = rejectionCount + 1 WHERE id = :id")
    suspend fun recordRejection(id: String)
    
    @Query("UPDATE habits SET weight = :weight, weightLastUpdated = :timestamp WHERE id = :id")
    suspend fun updateWeight(id: String, weight: Float, timestamp: Long)
    
    @Query("UPDATE habits SET currentDecayFactor = :decay WHERE id = :id")
    suspend fun updateDecay(id: String, decay: Float)
    
    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: String)
    
    @Query("DELETE FROM habits")
    suspend fun deleteAll()
    
    @Query("SELECT COUNT(*) FROM habits")
    fun countAllSync(): Long
    
    @Query("SELECT COUNT(*) FROM habits")
    suspend fun getHabitCount(): Int
}
